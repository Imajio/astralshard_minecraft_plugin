package org.gocraft.astralshard;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Повторяемые ивенты: «Зов снов» (каждый 3-й IRL-день), «Заражённый»,
 * «Ночь без снов» (раз в неделю). Плюс наблюдение за сменой дня и ночи.
 */
public final class EventScheduler {

    private final AstralShard plugin;
    private BukkitTask ticker;
    private BukkitTask distortions;
    private BukkitTask infectedTask;
    private boolean wasDay;
    private boolean sleepless;
    private UUID infected;

    public EventScheduler(AstralShard plugin) {
        this.plugin = plugin;
    }

    public void start() {
        long today = LocalDate.now().toEpochDay();
        if (!plugin.data().contains("events.last-sleepless")) {
            plugin.data().set("events.last-sleepless", today);
            plugin.data().set("events.last-call", today);
            plugin.data().set("events.last-infected", today);
            plugin.saveData();
        }
        if (!plugin.data().contains("events.last-siege")) {
            plugin.data().set("events.last-siege", today);
            plugin.saveData();
        }
        wasDay = plugin.mainWorld().isDayTime();
        ticker = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 100L, 100L);
    }

    private void tick() {
        boolean day = plugin.mainWorld().isDayTime();
        if (day == wasDay) return;
        wasDay = day;
        if (day) onDawn();
        else onNightStart();
    }

    public boolean isSleeplessActive() { return sleepless; }
    public UUID infected() { return infected; }

    private void onNightStart() {
        // Астрал уничтожен: мир снов очищен и больше не вторгается в явь сам —
        // спать теперь можно как в ванили, вход в сон — только через Врата.
        if (plugin.data().getBoolean("episodes.final-done", false)) return;
        long today = LocalDate.now().toEpochDay();
        // Нашествие Астрала — важнее прочих ивентов ночи
        if (plugin.getConfig().getBoolean("siege.enabled", true)
                && !plugin.siege().active()
                && plugin.souls().urnCount() > 0
                && today - plugin.data().getLong("events.last-siege", today)
                        >= plugin.getConfig().getInt("siege.interval-days", 4)) {
            plugin.data().set("events.last-siege", today);
            plugin.saveData();
            if (plugin.siege().start(null, true)) return;
        }
        if (plugin.getConfig().getBoolean("events.sleepless.enabled", true)
                && today - plugin.data().getLong("events.last-sleepless", today)
                        >= plugin.getConfig().getInt("events.sleepless.interval-days", 7)) {
            startSleepless();
            return; // в ночь без снов другие ивенты не запускаются
        }
        if (plugin.getConfig().getBoolean("events.call.enabled", true)
                && today - plugin.data().getLong("events.last-call", today)
                        >= plugin.getConfig().getInt("events.call.interval-days", 3)) {
            startCall();
        }
        if (plugin.getConfig().getBoolean("events.infected.enabled", true)
                && today - plugin.data().getLong("events.last-infected", today)
                        >= plugin.getConfig().getInt("events.infected.interval-days", 2)) {
            startInfected();
        }
    }

    public void onDawn() {
        if (plugin.siege().active()) {
            Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<dark_red>Рассвет не разбудит вас, пока Астрал идёт к Храму.</dark_red>"));
        } else {
            plugin.dreams().wakeAll(DreamManager.WakeReason.DAWN);
        }
        plugin.episodes().onDawn();
        if (sleepless) {
            sleepless = false;
            if (distortions != null) { distortions.cancel(); distortions = null; }
            Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<gray>Рассвет. Мир снова держит форму.</gray>"));
        }
        if (infected != null) {
            Player p = Bukkit.getPlayer(infected);
            if (p != null) {
                p.removePotionEffect(PotionEffectType.NIGHT_VISION);
                p.removePotionEffect(PotionEffectType.SPEED);
                Msgs.send(p, "<gray>Метка Астрала растаяла с первым светом.</gray>");
            }
            infected = null;
            if (infectedTask != null) { infectedTask.cancel(); infectedTask = null; }
        }
    }

    // ---------- Ночь без снов ----------

    public void startSleepless() {
        sleepless = true;
        plugin.data().set("events.last-sleepless", LocalDate.now().toEpochDay());
        plugin.saveData();
        Bukkit.broadcast(Msgs.mm(Msgs.PREFIX
                + "<dark_red>Ночь без снов.</dark_red> <gray>Астрал отвернулся — сегодня никто не уснёт. Мир истончается…</gray>"));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.ENTITY_ELDER_GUARDIAN_CURSE, 0.6f, 0.5f);
        }
        distortions = Bukkit.getScheduler().runTaskTimer(plugin, this::distortionTick, 200L, 200L);
    }

    private void distortionTick() {
        var rnd = ThreadLocalRandom.current();
        List<Player> players = new ArrayList<>(plugin.mainWorld().getPlayers());
        if (players.isEmpty()) return;
        Player p = players.get(rnd.nextInt(players.size()));
        switch (rnd.nextInt(4)) {
            case 0 -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 60, 0, true, false));
                Msgs.action(p, "<dark_gray>Тени сгущаются по краям зрения…</dark_gray>");
            }
            case 1 -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 120, 0, true, false));
                Msgs.action(p, "<dark_purple>Мир на миг пошёл рябью…</dark_purple>");
            }
            case 2 -> p.playSound(p.getLocation().clone().add(rnd.nextInt(9) - 4, 0, rnd.nextInt(9) - 4),
                    Sound.ENTITY_PHANTOM_AMBIENT, 0.8f, 0.4f);
            default -> Msgs.raw(p, Msgs.pick(plugin.getConfig().getStringList("events.sleepless.messages"),
                    "<dark_gray>Что-то не так с этой ночью.</dark_gray>"));
        }
    }

    // ---------- Зов снов ----------

    public void startCall() {
        plugin.data().set("events.last-call", LocalDate.now().toEpochDay());
        plugin.saveData();
        Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<dark_purple>Зов снов.</dark_purple> <gray>Астрал тянет к себе спящие души…</gray>"));
        int chance = plugin.getConfig().getInt("events.call.chance-percent", 40);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            var rnd = ThreadLocalRandom.current();
            for (Player p : new ArrayList<>(plugin.mainWorld().getPlayers())) {
                if (rnd.nextInt(100) < chance) {
                    Msgs.send(p, "<light_purple>Веки тяжелеют… Астрал зовёт тебя.</light_purple>");
                    plugin.dreams().enterDream(p, DreamManager.Cause.CALL, null);
                }
            }
        }, 100L);
    }

    // ---------- Заражённый ----------

    public void startInfected() {
        List<Player> candidates = new ArrayList<>(Bukkit.getOnlinePlayers());
        candidates.removeIf(pl -> plugin.dreams().isDreaming(pl));
        if (candidates.isEmpty()) return;
        plugin.data().set("events.last-infected", LocalDate.now().toEpochDay());
        plugin.saveData();
        Player chosen = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        infected = chosen.getUniqueId();
        Msgs.send(chosen, "<dark_red>Ты проснулся с меткой.</dark_red> <gray>До рассвета ты — астральный агент: ночь обострила твои чувства.</gray>");
        Msgs.title(chosen, "<dark_red>Метка Астрала</dark_red>", "<gray>Ты чувствуешь чужие души сквозь стены…</gray>");
        chosen.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 20 * 1200, 0, true, false));
        chosen.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 1200, 0, true, false));
        if (infectedTask != null) infectedTask.cancel();
        infectedTask = Bukkit.getScheduler().runTaskTimer(plugin, this::sonarTick, 60L, 60L);
    }

    private void sonarTick() {
        if (infected == null) return;
        Player p = Bukkit.getPlayer(infected);
        if (p == null) return;
        Player nearest = null;
        double best = Double.MAX_VALUE;
        for (Player o : p.getWorld().getPlayers()) {
            if (o.getUniqueId().equals(p.getUniqueId())) continue;
            double d = o.getLocation().distanceSquared(p.getLocation());
            if (d < best) {
                best = d;
                nearest = o;
            }
        }
        if (nearest == null) {
            Msgs.action(p, "<dark_gray>Вокруг пусто. Души далеко.</dark_gray>");
            return;
        }
        int dist = (int) Math.sqrt(best);
        Msgs.action(p, "<dark_red>Душа рядом:</dark_red> <gray>" + dist + " м, "
                + direction(p.getLocation(), nearest.getLocation()) + "</gray>");
    }

    private String direction(Location from, Location to) {
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        double ang = Math.toDegrees(Math.atan2(dx, -dz)); // 0° = север (-Z)
        if (ang < 0) ang += 360;
        String[] dirs = {"север", "северо-восток", "восток", "юго-восток", "юг", "юго-запад", "запад", "северо-запад"};
        return dirs[(int) Math.round(ang / 45.0) % 8];
    }
}
