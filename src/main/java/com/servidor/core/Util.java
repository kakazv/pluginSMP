package com.servidor.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class Util {
    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.builder().character('&').hexColors().build();

    private Util() {}

    /** Converte texto com &cores e &#RRGGBB em Component. */
    public static Component color(String s) {
        return LEGACY.deserialize(s == null ? "" : s);
    }

    private static String prefix() {
        return CorePlugin.get().getConfig().getString("mensagens.prefixo", "&8[&bCore&8] &7");
    }

    public static void info(CommandSender s, String t) { s.sendMessage(color(prefix() + t)); }
    public static void ok(CommandSender s, String t) { s.sendMessage(color(prefix() + "&a" + t)); }
    public static void err(CommandSender s, String t) { s.sendMessage(color(prefix() + "&c" + t)); }

    public static List<String> match(List<String> options, String typed) {
        String t = typed == null ? "" : typed.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String o : options) {
            if (o.toLowerCase(Locale.ROOT).startsWith(t)) out.add(o);
        }
        return out;
    }

    public static String join(String[] args, int from) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < args.length; i++) {
            if (i > from) sb.append(' ');
            sb.append(args[i]);
        }
        return sb.toString();
    }
}
