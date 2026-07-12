package org.gocraft.astralshard;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** /dreamworld — вход в астрал, /wake — пробуждение. */
public final class SimpleCommands implements CommandExecutor {

    private final AstralShard plugin;
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    public SimpleCommands(AstralShard plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Msgs.mm("<red>Только для игроков.</red>"));
            return true;
        }
        if (command.getName().equalsIgnoreCase("wake")) {
            plugin.dreams().requestWake(p);
            return true;
        }
        // /dreamworld
        if (plugin.dreams().isDreaming(p)) {
            Msgs.send(p, "<gray>Ты уже во сне.</gray>");
            return true;
        }
        boolean admin = p.hasPermission("astralshard.admin");
        if (plugin.data().getBoolean("episodes.final-done", false) && !admin) {
            Msgs.send(p, "<gray>Астрал уничтожен — сон больше не зовёт сам. Войди в очищенный мир через</gray> "
                    + "<light_purple>Врата</light_purple> <gray>(запечатанный Шрам Эпизода III).</gray>");
            return true;
        }
        if (plugin.getConfig().getBoolean("astral.command-requires-night", false)
                && plugin.mainWorld().isDayTime() && !admin) {
            Msgs.send(p, "<gray>Днём астрал молчит. Дождись ночи или ляг в кровать.</gray>");
            return true;
        }
        long cd = plugin.getConfig().getLong("astral.command-cooldown-seconds", 180) * 1000L;
        long now = System.currentTimeMillis();
        Long last = cooldowns.get(p.getUniqueId());
        if (plugin.siege().active()) last = null; // во время нашествия сон открыт всем
        if (!admin && last != null && now - last < cd) {
            Msgs.send(p, "<gray>Астрал ещё не готов принять тебя. Подожди "
                    + ((cd - (now - last)) / 1000 + 1) + " с.</gray>");
            return true;
        }
        if (plugin.dreams().enterDream(p, DreamManager.Cause.COMMAND, null)) {
            cooldowns.put(p.getUniqueId(), now);
        }
        return true;
    }
}
