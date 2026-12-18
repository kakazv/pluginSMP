package com.servidor.core;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cargos: aparecem ao lado do nome no chat, na lista de jogadores (TAB) e acima da cabeca.
 */
public final class RankManager implements Listener {
    public static final class Rank {
        public final String id;
        public String prefix;
        public int priority;

        public Rank(String id, String prefix, int priority) {
            this.id = id;
            this.prefix = prefix;
            this.priority = priority;
        }
    }

    private final CorePlugin plugin;
    private final File file;
    private final Map<String, Rank> ranks = new ConcurrentHashMap<>();
    private final Map<UUID, String> assigned = new ConcurrentHashMap<>();

    public RankManager(CorePlugin plugin) {
        this.plugin = plugin;
        plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "cargos.yml");
        load();
    }

    public void load() {
        ranks.clear();
        assigned.clear();
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection rs = cfg.getConfigurationSection("cargos");
        if (rs != null) {
            for (String id : rs.getKeys(false)) {
                ranks.put(id, new Rank(id, rs.getString(id + ".prefixo", "&7[" + id + "]"), rs.getInt(id + ".prioridade", 0)));
            }
        }
        ConfigurationSection ps = cfg.getConfigurationSection("jogadores");
        if (ps != null) {
            for (String u : ps.getKeys(false)) {
                try {
                    assigned.put(UUID.fromString(u), ps.getString(u, ""));
                } catch (IllegalArgumentException ignored) { }
            }
        }
    }

    public synchronized void save() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (Rank r : ranks.values()) {
            cfg.set("cargos." + r.id + ".prefixo", r.prefix);
            cfg.set("cargos." + r.id + ".prioridade", r.priority);
        }
        for (Map.Entry<UUID, String> e : assigned.entrySet()) {
            cfg.set("jogadores." + e.getKey(), e.getValue());
        }
        try {
            cfg.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Nao foi possivel salvar cargos.yml: " + ex.getMessage());
        }
    }

    // ---------------- API de cargos ----------------

    public Rank get(String id) { return id == null ? null : ranks.get(id.toLowerCase(Locale.ROOT)); }

    public List<Rank> list() {
        List<Rank> l = new ArrayList<>(ranks.values());
        l.sort(Comparator.comparingInt((Rank r) -> r.priority).reversed());
        return l;
    }

    public boolean create(String id, int priority, String prefix) {
        String key = id.toLowerCase(Locale.ROOT);
        if (ranks.containsKey(key)) return false;
        ranks.put(key, new Rank(key, prefix, priority));
        save();
        return true;
    }

    public boolean delete(String id) {
        Rank r = ranks.remove(id.toLowerCase(Locale.ROOT));
        if (r == null) return false;
        assigned.values().removeIf(v -> v.equalsIgnoreCase(r.id));
        save();
        refreshAll();
        return true;
    }

    public void setPrefix(Rank r, String prefix) { r.prefix = prefix; save(); refreshAll(); }

    public void setPriority(Rank r, int priority) { r.priority = priority; save(); refreshAll(); }

    public void assign(UUID id, Rank r) {
        assigned.put(id, r.id);
        save();
        Player p = Bukkit.getPlayer(id);
        if (p != null) updateNameplate(p);
    }

    public boolean unassign(UUID id) {
        boolean had = assigned.remove(id) != null;
        save();
        Player p = Bukkit.getPlayer(id);
        if (p != null) updateNameplate(p);
        return had;
    }

    /** Cargo manual; se nao houver, o de maior prioridade para o qual o jogador tem a permissao core.cargo.&lt;id&gt;. */
    public Rank getRank(Player p) {
        String id = assigned.get(p.getUniqueId());
        if (id != null) {
            Rank r = ranks.get(id);
            if (r != null) return r;
        }
        Rank best = null;
        for (Rank r : ranks.values()) {
            if (p.hasPermission("core.cargo." + r.id) && (best == null || r.priority > best.priority)) best = r;
        }
        return best;
    }

    public Rank assignedRank(UUID id) {
        String r = assigned.get(id);
        return r == null ? null : ranks.get(r);
    }

    public Component prefixComponent(Player p) {
        Rank r = getRank(p);
        return r == null ? Component.empty() : Util.color(r.prefix + " ");
    }

    // ---------------- Nome acima da cabeca / TAB ----------------

    private static String shortId(UUID id) {
        return id.toString().replace("-", "").substring(0, 11);
    }

    private static boolean isOurTeam(Team t, UUID id) {
        String n = t.getName();
        return n.length() == 15 && n.charAt(0) == 'p' && n.endsWith(shortId(id));
    }

    public void updateNameplate(Player p) {
        Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
        Rank r = getRank(p);
        int pr = r == null ? 0 : Math.max(0, Math.min(r.priority, 999));
        String teamName = "p" + String.format("%03d", 999 - pr) + shortId(p.getUniqueId());

        Team current = sb.getEntryTeam(p.getName());
        if (current != null && isOurTeam(current, p.getUniqueId()) && !current.getName().equals(teamName)) {
            current.unregister();
        }

        Team t = sb.getTeam(teamName);
        if (t == null) t = sb.registerNewTeam(teamName);
        if (!t.hasEntry(p.getName())) t.addEntry(p.getName());

        Component prefix = Component.empty()
                .append(prefixComponent(p))
                .append(plugin.clans().tagFor(p.getUniqueId()));
        t.prefix(prefix);
    }

    public void removeNameplate(Player p) {
        Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
        Team current = sb.getEntryTeam(p.getName());
        if (current != null && isOurTeam(current, p.getUniqueId())) current.unregister();
    }

    public void refreshAll() {
        for (Player p : Bukkit.getOnlinePlayers()) updateNameplate(p);
    }

    public void clearTeams() {
        for (Player p : Bukkit.getOnlinePlayers()) removeNameplate(p);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) { updateNameplate(e.getPlayer()); }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { removeNameplate(e.getPlayer()); }
}
