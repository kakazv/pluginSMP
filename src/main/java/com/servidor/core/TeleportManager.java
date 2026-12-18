package com.servidor.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

public final class TeleportManager implements Listener {
    public enum Type { TPA, TPAHERE }

    public static final class Request {
        final UUID sender;
        final UUID target;
        final Type type;
        BukkitTask task;

        Request(UUID sender, UUID target, Type type) {
            this.sender = sender;
            this.target = target;
            this.type = type;
        }
    }

    private static final class Warmup {
        final BukkitRunnable runnable;
        final Location start;

        Warmup(BukkitRunnable runnable, Location start) {
            this.runnable = runnable;
            this.start = start;
        }
    }

    private final CorePlugin plugin;
    /** alvo -> (remetente -> pedido) */
    private final Map<UUID, Map<UUID, Request>> incoming = new HashMap<>();
    private final Map<UUID, Warmup> warmups = new HashMap<>();
    private final Map<UUID, Location> back = new HashMap<>();
    private final Set<UUID> tpOff = new HashSet<>();

    private final File dataFile;
    private YamlConfiguration data;

    public TeleportManager(CorePlugin plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "teleportes.yml");
        plugin.getDataFolder().mkdirs();
        this.data = YamlConfiguration.loadConfiguration(dataFile);
    }

    // ------------------------------------------------------------------
    // Pedidos de teleporte
    // ------------------------------------------------------------------

    public void sendRequest(Player from, Player to, Type type) {
        if (from.getUniqueId().equals(to.getUniqueId())) {
            Util.err(from, "Voce nao pode enviar um pedido para si mesmo.");
            return;
        }
        if (tpOff.contains(to.getUniqueId()) && !from.hasPermission("core.admin")) {
            Util.err(from, to.getName() + " esta com os pedidos de teleporte desativados.");
            return;
        }

        Map<UUID, Request> map = incoming.computeIfAbsent(to.getUniqueId(), k -> new LinkedHashMap<>());
        Request old = map.remove(from.getUniqueId());
        if (old != null && old.task != null) old.task.cancel();

        int timeout = plugin.getConfig().getInt("teleporte.expira-segundos", 30);
        Request req = new Request(from.getUniqueId(), to.getUniqueId(), type);
        req.task = Bukkit.getScheduler().runTaskLater(plugin, () -> expire(req), timeout * 20L);
        map.put(from.getUniqueId(), req);

        Util.ok(from, "Pedido enviado para &b" + to.getName() + "&a. Expira em " + timeout + "s. &7(/tpacancel para cancelar)");

        String texto = type == Type.TPA
                ? "&b" + from.getName() + " &7quer se teleportar ate voce."
                : "&b" + from.getName() + " &7quer que voce se teleporte ate ele.";

        Component aceitar = Component.text("[✔ ACEITAR]", NamedTextColor.GREEN, TextDecoration.BOLD)
                .clickEvent(ClickEvent.runCommand("/tpaccept " + from.getName()))
                .hoverEvent(HoverEvent.showText(Component.text("Clique para aceitar", NamedTextColor.GREEN)));
        Component negar = Component.text("[✖ NEGAR]", NamedTextColor.RED, TextDecoration.BOLD)
                .clickEvent(ClickEvent.runCommand("/tpdeny " + from.getName()))
                .hoverEvent(HoverEvent.showText(Component.text("Clique para negar", NamedTextColor.RED)));

        to.sendMessage(Component.empty());
        to.sendMessage(Util.color("&8&m      &r &6Pedido de teleporte &8&m      "));
        to.sendMessage(Util.color(texto));
        to.sendMessage(Component.empty()
                .append(Component.text("   "))
                .append(aceitar)
                .append(Component.text("    "))
                .append(negar));
        to.sendMessage(Util.color("&7Expira em &e" + timeout + " segundos&7."));
        to.sendMessage(Component.empty());
        to.playSound(to.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.5f);
    }

    private void expire(Request req) {
        Map<UUID, Request> map = incoming.get(req.target);
        if (map == null || map.get(req.sender) != req) return;
        map.remove(req.sender);
        Player s = Bukkit.getPlayer(req.sender);
        Player t = Bukkit.getPlayer(req.target);
        if (s != null) Util.err(s, "Seu pedido de teleporte" + (t != null ? " para " + t.getName() : "") + " expirou.");
        if (t != null && s != null) Util.err(t, "O pedido de teleporte de " + s.getName() + " expirou.");
    }

    private Request pick(Player target, String senderName) {
        Map<UUID, Request> map = incoming.get(target.getUniqueId());
        if (map == null || map.isEmpty()) return null;
        if (senderName != null) {
            Player s = Bukkit.getPlayerExact(senderName);
            return s == null ? null : map.get(s.getUniqueId());
        }
        Request last = null;
        for (Request r : map.values()) last = r;
        return last;
    }

    public void accept(Player target, String senderName) {
        Request req = pick(target, senderName);
        if (req == null) {
            Util.err(target, "Voce nao tem nenhum pedido de teleporte pendente.");
            return;
        }
        incoming.get(target.getUniqueId()).remove(req.sender);
        if (req.task != null) req.task.cancel();

        Player sender = Bukkit.getPlayer(req.sender);
        if (sender == null) {
            Util.err(target, "O jogador que enviou o pedido ficou offline.");
            return;
        }
        Util.ok(target, "Pedido de &b" + sender.getName() + " &aaceito.");
        Util.ok(sender, "&b" + target.getName() + " &aaceitou seu pedido de teleporte.");

        if (req.type == Type.TPA) {
            warmup(sender, () -> target.isOnline() ? target.getLocation() : null);
        } else {
            warmup(target, () -> sender.isOnline() ? sender.getLocation() : null);
        }
    }

    public void deny(Player target, String senderName) {
        Request req = pick(target, senderName);
        if (req == null) {
            Util.err(target, "Voce nao tem nenhum pedido de teleporte pendente.");
            return;
        }
        incoming.get(target.getUniqueId()).remove(req.sender);
        if (req.task != null) req.task.cancel();
        Player sender = Bukkit.getPlayer(req.sender);
        Util.info(target, "Pedido negado.");
        if (sender != null) Util.err(sender, target.getName() + " negou seu pedido de teleporte.");
    }

    public void cancelOutgoing(Player sender) {
        int n = 0;
        for (Map<UUID, Request> map : incoming.values()) {
            Request r = map.remove(sender.getUniqueId());
            if (r != null) {
                if (r.task != null) r.task.cancel();
                n++;
            }
        }
        if (n == 0) Util.err(sender, "Voce nao tem pedidos pendentes.");
        else Util.ok(sender, "Pedido de teleporte cancelado.");
    }

    public boolean toggle(Player p) {
        if (tpOff.remove(p.getUniqueId())) return true;
        tpOff.add(p.getUniqueId());
        return false;
    }

    // ------------------------------------------------------------------
    // Contagem (warmup) + teleporte
    // ------------------------------------------------------------------

    public boolean isWarming(Player p) { return warmups.containsKey(p.getUniqueId()); }

    /** Inicia a contagem na tela e teleporta ao final. Cancela se o jogador levar dano. */
    public void warmup(Player p, Supplier<Location> destination) {
        if (warmups.containsKey(p.getUniqueId())) {
            Util.err(p, "Voce ja esta em contagem para um teleporte.");
            return;
        }
        int secs = plugin.getConfig().getInt("teleporte.espera-segundos", 5);
        if (p.hasPermission("core.teleport.bypass-warmup") || secs <= 0) {
            Location dest = destination.get();
            if (dest == null) { Util.err(p, "Destino indisponivel."); return; }
            go(p, dest);
            return;
        }

        boolean mover = plugin.getConfig().getBoolean("teleporte.cancelar-ao-mover", false);
        String sub = mover ? "Nao se mexa e nao leve dano!" : "Nao leve dano!";

        BukkitRunnable runnable = new BukkitRunnable() {
            int left = secs;

            @Override
            public void run() {
                if (!p.isOnline()) {
                    warmups.remove(p.getUniqueId());
                    cancel();
                    return;
                }
                if (left <= 0) {
                    warmups.remove(p.getUniqueId());
                    cancel();
                    Location dest = destination.get();
                    if (dest == null) {
                        finishTitle(p, false, "Destino indisponivel.");
                        return;
                    }
                    go(p, dest);
                    finishTitle(p, true, "");
                    return;
                }
                showCount(p, left, sub);
                left--;
            }
        };
        warmups.put(p.getUniqueId(), new Warmup(runnable, p.getLocation().clone()));
        runnable.runTaskTimer(plugin, 0L, 20L);
    }

    private void showCount(Player p, int left, String subtitle) {
        Title title = Title.title(
                Component.text(String.valueOf(left), left <= 2 ? NamedTextColor.RED : NamedTextColor.GOLD, TextDecoration.BOLD),
                Component.text("Teleportando... " + subtitle, NamedTextColor.GRAY),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(1100), Duration.ofMillis(150)));
        p.showTitle(title);
        p.sendActionBar(Component.text("Teleportando em " + left + "s", NamedTextColor.YELLOW));
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 0.8f + (5 - Math.min(left, 5)) * 0.15f);
    }

    private void finishTitle(Player p, boolean success, String reason) {
        Title title = success
                ? Title.title(Component.text("Teleportado!", NamedTextColor.GREEN, TextDecoration.BOLD),
                        Component.empty(),
                        Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(900), Duration.ofMillis(300)))
                : Title.title(Component.text("CANCELADO", NamedTextColor.RED, TextDecoration.BOLD),
                        Component.text(reason, NamedTextColor.GRAY),
                        Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1500), Duration.ofMillis(300)));
        p.showTitle(title);
        if (!success) {
            p.sendActionBar(Component.text("Teleporte cancelado: " + reason, NamedTextColor.RED));
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
        }
    }

    public void cancelWarmup(Player p, String reason) {
        Warmup w = warmups.remove(p.getUniqueId());
        if (w == null) return;
        w.runnable.cancel();
        finishTitle(p, false, reason);
        Util.err(p, "Teleporte cancelado: " + reason);
    }

    /** Teleporte imediato (grava a posicao para o /back). */
    public void go(Player p, Location dest) {
        back.put(p.getUniqueId(), p.getLocation().clone());
        p.teleportAsync(dest, PlayerTeleportEvent.TeleportCause.COMMAND).thenAccept(ok -> {
            if (ok) {
                Bukkit.getScheduler().runTask(plugin, () ->
                        p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f));
            }
        });
    }

    public Location getBack(Player p) {
        Location l = back.get(p.getUniqueId());
        return l == null ? null : l.clone();
    }

    // ------------------------------------------------------------------
    // Listeners
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (!plugin.getConfig().getBoolean("teleporte.cancelar-ao-sofrer-dano", true)) return;
        if (warmups.containsKey(p.getUniqueId())) cancelWarmup(p, "Voce foi atacado!");
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!plugin.getConfig().getBoolean("teleporte.cancelar-ao-mover", false)) return;
        Warmup w = warmups.get(e.getPlayer().getUniqueId());
        if (w == null || e.getTo() == null) return;
        Location a = w.start;
        Location b = e.getTo();
        if (a.getBlockX() != b.getBlockX() || a.getBlockY() != b.getBlockY() || a.getBlockZ() != b.getBlockZ()) {
            cancelWarmup(e.getPlayer(), "Voce se moveu!");
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        Warmup w = warmups.remove(p.getUniqueId());
        if (w != null) w.runnable.cancel();
        if (p.hasPermission("core.back.ondeath")) back.put(p.getUniqueId(), p.getLocation().clone());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        Warmup w = warmups.remove(id);
        if (w != null) w.runnable.cancel();
        incoming.remove(id);
        for (Map<UUID, Request> map : incoming.values()) {
            Request r = map.remove(id);
            if (r != null && r.task != null) r.task.cancel();
        }
        back.remove(id);
    }

    // ------------------------------------------------------------------
    // Casas e spawn (teleportes.yml)
    // ------------------------------------------------------------------

    public static boolean validName(String s) {
        return s != null && s.matches("[A-Za-z0-9_\\-]{1,16}");
    }

    public List<String> homeNames(UUID id) {
        ConfigurationSection s = data.getConfigurationSection("casas." + id);
        return s == null ? new ArrayList<>() : new ArrayList<>(s.getKeys(false));
    }

    public Location getHome(UUID id, String name) {
        return data.getLocation("casas." + id + "." + name.toLowerCase(Locale.ROOT));
    }

    public void setHome(UUID id, String name, Location l) {
        data.set("casas." + id + "." + name.toLowerCase(Locale.ROOT), l);
        save();
    }

    public boolean delHome(UUID id, String name) {
        String path = "casas." + id + "." + name.toLowerCase(Locale.ROOT);
        if (data.get(path) == null) return false;
        data.set(path, null);
        save();
        return true;
    }

    public int maxHomes(Player p) {
        for (int i = 100; i >= 1; i--) {
            if (p.hasPermission("core.homes." + i)) return i;
        }
        return plugin.getConfig().getInt("casas.maximo", 3);
    }

    public Location getSpawn() { return data.getLocation("spawn"); }

    public void setSpawn(Location l) {
        data.set("spawn", l);
        save();
    }

    private void save() {
        try {
            data.save(dataFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("Nao foi possivel salvar teleportes.yml: " + ex.getMessage());
        }
    }

    public void shutdown() {
        for (Warmup w : warmups.values()) w.runnable.cancel();
        warmups.clear();
        for (Map<UUID, Request> map : incoming.values()) {
            for (Request r : map.values()) if (r.task != null) r.task.cancel();
        }
        incoming.clear();
        save();
    }
}
