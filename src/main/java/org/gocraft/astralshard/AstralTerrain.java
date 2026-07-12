package org.gocraft.astralshard;

import org.bukkit.util.noise.SimplexOctaveGenerator;

import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Общие шумы и зоны астрального мира. Используется генератором чанков,
 * провайдером биомов и логикой спавна. После создания — только чтение,
 * потокобезопасен (generateNoise зовётся из нескольких потоков).
 */
public final class AstralTerrain {

    public enum Zone { WASTES, BLACK_FOREST, SHARD_FIELDS, VOID_LAKES, SANCTUM }

    /** Радиус, в котором вокруг (0,0) принудительно Белые Пустоши. */
    public static final int CENTER_WASTES_RADIUS = 900;
    /** Шаг сетки Руин Памяти. */
    public static final int RUIN_CELL = 192;
    /** «Святилище» — далёкая пустошь с Парящим Храмом Душ. */
    public static final int SANCTUM_X = 2500;
    public static final int SANCTUM_Z = 2500;
    public static final int SANCTUM_RADIUS = 400;

    private static final Map<Long, AstralTerrain> CACHE = new ConcurrentHashMap<>();

    public static AstralTerrain forSeed(long seed) {
        return CACHE.computeIfAbsent(seed, AstralTerrain::new);
    }

    private final long seed;
    private final SimplexOctaveGenerator region;
    private final SimplexOctaveGenerator dunes;
    private final SimplexOctaveGenerator ripple;
    private final SimplexOctaveGenerator pillars;
    private final SimplexOctaveGenerator islands;
    private final SimplexOctaveGenerator lakes;
    private final SimplexOctaveGenerator detail;

    private AstralTerrain(long seed) {
        this.seed = seed;
        region = make(seed, 2, 1.0 / 1400.0);
        dunes = make(seed + 11, 3, 1.0 / 140.0);
        ripple = make(seed + 23, 2, 1.0 / 28.0);
        pillars = make(seed + 37, 2, 1.0 / 13.0);
        islands = make(seed + 51, 3, 1.0 / 95.0);
        lakes = make(seed + 67, 2, 1.0 / 170.0);
        detail = make(seed + 83, 2, 1.0 / 45.0);
    }

    private static SimplexOctaveGenerator make(long seed, int octaves, double scale) {
        SimplexOctaveGenerator g = new SimplexOctaveGenerator(new Random(seed), octaves);
        g.setScale(scale);
        return g;
    }

    private static double n01(SimplexOctaveGenerator g, int x, int z) {
        return (g.noise(x, z, 2.0, 0.5, true) + 1.0) / 2.0;
    }

    // ---------- Зоны ----------

    public Zone zone(int x, int z) {
        double sx = (double) x - SANCTUM_X;
        double sz = (double) z - SANCTUM_Z;
        if (sx * sx + sz * sz <= (double) SANCTUM_RADIUS * SANCTUM_RADIUS) return Zone.SANCTUM;
        double r = n01(region, x, z);
        double d = Math.sqrt((double) x * x + (double) z * z);
        if (d < CENTER_WASTES_RADIUS) {
            r *= d / CENTER_WASTES_RADIUS; // центр всегда тянет к Пустошам
        }
        if (r < 0.55) return Zone.WASTES;
        if (r < 0.72) return Zone.BLACK_FOREST;
        if (r < 0.87) return Zone.SHARD_FIELDS;
        return Zone.VOID_LAKES;
    }

    // ---------- Белые Пустоши ----------

    public int wastesHeight(int x, int z) {
        double h = 64.0
                + dunes.noise(x, z, 2.0, 0.5, true) * 9.0
                + ripple.noise(x, z, 2.0, 0.5, true) * 1.6;
        return (int) Math.round(h);
    }

    /** Высота обсидианового монолита в этой колонке (0 — нет монолита). */
    public int monolith(int x, int z) {
        double m = n01(detail, x, z);
        if (m <= 0.90) return 0;
        return 6 + (int) ((m - 0.90) * 140.0); // 6..20
    }

    // ---------- Чёрный Лес ----------

    public int forestFloor(int x, int z) {
        return (int) Math.round(57.0 + dunes.noise(x, z, 2.0, 0.5, true) * 3.0);
    }

    /** Высота базальтового столба в этой колонке (0 — нет столба). */
    public int pillar(int x, int z) {
        double p = n01(pillars, x, z);
        if (p <= 0.60) return 0;
        return 3 + (int) ((p - 0.60) * 45.0); // 3..~21
    }

    // ---------- Осколковые Поля ----------

    /** Маска острова [-1,1]; остров существует при значении > 0.22. */
    public double islandMask(int x, int z) {
        return islands.noise(x, z, 2.0, 0.5, true);
    }

    public int islandCenterY(int x, int z) {
        return (int) Math.round(74.0 + dunes.noise(x, z, 2.0, 0.5, true) * 22.0);
    }

    // ---------- Озёра Пустоты ----------

    /** [0,1]: > 0.62 — дыра в Пустоту, 0.56..0.62 — обсидиановая кромка. */
    public double lake01(int x, int z) {
        return n01(lakes, x, z);
    }

    // ---------- Руины Памяти ----------

    /** Центр руины для ячейки, в которой лежит (x,z), или null. */
    public int[] ruinCenter(int x, int z) {
        int cx = Math.floorDiv(x, RUIN_CELL);
        int cz = Math.floorDiv(z, RUIN_CELL);
        long h = hash(cx, cz);
        if ((h & 0xFF) >= 64) return null; // ~25% ячеек
        int ox = (int) ((h >>> 8) % 97) - 48;
        int oz = (int) ((h >>> 16) % 97) - 48;
        return new int[]{cx * RUIN_CELL + RUIN_CELL / 2 + ox, cz * RUIN_CELL + RUIN_CELL / 2 + oz};
    }

    /** Хеш ячейки Руин Памяти, в которой лежит (x,z) — для клада и деталей руины. */
    public long cellHash(int x, int z) {
        return hash(Math.floorDiv(x, RUIN_CELL), Math.floorDiv(z, RUIN_CELL));
    }

    /** Детерминированный хеш для мелких решений (колонны руин и т.п.). */
    public long hash(long a, long b) {
        long h = seed ^ (a * 341873128712L) ^ (b * 132897987541L);
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return h;
    }
}
