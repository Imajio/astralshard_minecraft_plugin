package org.gocraft.astralshard;

import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Ladder;
import org.bukkit.generator.ChunkGenerator.ChunkData;

/**
 * Данжи-ориентиры астрала (из «СТРУКТУРЫ МИРА» диздока): в яви они руины,
 * во сне — целы. Все стоят в Белых Пустошах на фиксированных координатах
 * и строятся поколоночно прямо в генераторе — детерминированно и бесшовно.
 * Лут-сундуки, расставленные здесь, заполняет AstralLoot при генерации чанка.
 */
public final class AstralStructures {

    // Координаты центров данжей
    public static final int TEMPLE_X = 480, TEMPLE_Z = 480;   // Храм Памяти
    public static final int TOWER_X = -520, TOWER_Z = 240;    // Башня Падения
    public static final int LAKE_X = 0, LAKE_Z = -560;        // Озеро Тишины
    public static final int CITY_X = 620, CITY_Z = 620;       // Город Грёз

    public static final int TEMPLE_R = 26;
    public static final int TOWER_R = 12;
    public static final int LAKE_R = 31;
    public static final int CITY_R = 46;

    /** Этажи-площадки Башни Падения. */
    public static final int[] TOWER_LANDINGS = {102, 134, 166};

    /** Парящий Храм Душ в биоме «Святилище» (хранилище урн). */
    public static final int SANCTUM_TEMPLE_X = AstralTerrain.SANCTUM_X;
    public static final int SANCTUM_TEMPLE_Z = AstralTerrain.SANCTUM_Z;
    public static final int SANCTUM_TEMPLE_Y = 140; // уровень пола — парит над дюнами
    public static final int SANCTUM_TEMPLE_R = 22;

    private static final double DOOR_TEMPLE = Math.atan2(-TEMPLE_Z, -TEMPLE_X); // вход смотрит на (0,0)
    private static final double DOOR_TOWER = Math.atan2(-TOWER_Z, -TOWER_X);
    private static final double DOOR_SANCTUM = Math.atan2(-SANCTUM_TEMPLE_Z, -SANCTUM_TEMPLE_X);

    private static final BlockData LADDER_NORTH = ladderNorth();

    private static BlockData ladderNorth() {
        Ladder l = (Ladder) Material.LADDER.createBlockData();
        l.setFacing(BlockFace.NORTH);
        return l;
    }

    private AstralStructures() {}

    /** Накладывает структуры поверх рельефа. true — колонка занята структурой. */
    public static boolean applyColumn(ChunkData c, int lx, int lz, int x, int z, AstralTerrain t) {
        if (sanctumTemple(c, lx, lz, x - SANCTUM_TEMPLE_X, z - SANCTUM_TEMPLE_Z)) return true;
        if (temple(c, lx, lz, x - TEMPLE_X, z - TEMPLE_Z)) return true;
        if (tower(c, lx, lz, x - TOWER_X, z - TOWER_Z)) return true;
        if (lake(c, lx, lz, x - LAKE_X, z - LAKE_Z)) return true;
        return city(c, lx, lz, x - CITY_X, z - CITY_Z, x, z, t);
    }

    /**
     * Парящий Храм Душ («Святилище»): белый храм на перевёрнутом конусе,
     * висящий над дюнами. Здесь игроки ставят Урны Душ.
     * Рельеф под ним не трогаем — структура строится только над y=125.
     */
    private static boolean sanctumTemple(ChunkData c, int lx, int lz, int dx, int dz) {
        double r = Math.hypot(dx, dz);
        if (r > SANCTUM_TEMPLE_R) return false;
        if (r > 20) return false; // зазор 20..22 оставляем рельефу — «парение» видно
        double phi = Math.atan2(dz, dx);
        int base = SANCTUM_TEMPLE_Y;

        // Перевёрнутый конус-основание
        int depth = (int) Math.max(1, 8 - r * 0.38);
        set(c, lx, lz, base - depth, base - 1, Material.CALCITE);

        // Пол: шахматка в зале урн, кольца снаружи, кайма по краю
        Material floor = ((int) r % 5 < 2) ? Material.QUARTZ_BLOCK : Material.CALCITE;
        if (r < 12) floor = (((dx + dz) & 1) == 0) ? Material.QUARTZ_BRICKS : Material.POLISHED_DEEPSLATE;
        if (r >= 18.5) floor = Material.SMOOTH_QUARTZ;
        c.setBlock(lx, base, lz, floor);
        air(c, lx, lz, base + 1, base + 50);
        if (r >= 19 && angDiff(phi, DOOR_SANCTUM) >= 0.40) {
            c.setBlock(lx, base + 1, lz, Material.QUARTZ_SLAB); // парапет, чтобы не сдуло в Пустошь
        }

        // Колоннада террасы
        if (r >= 15.5 && r <= 17) {
            double m = mod(phi, Math.PI / 6);
            if (m < 0.15 || m > Math.PI / 6 - 0.15) {
                set(c, lx, lz, base + 1, base + 7, Material.QUARTZ_PILLAR);
                c.setBlock(lx, base + 8, lz, Material.CHISELED_QUARTZ_BLOCK);
            }
        }

        // Стены зала урн со светильниками
        if (r >= 12 && r <= 13.5) {
            if (angDiff(phi, DOOR_SANCTUM) < 0.30) {
                air(c, lx, lz, base + 1, base + 4);
            } else {
                set(c, lx, lz, base + 1, base + 10, Material.SMOOTH_QUARTZ);
                double m = mod(phi + Math.PI / 8, Math.PI / 4);
                if (m < 0.10 || m > Math.PI / 4 - 0.10) c.setBlock(lx, base + 5, lz, Material.SEA_LANTERN);
            }
        }
        if (r <= 13.5) c.setBlock(lx, base + 11, lz, Material.SMOOTH_QUARTZ); // крыша

        // Кольцо фонарей в полу зала
        if (r >= 9.5 && r <= 10.5) {
            double m = mod(phi + Math.PI / 8, Math.PI / 4);
            if (m < 0.12 || m > Math.PI / 4 - 0.12) c.setBlock(lx, base, lz, Material.SEA_LANTERN);
        }

        // Пьедестал и шпиль
        if (r <= 1.6) {
            c.setBlock(lx, base, lz, Material.POLISHED_DEEPSLATE);
            if (dx == 0 && dz == 0) {
                c.setBlock(lx, base + 1, lz, Material.CHISELED_QUARTZ_BLOCK);
                c.setBlock(lx, base + 2, lz, Material.SEA_LANTERN);
            }
        }
        if (dx == 0 && dz == 0) {
            set(c, lx, lz, base + 12, base + 16, Material.QUARTZ_PILLAR);
            c.setBlock(lx, base + 17, lz, Material.SEA_LANTERN);
        }
        return true;
    }

    /**
     * Храм Памяти: кварцевая площадка с колоннадой и святилищем, парадная лестница,
     * а под алтарём — крипта с кладом (спуск по лазу за алтарём).
     */
    private static boolean temple(ChunkData c, int lx, int lz, int dx, int dz) {
        double r = Math.hypot(dx, dz);
        if (r > TEMPLE_R + 4) return false;
        double phi = Math.atan2(dz, dx);

        // Парадная лестница со стороны входа
        if (r > TEMPLE_R) {
            if (angDiff(phi, DOOR_TEMPLE) < 0.35) {
                int k = Math.min(3, (int) (r - TEMPLE_R));
                set(c, lx, lz, 50, 76 - k, Material.CALCITE);
                c.setBlock(lx, 77 - k, lz, Material.SMOOTH_QUARTZ);
                air(c, lx, lz, 78 - k, 140);
                return true;
            }
            return false;
        }

        set(c, lx, lz, 50, 77, Material.CALCITE);
        air(c, lx, lz, 79, 140);

        // Пол: узор колец, в святилище — бело-чёрная шахматка, по краю — кайма
        Material floor = ((int) r % 6 < 3) ? Material.QUARTZ_BLOCK : Material.CALCITE;
        if (r < 11) floor = (((dx + dz) & 1) == 0) ? Material.QUARTZ_BRICKS : Material.POLISHED_DEEPSLATE;
        if (r >= 24) floor = Material.SMOOTH_QUARTZ;
        c.setBlock(lx, 78, lz, floor);
        if (r >= 25 && angDiff(phi, DOOR_TEMPLE) >= 0.35) {
            c.setBlock(lx, 79, lz, Material.QUARTZ_SLAB); // парапет по краю, кроме входа
        }

        // Колоннада
        if (r >= 19.5 && r <= 21.5) {
            double m = mod(phi, Math.PI / 6);
            if (m < 0.16 || m > Math.PI / 6 - 0.16) {
                set(c, lx, lz, 79, 90, Material.QUARTZ_PILLAR);
                c.setBlock(lx, 91, lz, Material.CHISELED_QUARTZ_BLOCK);
            }
        }

        // Стены святилища с встроенными светильниками
        if (r >= 11 && r <= 12.5) {
            if (angDiff(phi, DOOR_TEMPLE) < 0.28) {
                air(c, lx, lz, 79, 82);
            } else {
                set(c, lx, lz, 79, 86, Material.SMOOTH_QUARTZ);
                double m = mod(phi + Math.PI / 8, Math.PI / 4);
                if (m < 0.10 || m > Math.PI / 4 - 0.10) c.setBlock(lx, 82, lz, Material.SEA_LANTERN);
            }
        }
        if (r <= 12.5) c.setBlock(lx, 87, lz, Material.SMOOTH_QUARTZ); // крыша

        // Кольцо фонарей в полу
        if (r >= 9.5 && r <= 10.5) {
            double m = mod(phi + Math.PI / 8, Math.PI / 4);
            if (m < 0.12 || m > Math.PI / 4 - 0.12) c.setBlock(lx, 78, lz, Material.SEA_LANTERN);
        }

        // Алтарь и свечи
        if (r <= 1.6) {
            c.setBlock(lx, 78, lz, Material.POLISHED_DEEPSLATE);
            if (dx == 0 && dz == 0) c.setBlock(lx, 79, lz, Material.LODESTONE); // Якорь Памяти
        }
        if (Math.abs(dx) == 2 && Math.abs(dz) == 2) c.setBlock(lx, 79, lz, Material.WHITE_CANDLE);

        // Крипта под алтарём
        if (r <= 8) {
            air(c, lx, lz, 68, 75);
            c.setBlock(lx, 67, lz, Material.DEEPSLATE_TILES);
        }
        if (Math.abs(dx) == 5 && Math.abs(dz) == 5) set(c, lx, lz, 68, 75, Material.QUARTZ_PILLAR);
        if (dx == 0 && dz == 0) {
            c.setBlock(lx, 68, lz, Material.CHISELED_QUARTZ_BLOCK);
            c.setBlock(lx, 69, lz, Material.SEA_LANTERN);
        }
        if (Math.abs(dx) == 4 && dz == -3) c.setBlock(lx, 68, lz, Material.CHEST); // клады крипты

        // Лаз в крипту за алтарём (лестница вниз)
        if (dx == 0 && dz == 6) set(c, lx, lz, 68, 78, Material.CALCITE); // опора лестницы
        if (dx == 0 && (dz == 4 || dz == 5)) {
            air(c, lx, lz, 68, 79);
            if (dz == 5) {
                for (int y = 68; y <= 78; y++) c.setBlock(lx, y, lz, LADDER_NORTH);
            }
        }
        return true;
    }

    /**
     * Башня Падения: «бесконечная» спиральная лестница, этажи-площадки с кладами,
     * бойницы, встроенные светильники и маяк с сундуком на вершине.
     */
    private static boolean tower(ChunkData c, int lx, int lz, int dx, int dz) {
        double r = Math.hypot(dx, dz);
        if (r > TOWER_R) return false;
        double phi = Math.atan2(dz, dx);
        boolean cardinal = (dx == 0 || dz == 0);

        set(c, lx, lz, 50, 69, Material.BLACKSTONE);
        air(c, lx, lz, 70, 205);

        if (r < 8.5) {
            for (int y = 71; y <= 197; y++) {
                double theta = y * 0.32;
                if (r >= 3.5 && r <= 6.8 && angDiff(phi, theta) < 0.5) {
                    c.setBlock(lx, y, lz, Material.POLISHED_BLACKSTONE);
                }
            }
            if (r <= 1.2) set(c, lx, lz, 70, 198, Material.BLACKSTONE);
            // Этажи-площадки и их клады
            for (int ly : TOWER_LANDINGS) {
                if (r <= 8.4) c.setBlock(lx, ly, lz, Material.POLISHED_BLACKSTONE);
                if (dx == 5 && dz == 0) c.setBlock(lx, ly + 1, lz, Material.CHEST);
            }
        }

        if (r >= 8.5 && r <= 10) {
            set(c, lx, lz, 70, 198, Material.BLACKSTONE);
            if (angDiff(phi, DOOR_TOWER) < 0.30) air(c, lx, lz, 70, 73);
            if (cardinal) {
                for (int ly : TOWER_LANDINGS) air(c, lx, lz, ly + 2, ly + 4); // бойницы
                for (int y = 86; y <= 198; y += 16) c.setBlock(lx, y, lz, Material.SEA_LANTERN);
            }
        }

        c.setBlock(lx, 199, lz, Material.POLISHED_BLACKSTONE);
        if (r >= 11) set(c, lx, lz, 200, 201, Material.BLACKSTONE);
        if (dx == -4 && dz == 0) c.setBlock(lx, 200, lz, Material.CHEST); // клад вершины
        if (dx == 0 && dz == 0) set(c, lx, lz, 200, 203, Material.SEA_LANTERN);
        return true;
    }

    /**
     * Озеро Тишины: сияющее зеркало с островом-алтарём в центре
     * и кольцом кварцевых колонн-светильников по кромке.
     */
    private static boolean lake(ChunkData c, int lx, int lz, int dx, int dz) {
        double r = Math.hypot(dx, dz);
        if (r > LAKE_R) return false;
        double phi = Math.atan2(dz, dx);
        air(c, lx, lz, 63, 120);

        if (r <= 3) { // остров-алтарь
            set(c, lx, lz, 50, 62, Material.CALCITE);
            c.setBlock(lx, 63, lz, Material.QUARTZ_BLOCK);
            if (dx == 0 && dz == 0) {
                c.setBlock(lx, 64, lz, Material.CHISELED_QUARTZ_BLOCK);
                c.setBlock(lx, 65, lz, Material.SEA_LANTERN);
            }
            if (dx == 1 && dz == 0) c.setBlock(lx, 64, lz, Material.CHEST); // клад острова
            return true;
        }
        if (r >= 28) {
            set(c, lx, lz, 55, 63, Material.QUARTZ_BLOCK);
        } else {
            set(c, lx, lz, 50, 60, Material.CALCITE);
            c.setBlock(lx, 61, lz, Material.SEA_LANTERN);
            c.setBlock(lx, 62, lz, Material.GLASS);
        }
        // Колонны-светильники по кромке
        if (r >= 27.5 && r <= 29) {
            double m = mod(phi, Math.PI / 4);
            if (m < 0.10 || m > Math.PI / 4 - 0.10) {
                set(c, lx, lz, 63, 66, Material.QUARTZ_PILLAR);
                c.setBlock(lx, 67, lz, Material.SEA_LANTERN);
            }
        }
        return true;
    }

    /**
     * Город Грёз: площадь с сияющим фонтаном, дворец с тронным залом и кладами,
     * уличные фонари и бело-чёрные кварталы (часть домов обрушена).
     */
    private static boolean city(ChunkData c, int lx, int lz, int dx, int dz, int x, int z, AstralTerrain t) {
        double r = Math.hypot(dx, dz);
        if (r > CITY_R) return false;
        set(c, lx, lz, 50, 67, Material.BASALT);
        c.setBlock(lx, 68, lz, Material.POLISHED_BASALT);
        air(c, lx, lz, 69, 140);

        // Площадь с фонтаном
        if (r <= 10) {
            c.setBlock(lx, 68, lz, Material.SMOOTH_QUARTZ);
            if (r < 1.8) c.setBlock(lx, 68, lz, Material.SEA_LANTERN);
            else if (r <= 2.5) c.setBlock(lx, 69, lz, Material.QUARTZ_BLOCK);
            if (dx == 0 && dz == 0) {
                set(c, lx, lz, 69, 71, Material.QUARTZ_PILLAR);
                c.setBlock(lx, 72, lz, Material.SEA_LANTERN);
            }
            return true;
        }

        // Дворец (к востоку от площади)
        if (dx >= 11 && dx <= 27 && Math.abs(dz) <= 8) {
            if (dx == 11 || dx == 27 || Math.abs(dz) == 8) return true; // улица-отступ
            boolean wall = (dx == 12 || dx == 26 || Math.abs(dz) == 7);
            if (wall) {
                boolean door = (dx == 12 && Math.abs(dz) <= 1);
                if (door) {
                    air(c, lx, lz, 69, 72);
                } else {
                    set(c, lx, lz, 69, 79, Material.POLISHED_BLACKSTONE);
                    if (((dx + dz) & 3) == 0) set(c, lx, lz, 73, 75, Material.GLASS);
                }
            } else {
                c.setBlock(lx, 69, lz, Material.POLISHED_DEEPSLATE);
                if ((dx == 16 || dx == 22) && Math.abs(dz) == 3) set(c, lx, lz, 70, 78, Material.QUARTZ_PILLAR);
                if (dx >= 23 && dx <= 25 && Math.abs(dz) <= 1) c.setBlock(lx, 70, lz, Material.POLISHED_DEEPSLATE);
                if (dx == 24 && dz == 0) {
                    c.setBlock(lx, 71, lz, Material.CHISELED_QUARTZ_BLOCK);
                    c.setBlock(lx, 72, lz, Material.SEA_LANTERN);
                }
                if (dx == 18 && Math.abs(dz) == 3) c.setBlock(lx, 70, lz, Material.CHEST); // клады дворца
            }
            c.setBlock(lx, 80, lz, Material.DEEPSLATE_TILES); // крыша
            return true;
        }

        int gx = Math.floorDiv(dx + CITY_R, 12);
        int gz = Math.floorDiv(dz + CITY_R, 12);
        int cx = Math.floorMod(dx + CITY_R, 12);
        int cz = Math.floorMod(dz + CITY_R, 12);

        // Уличные фонари на перекрёстках
        if (cx == 0 && cz == 0 && ((gx + gz) & 1) == 0) {
            set(c, lx, lz, 69, 70, Material.POLISHED_BLACKSTONE);
            c.setBlock(lx, 71, lz, Material.SEA_LANTERN);
            return true;
        }

        long h = t.hash(gx + 7777L, gz - 7777L);
        if (Math.floorMod(h, 10) >= 7) return true;               // пустырь
        if (cx < 2 || cx > 9 || cz < 2 || cz > 9) return true;    // улица
        int bh = 4 + (int) Math.floorMod(h >>> 8, 9);             // высота дома 4..12
        boolean ruined = ((h >>> 16) & 1) == 1;
        Material wall = ((h >>> 17) & 1) == 0 ? Material.CALCITE : Material.BLACKSTONE;
        boolean isWall = (cx == 2 || cx == 9 || cz == 2 || cz == 9);
        if (isWall) {
            int hh = ruined ? Math.max(3, bh - (int) Math.floorMod(t.hash(x, z), 5L)) : bh;
            set(c, lx, lz, 69, 68 + hh, wall);
            if (cz == 2 && (cx == 5 || cx == 6)) air(c, lx, lz, 69, 71); // дверной проём
        } else if (!ruined) {
            c.setBlock(lx, 68 + bh + 1, lz, Material.POLISHED_DEEPSLATE); // крыша
        }
        return true;
    }

    // ---------- helpers ----------

    private static void set(ChunkData c, int lx, int lz, int fromY, int toY, Material mat) {
        int lo = Math.max(fromY, c.getMinHeight());
        int hi = Math.min(toY, c.getMaxHeight() - 1);
        for (int y = lo; y <= hi; y++) c.setBlock(lx, y, lz, mat);
    }

    private static void air(ChunkData c, int lx, int lz, int fromY, int toY) {
        set(c, lx, lz, fromY, toY, Material.AIR);
    }

    private static double mod(double a, double m) {
        double r = a % m;
        return r < 0 ? r + m : r;
    }

    private static double angDiff(double a, double b) {
        double d = Math.abs(a - b) % (Math.PI * 2);
        return d > Math.PI ? Math.PI * 2 - d : d;
    }
}
