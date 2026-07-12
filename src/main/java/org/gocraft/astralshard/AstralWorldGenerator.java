package org.gocraft.astralshard;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

import java.util.Random;

/**
 * Кастомная генерация астрального мира. Основа — энд-измерение (THE_END)
 * исключительно ради тёмного беззвёздного неба; сам рельеф полностью свой,
 * бело-чёрный: Белые Пустоши, Чёрный Лес, Осколковые Поля, Озёра Пустоты
 * и парящие данжи (AstralStructures). Классический Энд основного мира
 * этим миром никак не затрагивается. Подробности — ASTRAL_WORLD.md.
 */
public final class AstralWorldGenerator extends ChunkGenerator {

    @Override
    public void generateNoise(WorldInfo info, Random random, int chunkX, int chunkZ, ChunkData chunk) {
        AstralTerrain t = AstralTerrain.forSeed(info.getSeed());
        int minY = info.getMinHeight();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = (chunkX << 4) + lx;
                int z = (chunkZ << 4) + lz;
                switch (t.zone(x, z)) {
                    case WASTES, SANCTUM -> wastesColumn(t, chunk, lx, lz, x, z, minY); // Святилище — та же пустошь
                    case BLACK_FOREST -> forestColumn(t, chunk, lx, lz, x, z, minY);
                    case SHARD_FIELDS -> shardColumn(t, chunk, lx, lz, x, z);
                    case VOID_LAKES -> lakeColumn(t, chunk, lx, lz, x, z, minY);
                }
                AstralStructures.applyColumn(chunk, lx, lz, x, z, t); // данжи поверх рельефа
            }
        }
    }

    /** Белые Пустоши: дюны белого песка, монолиты, Руины Памяти. */
    private void wastesColumn(AstralTerrain t, ChunkData chunk, int lx, int lz, int x, int z, int minY) {
        int h = t.wastesHeight(x, z);
        fill(chunk, lx, lz, minY, h - 13, Material.DEEPSLATE);
        fill(chunk, lx, lz, h - 12, h - 4, Material.CALCITE);
        fill(chunk, lx, lz, h - 3, h, Material.WHITE_CONCRETE_POWDER);

        int mono = t.monolith(x, z);
        if (mono > 0) fill(chunk, lx, lz, h + 1, h + mono, Material.OBSIDIAN);

        int[] rc = t.ruinCenter(x, z);
        if (rc != null) {
            int dx = x - rc[0], dz = z - rc[1];
            int cheb = Math.max(Math.abs(dx), Math.abs(dz));
            if (cheb <= 5) {
                int ry = t.wastesHeight(rc[0], rc[1]);
                chunk.setBlock(lx, ry, lz, Material.SMOOTH_QUARTZ);
                if (cheb == 4 && (t.hash(x, z) & 1L) == 0L) {
                    int ph = 1 + (int) (Math.floorMod(t.hash(x + 7, z - 7), 5L));
                    fill(chunk, lx, lz, ry + 1, ry + ph, Material.QUARTZ_PILLAR);
                }
                if (dx == 0 && dz == 0) chunk.setBlock(lx, ry + 1, lz, Material.LODESTONE); // Якорь Памяти
                // в четверти руин рядом с Якорем зарыт клад
                if (dx == 2 && dz == 0 && ((t.cellHash(x, z) >>> 24) & 3L) == 0L) {
                    chunk.setBlock(lx, ry + 1, lz, Material.CHEST);
                }
            }
        }
    }

    /** Чёрный Лес: блэкстоун-пол и базальтовые столбы вместо деревьев. */
    private void forestColumn(AstralTerrain t, ChunkData chunk, int lx, int lz, int x, int z, int minY) {
        int f = t.forestFloor(x, z);
        fill(chunk, lx, lz, minY, f - 9, Material.DEEPSLATE);
        fill(chunk, lx, lz, f - 8, f - 2, Material.BASALT);
        fill(chunk, lx, lz, f - 1, f, Material.BLACKSTONE);
        int ph = t.pillar(x, z);
        if (ph > 0) {
            fill(chunk, lx, lz, f + 1, f + ph, Material.BASALT);
            chunk.setBlock(lx, f + ph, lz, Material.POLISHED_BLACKSTONE);
        }
    }

    /** Осколковые Поля: парящие острова над Пустотой. */
    private void shardColumn(AstralTerrain t, ChunkData chunk, int lx, int lz, int x, int z) {
        double m = t.islandMask(x, z);
        if (m <= 0.22) return; // разлом — пусто до самой Пустоты
        int yc = t.islandCenterY(x, z);
        int thick = (int) ((m - 0.22) * 40.0);
        int top = yc + (int) (thick * 0.35);
        int bottom = yc - thick;
        fill(chunk, lx, lz, bottom, bottom + 2, Material.POLISHED_DEEPSLATE);
        fill(chunk, lx, lz, bottom + 3, top - 2, Material.CALCITE);
        fill(chunk, lx, lz, top - 1, top, Material.QUARTZ_BLOCK);
    }

    /** Озёра Пустоты: базальтовые плиты с дырами в ничто. */
    private void lakeColumn(AstralTerrain t, ChunkData chunk, int lx, int lz, int x, int z, int minY) {
        double ln = t.lake01(x, z);
        if (ln > 0.62) return; // озеро Пустоты
        if (ln > 0.56) { // обсидиановая кромка
            fill(chunk, lx, lz, 50, 52, Material.OBSIDIAN);
            return;
        }
        int f = 52;
        fill(chunk, lx, lz, minY, f - 8, Material.DEEPSLATE);
        fill(chunk, lx, lz, f - 7, f - 1, Material.BASALT);
        chunk.setBlock(lx, f, lz, Material.POLISHED_BASALT);
    }

    private void fill(ChunkData chunk, int lx, int lz, int fromY, int toY, Material mat) {
        int lo = Math.max(fromY, chunk.getMinHeight());
        int hi = Math.min(toY, chunk.getMaxHeight() - 1);
        for (int y = lo; y <= hi; y++) chunk.setBlock(lx, y, lz, mat);
    }

    @Override
    public Location getFixedSpawnLocation(World world, Random random) {
        int y = AstralTerrain.forSeed(world.getSeed()).wastesHeight(0, 0);
        return new Location(world, 0.5, y + 2.0, 0.5);
    }

    @Override
    public BiomeProvider getDefaultBiomeProvider(WorldInfo worldInfo) {
        return new AstralBiomeProvider();
    }

    // Ванильная генерация отключена полностью — весь рельеф наш.
    @Override public boolean shouldGenerateNoise() { return false; }
    @Override public boolean shouldGenerateSurface() { return false; }
    @Override public boolean shouldGenerateCaves() { return false; }
    @Override public boolean shouldGenerateDecorations() { return false; }
    @Override public boolean shouldGenerateMobs() { return false; }
    @Override public boolean shouldGenerateStructures() { return false; }
}
