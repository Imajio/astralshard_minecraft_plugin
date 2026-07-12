package org.gocraft.astralshard;

import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.WorldInfo;

import java.util.List;

/**
 * Биомы астрального мира — только ванильные, ради клиентской атмосферы:
 * Пустоши — белая тонировка, Чёрный Лес — пепел базальтовых дельт,
 * Осколковые Поля и Озёра Пустоты — эндовые биомы.
 */
public final class AstralBiomeProvider extends BiomeProvider {

    @Override
    public Biome getBiome(WorldInfo worldInfo, int x, int y, int z) {
        return switch (AstralTerrain.forSeed(worldInfo.getSeed()).zone(x, z)) {
            case WASTES -> Biome.SNOWY_PLAINS;
            case BLACK_FOREST -> Biome.BASALT_DELTAS;
            case SHARD_FIELDS -> Biome.END_HIGHLANDS;
            case VOID_LAKES -> Biome.SMALL_END_ISLANDS;
            case SANCTUM -> Biome.GROVE; // «Святилище»
        };
    }

    @Override
    public List<Biome> getBiomes(WorldInfo worldInfo) {
        return List.of(Biome.SNOWY_PLAINS, Biome.BASALT_DELTAS, Biome.END_HIGHLANDS,
                Biome.SMALL_END_ISLANDS, Biome.GROVE);
    }
}
