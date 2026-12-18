package com.servidor.core;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

public final class ChatListener implements Listener {
    private final CorePlugin plugin;

    public ChatListener(CorePlugin plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        ClanManager cm = plugin.clans();

        if (cm.inClanChat(p.getUniqueId())) {
            ClanManager.Clan c = cm.byPlayer(p.getUniqueId());
            if (c != null) {
                e.setCancelled(true);
                cm.sendClanChat(p, c, e.message());
                return;
            }
        }

        if (!plugin.getConfig().getBoolean("chat.formato-ativo", true)) return;

        e.renderer((source, displayName, message, viewer) -> Component.empty()
                .append(plugin.ranks().prefixComponent(source))
                .append(cm.tagFor(source.getUniqueId()))
                .append(displayName)
                .append(Component.text(" » ", NamedTextColor.DARK_GRAY))
                .append(message.colorIfAbsent(NamedTextColor.GRAY)));
    }
}
