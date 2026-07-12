package org.gocraft.astralshard;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /astral — обычным игрокам доступен только просмотр прогресса (личного и общего);
 * управление сюжетом (эпизоды, ивенты, выдача предметов и т.п.) — только для админов.
 */
public final class AstralCommand implements CommandExecutor, TabCompleter {

    private final AstralShard plugin;

    public AstralCommand(AstralShard plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("astralshard.admin")) {
            status(sender); // единственное, что доступно обычным игрокам
            return true;
        }
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help" -> help(sender);
            case "status" -> status(sender);
            case "episode" -> episode(sender, args);
            case "event" -> event(sender, args);
            case "stop" -> {
                plugin.siege().cancel(sender);
                plugin.episodes().stopCurrent(sender);
            }
            case "revive" -> {
                if (args.length < 2) {
                    Msgs.send(sender, "<gray>Использование: /astral revive <ник></gray>");
                    return true;
                }
                plugin.souls().revive(args[1]);
                Msgs.send(sender, "<gray>Душа <white>" + args[1] + "</white> возвращена: бан снят, при следующем входе игрок заново сохранит душу в Храме.</gray>");
            }
            case "wakeall" -> {
                plugin.dreams().wakeAll(DreamManager.WakeReason.ADMIN);
                Msgs.send(sender, "<gray>Все спящие разбужены.</gray>");
            }
            case "give" -> give(sender, args);
            case "reload" -> {
                plugin.reloadConfig();
                Msgs.send(sender, "<gray>Конфигурация перезагружена.</gray>");
            }
            default -> help(sender);
        }
        return true;
    }

    private void help(CommandSender s) {
        Msgs.raw(s, "<dark_purple><b>«Астральный Осколок»</b></dark_purple> <gray>— мир погиб 1000 лет назад. Остался лишь сон.</gray>");
        Msgs.raw(s, "<white>/astral</white> <gray>— для игроков показывает только статус прогресса.</gray>");
        Msgs.raw(s, "<yellow>/astral episode <1|2|3|final></yellow> <gray>— запустить эпизод</gray>");
        Msgs.raw(s, "<yellow>/astral event <call|infected|sleepless|siege></yellow> <gray>— запустить ивент</gray>");
        Msgs.raw(s, "<yellow>/astral revive <ник></yellow> <gray>— вернуть съеденную душу (разбан)</gray>");
        Msgs.raw(s, "<yellow>/astral stop | wakeall | give <item> | reload</yellow>");
    }

    /** Единственная точка входа для игроков: прогресс — личный и общий. */
    private void status(CommandSender s) {
        boolean admin = s.hasPermission("astralshard.admin");
        Msgs.raw(s, "<dark_purple><b>Астральный Осколок</b></dark_purple> <gray>— прогресс сюжета.</gray>");

        boolean cleansed = plugin.data().getBoolean("episodes.final-done", false);
        Location gate = plugin.rifts().gateCenter();

        // Общий прогресс
        Msgs.send(s, "<gray>Пройдено: <white>" + plugin.episodes().statusLine() + "</white></gray>");
        Msgs.send(s, "<gray>Душ сохранено в Храме: <white>" + plugin.souls().urnCount() + "</white></gray>");
        if (gate != null) {
            Msgs.send(s, "<gray>Врата в " + (cleansed ? "Плато Реальности" : "астрал")
                    + ": <white>" + gate.getBlockX() + ", " + gate.getBlockZ() + "</white></gray>");
        } else {
            Msgs.send(s, "<gray>Врата ещё не открыты — предстоит пройти Эпизод III.</gray>");
        }
        if (cleansed) {
            Msgs.send(s, "<gold>Астрал уничтожен. Мир снов очищен — спать теперь можно как обычно.</gold>");
        }
        if (plugin.siege().active()) Msgs.send(s, "<dark_red><b>⚔ Астрал идёт к Храму Душ — защитите его!</b></dark_red>");
        if (plugin.events().isSleeplessActive()) Msgs.send(s, "<dark_red>Идёт Ночь без снов.</dark_red>");
        if (plugin.events().infected() != null) {
            Player inf = Bukkit.getPlayer(plugin.events().infected());
            Msgs.send(s, "<dark_red>В мире есть Заражённый" + (admin && inf != null ? ": " + inf.getName() : "") + ".</dark_red>");
        }

        // Личный прогресс
        if (s instanceof Player p) {
            boolean hasUrn = plugin.souls().hasUrn(p.getUniqueId());
            Msgs.send(p, hasUrn
                    ? "<gray>Твоя душа: <green>сохранена в Храме</green>.</gray>"
                    : "<gray>Твоя душа: <red>не сохранена</red> — она должна быть сохранена при первом входе на сервер.</gray>");
            boolean titled = plugin.episodes().isTitled(p.getUniqueId());
            Msgs.send(p, "<gray>Титул: <white>" + (titled ? "Пробуждённый ✦" : "нет") + "</white></gray>");
        }

        if (admin) {
            org.bukkit.World astral = plugin.astralWorld();
            if (astral != null) {
                Msgs.send(s, "<dark_gray>[admin] Мир снов: " + astral.getName() + " (" + astral.getEnvironment()
                        + "), поверхность в (0,0): " + astral.getHighestBlockAt(0, 0).getType() + "</dark_gray>");
            }
            Msgs.send(s, "<dark_gray>[admin] Во сне сейчас: " + plugin.dreams().dreamers().size() + "</dark_gray>");
        }
    }

    private void episode(CommandSender s, String[] args) {
        if (args.length < 2) {
            Msgs.send(s, "<gray>Использование: /astral episode <1|2|3|final></gray>");
            return;
        }
        boolean ok = switch (args[1].toLowerCase(Locale.ROOT)) {
            case "1" -> plugin.episodes().startEpisode1(s);
            case "2" -> plugin.episodes().startEpisode2(s);
            case "3" -> plugin.episodes().startEpisode3(s);
            case "final" -> plugin.episodes().startFinal(s);
            default -> {
                Msgs.send(s, "<gray>Неизвестный эпизод. Доступно: 1, 2, 3, final</gray>");
                yield false;
            }
        };
        if (ok) Msgs.send(s, "<gray>Эпизод запущен.</gray>");
    }

    private void event(CommandSender s, String[] args) {
        if (args.length < 2) {
            Msgs.send(s, "<gray>Использование: /astral event <call|infected|sleepless|siege></gray>");
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "call" -> plugin.events().startCall();
            case "infected" -> plugin.events().startInfected();
            case "sleepless" -> plugin.events().startSleepless();
            case "siege" -> plugin.siege().start(s, false);
            default -> Msgs.send(s, "<gray>Неизвестный ивент. Доступно: call, infected, sleepless, siege</gray>");
        }
    }

    private void give(CommandSender s, String[] args) {
        if (!(s instanceof Player p)) {
            Msgs.send(s, "<red>Только для игроков.</red>");
            return;
        }
        String what = args.length < 2 ? "" : args[1].toLowerCase(Locale.ROOT);
        int amount = 1;
        if (args.length >= 3) {
            try { amount = Math.max(1, Integer.parseInt(args[2])); } catch (NumberFormatException ignored) {}
        }
        switch (what) {
            case "sand" -> p.getInventory().addItem(plugin.items().astralSand(amount));
            case "fragment" -> p.getInventory().addItem(plugin.items().memoryFragment());
            default -> {
                Msgs.send(s, "<gray>Использование: /astral give <forgotten|sand|fragment> [кол-во]</gray>");
                return;
            }
        }
        Msgs.send(p, "<gray>Выдано.</gray>");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!sender.hasPermission("astralshard.admin")) return out; // игрокам нечего дополнять
        if (args.length == 1) {
            out.addAll(List.of("help", "status", "episode", "event", "stop", "wakeall", "give", "revive", "reload"));
        } else if (args.length == 2) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "episode" -> out.addAll(List.of("1", "2", "3", "final"));
                case "event" -> out.addAll(List.of("call", "infected", "sleepless", "siege"));
                case "give" -> out.addAll(List.of("forgotten", "sand", "fragment"));
                case "revive" -> Bukkit.getOnlinePlayers().forEach(pl -> out.add(pl.getName()));
            }
        }
        String prefix = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(o -> !o.toLowerCase(Locale.ROOT).startsWith(prefix));
        return out;
    }
}
