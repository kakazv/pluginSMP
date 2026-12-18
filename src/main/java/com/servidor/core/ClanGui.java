package com.servidor.core;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Menus do cla: criacao (rascunho) e manutencao (membros, convites, cor, logo, descricao, casa...). */
public final class ClanGui implements Listener {
    public enum Screen { MAIN, MEMBERS, INVITE, COLORS, CREATE, CREATE_COLORS }

    private static final String[] COLOR_NAMES = {"black", "dark_blue", "dark_green", "dark_aqua", "dark_red",
            "dark_purple", "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple",
            "yellow", "white"};
    private static final Material[] COLOR_MATS = {Material.BLACK_WOOL, Material.BLUE_WOOL, Material.GREEN_WOOL,
            Material.CYAN_WOOL, Material.RED_TERRACOTTA, Material.PURPLE_WOOL, Material.ORANGE_WOOL,
            Material.LIGHT_GRAY_WOOL, Material.GRAY_WOOL, Material.LIGHT_BLUE_WOOL, Material.LIME_WOOL,
            Material.LIGHT_BLUE_CONCRETE, Material.RED_WOOL, Material.MAGENTA_WOOL, Material.YELLOW_WOOL,
            Material.WHITE_WOOL};

    public static final class Holder implements InventoryHolder {
        final Screen screen;
        Inventory inventory;
        final Map<Integer, UUID> heads = new HashMap<>();

        Holder(Screen screen) { this.screen = screen; }

        @Override
        public Inventory getInventory() { return inventory; }
    }

    private static final class Draft {
        String name = "";
        String tag = "";
        String logo = "";
        TextColor color = NamedTextColor.AQUA;
    }

    private static final class Prompt {
        final Consumer<String> handler;
        final Runnable back;

        Prompt(Consumer<String> handler, Runnable back) {
            this.handler = handler;
            this.back = back;
        }
    }

    private final CorePlugin plugin;
    private final Map<UUID, Draft> drafts = new ConcurrentHashMap<>();
    private final Map<UUID, Prompt> prompts = new ConcurrentHashMap<>();

    public ClanGui(CorePlugin plugin) { this.plugin = plugin; }

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    private ItemStack item(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Util.color(name).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(Util.color(s).decoration(TextDecoration.ITALIC, false));
        meta.lore(l);
        it.setItemMeta(meta);
        return it;
    }

    private Draft draft(Player p) { return drafts.computeIfAbsent(p.getUniqueId(), k -> new Draft()); }

    private void prompt(Player p, String message, Consumer<String> handler, Runnable back) {
        p.closeInventory();
        prompts.put(p.getUniqueId(), new Prompt(handler, back));
        Util.info(p, message);
        p.sendMessage(Util.color("&7Digite &ccancelar &7para voltar ao menu."));
        p.sendActionBar(Component.text("Digite no chat...", NamedTextColor.YELLOW));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        Prompt pr = prompts.remove(e.getPlayer().getUniqueId());
        if (pr == null) return;
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (text.equalsIgnoreCase("cancelar")) pr.back.run();
            else pr.handler.accept(text);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        prompts.remove(e.getPlayer().getUniqueId());
        drafts.remove(e.getPlayer().getUniqueId());
    }

    private static Component preview(Draft d) {
        String inside = (d.logo.isEmpty() ? "" : d.logo + " ") + (d.tag.isEmpty() ? "TAG" : d.tag.toUpperCase());
        return Component.text("[" + inside + "] ", d.color)
                .append(Component.text(d.name.isEmpty() ? "NomeDoCla" : d.name, NamedTextColor.WHITE));
    }

    // ------------------------------------------------------------------
    // Abrir telas
    // ------------------------------------------------------------------

    public void open(Player p, Screen screen) {
        ClanManager cm = plugin.clans();
        ClanManager.Clan c = cm.byPlayer(p.getUniqueId());
        boolean creating = screen == Screen.CREATE || screen == Screen.CREATE_COLORS;

        if (c == null && !creating) screen = Screen.CREATE;
        if (c != null && creating) {
            Util.err(p, "Voce ja esta em um cla. Use /clan menu.");
            return;
        }
        creating = screen == Screen.CREATE || screen == Screen.CREATE_COLORS;

        Holder h = new Holder(screen);
        int size = switch (screen) {
            case MAIN -> 45;
            case MEMBERS, INVITE -> 54;
            default -> 27;
        };
        Component title;
        if (creating) {
            title = Component.text(screen == Screen.CREATE ? "Criar cla" : "Criar cla - cor", NamedTextColor.DARK_AQUA);
        } else {
            String sufixo = switch (screen) {
                case MAIN -> "Menu";
                case MEMBERS -> "Membros";
                case INVITE -> "Convidar";
                default -> "Cor";
            };
            title = Component.text("Cla " + c.name + " - " + sufixo, c.color);
        }
        h.inventory = Bukkit.createInventory(h, size, title);
        Inventory inv = h.inventory;

        switch (screen) {
            case CREATE -> buildCreate(p, inv);
            case CREATE_COLORS -> buildColors(inv, "TAG", 22);
            case MAIN -> buildMain(p, c, inv);
            case MEMBERS -> buildMembers(c, inv, h);
            case INVITE -> buildInvite(inv, h);
            case COLORS -> buildColors(inv, c.tag, 22);
        }

        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        if (screen != Screen.MEMBERS && screen != Screen.INVITE) animate(p, inv);
    }

    private void buildCreate(Player p, Inventory inv) {
        Draft d = draft(p);
        inv.setItem(10, item(Material.NAME_TAG, "&eNome do cla",
                "&7Atual: &f" + (d.name.isEmpty() ? "&cnao definido" : d.name), "&8Clique para digitar no chat"));
        inv.setItem(11, item(Material.OAK_SIGN, "&eTag do cla",
                "&7Atual: &f" + (d.tag.isEmpty() ? "&cnao definida" : d.tag.toUpperCase()), "&8Clique para digitar no chat"));
        inv.setItem(12, item(Material.NETHER_STAR, "&eLogo (opcional)",
                "&7Atual: &f" + (d.logo.isEmpty() ? "nenhuma" : d.logo), "&8Ex: ⚔ ★ ♛ - clique para digitar"));
        inv.setItem(13, item(Material.CYAN_DYE, "&eCor da tag", "&8Clique para escolher"));

        ItemStack pv = new ItemStack(Material.BOOK);
        ItemMeta meta = pv.getItemMeta();
        meta.displayName(Component.text("Previa", NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(preview(d).decoration(TextDecoration.ITALIC, false)));
        pv.setItemMeta(meta);
        inv.setItem(15, pv);

        boolean ready = !d.name.isEmpty() && !d.tag.isEmpty();
        inv.setItem(22, ready
                ? item(Material.EMERALD_BLOCK, "&a✔ Criar cla", "&7Clique para criar com estas escolhas.")
                : item(Material.COAL_BLOCK, "&7Criar cla", "&cDefina o nome e a tag primeiro."));
        inv.setItem(18, item(Material.BARRIER, "&cCancelar"));
    }

    private void buildMain(Player p, ClanManager.Clan c, Inventory inv) {
        ClanManager cm = plugin.clans();
        ClanManager.Role mine = cm.roleOf(c, p.getUniqueId());
        int online = 0;
        for (UUID u : c.members.keySet()) if (Bukkit.getPlayer(u) != null) online++;

        inv.setItem(10, item(Material.BOOK, "&b" + c.name + " &7[" + c.tag + "]",
                "&7Lider: &f" + cm.nameOf(c.leader),
                "&7Membros: &f" + c.members.size() + " &7(&a" + online + " online&7)",
                "&7Abates: &f" + c.kills,
                "&7Seu cargo: &e" + mine.label,
                c.description.isEmpty() ? "&8Sem descricao" : "&7\"" + c.description + "\""));
        inv.setItem(11, item(Material.PLAYER_HEAD, "&aMembros", "&7Ver e gerenciar cargos."));
        inv.setItem(12, item(Material.WRITABLE_BOOK, "&aConvidar jogador", "&7Escolha entre os jogadores online."));
        inv.setItem(13, item(Material.RED_BED, "&eCasa do cla",
                c.home == null ? "&cNao definida" : "&aEsquerdo: teleportar",
                "&7Direito: definir aqui &8(sublider+)"));
        inv.setItem(14, item(Material.IRON_SWORD, "&cFogo amigo: " + (c.friendlyFire ? "&cLIGADO" : "&aDESLIGADO"),
                "&7Sublider ou lider: clique para alternar."));
        inv.setItem(15, item(Material.OAK_SIGN, "&bChat do cla: " + (cm.inClanChat(p.getUniqueId()) ? "&aLIGADO" : "&cDESLIGADO"),
                "&7Clique para alternar. Tambem: /cc <msg>"));
        inv.setItem(19, item(Material.CYAN_DYE, "&dCor do cla", "&7Somente o lider."));
        inv.setItem(20, item(Material.NETHER_STAR, "&6Logo: &f" + (c.logo.isEmpty() ? "nenhuma" : c.logo),
                "&7Somente o lider. Digite no chat."));
        inv.setItem(21, item(Material.PAPER, "&fDescricao", "&7Sublider ou lider. Digite no chat."));
        inv.setItem(23, item(Material.BARRIER, "&cSair do cla", "&7Shift + clique para confirmar."));
        inv.setItem(24, item(Material.TNT, "&4Deletar cla", "&7Somente o lider.", "&7Shift + clique para confirmar."));
    }

    private void buildMembers(ClanManager.Clan c, Inventory inv, Holder h) {
        ClanManager cm = plugin.clans();
        int slot = 0;
        for (Map.Entry<UUID, ClanManager.Role> e : c.members.entrySet()) {
            if (slot >= 45) break;
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta sm = (SkullMeta) head.getItemMeta();
            sm.setOwningPlayer(Bukkit.getOfflinePlayer(e.getKey()));
            boolean on = Bukkit.getPlayer(e.getKey()) != null;
            sm.displayName(Util.color((on ? "&a" : "&7") + cm.nameOf(e.getKey())).decoration(TextDecoration.ITALIC, false));
            List<Component> lore = new ArrayList<>();
            lore.add(Util.color("&7Cargo: &e" + e.getValue().label).decoration(TextDecoration.ITALIC, false));
            lore.add(Util.color(on ? "&aOnline" : "&8Offline").decoration(TextDecoration.ITALIC, false));
            lore.add(Component.empty());
            lore.add(Util.color("&eEsquerdo: &7promover").decoration(TextDecoration.ITALIC, false));
            lore.add(Util.color("&eDireito: &7rebaixar").decoration(TextDecoration.ITALIC, false));
            lore.add(Util.color("&cShift + clique: &7expulsar").decoration(TextDecoration.ITALIC, false));
            lore.add(Util.color("&6Clique do meio: &7transferir lideranca").decoration(TextDecoration.ITALIC, false));
            sm.lore(lore);
            head.setItemMeta(sm);
            inv.setItem(slot, head);
            h.heads.put(slot, e.getKey());
            slot++;
        }
        inv.setItem(49, item(Material.ARROW, "&7Voltar"));
    }

    private void buildInvite(Inventory inv, Holder h) {
        ClanManager cm = plugin.clans();
        int slot = 0;
        for (Player pl : Bukkit.getOnlinePlayers()) {
            if (slot >= 45) break;
            if (cm.byPlayer(pl.getUniqueId()) != null) continue;
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta sm = (SkullMeta) head.getItemMeta();
            sm.setOwningPlayer(pl);
            sm.displayName(Util.color("&a" + pl.getName()).decoration(TextDecoration.ITALIC, false));
            sm.lore(List.of(Util.color("&7Clique para enviar o convite.").decoration(TextDecoration.ITALIC, false)));
            head.setItemMeta(sm);
            inv.setItem(slot, head);
            h.heads.put(slot, pl.getUniqueId());
            slot++;
        }
        if (slot == 0) inv.setItem(22, item(Material.BARRIER, "&cNinguem disponivel", "&7Nao ha jogadores online sem cla."));
        inv.setItem(49, item(Material.ARROW, "&7Voltar"));
    }

    private void buildColors(Inventory inv, String tag, int backSlot) {
        for (int i = 0; i < COLOR_NAMES.length; i++) {
            TextColor tc = NamedTextColor.NAMES.value(COLOR_NAMES[i]);
            ItemStack it = new ItemStack(COLOR_MATS[i]);
            ItemMeta meta = it.getItemMeta();
            meta.displayName(Component.text("[" + tag + "] " + COLOR_NAMES[i], tc).decoration(TextDecoration.ITALIC, false));
            it.setItemMeta(meta);
            inv.setItem(i, it);
        }
        inv.setItem(backSlot, item(Material.ARROW, "&7Voltar", "&7Cor personalizada: /clan cor #RRGGBB"));
    }

    /** Preenche os espacos vazios com vidro, um por tick, para dar um efeito de animacao. */
    private void animate(Player p, Inventory inv) {
        new BukkitRunnable() {
            int i = 0;

            @Override
            public void run() {
                if (!p.isOnline() || p.getOpenInventory().getTopInventory() != inv) {
                    cancel();
                    return;
                }
                while (i < inv.getSize() && inv.getItem(i) != null) i++;
                if (i >= inv.getSize()) {
                    cancel();
                    return;
                }
                Material pane = (i % 2 == 0) ? Material.GRAY_STAINED_GLASS_PANE : Material.BLACK_STAINED_GLASS_PANE;
                ItemStack it = new ItemStack(pane);
                ItemMeta meta = it.getItemMeta();
                meta.displayName(Component.text(" "));
                it.setItemMeta(meta);
                inv.setItem(i, it);
                i++;
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    // ------------------------------------------------------------------
    // Cliques
    // ------------------------------------------------------------------

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() == null || e.getClickedInventory() != top) return;
        if (!(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getSlot();

        switch (h.screen) {
            case CREATE -> clickCreate(p, slot);
            case CREATE_COLORS -> {
                if (slot == 22) { open(p, Screen.CREATE); return; }
                if (slot >= 0 && slot < COLOR_NAMES.length) {
                    draft(p).color = NamedTextColor.NAMES.value(COLOR_NAMES[slot]);
                    open(p, Screen.CREATE);
                }
            }
            case MAIN -> clickMain(p, slot, e);
            case MEMBERS -> {
                if (slot == 49) { open(p, Screen.MAIN); return; }
                UUID target = h.heads.get(slot);
                if (target == null) return;
                ClanManager cm = plugin.clans();
                String err = null;
                if (e.isShiftClick()) err = cm.kick(p, target);
                else if (e.getClick().isLeftClick()) err = cm.promote(p, target);
                else if (e.getClick().isRightClick()) err = cm.demote(p, target);
                else err = cm.transfer(p, target);
                if (err != null) Util.err(p, err);
                if (cm.byPlayer(p.getUniqueId()) != null) open(p, Screen.MEMBERS);
            }
            case INVITE -> {
                if (slot == 49) { open(p, Screen.MAIN); return; }
                UUID target = h.heads.get(slot);
                if (target == null) return;
                Player t = Bukkit.getPlayer(target);
                if (t == null) { Util.err(p, "Esse jogador saiu do servidor."); open(p, Screen.INVITE); return; }
                String err = plugin.clans().inviteAndNotify(p, t);
                if (err != null) Util.err(p, err);
                open(p, Screen.INVITE);
            }
            case COLORS -> {
                if (slot == 22) { open(p, Screen.MAIN); return; }
                if (slot >= 0 && slot < COLOR_NAMES.length) {
                    String err = plugin.clans().setColor(p, NamedTextColor.NAMES.value(COLOR_NAMES[slot]));
                    if (err != null) Util.err(p, err);
                    else Util.ok(p, "Cor do cla atualizada.");
                    open(p, Screen.COLORS);
                }
            }
        }
    }

    private void clickCreate(Player p, int slot) {
        Draft d = draft(p);
        Runnable back = () -> open(p, Screen.CREATE);
        int min = plugin.getConfig().getInt("cla.tag-min", 2);
        int max = plugin.getConfig().getInt("cla.tag-max", 5);

        switch (slot) {
            case 10 -> prompt(p, "Digite o &bnome &7do cla (3 a 16 letras, numeros ou _):", text -> {
                if (!text.matches("[A-Za-z0-9_]{3,16}")) {
                    Util.err(p, "Nome invalido.");
                } else {
                    d.name = text;
                }
                open(p, Screen.CREATE);
            }, back);
            case 11 -> prompt(p, "Digite a &btag &7do cla (" + min + " a " + max + " letras/numeros):", text -> {
                if (!text.matches("[A-Za-z0-9]{" + min + "," + max + "}")) {
                    Util.err(p, "Tag invalida.");
                } else {
                    d.tag = text.toUpperCase();
                }
                open(p, Screen.CREATE);
            }, back);
            case 12 -> prompt(p, "Digite a &blogo &7(ate 3 caracteres, ex: ⚔ ★ ♛) ou &cremover&7:", text -> {
                if (text.equalsIgnoreCase("remover")) {
                    d.logo = "";
                } else if (text.length() > 3 || text.contains("&")) {
                    Util.err(p, "Logo invalida (ate 3 caracteres).");
                } else {
                    d.logo = text;
                }
                open(p, Screen.CREATE);
            }, back);
            case 13 -> open(p, Screen.CREATE_COLORS);
            case 18 -> {
                drafts.remove(p.getUniqueId());
                p.closeInventory();
            }
            case 22 -> {
                if (d.name.isEmpty() || d.tag.isEmpty()) {
                    Util.err(p, "Defina o nome e a tag primeiro.");
                    return;
                }
                ClanManager cm = plugin.clans();
                String err = cm.create(p, d.tag, d.name);
                if (err != null) { Util.err(p, err); return; }
                cm.setColor(p, d.color);
                if (!d.logo.isEmpty()) {
                    String e2 = cm.setLogo(p, d.logo);
                    if (e2 != null) Util.err(p, e2);
                }
                drafts.remove(p.getUniqueId());
                Util.ok(p, "Cla &b" + d.name + " &acriado!");
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
                open(p, Screen.MAIN);
            }
            default -> { }
        }
    }

    private void clickMain(Player p, int slot, InventoryClickEvent e) {
        ClanManager cm = plugin.clans();
        ClanManager.Clan c = cm.byPlayer(p.getUniqueId());
        if (c == null) { p.closeInventory(); return; }
        Runnable back = () -> open(p, Screen.MAIN);
        String err;

        switch (slot) {
            case 11 -> open(p, Screen.MEMBERS);
            case 12 -> {
                if (cm.roleOf(c, p.getUniqueId()).level < ClanManager.Role.OFICIAL.level) {
                    Util.err(p, "Apenas oficiais ou superior podem convidar.");
                    return;
                }
                open(p, Screen.INVITE);
            }
            case 13 -> {
                if (e.getClick().isRightClick()) {
                    err = cm.setHome(p);
                    if (err != null) Util.err(p, err);
                    open(p, Screen.MAIN);
                } else {
                    p.closeInventory();
                    err = cm.goHome(p);
                    if (err != null) Util.err(p, err);
                }
            }
            case 14 -> {
                err = cm.toggleFriendlyFire(p);
                if (err != null) Util.err(p, err);
                open(p, Screen.MAIN);
            }
            case 15 -> {
                cm.toggleChat(p.getUniqueId());
                open(p, Screen.MAIN);
            }
            case 19 -> {
                if (!p.getUniqueId().equals(c.leader)) { Util.err(p, "Apenas o lider pode mudar a cor."); return; }
                open(p, Screen.COLORS);
            }
            case 20 -> {
                if (!p.getUniqueId().equals(c.leader)) { Util.err(p, "Apenas o lider pode mudar a logo."); return; }
                prompt(p, "Digite a nova &blogo &7(ate 3 caracteres) ou &cremover&7:", text -> {
                    String r = cm.setLogo(p, text.equalsIgnoreCase("remover") ? "" : text);
                    if (r != null) Util.err(p, r); else Util.ok(p, "Logo atualizada.");
                    open(p, Screen.MAIN);
                }, back);
            }
            case 21 -> {
                if (cm.roleOf(c, p.getUniqueId()).level < ClanManager.Role.SUBLIDER.level) {
                    Util.err(p, "Apenas sublider ou lider podem mudar a descricao.");
                    return;
                }
                prompt(p, "Digite a nova &bdescricao &7(ate 60 caracteres):", text -> {
                    String r = cm.setDescription(p, text);
                    if (r != null) Util.err(p, r); else Util.ok(p, "Descricao atualizada.");
                    open(p, Screen.MAIN);
                }, back);
            }
            case 23 -> {
                if (!e.isShiftClick()) { Util.info(p, "Use Shift + clique para sair do cla."); return; }
                p.closeInventory();
                err = cm.leave(p);
                if (err != null) Util.err(p, err); else Util.ok(p, "Voce saiu do cla.");
            }
            case 24 -> {
                if (!e.isShiftClick()) { Util.info(p, "Use Shift + clique para deletar o cla."); return; }
                p.closeInventory();
                err = cm.delete(p);
                if (err != null) Util.err(p, err); else Util.ok(p, "Cla deletado.");
            }
            default -> { }
        }
    }
}
