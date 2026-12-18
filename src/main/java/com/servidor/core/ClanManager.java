package com.servidor.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ClanManager implements Listener {

    public enum Role {
        MEMBRO(1, "Membro"), OFICIAL(2, "Oficial"), SUBLIDER(3, "Sublider"), LIDER(4, "Lider");

        public final int level;
        public final String label;

        Role(int level, String label) {
            this.level = level;
            this.label = label;
        }

        public Role next() {
            return switch (this) {
                case MEMBRO -> OFICIAL;
                case OFICIAL -> SUBLIDER;
                default -> this;
            };
        }

        public Role prev() {
            return switch (this) {
                case SUBLIDER -> OFICIAL;
                case OFICIAL -> MEMBRO;
                default -> this;
            };
        }
    }

    public static final class Clan {
        public String name;
        public String tag;
        public String logo = "";
        public String description = "";
        public TextColor color = NamedTextColor.AQUA;
        public UUID leader;
        public final Map<UUID, Role> members = new LinkedHashMap<>();
        public Location home;
        public boolean friendlyFire;
        public int kills;
        public long created = System.currentTimeMillis();

        public Component tagComponent() {
            String inside = (logo.isEmpty() ? "" : logo + " ") + tag;
            return Component.text("[" + inside + "] ", color);
        }

        public String key() { return name.toLowerCase(Locale.ROOT); }
    }

    private final CorePlugin plugin;
    private final File file;
    private final Map<String, Clan> clans = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerClan = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, Long>> invites = new ConcurrentHashMap<>();
    private final Set<UUID> chatMode = ConcurrentHashMap.newKeySet();

    public ClanManager(CorePlugin plugin) {
        this.plugin = plugin;
        plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "clas.yml");
        load();
    }

    // ---------------- Persistencia ----------------

    private void load() {
        clans.clear();
        playerClan.clear();
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = cfg.getConfigurationSection("clas");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) continue;
            Clan c = new Clan();
            c.name = s.getString("nome", key);
            c.tag = s.getString("tag", "TAG");
            c.logo = s.getString("logo", "");
            c.description = s.getString("descricao", "");
            TextColor col = TextColor.fromHexString(s.getString("cor", "#55FFFF"));
            c.color = col == null ? NamedTextColor.AQUA : col;
            try {
                c.leader = UUID.fromString(s.getString("lider", ""));
            } catch (IllegalArgumentException ex) {
                continue;
            }
            c.friendlyFire = s.getBoolean("fogo-amigo", false);
            c.kills = s.getInt("kills", 0);
            c.created = s.getLong("criado", System.currentTimeMillis());
            c.home = s.getLocation("home");
            ConfigurationSection ms = s.getConfigurationSection("membros");
            if (ms != null) {
                for (String u : ms.getKeys(false)) {
                    try {
                        c.members.put(UUID.fromString(u), Role.valueOf(ms.getString(u, "MEMBRO")));
                    } catch (IllegalArgumentException ignored) { }
                }
            }
            c.members.put(c.leader, Role.LIDER);
            clans.put(c.key(), c);
            for (UUID u : c.members.keySet()) playerClan.put(u, c.key());
        }
    }

    public synchronized void save() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (Clan c : clans.values()) {
            String p = "clas." + c.key();
            cfg.set(p + ".nome", c.name);
            cfg.set(p + ".tag", c.tag);
            cfg.set(p + ".logo", c.logo);
            cfg.set(p + ".descricao", c.description);
            cfg.set(p + ".cor", c.color.asHexString());
            cfg.set(p + ".lider", c.leader.toString());
            cfg.set(p + ".fogo-amigo", c.friendlyFire);
            cfg.set(p + ".kills", c.kills);
            cfg.set(p + ".criado", c.created);
            cfg.set(p + ".home", c.home);
            for (Map.Entry<UUID, Role> e : c.members.entrySet()) {
                cfg.set(p + ".membros." + e.getKey(), e.getValue().name());
            }
        }
        try {
            cfg.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Nao foi possivel salvar clas.yml: " + ex.getMessage());
        }
    }

    // ---------------- Consultas ----------------

    public Clan byPlayer(UUID id) {
        String k = playerClan.get(id);
        return k == null ? null : clans.get(k);
    }

    public Clan byName(String s) {
        if (s == null) return null;
        Clan c = clans.get(s.toLowerCase(Locale.ROOT));
        if (c != null) return c;
        for (Clan x : clans.values()) if (x.tag.equalsIgnoreCase(s)) return x;
        return null;
    }

    public Role roleOf(Clan c, UUID id) { return c.members.getOrDefault(id, Role.MEMBRO); }

    public List<Clan> all() { return new ArrayList<>(clans.values()); }

    public Component tagFor(UUID id) {
        Clan c = byPlayer(id);
        return c == null ? Component.empty() : c.tagComponent();
    }

    public String nameOf(UUID id) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(id);
        return op.getName() == null ? id.toString().substring(0, 8) : op.getName();
    }

    public UUID findMember(Clan c, String name) {
        for (UUID u : c.members.keySet()) {
            if (nameOf(u).equalsIgnoreCase(name)) return u;
        }
        return null;
    }

    public void broadcast(Clan c, String legacy) {
        Component msg = Component.text("[Cla] ", NamedTextColor.GREEN).append(Util.color("&7" + legacy));
        for (UUID u : c.members.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.sendMessage(msg);
        }
    }

    public void refreshNameplates(Clan c) {
        for (UUID u : c.members.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) plugin.ranks().updateNameplate(p);
        }
    }

    // ---------------- Acoes (retornam null em sucesso, ou a mensagem de erro) ----------------

    public String create(Player p, String tag, String name) {
        if (byPlayer(p.getUniqueId()) != null) return "Voce ja esta em um cla.";
        int min = plugin.getConfig().getInt("cla.tag-min", 2);
        int max = plugin.getConfig().getInt("cla.tag-max", 5);
        if (!tag.matches("[A-Za-z0-9]{" + min + "," + max + "}")) return "A tag deve ter de " + min + " a " + max + " letras/numeros.";
        if (!name.matches("[A-Za-z0-9_]{3,16}")) return "O nome deve ter de 3 a 16 letras/numeros/_.";
        if (byName(name) != null || byName(tag) != null) return "Ja existe um cla com esse nome ou tag.";
        Clan c = new Clan();
        c.name = name;
        c.tag = tag.toUpperCase(Locale.ROOT);
        c.leader = p.getUniqueId();
        c.members.put(p.getUniqueId(), Role.LIDER);
        clans.put(c.key(), c);
        playerClan.put(p.getUniqueId(), c.key());
        save();
        refreshNameplates(c);
        return null;
    }

    public String delete(Player p) {
        Clan c = byPlayer(p.getUniqueId());
        if (c == null) return "Voce nao esta em um cla.";
        if (!c.leader.equals(p.getUniqueId())) return "Apenas o lider pode deletar o cla.";
        broadcast(c, "O cla &c" + c.name + " &7foi desfeito.");
        clans.remove(c.key());
        for (UUID u : new ArrayList<>(c.members.keySet())) {
            playerClan.remove(u);
            chatMode.remove(u);
        }
        save();
        for (UUID u : c.members.keySet()) {
            Player m = Bukkit.getPlayer(u);
            if (m != null) plugin.ranks().updateNameplate(m);
        }
        return null;
    }

    public String invite(Player actor, Player target) {
        Clan c = byPlayer(actor.getUniqueId());
        if (c == null) return "Voce nao esta em um cla.";
        if (roleOf(c, actor.getUniqueId()).level < Role.OFICIAL.level) return "Apenas oficiais ou superior podem convidar.";
        if (byPlayer(target.getUniqueId()) != null) return target.getName() + " ja esta em um cla.";
        if (c.members.size() >= plugin.getConfig().getInt("cla.max-membros", 20)) return "O cla esta cheio.";
        long exp = System.currentTimeMillis() + plugin.getConfig().getInt("cla.convite-expira-segundos", 60) * 1000L;
        invites.computeIfAbsent(target.getUniqueId(), k -> new ConcurrentHashMap<>()).put(c.key(), exp);
        return null;
    }

    /** Convida e avisa o alvo com botoes clicaveis. Retorna null em sucesso ou a mensagem de erro. */
    public String inviteAndNotify(Player actor, Player target) {
        String err = invite(actor, target);
        if (err != null) return err;
        Clan c = byPlayer(actor.getUniqueId());
        Util.ok(actor, "Convite enviado para &b" + target.getName() + "&a.");
        target.sendMessage(Util.color("&8&m      &r &6Convite de cla &8&m      "));
        target.sendMessage(Util.color("&7Voce foi convidado para o cla &b" + c.name + " &7por &b" + actor.getName() + "&7."));
        target.sendMessage(Component.empty()
                .append(Component.text("   "))
                .append(Component.text("[✔ ACEITAR]", NamedTextColor.GREEN, TextDecoration.BOLD)
                        .clickEvent(ClickEvent.runCommand("/clan aceitar " + c.name)))
                .append(Component.text("    "))
                .append(Component.text("[✖ RECUSAR]", NamedTextColor.RED, TextDecoration.BOLD)
                        .clickEvent(ClickEvent.runCommand("/clan recusar " + c.name))));
        return null;
    }

    private String validInvite(UUID id, String clanName) {
        Map<String, Long> m = invites.get(id);
        if (m == null) return null;
        long now = System.currentTimeMillis();
        m.values().removeIf(t -> t < now);
        if (clanName != null) {
            Clan c = byName(clanName);
            return c != null && m.containsKey(c.key()) ? c.key() : null;
        }
        String last = null;
        for (String k : m.keySet()) last = k;
        return last;
    }

    public String accept(Player p, String clanName) {
        if (byPlayer(p.getUniqueId()) != null) return "Voce ja esta em um cla.";
        String key = validInvite(p.getUniqueId(), clanName);
        if (key == null) return "Voce nao tem convites validos.";
        Clan c = clans.get(key);
        if (c == null) return "Esse cla nao existe mais.";
        if (c.members.size() >= plugin.getConfig().getInt("cla.max-membros", 20)) return "O cla esta cheio.";
        invites.remove(p.getUniqueId());
        c.members.put(p.getUniqueId(), Role.MEMBRO);
        playerClan.put(p.getUniqueId(), c.key());
        save();
        broadcast(c, "&b" + p.getName() + " &7entrou no cla!");
        refreshNameplates(c);
        return null;
    }

    public String decline(Player p, String clanName) {
        String key = validInvite(p.getUniqueId(), clanName);
        if (key == null) return "Voce nao tem convites validos.";
        invites.get(p.getUniqueId()).remove(key);
        return null;
    }

    public String leave(Player p) {
        Clan c = byPlayer(p.getUniqueId());
        if (c == null) return "Voce nao esta em um cla.";
        if (c.leader.equals(p.getUniqueId())) return "O lider nao pode sair. Use /clan transferir ou /clan deletar.";
        c.members.remove(p.getUniqueId());
        playerClan.remove(p.getUniqueId());
        chatMode.remove(p.getUniqueId());
        save();
        broadcast(c, "&b" + p.getName() + " &7saiu do cla.");
        plugin.ranks().updateNameplate(p);
        return null;
    }

    public String kick(Player actor, UUID target) {
        Clan c = byPlayer(actor.getUniqueId());
        if (c == null) return "Voce nao esta em um cla.";
        if (!c.members.containsKey(target)) return "Esse jogador nao e do seu cla.";
        Role mine = roleOf(c, actor.getUniqueId());
        if (mine.level < Role.OFICIAL.level) return "Apenas oficiais ou superior podem expulsar.";
        if (target.equals(actor.getUniqueId())) return "Voce nao pode se expulsar.";
        if (roleOf(c, target).level >= mine.level) return "Voce nao pode expulsar alguem de cargo igual ou superior.";
        String nm = nameOf(target);
        c.members.remove(target);
        playerClan.remove(target);
        chatMode.remove(target);
        save();
        broadcast(c, "&b" + nm + " &7foi expulso do cla por &b" + actor.getName() + "&7.");
        Player t = Bukkit.getPlayer(target);
        if (t != null) {
            Util.err(t, "Voce foi expulso do cla " + c.name + ".");
            plugin.ranks().updateNameplate(t);
        }
        return null;
    }

    public String promote(Player actor, UUID target) {
        Clan c = byPlayer(actor.getUniqueId());
        if (c == null) return "Voce nao esta em um cla.";
        if (!c.members.containsKey(target)) return "Esse jogador nao e do seu cla.";
        Role mine = roleOf(c, actor.getUniqueId());
        Role cur = roleOf(c, target);
        if (cur == Role.LIDER) return "O lider ja esta no topo.";
        Role next = cur.next();
        if (next == cur) return "Ja esta no cargo maximo (use /clan transferir para passar a lideranca).";
        if (mine.level <= next.level) return "Voce nao pode promover alguem para " + next.label + ".";
        c.members.put(target, next);
        save();
        broadcast(c, "&b" + nameOf(target) + " &7foi promovido para &e" + next.label + "&7.");
        return null;
    }

    public String demote(Player actor, UUID target) {
        Clan c = byPlayer(actor.getUniqueId());
        if (c == null) return "Voce nao esta em um cla.";
        if (!c.members.containsKey(target)) return "Esse jogador nao e do seu cla.";
        Role mine = roleOf(c, actor.getUniqueId());
        Role cur = roleOf(c, target);
        if (cur == Role.LIDER) return "Nao e possivel rebaixar o lider.";
        if (cur == Role.MEMBRO) return "Ja esta no menor cargo.";
        if (mine.level <= cur.level) return "Voce nao pode rebaixar alguem de cargo igual ou superior.";
        Role prev = cur.prev();
        c.members.put(target, prev);
        save();
        broadcast(c, "&b" + nameOf(target) + " &7foi rebaixado para &e" + prev.label + "&7.");
        return null;
    }

    public String transfer(Player actor, UUID target) {
        Clan c = byPlayer(actor.getUniqueId());
        if (c == null) return "Voce nao esta em um cla.";
        if (!c.leader.equals(actor.getUniqueId())) return "Apenas o lider pode transferir a lideranca.";
        if (!c.members.containsKey(target) || target.equals(actor.getUniqueId())) return "Escolha outro membro do cla.";
        c.leader = target;
        c.members.put(target, Role.LIDER);
        c.members.put(actor.getUniqueId(), Role.SUBLIDER);
        save();
        broadcast(c, "&b" + nameOf(target) + " &7e o novo lider do cla!");
        return null;
    }

    private Clan requireRole(Player p, Role min) {
        Clan c = byPlayer(p.getUniqueId());
        if (c == null || roleOf(c, p.getUniqueId()).level < min.level) return null;
        return c;
    }

    public String setColor(Player p, TextColor color) {
        Clan c = requireRole(p, Role.LIDER);
        if (c == null) return "Apenas o lider pode mudar a cor.";
        c.color = color;
        save();
        refreshNameplates(c);
        return null;
    }

    public String setLogo(Player p, String logo) {
        Clan c = requireRole(p, Role.LIDER);
        if (c == null) return "Apenas o lider pode mudar a logo.";
        if (logo.length() > 3 || logo.contains("&")) return "A logo deve ter ate 3 caracteres (ex: ⚔ ★ ♛).";
        c.logo = logo;
        save();
        refreshNameplates(c);
        return null;
    }

    public String setDescription(Player p, String text) {
        Clan c = requireRole(p, Role.SUBLIDER);
        if (c == null) return "Apenas sublider ou lider podem mudar a descricao.";
        if (text.length() > 60) return "A descricao pode ter no maximo 60 caracteres.";
        c.description = text;
        save();
        return null;
    }

    public String toggleFriendlyFire(Player p) {
        Clan c = requireRole(p, Role.SUBLIDER);
        if (c == null) return "Apenas sublider ou lider podem mudar o fogo amigo.";
        c.friendlyFire = !c.friendlyFire;
        save();
        broadcast(c, "Fogo amigo " + (c.friendlyFire ? "&cLIGADO" : "&aDESLIGADO") + "&7.");
        return null;
    }

    public String setHome(Player p) {
        Clan c = requireRole(p, Role.SUBLIDER);
        if (c == null) return "Apenas sublider ou lider podem definir a casa do cla.";
        c.home = p.getLocation().clone();
        save();
        broadcast(c, "A casa do cla foi definida por &b" + p.getName() + "&7.");
        return null;
    }

    public String goHome(Player p) {
        Clan c = byPlayer(p.getUniqueId());
        if (c == null) return "Voce nao esta em um cla.";
        if (c.home == null) return "O cla ainda nao tem uma casa. Use /clan sethome.";
        Location l = c.home.clone();
        plugin.teleports().warmup(p, () -> l);
        return null;
    }

    // ---------------- Chat do cla ----------------

    public boolean inClanChat(UUID id) { return chatMode.contains(id); }

    public boolean toggleChat(UUID id) {
        if (chatMode.remove(id)) return false;
        chatMode.add(id);
        return true;
    }

    public void sendClanChat(Player from, Clan c, Component message) {
        Role r = roleOf(c, from.getUniqueId());
        Component out = Component.text("[Cla] ", NamedTextColor.GREEN)
                .append(Component.text("[" + r.label + "] ", NamedTextColor.GRAY))
                .append(Component.text(from.getName(), NamedTextColor.WHITE))
                .append(Component.text(" » ", NamedTextColor.DARK_GRAY))
                .append(message.colorIfAbsent(NamedTextColor.YELLOW));
        for (UUID u : c.members.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.sendMessage(out);
        }
        Bukkit.getConsoleSender().sendMessage(out);
    }

    // ---------------- Rankings ----------------

    public List<Clan> topByKills() {
        List<Clan> l = all();
        l.sort(Comparator.comparingInt((Clan c) -> c.kills).reversed());
        return l;
    }

    public List<Clan> topByMembers() {
        List<Clan> l = all();
        l.sort(Comparator.comparingInt((Clan c) -> c.members.size()).reversed());
        return l;
    }

    // ---------------- Eventos ----------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        Player attacker = null;
        if (e.getDamager() instanceof Player direct) {
            attacker = direct;
        } else if (e.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player shooter) {
            attacker = shooter;
        }
        if (attacker == null || attacker.equals(victim)) return;
        Clan a = byPlayer(attacker.getUniqueId());
        if (a == null) return;
        Clan v = byPlayer(victim.getUniqueId());
        if (v == a && !a.friendlyFire) {
            e.setCancelled(true);
            attacker.sendActionBar(Component.text("Fogo amigo desligado no seu cla.", NamedTextColor.RED));
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer == null) return;
        Clan c = byPlayer(killer.getUniqueId());
        Clan v = byPlayer(e.getEntity().getUniqueId());
        if (c != null && c != v) {
            c.kills++;
            save();
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        chatMode.remove(e.getPlayer().getUniqueId());
    }
}
