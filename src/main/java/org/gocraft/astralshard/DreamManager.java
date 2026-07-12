package org.gocraft.astralshard;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Вход в сон, пробуждение, осколки сна, атмосфера астрала. */
public final class DreamManager {

    public enum Cause { BED, COMMAND, CALL, EPISODE, ADMIN, GATE }
    public enum WakeReason { COMMAND, DAWN, DEATH, VICTORY, ADMIN, RIFT }

    private final AstralShard plugin;
    private final Set<UUID> pendingWake = new HashSet<>();
    private BukkitTask ambience;

    public DreamManager(AstralShard plugin) {
        this.plugin = plugin;
    }

    public void startTasks() {
        ambience = Bukkit.getScheduler().runTaskTimer(plugin, this::ambienceTick, 100L, 100L);
    }

    public boolean isDreaming(Player p) {
        return plugin.inAstral(p);
    }

    public List<Player> dreamers() {
        World astral = plugin.astralWorld();
        return astral == null ? List.of() : astral.getPlayers();
    }

    public boolean enterDream(Player p, Cause cause, Location arrivalOverride) {
        return enterDream(p, cause, arrivalOverride, null);
    }

    /** returnOverride — куда просыпаться (нужно Вратам: не в самой трещине). */
    public boolean enterDream(Player p, Cause cause, Location arrivalOverride, Location returnOverride) {
        World astral = plugin.astralWorld();
        if (astral == null) {
            Msgs.send(p, "<red>Мир снов недоступен.</red>");
            return false;
        }
        if (isDreaming(p)) {
            Msgs.send(p, "<gray>Ты уже во сне.</gray>");
            return false;
        }
        if (plugin.events().isSleeplessActive() && cause != Cause.ADMIN && cause != Cause.EPISODE) {
            Msgs.send(p, "<red>Сон не приходит. Этой ночью астрал закрыт.</red>");
            return false;
        }

        Location ret = returnOverride != null ? returnOverride.clone() : p.getLocation().clone();
        setReturnLocation(p.getUniqueId(), ret);
        if (p.isSleeping()) p.wakeup(true);

        Location arrival = arrivalOverride;
        if (arrival == null) arrival = plugin.episodes().arrivalOverride();
        if (arrival == null) arrival = surface(astral, ret.getBlockX(), ret.getBlockZ());

        p.teleport(arrival);
        p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 100, 0, true, false));
        p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 20 * 3600, 0, true, false));
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 20 * 20, 0, true, false));
        p.playSound(arrival, Sound.BLOCK_PORTAL_TRAVEL, 0.35f, 0.5f);
        Msgs.title(p, "<dark_purple>Ты проваливаешься в сон…</dark_purple>", "<gray>Астрал зовёт. И он всё ближе.</gray>");
        Msgs.send(p, "<gray>Проснуться: <white>/wake</white>. На рассвете сон закончится сам.</gray>");
        for (Player other : dreamers()) {
            if (!other.getUniqueId().equals(p.getUniqueId())) {
                Msgs.send(other, "<gray>" + p.getName() + " вошёл в сон.</gray>");
            }
        }
        plugin.advancements().grant(p, "root");
        plugin.advancements().grant(p, "first_dream");
        plugin.episodes().onDreamEnter(p, cause);
        return true;
    }

    /**
     * Безопасная точка на поверхности. В астрале почти всюду Пустота —
     * сначала ищем твёрдую сушу по спирали, а если вокруг лишь ничто,
     * сон выносит к своему сердцу: на главный остров (спавн астрала).
     */
    public Location surface(World w, int x, int z) {
        Location direct = solidTop(w, x, z);
        if (direct != null) return direct;
        for (int r = 8; r <= 64; r += 8) {
            for (int i = 0; i < 8; i++) {
                double a = Math.PI * 2 * i / 8;
                Location c = solidTop(w, x + (int) (Math.cos(a) * r), z + (int) (Math.sin(a) * r));
                if (c != null) return c;
            }
        }
        Location spawn = w.getSpawnLocation();
        Location top = solidTop(w, spawn.getBlockX(), spawn.getBlockZ());
        return top != null ? top : spawn.clone().add(0.5, 1.0, 0.5);
    }

    private Location solidTop(World w, int x, int z) {
        int y = w.getHighestBlockYAt(x, z);
        if (y <= w.getMinHeight()) return null;
        return new Location(w, x + 0.5, y + 1.0, z + 0.5);
    }

    /** /wake — пробуждение с коротким «выныриванием». */
    public void requestWake(Player p) {
        if (!isDreaming(p)) {
            Msgs.send(p, "<gray>Ты и так наяву.</gray>");
            return;
        }
        if (plugin.souls().inIntro(p)) {
            Msgs.send(p, "<red>Сначала сохрани душу:</red> <gray>поставь <light_purple>Урну Души</light_purple> в Храме — и проснёшься сам.</gray>");
            return;
        }
        if (!pendingWake.add(p.getUniqueId())) {
            Msgs.send(p, "<gray>Ты уже пытаешься проснуться…</gray>");
            return;
        }
        Msgs.title(p, "<gray>Ты пытаешься проснуться…</gray>", "<dark_gray>Астрал неохотно отпускает.</dark_gray>");
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            pendingWake.remove(p.getUniqueId());
            if (p.isOnline() && isDreaming(p)) wake(p, WakeReason.COMMAND);
        }, 60L);
    }

    public void wake(Player p, WakeReason reason) {
        Location ret = getReturnLocation(p.getUniqueId());
        if (ret == null) ret = plugin.mainWorld().getSpawnLocation();
        clearDreamEffects(p);
        p.teleport(ret);
        clearReturnLocation(p.getUniqueId());
        afterWake(p, reason);
    }

    public void wakeAll(WakeReason reason) {
        for (Player p : new ArrayList<>(dreamers())) {
            if (plugin.souls().inIntro(p)) continue; // сначала урна — потом явь
            wake(p, reason);
        }
    }

    /** Сообщения и «осколки сна» после возвращения (в т.ч. после смерти во сне). */
    public void afterWake(Player p, WakeReason reason) {
        switch (reason) {
            case DEATH -> {
                Msgs.title(p, "<red>Ты вырван из сна!</red>", "<gray>Боль — самый быстрый путь наружу.</gray>");
                applyShardByName(p, "Осколок страха");
            }
            case VICTORY -> {
                Msgs.title(p, "<gold>Ты просыпаешься…</gold>", "<yellow>И впервые за тысячу лет сон спокоен.</yellow>");
                p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 20 * 30, 1, false, true));
                p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 20 * 120, 1, false, true));
            }
            default -> {
                Msgs.title(p, "<dark_purple>Ты просыпаешься…</dark_purple>", "<gray>Что-то вернулось с тобой из астрала.</gray>");
                applyRandomShard(p);
            }
        }
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 0.6f);
    }

    public void clearDreamEffects(Player p) {
        p.removePotionEffect(PotionEffectType.NIGHT_VISION);
        p.removePotionEffect(PotionEffectType.SLOW_FALLING);
        p.removePotionEffect(PotionEffectType.DARKNESS);
    }

    // ---------- Осколки сна ----------

    public void applyRandomShard(Player p) {
        List<Map<?, ?>> shards = plugin.getConfig().getMapList("astral.shards");
        if (shards.isEmpty()) return;
        int total = 0;
        for (Map<?, ?> s : shards) total += num(s.get("weight"), 1);
        int roll = ThreadLocalRandom.current().nextInt(Math.max(1, total));
        for (Map<?, ?> s : shards) {
            roll -= num(s.get("weight"), 1);
            if (roll < 0) {
                applyShard(p, s);
                return;
            }
        }
    }

    public void applyShardByName(Player p, String name) {
        for (Map<?, ?> s : plugin.getConfig().getMapList("astral.shards")) {
            if (name.equals(String.valueOf(s.get("name")))) {
                applyShard(p, s);
                return;
            }
        }
    }

    private void applyShard(Player p, Map<?, ?> s) {
        PotionEffectType type = Effects.byName(s.get("effect") == null ? null : String.valueOf(s.get("effect")));
        if (type != null) {
            int seconds = num(s.get("seconds"), 60);
            int amp = num(s.get("amplifier"), 0);
            p.addPotionEffect(new PotionEffect(type, seconds * 20, amp, false, true));
            plugin.advancements().grant(p, "wake_shard");
        }
        Object msg = s.get("message");
        if (msg != null && !String.valueOf(msg).isBlank()) Msgs.send(p, String.valueOf(msg));
    }

    private int num(Object o, int def) {
        return o instanceof Number n ? n.intValue() : def;
    }

    // ---------- Атмосфера астрала ----------

    private void ambienceTick() {
        World astral = plugin.astralWorld();
        if (astral == null) return;
        var rnd = ThreadLocalRandom.current();
        List<String> whispers = plugin.getConfig().getStringList("astral.whispers");
        List<String> fragments = plugin.getConfig().getStringList("astral.past-fragments");
        for (Player p : astral.getPlayers()) {
            if (plugin.souls().inIntro(p)) {
                // новичок обязан поставить урну: из Храма не уйти
                Location tc = plugin.souls().templeCenter();
                if (tc != null && p.getLocation().distance(tc) > 30) plugin.souls().returnToTemple(p);
                continue;
            }
            if (p.getLocation().getY() < astral.getMinHeight() + 1) {
                p.teleport(surface(astral, p.getLocation().getBlockX(), p.getLocation().getBlockZ()));
            }
            if (!whispers.isEmpty() && rnd.nextInt(100) < 22) {
                Msgs.action(p, whispers.get(rnd.nextInt(whispers.size())));
            }
            if (rnd.nextInt(100) < 15) {
                Location at = p.getLocation().clone().add(rnd.nextInt(17) - 8, rnd.nextInt(5) - 2, rnd.nextInt(17) - 8);
                Sound s = switch (rnd.nextInt(5)) {
                    case 0 -> Sound.AMBIENT_CAVE;
                    case 1 -> Sound.ENTITY_PHANTOM_AMBIENT;
                    case 2 -> Sound.BLOCK_PORTAL_AMBIENT;
                    case 3 -> Sound.ENTITY_WARDEN_HEARTBEAT;
                    default -> Sound.BLOCK_BELL_RESONATE;
                };
                p.playSound(at, s, 0.5f, 0.6f + rnd.nextFloat() * 0.5f);
            }
            if (!fragments.isEmpty() && rnd.nextInt(100) < 7) {
                Msgs.raw(p, fragments.get(rnd.nextInt(fragments.size())));
            }
            if (rnd.nextInt(100) < 5) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 80, 0, true, false));
            }
            astral.spawnParticle(Particle.SOUL, p.getLocation().clone().add(0, 1, 0), 3, 2.5, 1.0, 2.5, 0.01);
            plugin.advancements().tickPlayer(p); // открытие данжей по близости
        }
    }

    // ---------- Точки возврата (переживают рестарт) ----------

    private void setReturnLocation(UUID id, Location loc) {
        plugin.data().set("return." + id, serialize(loc));
        plugin.saveData();
    }

    public Location getReturnLocation(UUID id) {
        return deserialize(plugin.data().getString("return." + id));
    }

    public void clearReturnLocation(UUID id) {
        plugin.data().set("return." + id, null);
        plugin.saveData();
    }

    public boolean hasReturnLocation(UUID id) {
        return plugin.data().contains("return." + id);
    }

    private String serialize(Location l) {
        return l.getWorld().getName() + ";" + l.getX() + ";" + l.getY() + ";" + l.getZ()
                + ";" + l.getYaw() + ";" + l.getPitch();
    }

    private Location deserialize(String s) {
        if (s == null) return null;
        String[] a = s.split(";");
        if (a.length < 6) return null;
        World w = Bukkit.getWorld(a[0]);
        if (w == null) return null;
        return new Location(w, Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]),
                Float.parseFloat(a[4]), Float.parseFloat(a[5]));
    }
}
