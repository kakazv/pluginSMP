package com.servidor.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class ClanCommands implements CommandExecutor, TabCompleter {
    private final CorePlugin plugin;

    public ClanCommands(CorePlugin plugin) { this.plugin = plugin; }

    private static final List<String> SUBS = List.of("criar", "deletar", "convidar", "aceitar", "recusar",
            "sair", "expulsar", "promover", "rebaixar", "transferir", "cor", "logo", "desc", "info",
            "membros", "lista", "top", "sethome", "home", "ff", "chat", "menu", "ajuda");

    private void help(CommandSender s) {
        Util.info(s, "&bComandos do cla:");
        String[] l = {
                "&e/clan &7(sem argumentos) abre o menu de criacao/gerenciamento",
                "&e/clan menu &7- abre o menu com GUI",
                "&e/clan convidar <jogador> &7| &e/clan aceitar [cla] &7| &e/clan recusar",
                "&e/clan sair &7| &e/clan expulsar <jogador>",
                "&e/clan promover <jogador> &7| &e/clan rebaixar <jogador>",
                "&e/clan transferir <jogador> &7| &e/clan deletar",
                "&e/clan cor <cor|#hex> &7| &e/clan logo <simbolo> &7| &e/clan desc <texto>",
                "&e/clan info [cla] &7| &e/clan membros &7| &e/clan lista &7| &e/clan top",
                "&e/clan sethome &7| &e/clan home &7| &e/clan ff &7(fogo amigo)",
                "&e/clan chat &7(liga/desliga) &7| &e/cc <mensagem> &7(chat do cla)"
        };
        for (String x : l) s.sendMessage(Util.color(x));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] a) {
        if (!(sender instanceof Player p)) {
            Util.err(sender, "Apenas jogadores podem usar este comando.");
            return true;
        }
        ClanManager cm = plugin.clans();

        // /cc <mensagem>
        if (cmd.getName().equalsIgnoreCase("cc")) {
            ClanManager.Clan c = cm.byPlayer(p.getUniqueId());
            if (c == null) { Util.err(p, "Voce nao esta em um cla."); return true; }
            if (a.length == 0) { Util.info(p, "Use /cc <mensagem>"); return true; }
            cm.sendClanChat(p, c, Component.text(Util.join(a, 0)));
            return true;
        }

        if (a.length == 0) {
            plugin.gui().open(p, cm.byPlayer(p.getUniqueId()) != null ? ClanGui.Screen.MAIN : ClanGui.Screen.CREATE);
            return true;
        }

        String sub = a[0].toLowerCase(Locale.ROOT);
        String err = null;
        switch (sub) {
            case "ajuda" -> help(p);
            case "menu" -> plugin.gui().open(p, ClanGui.Screen.MAIN);
            case "criar" -> {
                if (a.length < 3) { plugin.gui().open(p, ClanGui.Screen.CREATE); return true; }
                err = cm.create(p, a[1], a[2]);
                if (err == null) Util.ok(p, "Cla &b" + a[2] + " &acriado! Use /clan menu para gerenciar.");
            }
            case "deletar" -> {
                err = cm.delete(p);
                if (err == null) Util.ok(p, "Cla deletado.");
            }
            case "convidar" -> {
                if (a.length < 2) { Util.err(p, "Use /clan convidar <jogador>"); return true; }
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null) { Util.err(p, "Jogador nao encontrado."); return true; }
                err = cm.inviteAndNotify(p, t);
            }
            case "aceitar" -> {
                err = cm.accept(p, a.length > 1 ? a[1] : null);
                if (err == null) Util.ok(p, "Voce entrou no cla!");
            }
            case "recusar" -> {
                err = cm.decline(p, a.length > 1 ? a[1] : null);
                if (err == null) Util.info(p, "Convite recusado.");
            }
            case "sair" -> {
                err = cm.leave(p);
                if (err == null) Util.ok(p, "Voce saiu do cla.");
            }
            case "expulsar", "promover", "rebaixar", "transferir" -> {
                if (a.length < 2) { Util.err(p, "Use /clan " + sub + " <jogador>"); return true; }
                ClanManager.Clan c = cm.byPlayer(p.getUniqueId());
                if (c == null) { Util.err(p, "Voce nao esta em um cla."); return true; }
                UUID t = cm.findMember(c, a[1]);
                if (t == null) { Util.err(p, "Esse jogador nao e do seu cla."); return true; }
                err = switch (sub) {
                    case "expulsar" -> cm.kick(p, t);
                    case "promover" -> cm.promote(p, t);
                    case "rebaixar" -> cm.demote(p, t);
                    default -> cm.transfer(p, t);
                };
            }
            case "cor" -> {
                if (a.length < 2) { Util.err(p, "Use /clan cor <nome-da-cor|#RRGGBB>  (ex: red, gold, aqua, #ff8800)"); return true; }
                TextColor col = parseColor(a[1]);
                if (col == null) { Util.err(p, "Cor invalida."); return true; }
                err = cm.setColor(p, col);
                if (err == null) Util.ok(p, "Cor do cla atualizada.");
            }
            case "logo" -> {
                if (a.length < 2) { Util.err(p, "Use /clan logo <simbolo>  (ex: ⚔ ★ ♛)"); return true; }
                err = cm.setLogo(p, a[1]);
                if (err == null) Util.ok(p, "Logo atualizada.");
            }
            case "desc" -> {
                err = cm.setDescription(p, Util.join(a, 1));
                if (err == null) Util.ok(p, "Descricao atualizada.");
            }
            case "sethome" -> err = cm.setHome(p);
            case "home" -> err = cm.goHome(p);
            case "ff" -> err = cm.toggleFriendlyFire(p);
            case "chat" -> {
                if (cm.byPlayer(p.getUniqueId()) == null) { Util.err(p, "Voce nao esta em um cla."); return true; }
                if (cm.toggleChat(p.getUniqueId())) Util.ok(p, "Chat do cla &lLIGADO&r&a. Suas mensagens vao so para o cla.");
                else Util.info(p, "Chat do cla desligado.");
            }
            case "info" -> info(p, a.length > 1 ? cm.byName(a[1]) : cm.byPlayer(p.getUniqueId()));
            case "membros" -> {
                ClanManager.Clan c = cm.byPlayer(p.getUniqueId());
                if (c == null) { Util.err(p, "Voce nao esta em um cla."); return true; }
                members(p, c);
            }
            case "lista" -> {
                List<ClanManager.Clan> l = cm.topByMembers();
                if (l.isEmpty()) { Util.info(p, "Nenhum cla criado ainda."); return true; }
                Util.info(p, "&bClas (&f" + l.size() + "&b):");
                int i = 0;
                for (ClanManager.Clan c : l) {
                    if (++i > 10) break;
                    p.sendMessage(Component.text(i + ". ", NamedTextColor.DARK_GRAY).append(c.tagComponent())
                            .append(Component.text(c.name + " - " + c.members.size() + " membros", NamedTextColor.GRAY)));
                }
            }
            case "top" -> {
                List<ClanManager.Clan> l = cm.topByKills();
                if (l.isEmpty()) { Util.info(p, "Nenhum cla criado ainda."); return true; }
                Util.info(p, "&bTop clas por abates:");
                int i = 0;
                for (ClanManager.Clan c : l) {
                    if (++i > 10) break;
                    p.sendMessage(Component.text(i + ". ", NamedTextColor.DARK_GRAY).append(c.tagComponent())
                            .append(Component.text(c.name + " - " + c.kills + " abates", NamedTextColor.GRAY)));
                }
            }
            default -> help(p);
        }
        if (err != null) Util.err(p, err);
        return true;
    }

    private void info(Player p, ClanManager.Clan c) {
        if (c == null) { Util.err(p, "Cla nao encontrado."); return; }
        ClanManager cm = plugin.clans();
        int online = 0;
        for (UUID u : c.members.keySet()) if (Bukkit.getPlayer(u) != null) online++;
        p.sendMessage(Component.text("---- ", NamedTextColor.DARK_GRAY).append(c.tagComponent())
                .append(Component.text(c.name + " ----", NamedTextColor.GRAY)));
        p.sendMessage(Util.color("&7Lider: &f" + cm.nameOf(c.leader)));
        p.sendMessage(Util.color("&7Membros: &f" + c.members.size() + "&7/&f"
                + plugin.getConfig().getInt("cla.max-membros", 20) + " &7(&a" + online + " online&7)"));
        p.sendMessage(Util.color("&7Abates: &f" + c.kills));
        p.sendMessage(Util.color("&7Fogo amigo: " + (c.friendlyFire ? "&cligado" : "&adesligado")));
        p.sendMessage(Util.color("&7Casa: " + (c.home == null ? "&cnao definida" : "&adefinida")));
        if (!c.description.isEmpty()) p.sendMessage(Util.color("&7Descricao: &f" + c.description));
    }

    private void members(Player p, ClanManager.Clan c) {
        ClanManager cm = plugin.clans();
        Util.info(p, "&bMembros de " + c.name + ":");
        for (ClanManager.Role r : new ClanManager.Role[]{ClanManager.Role.LIDER, ClanManager.Role.SUBLIDER,
                ClanManager.Role.OFICIAL, ClanManager.Role.MEMBRO}) {
            List<String> names = new ArrayList<>();
            for (var e : c.members.entrySet()) {
                if (e.getValue() == r) {
                    boolean on = Bukkit.getPlayer(e.getKey()) != null;
                    names.add((on ? "&a" : "&7") + cm.nameOf(e.getKey()));
                }
            }
            if (!names.isEmpty()) p.sendMessage(Util.color("&e" + r.label + "&8: " + String.join("&8, ", names)));
        }
    }

    private TextColor parseColor(String s) {
        TextColor named = NamedTextColor.NAMES.value(s.toLowerCase(Locale.ROOT));
        if (named != null) return named;
        return TextColor.fromHexString(s.startsWith("#") ? s : "#" + s);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] a) {
        if (cmd.getName().equalsIgnoreCase("cc")) return List.of();
        if (a.length == 1) return Util.match(SUBS, a[0]);
        String sub = a[0].toLowerCase(Locale.ROOT);
        if (a.length == 2) {
            switch (sub) {
                case "convidar" -> {
                    List<String> names = new ArrayList<>();
                    for (Player pl : Bukkit.getOnlinePlayers()) names.add(pl.getName());
                    return Util.match(names, a[1]);
                }
                case "expulsar", "promover", "rebaixar", "transferir" -> {
                    if (sender instanceof Player p) {
                        ClanManager.Clan c = plugin.clans().byPlayer(p.getUniqueId());
                        if (c != null) {
                            List<String> names = new ArrayList<>();
                            for (UUID u : c.members.keySet()) names.add(plugin.clans().nameOf(u));
                            return Util.match(names, a[1]);
                        }
                    }
                }
                case "cor" -> {
                    return Util.match(new ArrayList<>(NamedTextColor.NAMES.keys()), a[1]);
                }
                case "info", "aceitar", "recusar" -> {
                    List<String> names = new ArrayList<>();
                    for (ClanManager.Clan c : plugin.clans().all()) names.add(c.name);
                    return Util.match(names, a[1]);
                }
                default -> { }
            }
        }
        return List.of();
    }
}
