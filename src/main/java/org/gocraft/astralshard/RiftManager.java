package org.gocraft.astralshard;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Разломы — рваные чёрно-фиолетовые трещины в земле (обсидиан, плачущий
 * обсидиан, аметист, кромка из блэкстоуна) с партиклами и звуками. Все
 * разломы плагина выглядят одинаково. Генерация — только на суше.
 *
 * Типы: ASTRAL_EXIT — выход из сна (шагнул в трещину → проснулся; таким же
 * выглядит выход из Сна 0 в Эпизоде I); SCAR — Шрам Эпизода III в яви;
 * GATE — укрощённый Шрам: остаётся в мире навсегда и ведёт в астрал
 * (после финала — на Плато Реальности). Врата переживают рестарт (data.yml).
 */
public final class RiftManager {

    public enum Type { ASTRAL_EXIT, SCAR, GATE }

    /** Один открытый разлом. */
    public static final class Rift {
        final World world;
        final Location center;
        Type type;
        final Map<Location, BlockData> original = new LinkedHashMap<>();
        /** «Раны» разлома (плачущий обсидиан) — запечатываются песком по одной. */
        final List<Location> embers = new ArrayList<>();
        int totalEmbers;
        long expiresAtMs; // 0 — живёт, пока не закроют

        Rift(World world, Location center, Type type, long expiresAtMs) {
            this.world = world;
            this.center = center;
            this.type = type;
            this.expiresAtMs = expiresAtMs;
        }

        public Location center() {
            return center.clone();
        }

        public Type type() {
            return type;
        }
    }

    private final AstralShard plugin;
    private final List<Rift> rifts = new ArrayList<>();
    private final Map<UUID, Long> gateCooldown = new HashMap<>();
    private BukkitTask task;
    private long lastAstralRiftMs;
    private int soundPhase;

    public RiftManager(AstralShard plugin) {
        this.plugin = plugin;
    }

    public void start() {
        lastAstralRiftMs = System.currentTimeMillis();
        restoreGateFromData();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    /** Врата остаются в мире; временные разломы срастаются. */
    public void shutdown() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (Rift r : new ArrayList<>(rifts)) {
            if (r.type != Type.GATE) close(r, false);
        }
    }

    // ---------- Поиск суши ----------

    /** Твёрдая сухая поверхность: не вода, не лёд, не дно, не Пустота. */
    public Location findLandSpot(World w, int cx, int cz, int spread, int attempts) {
        var rnd = ThreadLocalRandom.current();
        for (int i = 0; i < attempts; i++) {
            int x = cx + rnd.nextInt(-spread, spread + 1);
            int z = cz + rnd.nextInt(-spread, spread + 1);
            Block top = w.getHighestBlockAt(x, z);
            if (top.getY() <= w.getMinHeight()) continue;
            if (top.isLiquid()) continue;
            if (top.getY() < w.getSeaLevel() - 1) continue;
            Material t = top.getType();
            if (t == Material.ICE || t == Material.PACKED_ICE || t == Material.BLUE_ICE || t == Material.KELP
                    || t == Material.LILY_PAD) continue;
            return top.getLocation().add(0.5, 1.0, 0.5);
        }
        return null;
    }

    // ---------- Открытие, стабилизация, закрытие ----------

    /**
     * Вскрывает разлом. half — полудлина трещины (5-6 обычный, 12 — большой Шрам).
     * lifetimeMs = 0 — бессрочный.
     */
    public Rift open(Location center, Type type, long lifetimeMs, int half) {
        World w = center.getWorld();
        center.getChunk().load();
        Rift r = new Rift(w, center.clone(), type,
                lifetimeMs <= 0 ? 0 : System.currentTimeMillis() + lifetimeMs);
        var rnd = ThreadLocalRandom.current();
        boolean big = half >= 9;
        double ang = rnd.nextDouble() * Math.PI;
        double ca = Math.cos(ang), sa = Math.sin(ang);
        for (int t = -half; t <= half; t++) {
            double frac = 1.0 - Math.abs(t) / (double) (half + 1);
            int width = (int) Math.round(frac * (big ? 2.4 : 1.6));
            int depth = 2 + (int) Math.round(frac * (big ? 3.0 : 2.0));
            int bx = center.getBlockX() + (int) Math.round(t * ca);
            int bz = center.getBlockZ() + (int) Math.round(t * sa);
            for (int n = -width; n <= width; n++) {
                int x = bx + (int) Math.round(-sa * n);
                int z = bz + (int) Math.round(ca * n);
                int surfY = w.getHighestBlockYAt(x, z);
                if (surfY <= w.getMinHeight()) continue;
                boolean edge = Math.abs(n) == width && width > 0;
                int d = edge ? Math.max(1, depth - 1) : depth;
                for (int y = surfY; y > surfY - d; y--) {
                    setTracked(r, w.getBlockAt(x, y, z), Material.AIR);
                }
                Material floorMat;
                int roll = rnd.nextInt(100);
                if (edge) floorMat = Material.OBSIDIAN;
                else if (roll < 55) floorMat = Material.CRYING_OBSIDIAN;
                else if (roll < 80) floorMat = Material.OBSIDIAN;
                else floorMat = Material.AMETHYST_BLOCK;
                Block floorBlock = w.getBlockAt(x, surfY - d, z);
                setTracked(r, floorBlock, floorMat);
                if (floorMat == Material.CRYING_OBSIDIAN) r.embers.add(floorBlock.getLocation());
                if (edge && rnd.nextInt(100) < 55) {
                    Block rim = w.getHighestBlockAt(x + (int) Math.round(-sa * (n > 0 ? 1 : -1)),
                            z + (int) Math.round(ca * (n > 0 ? 1 : -1)));
                    if (!rim.isLiquid() && rim.getY() > w.getMinHeight()) setTracked(r, rim, Material.BLACKSTONE);
                }
            }
        }
        r.totalEmbers = r.embers.size();
        rifts.add(r);
        w.playSound(center, Sound.BLOCK_END_PORTAL_SPAWN, 1f, big ? 0.45f : 0.55f);
        w.spawnParticle(Particle.REVERSE_PORTAL, center.clone().add(0, 1, 0), big ? 220 : 120, 4.0, 1.2, 4.0, 0.15);
        return r;
    }

    private void setTracked(Rift r, Block b, Material mat) {
        Location key = b.getLocation();
        if (!r.original.containsKey(key)) r.original.put(key, b.getBlockData());
        b.setType(mat, false);
    }

    /**
     * Запечатывает ближайшую «рану» разлома (плачущий обсидиан → обсидиан) песком.
     * Возвращает false, если рядом с игроком ран не осталось (песок не тратится).
     */
    public boolean sealNearest(Rift r, Location playerLoc, double radius) {
        Location best = null;
        double bestDist = radius * radius;
        for (Location loc : r.embers) {
            double d = loc.distanceSquared(playerLoc);
            if (d <= bestDist) {
                bestDist = d;
                best = loc;
            }
        }
        if (best == null) return false;
        r.embers.remove(best);
        Block b = best.getBlock();
        b.setType(Material.OBSIDIAN, false);
        r.world.spawnParticle(Particle.END_ROD, best.clone().add(0.5, 1.0, 0.5), 20, 0.4, 0.6, 0.4, 0.05);
        r.world.playSound(best, Sound.BLOCK_BEACON_DEACTIVATE, 0.8f, 1.6f);
        return true;
    }

    public int remainingEmbers(Rift r) {
        return r.embers.size();
    }

    public int totalEmbers(Rift r) {
        return r.totalEmbers;
    }

    /** Укрощает Шрам: разлом остаётся навсегда и становится Вратами в астрал. */
    public void convertToGate(Rift r) {
        r.type = Type.GATE;
        r.expiresAtMs = 0;
        r.original.clear(); // рельеф больше никогда не восстанавливается
        r.embers.clear();
        plugin.data().set("gate.world", r.world.getName());
        plugin.data().set("gate.pos", r.center.getBlockX() + ";" + r.center.getBlockY() + ";" + r.center.getBlockZ());
        plugin.saveData();
        r.world.playSound(r.center, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1f, 0.6f);
        r.world.spawnParticle(Particle.END_ROD, r.center.clone().add(0, 1.5, 0), 80, 3.0, 1.5, 3.0, 0.05);
    }

    /** Врата из data.yml (после рестарта): блоки уже в мире, оживляем запись. */
    private void restoreGateFromData() {
        String pos = plugin.data().getString("gate.pos");
        String worldName = plugin.data().getString("gate.world");
        if (pos == null || worldName == null) return;
        World w = Bukkit.getWorld(worldName);
        if (w == null) return;
        String[] a = pos.split(";");
        try {
            Location c = new Location(w, Integer.parseInt(a[0]) + 0.5, Integer.parseInt(a[1]), Integer.parseInt(a[2]) + 0.5);
            rifts.add(new Rift(w, c, Type.GATE, 0));
        } catch (Exception ignored) {
        }
    }

    /** Центр Врат (для /astral) или null, если Шрам ещё не укрощён. */
    public Location gateCenter() {
        for (Rift r : rifts) {
            if (r.type == Type.GATE) return r.center();
        }
        return null;
    }

    /** Закрывает разлом и срастает рельеф обратно. */
    public void close(Rift r, boolean withEffects) {
        if (r == null || !rifts.remove(r)) return;
        r.center.getChunk().load();
        for (Map.Entry<Location, BlockData> e : r.original.entrySet()) {
            e.getKey().getBlock().setBlockData(e.getValue(), false);
        }
        if (withEffects) {
            r.world.playSound(r.center, Sound.BLOCK_BEACON_DEACTIVATE, 1f, 1.5f);
            r.world.spawnParticle(Particle.END_ROD, r.center.clone().add(0, 1.5, 0), 60, 2.0, 1.5, 2.0, 0.08);
        }
    }

    public boolean isActive(Rift r) {
        return r != null && rifts.contains(r);
    }

    // ---------- Жизнь разломов ----------

    private void tick() {
        long now = System.currentTimeMillis();
        soundPhase++;
        for (Rift r : new ArrayList<>(rifts)) {
            if (!r.world.isChunkLoaded(r.center.getBlockX() >> 4, r.center.getBlockZ() >> 4)) continue;
            ambience(r);
            if (r.type != Type.GATE && r.expiresAtMs > 0 && now > r.expiresAtMs) {
                close(r, true);
                for (Player p : r.world.getPlayers()) {
                    if (p.getLocation().distanceSquared(r.center) < 80 * 80) {
                        Msgs.action(p, "<dark_purple>Разлом с гулом сросся…</dark_purple>");
                    }
                }
                continue;
            }
            switch (r.type) {
                case ASTRAL_EXIT -> checkExit(r);
                case GATE -> checkGateEntry(r, now);
                case SCAR -> { }
            }
        }
        maybeOpenAstralRift(now);
    }

    /** Чёрно-фиолетовое дыхание разлома: партиклы и звуки. */
    private void ambience(Rift r) {
        Location at = r.center.clone().add(0, 1.0, 0);
        r.world.spawnParticle(Particle.PORTAL, at, 30, 2.5, 1.0, 2.5, 0.35);
        r.world.spawnParticle(Particle.REVERSE_PORTAL, at, 12, 2.0, 1.4, 2.0, 0.05);
        r.world.spawnParticle(Particle.WITCH, at, 6, 2.2, 0.8, 2.2, 0.0);
        if (soundPhase % 3 == 0) {
            r.world.playSound(r.center, Sound.BLOCK_PORTAL_AMBIENT, 0.65f, 0.5f);
        }
        if (soundPhase % 11 == 0) {
            r.world.playSound(r.center, Sound.ENTITY_ENDERMAN_AMBIENT, 0.5f, 0.4f);
        }
    }

    private boolean near(Player p, Rift r) {
        double dx = p.getLocation().getX() - r.center.getX();
        double dz = p.getLocation().getZ() - r.center.getZ();
        double dy = Math.abs(p.getLocation().getY() - r.center.getY());
        return dx * dx + dz * dz <= 2.4 * 2.4 && dy <= 4;
    }

    /** Разлом-выход: спящий, шагнувший в трещину, просыпается в яви. */
    private void checkExit(Rift r) {
        for (Player p : r.world.getPlayers()) {
            if (plugin.souls().inIntro(p)) continue; // сначала урна
            if (!near(p, r)) continue;
            plugin.episodes().onRiftExit(p, r); // побег из Сна 0 в Эпизоде I
            Msgs.send(p, "<dark_purple>Разлом затягивает тебя обратно в явь…</dark_purple>");
            p.playSound(p.getLocation(), Sound.BLOCK_PORTAL_TRAVEL, 0.6f, 0.5f);
            plugin.dreams().wake(p, DreamManager.WakeReason.RIFT);
        }
    }

    /** Врата: стоя в трещине в яви, уходишь в астрал (после финала — на Плато). */
    private void checkGateEntry(Rift r, long now) {
        for (Player p : r.world.getPlayers()) {
            if (!near(p, r)) continue;
            Long last = gateCooldown.get(p.getUniqueId());
            if (last != null && now - last < 15000L) continue;
            if (!plugin.souls().hasUrn(p.getUniqueId())) {
                gateCooldown.put(p.getUniqueId(), now);
                Msgs.send(p, "<gray>Врата не принимают душу, которой нет в Храме. Ляг спать — и сохрани её.</gray>");
                continue;
            }
            gateCooldown.put(p.getUniqueId(), now);
            // точка возврата — рядом с Вратами, но не в самой трещине
            Location ret = findLandSpot(r.world, r.center.getBlockX(), r.center.getBlockZ(), 8, 15);
            if (ret == null || ret.distanceSquared(r.center) < 4 * 4) {
                int ry = r.world.getHighestBlockYAt(r.center.getBlockX() + 6, r.center.getBlockZ());
                ret = new Location(r.world, r.center.getBlockX() + 6.5, ry + 1.0, r.center.getBlockZ() + 0.5);
            }
            boolean cleansed = plugin.data().getBoolean("episodes.final-done", false);
            Msgs.send(p, cleansed
                    ? "<gold>Врата ведут тебя на Плато Реальности…</gold>"
                    : "<dark_purple>Врата затягивают тебя в астрал…</dark_purple>");
            p.playSound(p.getLocation(), Sound.BLOCK_PORTAL_TRAVEL, 0.6f, 0.5f);
            plugin.dreams().enterDream(p, DreamManager.Cause.GATE, null, ret);
        }
    }

    /** Динамические разломы-выходы в астрале — открываются сами возле спящих. */
    private void maybeOpenAstralRift(long now) {
        World astral = plugin.astralWorld();
        if (astral == null) return;
        long interval = plugin.getConfig().getLong("rifts.astral-interval-seconds", 240) * 1000L;
        if (now - lastAstralRiftMs < interval) return;
        long activeExits = rifts.stream().filter(x -> x.type == Type.ASTRAL_EXIT).count();
        if (activeExits >= 2) return;
        List<Player> dreamers = new ArrayList<>(astral.getPlayers());
        dreamers.removeIf(pl -> plugin.souls().inIntro(pl));
        if (dreamers.isEmpty()) return;
        lastAstralRiftMs = now;
        Player around = dreamers.get(ThreadLocalRandom.current().nextInt(dreamers.size()));
        Location spot = findLandSpot(astral, around.getLocation().getBlockX(), around.getLocation().getBlockZ(), 50, 30);
        if (spot == null) return;
        double dx = spot.getX() - around.getLocation().getX();
        double dz = spot.getZ() - around.getLocation().getZ();
        if (dx * dx + dz * dz < 14 * 14) return; // не под ногами
        long lifetime = plugin.getConfig().getLong("rifts.astral-lifetime-seconds", 180) * 1000L;
        open(spot, Type.ASTRAL_EXIT, lifetime, 5 + ThreadLocalRandom.current().nextInt(2));
        for (Player p : dreamers) {
            if (p.getLocation().distanceSquared(spot) < 100 * 100) {
                Msgs.send(p, "<dark_purple>Неподалёку с треском раскрылся разлом в явь</dark_purple> <gray>("
                        + spot.getBlockX() + ", " + spot.getBlockZ() + "). Шагни в трещину — и проснёшься.</gray>");
                p.playSound(p.getLocation(), Sound.BLOCK_END_PORTAL_SPAWN, 0.5f, 0.6f);
            }
        }
    }
}
