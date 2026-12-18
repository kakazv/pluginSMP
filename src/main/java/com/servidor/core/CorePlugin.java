package com.servidor.core;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

public final class CorePlugin extends JavaPlugin {
    private static CorePlugin instance;

    private TeleportManager teleports;
    private RankManager ranks;
    private ClanManager clans;
    private ClanGui gui;
    private TradeManager trades;

    public static CorePlugin get() { return instance; }
    public TeleportManager teleports() { return teleports; }
    public RankManager ranks() { return ranks; }
    public ClanManager clans() { return clans; }
    public ClanGui gui() { return gui; }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        teleports = new TeleportManager(this);
        ranks = new RankManager(this);
        clans = new ClanManager(this);
        gui = new ClanGui(this);
        trades = new TradeManager(this);

        PluginManager pm = Bukkit.getPluginManager();
        pm.registerEvents(teleports, this);
        pm.registerEvents(ranks, this);
        pm.registerEvents(clans, this);
        pm.registerEvents(gui, this);
        pm.registerEvents(trades, this);
        pm.registerEvents(new ChatListener(this), this);

        TeleportCommands tc = new TeleportCommands(this);
        for (String n : new String[]{"tpa", "tpahere", "tpaccept", "tpdeny", "tpacancel", "tptoggle",
                "tp", "tphere", "tppos", "tpall", "back", "home", "sethome", "delhome", "homes",
                "spawn", "setspawn", "rtp"}) {
            bind(n, tc);
        }
        bind("trocar", trades);
        bind("cargo", new RankCommands(this));
        ClanCommands cc = new ClanCommands(this);
        bind("clan", cc);
        bind("cc", cc);
        MiscCommands misc = new MiscCommands(this);
        bind("enderchest", misc);
        bind("core", misc);

        ranks.refreshAll();
        getLogger().info("ServidorCore ativado.");
    }

    @Override
    public void onDisable() {
        if (trades != null) trades.shutdown();
        if (teleports != null) teleports.shutdown();
        if (ranks != null) { ranks.save(); ranks.clearTeams(); }
        if (clans != null) clans.save();
    }

    private void bind(String name, CommandExecutor executor) {
        PluginCommand c = getCommand(name);
        if (c == null) {
            getLogger().warning("Comando nao encontrado no plugin.yml: " + name);
            return;
        }
        c.setExecutor(executor);
        if (executor instanceof TabCompleter tab) c.setTabCompleter(tab);
    }
}
