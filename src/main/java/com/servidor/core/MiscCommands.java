package com.servidor.core;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

public final class MiscCommands implements CommandExecutor, TabCompleter {
    private final CorePlugin plugin;

    public MiscCommands(CorePlugin plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equalsIgnoreCase("core")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
                plugin.reloadConfig();
                plugin.ranks().load();
                plugin.ranks().refreshAll();
                Util.ok(sender, "Configuracao recarregada.");
            } else {
                Util.info(sender, "Use /core reload");
            }
            return true;
        }

        // /enderchest
        if (!(sender instanceof Player p)) {
            Util.err(sender, "Apenas jogadores podem usar este comando.");
            return true;
        }
        if (args.length == 0) {
            p.openInventory(p.getEnderChest());
            return true;
        }
        if (!p.hasPermission("core.enderchest.others")) {
            Util.err(p, "Voce nao tem permissao para abrir o bau de outros jogadores.");
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            Util.err(p, "Jogador nao encontrado (precisa estar online).");
            return true;
        }
        p.openInventory(target.getEnderChest());
        Util.info(p, "Abrindo o bau do fim de &b" + target.getName() + "&7.");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equalsIgnoreCase("core") && args.length == 1) return Util.match(List.of("reload"), args[0]);
        if (cmd.getName().equalsIgnoreCase("enderchest") && args.length == 1
                && sender.hasPermission("core.enderchest.others")) {
            List<String> names = new ArrayList<>();
            for (Player pl : Bukkit.getOnlinePlayers()) names.add(pl.getName());
            return Util.match(names, args[0]);
        }
        return List.of();
    }
}
