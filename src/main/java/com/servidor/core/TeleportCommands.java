package com.servidor.core;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class TeleportCommands implements CommandExecutor, TabCompleter {
    private final CorePlugin plugin;
    private final TeleportManager tm;

    public TeleportCommands(CorePlugin plugin) {
        this.plugin = plugin;
        this.tm = plugin.teleports();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Util.err(sender, "Apenas jogadores podem usar este comando.");
            return true;
        }
        String name = cmd.getName().toLowerCase(Locale.ROOT);
        switch (name) {
            case "tpa" -> request(p, args, TeleportManager.Type.TPA);
            case "tpahere" -> request(p, args, TeleportManager.Type.TPAHERE);
            case "tpaccept" -> tm.accept(p, args.length > 0 ? args[0] : null);
            case "tpdeny" -> tm.deny(p, args.length > 0 ? args[0] : null);
            case "tpacancel" -> tm.cancelOutgoing(p);
            case "tptoggle" -> {
                if (tm.toggle(p)) Util.ok(p, "Agora voce &lRECEBE &r&apedidos de teleporte.");
                else Util.info(p, "Agora voce &c&lNAO recebe &r&7pedidos de teleporte.");
            }
            case "tp" -> adminTp(p, args);
            case "tphere" -> {
                if (args.length < 1) { Util.err(p, "Use /tphere <jogador>"); break; }
                Player t = Bukkit.getPlayerExact(args[0]);
                if (t == null) { Util.err(p, "Jogador nao encontrado."); break; }
                tm.go(t, p.getLocation());
                Util.ok(p, t.getName() + " foi teleportado ate voce.");
            }
            case "tppos" -> tpPos(p, args);
            case "tpall" -> {
                int n = 0;
                for (Player t : Bukkit.getOnlinePlayers()) {
                    if (t.equals(p)) continue;
                    tm.go(t, p.getLocation());
                    n++;
                }
                Util.ok(p, n + " jogador(es) teleportado(s) ate voce.");
            }
            case "back" -> {
                Location l = tm.getBack(p);
                if (l == null) { Util.err(p, "Nao ha local anterior para voltar."); break; }
                tm.warmup(p, () -> l);
            }
            case "home" -> home(p, args);
            case "sethome" -> setHome(p, args);
            case "delhome" -> {
                if (args.length < 1) { Util.err(p, "Use /delhome <nome>"); break; }
                if (tm.delHome(p.getUniqueId(), args[0])) Util.ok(p, "Casa &b" + args[0] + " &aapagada.");
                else Util.err(p, "Casa nao encontrada.");
            }
            case "homes" -> {
                List<String> h = tm.homeNames(p.getUniqueId());
                if (h.isEmpty()) Util.info(p, "Voce nao tem casas. Use /sethome.");
                else Util.info(p, "Casas (&b" + h.size() + "&7/&b" + tm.maxHomes(p) + "&7): &f" + String.join("&7, &f", h));
            }
            case "spawn" -> {
                Location l = tm.getSpawn();
                if (l == null) l = p.getWorld().getSpawnLocation();
                Location dest = l;
                tm.warmup(p, () -> dest);
            }
            case "setspawn" -> {
                tm.setSpawn(p.getLocation());
                Util.ok(p, "Spawn definido.");
            }
            case "rtp" -> rtp(p);
            default -> { return false; }
        }
        return true;
    }

    private void request(Player p, String[] args, TeleportManager.Type type) {
        if (args.length < 1) {
            Util.err(p, "Use /" + (type == TeleportManager.Type.TPA ? "tpa" : "tpahere") + " <jogador>");
            return;
        }
        Player t = Bukkit.getPlayerExact(args[0]);
        if (t == null) {
            Util.err(p, "Jogador nao encontrado.");
            return;
        }
        tm.sendRequest(p, t, type);
    }

    private void adminTp(Player p, String[] args) {
        if (args.length == 1) {
            Player t = Bukkit.getPlayerExact(args[0]);
            if (t == null) { Util.err(p, "Jogador nao encontrado."); return; }
            tm.go(p, t.getLocation());
            Util.ok(p, "Teleportado ate &b" + t.getName() + "&a.");
        } else if (args.length == 2) {
            Player a = Bukkit.getPlayerExact(args[0]);
            Player b = Bukkit.getPlayerExact(args[1]);
            if (a == null || b == null) { Util.err(p, "Jogador nao encontrado."); return; }
            tm.go(a, b.getLocation());
            Util.ok(p, a.getName() + " teleportado ate " + b.getName() + ".");
        } else if (args.length == 3) {
            tpPos(p, args);
        } else {
            Util.err(p, "Use /tp <jogador> | /tp <a> <b> | /tp <x> <y> <z>");
        }
    }

    private void tpPos(Player p, String[] args) {
        if (args.length < 3) { Util.err(p, "Use /tppos <x> <y> <z> [mundo]"); return; }
        try {
            Location base = p.getLocation();
            double x = coord(args[0], base.getX());
            double y = coord(args[1], base.getY());
            double z = coord(args[2], base.getZ());
            World w = args.length > 3 ? Bukkit.getWorld(args[3]) : p.getWorld();
            if (w == null) { Util.err(p, "Mundo nao encontrado."); return; }
            tm.go(p, new Location(w, x, y, z, base.getYaw(), base.getPitch()));
            Util.ok(p, "Teleportado.");
        } catch (NumberFormatException ex) {
            Util.err(p, "Coordenadas invalidas.");
        }
    }

    private double coord(String s, double current) {
        if (s.startsWith("~")) {
            return s.length() == 1 ? current : current + Double.parseDouble(s.substring(1));
        }
        return Double.parseDouble(s);
    }

    private void home(Player p, String[] args) {
        UUID id = p.getUniqueId();
        String n;
        if (args.length > 0) {
            n = args[0];
        } else {
            List<String> all = tm.homeNames(id);
            if (all.isEmpty()) { Util.err(p, "Voce nao tem casas. Use /sethome."); return; }
            if (all.size() > 1 && !all.contains("casa")) {
                Util.info(p, "Escolha uma casa: &f" + String.join("&7, &f", all));
                return;
            }
            n = all.contains("casa") ? "casa" : all.get(0);
        }
        Location l = tm.getHome(id, n);
        if (l == null) { Util.err(p, "Casa nao encontrada."); return; }
        Util.info(p, "Indo para a casa &b" + n + "&7...");
        tm.warmup(p, () -> l);
    }

    private void setHome(Player p, String[] args) {
        String n = args.length > 0 ? args[0] : "casa";
        if (!TeleportManager.validName(n)) {
            Util.err(p, "Nome invalido (use letras, numeros, _ e -, ate 16).");
            return;
        }
        List<String> all = tm.homeNames(p.getUniqueId());
        boolean exists = all.contains(n.toLowerCase(Locale.ROOT));
        int max = tm.maxHomes(p);
        if (!exists && all.size() >= max && !p.hasPermission("core.admin")) {
            Util.err(p, "Voce atingiu o limite de " + max + " casas.");
            return;
        }
        tm.setHome(p.getUniqueId(), n, p.getLocation());
        Util.ok(p, "Casa &b" + n + " &adefinida.");
    }

    // ---------------- RTP ----------------

    private void rtp(Player p) {
        World w = p.getWorld();
        if (w.getEnvironment() != World.Environment.NORMAL) {
            Util.err(p, "O /rtp so funciona no mundo normal.");
            return;
        }
        Util.info(p, "Procurando um local seguro...");
        rtpTry(p, w, 0);
    }

    private void rtpTry(Player p, World w, int attempt) {
        if (!p.isOnline()) return;
        if (attempt >= 10) {
            Util.err(p, "Nao encontrei um local seguro. Tente novamente.");
            return;
        }
        int min = plugin.getConfig().getInt("rtp.raio-min", 200);
        int max = Math.max(min + 1, plugin.getConfig().getInt("rtp.raio-max", 5000));
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double ang = r.nextDouble() * Math.PI * 2;
        int dist = min + r.nextInt(max - min + 1);
        Location center = w.getSpawnLocation();
        int x = center.getBlockX() + (int) (Math.cos(ang) * dist);
        int z = center.getBlockZ() + (int) (Math.sin(ang) * dist);

        w.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk -> {
            int y = w.getHighestBlockYAt(x, z);
            Block ground = w.getBlockAt(x, y, z);
            Material m = ground.getType();
            boolean unsafe = ground.isLiquid() || m == Material.MAGMA_BLOCK || m == Material.CACTUS
                    || m == Material.FIRE || m == Material.CAMPFIRE || m == Material.SWEET_BERRY_BUSH
                    || y <= w.getMinHeight() + 1;
            if (unsafe) {
                rtpTry(p, w, attempt + 1);
                return;
            }
            Location dest = new Location(w, x + 0.5, y + 1, z + 0.5);
            Util.info(p, "Local encontrado: &b" + x + "&7, &b" + (y + 1) + "&7, &b" + z);
            tm.warmup(p, () -> dest);
        });
    }

    // ---------------- Tab ----------------

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) return List.of();
        String name = cmd.getName().toLowerCase(Locale.ROOT);
        List<String> players = new ArrayList<>();
        for (Player pl : Bukkit.getOnlinePlayers()) players.add(pl.getName());

        switch (name) {
            case "tpa", "tpahere", "tpaccept", "tpdeny", "tphere" -> {
                if (args.length == 1) return Util.match(players, args[0]);
            }
            case "tp" -> {
                if (args.length <= 2) return Util.match(players, args[args.length - 1]);
            }
            case "home", "delhome" -> {
                if (args.length == 1) return Util.match(tm.homeNames(p.getUniqueId()), args[0]);
            }
            default -> { }
        }
        return List.of();
    }
}
