package com.servidor.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * /trocar NOME: pedido com botoes, janela de troca para os dois, confirmar/recusar e 3s de contagem.
 * Layout (54 slots): colunas 0-3 = sua oferta, coluna 4 = divisoria, colunas 5-8 = oferta do parceiro.
 */
public final class TradeManager implements Listener, CommandExecutor, TabCompleter {
    private static final int OFFER_SLOTS = 20;
    private static final int CONFIRM = 48;
    private static final int STATUS = 49;
    private static final int DECLINE = 50;

    private static final class Pending {
        final UUID sender;
        final BukkitTask task;

        Pending(UUID sender, BukkitTask task) {
            this.sender = sender;
            this.task = task;
        }
    }

    private static final class Session {
        final Player a;
        final Player b;
        final ItemStack[] offerA = new ItemStack[OFFER_SLOTS];
        final ItemStack[] offerB = new ItemStack[OFFER_SLOTS];
        boolean confA;
        boolean confB;
        boolean countdown;
        boolean finished;
        int secondsLeft;
        BukkitRunnable task;
        Inventory invA;
        Inventory invB;

        Session(Player a, Player b) {
            this.a = a;
            this.b = b;
        }
    }

    private static final class TradeHolder implements InventoryHolder {
        final Session session;
        final boolean first;
        Inventory inventory;

        TradeHolder(Session session, boolean first) {
            this.session = session;
            this.first = first;
        }

        @Override
        public Inventory getInventory() { return inventory; }
    }

    private final CorePlugin plugin;
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final Map<UUID, Session> sessions = new HashMap<>();

    public TradeManager(CorePlugin plugin) { this.plugin = plugin; }

    // ------------------------------------------------------------------
    // Comando
    // ------------------------------------------------------------------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Util.err(sender, "Apenas jogadores podem usar este comando.");
            return true;
        }
        if (args.length == 0) {
            Util.info(p, "Use /trocar <jogador>");
            return true;
        }
        String first = args[0].toLowerCase(Locale.ROOT);
        if ((first.equals("aceitar") || first.equals("recusar")) && args.length >= 2) {
            Player other = Bukkit.getPlayerExact(args[1]);
            if (first.equals("aceitar")) accept(p, other);
            else decline(p, other);
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            Util.err(p, "Jogador nao encontrado.");
            return true;
        }
        request(p, target);
        return true;
    }

    private void request(Player from, Player to) {
        if (from.equals(to)) { Util.err(from, "Voce nao pode trocar com voce mesmo."); return; }
        if (sessions.containsKey(from.getUniqueId())) { Util.err(from, "Voce ja esta em uma troca."); return; }
        if (sessions.containsKey(to.getUniqueId())) { Util.err(from, to.getName() + " ja esta em uma troca."); return; }

        Pending old = pending.remove(to.getUniqueId());
        if (old != null) old.task.cancel();
        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Pending cur = pending.get(to.getUniqueId());
            if (cur != null && cur.sender.equals(from.getUniqueId())) {
                pending.remove(to.getUniqueId());
                if (from.isOnline()) Util.err(from, "Seu pedido de troca para " + to.getName() + " expirou.");
                if (to.isOnline()) Util.err(to, "O pedido de troca de " + from.getName() + " expirou.");
            }
        }, 30 * 20L);
        pending.put(to.getUniqueId(), new Pending(from.getUniqueId(), task));

        Util.ok(from, "Pedido de troca enviado para &b" + to.getName() + "&a. Expira em 30s.");
        Component aceitar = Component.text("[✔ ACEITAR]", NamedTextColor.GREEN, TextDecoration.BOLD)
                .clickEvent(ClickEvent.runCommand("/trocar aceitar " + from.getName()))
                .hoverEvent(HoverEvent.showText(Component.text("Clique para aceitar", NamedTextColor.GREEN)));
        Component recusar = Component.text("[✖ RECUSAR]", NamedTextColor.RED, TextDecoration.BOLD)
                .clickEvent(ClickEvent.runCommand("/trocar recusar " + from.getName()))
                .hoverEvent(HoverEvent.showText(Component.text("Clique para recusar", NamedTextColor.RED)));
        to.sendMessage(Component.empty());
        to.sendMessage(Util.color("&8&m      &r &6Pedido de troca &8&m      "));
        to.sendMessage(Util.color("&b" + from.getName() + " &7quer trocar itens com voce."));
        to.sendMessage(Component.empty().append(Component.text("   ")).append(aceitar)
                .append(Component.text("    ")).append(recusar));
        to.sendMessage(Component.empty());
        to.playSound(to.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.5f);
    }

    private void accept(Player target, Player sender) {
        Pending pe = pending.get(target.getUniqueId());
        if (sender == null || pe == null || !pe.sender.equals(sender.getUniqueId())) {
            Util.err(target, "Voce nao tem esse pedido de troca.");
            return;
        }
        pending.remove(target.getUniqueId());
        pe.task.cancel();
        if (sessions.containsKey(sender.getUniqueId()) || sessions.containsKey(target.getUniqueId())) {
            Util.err(target, "Um dos jogadores ja esta em uma troca.");
            return;
        }
        Session s = new Session(sender, target);
        TradeHolder ha = new TradeHolder(s, true);
        TradeHolder hb = new TradeHolder(s, false);
        ha.inventory = Bukkit.createInventory(ha, 54, Component.text("Troca com " + target.getName()));
        hb.inventory = Bukkit.createInventory(hb, 54, Component.text("Troca com " + sender.getName()));
        s.invA = ha.inventory;
        s.invB = hb.inventory;
        sessions.put(sender.getUniqueId(), s);
        sessions.put(target.getUniqueId(), s);
        render(s);
        sender.openInventory(s.invA);
        target.openInventory(s.invB);
        Util.info(sender, "Clique nos itens do seu inventario para oferecer.");
        Util.info(target, "Clique nos itens do seu inventario para oferecer.");
    }

    private void decline(Player target, Player sender) {
        Pending pe = pending.get(target.getUniqueId());
        if (sender == null || pe == null || !pe.sender.equals(sender.getUniqueId())) {
            Util.err(target, "Voce nao tem esse pedido de troca.");
            return;
        }
        pending.remove(target.getUniqueId());
        pe.task.cancel();
        Util.info(target, "Pedido de troca recusado.");
        Util.err(sender, target.getName() + " recusou seu pedido de troca.");
    }

    // ------------------------------------------------------------------
    // Janela
    // ------------------------------------------------------------------

    private ItemStack named(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Util.color(name).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(Util.color(s).decoration(TextDecoration.ITALIC, false));
        meta.lore(l);
        it.setItemMeta(meta);
        return it;
    }

    private static int mySlot(int i) { return (i / 4) * 9 + (i % 4); }

    private static int theirSlot(int i) { return (i / 4) * 9 + 5 + (i % 4); }

    private static int indexOfMine(int slot) {
        int row = slot / 9;
        int col = slot % 9;
        if (row > 4 || col > 3) return -1;
        return row * 4 + col;
    }

    private void render(Session s) {
        renderFor(s, true);
        renderFor(s, false);
    }

    private void renderFor(Session s, boolean first) {
        Inventory inv = first ? s.invA : s.invB;
        ItemStack[] mine = first ? s.offerA : s.offerB;
        ItemStack[] theirs = first ? s.offerB : s.offerA;
        boolean myConf = first ? s.confA : s.confB;
        boolean theirConf = first ? s.confB : s.confA;
        Player other = first ? s.b : s.a;

        ItemStack pane = named(Material.GRAY_STAINED_GLASS_PANE, " ");
        ItemStack paneBlack = named(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int slot = 0; slot < 54; slot++) {
            int row = slot / 9;
            int col = slot % 9;
            if (row <= 4 && (col <= 3 || col >= 5)) continue; // area de ofertas
            inv.setItem(slot, row <= 4 ? paneBlack : pane);
        }
        for (int i = 0; i < OFFER_SLOTS; i++) {
            inv.setItem(mySlot(i), mine[i]);
            inv.setItem(theirSlot(i), theirs[i]);
        }

        inv.setItem(CONFIRM, s.countdown
                ? named(Material.YELLOW_WOOL, "&eClique para desfazer a confirmacao", "&7A troca esta em contagem.")
                : myConf
                ? named(Material.LIME_CONCRETE, "&a✔ Voce confirmou", "&7Clique para desfazer.")
                : named(Material.LIME_WOOL, "&aConfirmar troca", "&7Clique quando estiver satisfeito."));
        inv.setItem(DECLINE, named(Material.RED_WOOL, "&c✖ Recusar / cancelar", "&7Cancela a troca e devolve os itens."));

        if (s.countdown) {
            inv.setItem(STATUS, named(Material.CLOCK, "&6Troca em &e" + s.secondsLeft + "s",
                    "&7Clique em confirmar para cancelar."));
        } else {
            inv.setItem(STATUS, named(Material.PAPER, "&bTroca com &f" + other.getName(),
                    "&7Voce: " + (myConf ? "&a✔ confirmou" : "&c✖ pendente"),
                    "&7" + other.getName() + ": " + (theirConf ? "&a✔ confirmou" : "&c✖ pendente"),
                    "&8Sua oferta a esquerda, a dele a direita."));
        }
    }

    private void changed(Session s) {
        s.confA = false;
        s.confB = false;
        stopCountdown(s);
        render(s);
    }

    private void stopCountdown(Session s) {
        if (s.task != null) {
            s.task.cancel();
            s.task = null;
        }
        s.countdown = false;
    }

    private boolean offersEmpty(Session s) {
        for (int i = 0; i < OFFER_SLOTS; i++) {
            if (s.offerA[i] != null || s.offerB[i] != null) return false;
        }
        return true;
    }

    private void toggleConfirm(Session s, boolean first) {
        if (s.countdown) {
            // desfazer durante a contagem cancela a contagem
            stopCountdown(s);
            if (first) s.confA = false; else s.confB = false;
            render(s);
            notifyBoth(s, "&eConfirmacao desfeita. A contagem foi cancelada.");
            return;
        }
        if (offersEmpty(s)) {
            Util.err(first ? s.a : s.b, "Ofereca pelo menos um item antes de confirmar.");
            return;
        }
        if (first) s.confA = !s.confA; else s.confB = !s.confB;
        render(s);
        if (s.confA && s.confB) startCountdown(s);
    }

    private void notifyBoth(Session s, String msg) {
        Util.info(s.a, msg);
        Util.info(s.b, msg);
    }

    private void startCountdown(Session s) {
        s.countdown = true;
        s.secondsLeft = 3;
        s.task = new BukkitRunnable() {
            @Override
            public void run() {
                if (s.finished) { cancel(); return; }
                if (s.secondsLeft <= 0) {
                    cancel();
                    s.task = null;
                    complete(s);
                    return;
                }
                for (Player p : new Player[]{s.a, s.b}) {
                    p.showTitle(Title.title(
                            Component.text(String.valueOf(s.secondsLeft), NamedTextColor.GOLD, TextDecoration.BOLD),
                            Component.text("Concluindo a troca...", NamedTextColor.GRAY),
                            Title.Times.times(Duration.ZERO, Duration.ofMillis(1100), Duration.ofMillis(100))));
                    p.sendActionBar(Component.text("Troca em " + s.secondsLeft + "s", NamedTextColor.YELLOW));
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.2f);
                }
                render(s);
                s.secondsLeft--;
            }
        };
        s.task.runTaskTimer(plugin, 0L, 20L);
    }

    // ------------------------------------------------------------------
    // Fim da troca
    // ------------------------------------------------------------------

    private void give(Player p, ItemStack[] items) {
        for (ItemStack it : items) {
            if (it == null) continue;
            Map<Integer, ItemStack> left = p.getInventory().addItem(it);
            for (ItemStack rest : left.values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), rest);
            }
        }
    }

    private void unregister(Session s) {
        sessions.remove(s.a.getUniqueId());
        sessions.remove(s.b.getUniqueId());
    }

    private void complete(Session s) {
        if (s.finished) return;
        s.finished = true;
        stopCountdown(s);
        unregister(s);
        give(s.a, s.offerB);
        give(s.b, s.offerA);
        s.a.closeInventory();
        s.b.closeInventory();
        for (Player p : new Player[]{s.a, s.b}) {
            p.showTitle(Title.title(Component.text("Troca concluida!", NamedTextColor.GREEN, TextDecoration.BOLD),
                    Component.empty(),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1200), Duration.ofMillis(300))));
            Util.ok(p, "Troca concluida com sucesso!");
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
        }
    }

    private void cancelTrade(Session s, String reason) {
        if (s.finished) return;
        s.finished = true;
        stopCountdown(s);
        unregister(s);
        give(s.a, s.offerA);
        give(s.b, s.offerB);
        s.a.closeInventory();
        s.b.closeInventory();
        for (Player p : new Player[]{s.a, s.b}) {
            if (!p.isOnline()) continue;
            Util.err(p, "Troca cancelada: " + reason + " Seus itens foram devolvidos.");
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
        }
    }

    public void shutdown() {
        for (Session s : new HashSet<>(sessions.values())) cancelTrade(s, "o plugin foi desligado.");
        for (Pending pe : pending.values()) pe.task.cancel();
        pending.clear();
    }

    // ------------------------------------------------------------------
    // Eventos
    // ------------------------------------------------------------------

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof TradeHolder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        Session s = h.session;
        if (s.finished) return;
        Inventory clicked = e.getClickedInventory();
        if (clicked == null) return;
        boolean first = h.first;
        ItemStack[] mine = first ? s.offerA : s.offerB;

        if (clicked == top) {
            int slot = e.getSlot();
            if (slot == CONFIRM) { toggleConfirm(s, first); return; }
            if (slot == DECLINE) { cancelTrade(s, p.getName() + " recusou a troca."); return; }
            int idx = indexOfMine(slot);
            if (idx < 0 || mine[idx] == null) return;
            if (s.countdown) { Util.err(p, "Aguarde: a troca esta em contagem."); return; }
            ItemStack back = mine[idx];
            Map<Integer, ItemStack> left = p.getInventory().addItem(back);
            mine[idx] = left.isEmpty() ? null : left.values().iterator().next();
            if (!left.isEmpty()) Util.err(p, "Seu inventario esta cheio.");
            changed(s);
            return;
        }

        // clique no proprio inventario: oferecer item
        if (s.countdown) { Util.err(p, "Aguarde: a troca esta em contagem."); return; }
        ItemStack it = e.getCurrentItem();
        if (it == null || it.getType().isAir()) return;
        int free = -1;
        for (int i = 0; i < OFFER_SLOTS; i++) {
            if (mine[i] == null) { free = i; break; }
        }
        if (free < 0) { Util.err(p, "Sua oferta esta cheia (maximo " + OFFER_SLOTS + " slots)."); return; }
        if (e.isRightClick() && it.getAmount() > 1) {
            ItemStack one = it.clone();
            one.setAmount(1);
            mine[free] = one;
            it.setAmount(it.getAmount() - 1);
            e.setCurrentItem(it);
        } else {
            mine[free] = it.clone();
            e.setCurrentItem(null);
        }
        changed(s);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof TradeHolder) e.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof TradeHolder h)) return;
        Session s = h.session;
        if (s.finished) return;
        cancelTrade(s, e.getPlayer().getName() + " fechou a janela.");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        Pending pe = pending.remove(id);
        if (pe != null) pe.task.cancel();
        Session s = sessions.get(id);
        if (s != null) cancelTrade(s, e.getPlayer().getName() + " saiu do servidor.");
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Session s = sessions.get(e.getEntity().getUniqueId());
        if (s != null) cancelTrade(s, e.getEntity().getName() + " morreu.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) {
            List<String> opts = new ArrayList<>(List.of("aceitar", "recusar"));
            for (Player pl : Bukkit.getOnlinePlayers()) if (!pl.equals(sender)) opts.add(pl.getName());
            return Util.match(opts, args[0]);
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("aceitar") || args[0].equalsIgnoreCase("recusar"))) {
            List<String> names = new ArrayList<>();
            for (Player pl : Bukkit.getOnlinePlayers()) names.add(pl.getName());
            return Util.match(names, args[1]);
        }
        return List.of();
    }
}
