package org.gocraft.astralshard;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Лут астрала. Сундуки расставляет генератор (AstralStructures / Руины Памяти),
 * а этот класс наполняет их при первой генерации чанка (ChunkLoadEvent#isNewChunk).
 * Три уровня: DUNGEON — топ-снаряжение, MID — площадки Башни, RUIN — клады руин.
 */
public final class AstralLoot {

    public enum Tier { DUNGEON, MID, RUIN }

    private record Spot(int x, int y, int z, Tier tier) {}

    private final AstralShard plugin;
    private final NamespacedKey filledKey;
    private final List<Spot> spots;

    public AstralLoot(AstralShard plugin) {
        this.plugin = plugin;
        this.filledKey = new NamespacedKey(plugin, "loot_filled");
        this.spots = List.of(
                // Крипта Храма Памяти
                new Spot(AstralStructures.TEMPLE_X - 4, 68, AstralStructures.TEMPLE_Z - 3, Tier.DUNGEON),
                new Spot(AstralStructures.TEMPLE_X + 4, 68, AstralStructures.TEMPLE_Z - 3, Tier.DUNGEON),
                // Этажи Башни Падения
                new Spot(AstralStructures.TOWER_X + 5, AstralStructures.TOWER_LANDINGS[0] + 1, AstralStructures.TOWER_Z, Tier.MID),
                new Spot(AstralStructures.TOWER_X + 5, AstralStructures.TOWER_LANDINGS[1] + 1, AstralStructures.TOWER_Z, Tier.MID),
                new Spot(AstralStructures.TOWER_X + 5, AstralStructures.TOWER_LANDINGS[2] + 1, AstralStructures.TOWER_Z, Tier.MID),
                // Вершина Башни
                new Spot(AstralStructures.TOWER_X - 4, 200, AstralStructures.TOWER_Z, Tier.DUNGEON),
                // Остров Озера Тишины
                new Spot(AstralStructures.LAKE_X + 1, 64, AstralStructures.LAKE_Z, Tier.DUNGEON),
                // Тронный зал дворца Города Грёз
                new Spot(AstralStructures.CITY_X + 18, 70, AstralStructures.CITY_Z - 3, Tier.DUNGEON),
                new Spot(AstralStructures.CITY_X + 18, 70, AstralStructures.CITY_Z + 3, Tier.DUNGEON)
        );
    }

    public void onChunkLoad(ChunkLoadEvent e) {
        if (!e.isNewChunk()) return;
        World astral = plugin.astralWorld();
        if (astral == null || !e.getWorld().getUID().equals(astral.getUID())) return;
        int cx = e.getChunk().getX();
        int cz = e.getChunk().getZ();

        for (Spot s : spots) {
            if ((s.x() >> 4) == cx && (s.z() >> 4) == cz) {
                fill(astral.getBlockAt(s.x(), s.y(), s.z()), s.tier());
            }
        }

        // Клады Руин Памяти (ячейки, пересекающие чанк)
        AstralTerrain t = AstralTerrain.forSeed(astral.getSeed());
        int minX = cx << 4;
        int minZ = cz << 4;
        Set<Long> seenCells = new HashSet<>();
        for (int corner = 0; corner < 4; corner++) {
            int bx = minX + ((corner & 1) == 0 ? 0 : 15);
            int bz = minZ + ((corner & 2) == 0 ? 0 : 15);
            long cellKey = Math.floorDiv(bx, AstralTerrain.RUIN_CELL) * 1_000_003L
                    + Math.floorDiv(bz, AstralTerrain.RUIN_CELL);
            if (!seenCells.add(cellKey)) continue;
            int[] rc = t.ruinCenter(bx, bz);
            if (rc == null) continue;
            if (((t.cellHash(rc[0], rc[1]) >>> 24) & 3L) != 0L) continue;
            int chestX = rc[0] + 2;
            int chestZ = rc[1];
            if ((chestX >> 4) != cx || (chestZ >> 4) != cz) continue;
            int chestY = t.wastesHeight(rc[0], rc[1]) + 1;
            fill(astral.getBlockAt(chestX, chestY, chestZ), Tier.RUIN);
        }
    }

    private void fill(Block b, Tier tier) {
        if (b.getType() != Material.CHEST) return;
        if (!(b.getState() instanceof Chest snapshot)) return;
        if (snapshot.getPersistentDataContainer().has(filledKey, PersistentDataType.STRING)) return;
        snapshot.getPersistentDataContainer().set(filledKey, PersistentDataType.STRING, "1");
        snapshot.update();
        if (!(b.getState() instanceof Chest chest)) return;

        List<ItemStack> items = switch (tier) {
            case DUNGEON -> dungeonLoot();
            case MID -> midLoot();
            case RUIN -> ruinLoot();
        };
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < chest.getBlockInventory().getSize(); i++) slots.add(i);
        Collections.shuffle(slots, new Random());
        int i = 0;
        for (ItemStack it : items) {
            if (i >= slots.size()) break;
            chest.getBlockInventory().setItem(slots.get(i++), it);
        }
    }

    // ---------- Таблицы лута ----------

    /** Топ-лут данжей: незерит с зачарованиями и сокровища сна. */
    private List<ItemStack> dungeonLoot() {
        var rnd = ThreadLocalRandom.current();
        List<ItemStack> out = new ArrayList<>();
        out.add(new ItemStack(Material.NETHERITE_INGOT, rnd.nextInt(1, 4)));
        out.add(switch (rnd.nextInt(7)) {
            case 0 -> ench(Material.NETHERITE_SWORD,
                    Enchantment.SHARPNESS, 5, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1);
            case 1 -> ench(Material.NETHERITE_CHESTPLATE,
                    Enchantment.PROTECTION, 4, Enchantment.UNBREAKING, 3, Enchantment.MENDING, 1);
            case 2 -> ench(Material.NETHERITE_HELMET,
                    Enchantment.PROTECTION, 4, Enchantment.RESPIRATION, 3, Enchantment.UNBREAKING, 3);
            case 3 -> ench(Material.NETHERITE_LEGGINGS,
                    Enchantment.PROTECTION, 4, Enchantment.UNBREAKING, 3);
            case 4 -> ench(Material.NETHERITE_BOOTS,
                    Enchantment.PROTECTION, 4, Enchantment.FEATHER_FALLING, 4, Enchantment.DEPTH_STRIDER, 3);
            case 5 -> ench(Material.DIAMOND_PICKAXE,
                    Enchantment.EFFICIENCY, 5, Enchantment.UNBREAKING, 3, Enchantment.FORTUNE, 3);
            default -> ench(Material.BOW,
                    Enchantment.POWER, 5, Enchantment.INFINITY, 1, Enchantment.UNBREAKING, 3);
        });
        if (rnd.nextInt(100) < 60) out.add(new ItemStack(Material.ENCHANTED_GOLDEN_APPLE, rnd.nextInt(1, 3)));
        if (rnd.nextInt(100) < 70) out.add(new ItemStack(Material.GOLDEN_APPLE, rnd.nextInt(2, 5)));
        if (rnd.nextInt(100) < 40) out.add(new ItemStack(Material.DIAMOND_BLOCK, rnd.nextInt(1, 3)));
        if (rnd.nextInt(100) < 25) out.add(new ItemStack(Material.TOTEM_OF_UNDYING));
        if (rnd.nextInt(100) < 30) out.add(new ItemStack(Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE));
        out.add(new ItemStack(Material.EXPERIENCE_BOTTLE, rnd.nextInt(8, 17)));
        out.add(plugin.items().astralSand(rnd.nextInt(2, 5)));
        if (rnd.nextInt(100) < 35) out.add(plugin.items().memoryFragment());
        return out;
    }

    /** Средний лут площадок Башни. */
    private List<ItemStack> midLoot() {
        var rnd = ThreadLocalRandom.current();
        List<ItemStack> out = new ArrayList<>();
        out.add(new ItemStack(Material.DIAMOND, rnd.nextInt(2, 6)));
        out.add(new ItemStack(Material.GOLD_INGOT, rnd.nextInt(4, 9)));
        out.add(new ItemStack(Material.QUARTZ, rnd.nextInt(8, 17)));
        if (rnd.nextInt(100) < 50) {
            ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
            EnchantmentStorageMeta bm = (EnchantmentStorageMeta) book.getItemMeta();
            switch (rnd.nextInt(3)) {
                case 0 -> bm.addStoredEnchant(Enchantment.MENDING, 1, true);
                case 1 -> bm.addStoredEnchant(Enchantment.UNBREAKING, 3, true);
                default -> bm.addStoredEnchant(Enchantment.EFFICIENCY, 4, true);
            }
            book.setItemMeta(bm);
            out.add(book);
        }
        if (rnd.nextInt(100) < 60) out.add(new ItemStack(Material.GOLDEN_APPLE, rnd.nextInt(1, 3)));
        out.add(new ItemStack(Material.EXPERIENCE_BOTTLE, rnd.nextInt(4, 9)));
        out.add(plugin.items().astralSand(rnd.nextInt(1, 3)));
        return out;
    }

    /** Малый клад Руин Памяти. */
    private List<ItemStack> ruinLoot() {
        var rnd = ThreadLocalRandom.current();
        List<ItemStack> out = new ArrayList<>();
        out.add(new ItemStack(Material.BONE, rnd.nextInt(4, 9)));
        out.add(new ItemStack(Material.QUARTZ, rnd.nextInt(4, 13)));
        out.add(new ItemStack(Material.GOLD_INGOT, rnd.nextInt(1, 4)));
        if (rnd.nextInt(100) < 30) out.add(new ItemStack(Material.DIAMOND));
        if (rnd.nextInt(100) < 40) out.add(plugin.items().astralSand(1));
        out.add(new ItemStack(Material.EXPERIENCE_BOTTLE, rnd.nextInt(2, 5)));
        return out;
    }

    private ItemStack ench(Material m, Object... pairs) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        for (int i = 0; i < pairs.length; i += 2) {
            meta.addEnchant((Enchantment) pairs[i], (Integer) pairs[i + 1], true);
        }
        it.setItemMeta(meta);
        return it;
    }
}
