package com.servidor.core;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class RankCommands implements CommandExecutor, TabCompleter {
    private final CorePlugin plugin;

    public RankCommands(CorePlugin plugin) { this.plugin = plugin; }

    private void help(CommandSender s) {
        Util.info(s, "&bComandos de cargos:");
        s.sendMessage(Util.color("&e/cargo criar <id> <prioridade> <prefixo> &7- ex: /cargo criar admin 100 &c[Admin]"));
        s.sendMessage(Util.color("&e/cargo deletar <id>"));
        s.sendMessage(Util.color("&e/cargo prefixo <id> <prefixo>"));
        s.sendMessage(Util.color("&e/cargo prioridade <id> <numero> &7- maior aparece primeiro no TAB"));
        s.sendMessage(Util.color("&e/cargo dar <jogador> <id>  &7| &e/cargo remover <jogador>"));
        s.sendMessage(Util.color("&e/cargo lista  &7| &e/cargo info [jogador]"));
        s.sendMessage(Util.color("&7Cores: use o simbolo & com o codigo da cor, e hex com #RRGGBB. Tambem da para dar o cargo por permissao: core.cargo.<id>"));
    }

    @SuppressWarnings("deprecation")
    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        RankManager rm = plugin.ranks();
        if (a.length == 0) { help(s); return true; }

        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "criar" -> {
                if (a.length < 4) { Util.err(s, "Use /cargo criar <id> <prioridade> <prefixo>"); break; }
                if (!a[1].matches("[A-Za-z0-9_\\-]{1,16}")) { Util.err(s, "Id invalido (letras, numeros, _ e -)."); break; }
                int pr;
                try { pr = Integer.parseInt(a[2]); } catch (NumberFormatException ex) { Util.err(s, "Prioridade precisa ser um numero."); break; }
                String prefix = Util.join(a, 3);
                if (rm.create(a[1], pr, prefix)) {
                    Util.ok(s, "Cargo criado: " + prefix);
                    rm.refreshAll();
                } else Util.err(s, "Ja existe um cargo com esse id.");
            }
            case "deletar" -> {
                if (a.length < 2) { Util.err(s, "Use /cargo deletar <id>"); break; }
                if (rm.delete(a[1])) Util.ok(s, "Cargo deletado.");
                else Util.err(s, "Cargo nao encontrado.");
            }
            case "prefixo" -> {
                if (a.length < 3) { Util.err(s, "Use /cargo prefixo <id> <prefixo>"); break; }
                RankManager.Rank r = rm.get(a[1]);
                if (r == null) { Util.err(s, "Cargo nao encontrado."); break; }
                rm.setPrefix(r, Util.join(a, 2));
                Util.ok(s, "Prefixo atualizado.");
            }
            case "prioridade" -> {
                if (a.length < 3) { Util.err(s, "Use /cargo prioridade <id> <numero>"); break; }
                RankManager.Rank r = rm.get(a[1]);
                if (r == null) { Util.err(s, "Cargo nao encontrado."); break; }
                try {
                    rm.setPriority(r, Integer.parseInt(a[2]));
                    Util.ok(s, "Prioridade atualizada.");
                } catch (NumberFormatException ex) { Util.err(s, "Numero invalido."); }
            }
            case "dar" -> {
                if (a.length < 3) { Util.err(s, "Use /cargo dar <jogador> <id>"); break; }
                RankManager.Rank r = rm.get(a[2]);
                if (r == null) { Util.err(s, "Cargo nao encontrado."); break; }
                OfflinePlayer op = Bukkit.getOfflinePlayer(a[1]);
                if (!op.isOnline() && !op.hasPlayedBefore()) { Util.err(s, "Esse jogador nunca entrou no servidor."); break; }
                rm.assign(op.getUniqueId(), r);
                Util.ok(s, "Cargo " + r.id + " dado a " + a[1] + ".");
            }
            case "remover" -> {
                if (a.length < 2) { Util.err(s, "Use /cargo remover <jogador>"); break; }
                OfflinePlayer op = Bukkit.getOfflinePlayer(a[1]);
                if (rm.unassign(op.getUniqueId())) Util.ok(s, "Cargo removido de " + a[1] + ".");
                else Util.err(s, a[1] + " nao tinha cargo manual.");
            }
            case "lista" -> {
                List<RankManager.Rank> l = rm.list();
                if (l.isEmpty()) { Util.info(s, "Nenhum cargo criado ainda."); break; }
                Util.info(s, "&bCargos (&f" + l.size() + "&b):");
                for (RankManager.Rank r : l) {
                    s.sendMessage(Util.color("&8- &f" + r.id + " &7(prioridade " + r.priority + ") " + r.prefix));
                }
            }
            case "info" -> {
                Player t = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : (s instanceof Player pl ? pl : null);
                if (t == null) { Util.err(s, "Jogador nao encontrado."); break; }
                RankManager.Rank r = rm.getRank(t);
                Util.info(s, t.getName() + ": " + (r == null ? "&7sem cargo" : r.prefix + " &7(" + r.id + ")"));
            }
            default -> help(s);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 1) {
            return Util.match(List.of("criar", "deletar", "prefixo", "prioridade", "dar", "remover", "lista", "info"), a[0]);
        }
        List<String> ids = new ArrayList<>();
        for (RankManager.Rank r : plugin.ranks().list()) ids.add(r.id);
        String sub = a[0].toLowerCase(Locale.ROOT);
        if (a.length == 2) {
            if (sub.equals("deletar") || sub.equals("prefixo") || sub.equals("prioridade")) return Util.match(ids, a[1]);
            if (sub.equals("dar") || sub.equals("remover") || sub.equals("info")) {
                List<String> names = new ArrayList<>();
                for (Player p : Bukkit.getOnlinePlayers()) names.add(p.getName());
                return Util.match(names, a[1]);
            }
        }
        if (a.length == 3 && sub.equals("dar")) return Util.match(ids, a[2]);
        return List.of();
    }
}
