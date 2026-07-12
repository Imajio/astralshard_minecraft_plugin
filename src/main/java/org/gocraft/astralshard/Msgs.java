package org.gocraft.astralshard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class Msgs {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    public static final String PREFIX = "<dark_purple>[Астрал]</dark_purple> ";

    public static Component mm(String s) {
        return MM.deserialize(s);
    }

    public static void send(CommandSender to, String mini) {
        to.sendMessage(mm(PREFIX + mini));
    }

    public static void raw(CommandSender to, String mini) {
        to.sendMessage(mm(mini));
    }

    public static void action(Player p, String mini) {
        p.sendActionBar(mm(mini));
    }

    public static void title(Player p, String main, String sub) {
        p.showTitle(Title.title(mm(main), mm(sub),
                Title.Times.times(Duration.ofMillis(600), Duration.ofMillis(2800), Duration.ofMillis(800))));
    }

    public static String pick(List<String> list, String fallback) {
        if (list == null || list.isEmpty()) return fallback;
        return list.get(ThreadLocalRandom.current().nextInt(list.size()));
    }

    private Msgs() {}
}
