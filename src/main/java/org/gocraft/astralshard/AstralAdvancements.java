package org.gocraft.astralshard;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.advancement.Advancement;
import org.bukkit.advancement.AdvancementProgress;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Кастомные достижения — вкладка «Астральный Осколок».
 * Плюс открытие данжей: титры, «Сундуки Памяти» и достижение картографа.
 */
public final class AstralAdvancements {

    private record Spec(String id, String parent, String icon, String title, String desc, String frame, boolean chat) {}

    private final AstralShard plugin;
    private final Map<String, Spec> specs = new LinkedHashMap<>();

    public AstralAdvancements(AstralShard plugin) {
        this.plugin = plugin;
        add(new Spec("root", null, "minecraft:white_concrete_powder", "Астральный Осколок",
                "Мир погиб 1000 лет назад. Остался лишь сон.", "task", false));
        add(new Spec("first_dream", "root", "minecraft:white_bed", "Сон зовёт",
                "Впервые провалиться в астрал", "task", true));
        add(new Spec("wake_shard", "first_dream", "minecraft:quartz", "Что-то вернулось со мной",
                "Проснуться с осколком сна", "task", true));
        add(new Spec("sand", "first_dream", "minecraft:soul_sand", "Тёплый, как воспоминание",
                "Получить астральный песок", "task", true));
        add(new Spec("kill_warden", "first_dream", "minecraft:sculk_shrieker", "Тишина умерла",
                "Убить Стража Тишины", "goal", true));
        add(new Spec("temple", "first_dream", "minecraft:quartz_pillar", "Храм Памяти",
                "Найти целый храм, которого больше нет", "task", true));
        add(new Spec("tower", "first_dream", "minecraft:blackstone", "Башня Падения",
                "Подняться по бесконечной лестнице", "goal", true));
        add(new Spec("lake", "first_dream", "minecraft:sea_lantern", "Озеро Тишины",
                "Ступить на сияющее зеркало", "task", true));
        add(new Spec("city", "first_dream", "minecraft:calcite", "Город Грёз",
                "Войти в город, где живут тени", "task", true));
        add(new Spec("all_dungeons", "temple", "minecraft:lodestone", "Картограф Сна",
                "Найти все четыре потерянных места астрала", "challenge", true));
        add(new Spec("final", "first_dream", "minecraft:wither_skeleton_skull", "Пробуждённый",
                "Победить Хранителя Снов", "challenge", true));
    }

    private void add(Spec s) {
        specs.put(s.id(), s);
    }

    @SuppressWarnings({"deprecation", "UnstableApiUsage"})
    public void ensureLoaded() {
        int ok = 0;
        for (Spec s : specs.values()) {
            NamespacedKey key = new NamespacedKey(plugin, s.id());
            if (Bukkit.getAdvancement(key) != null) {
                ok++;
                continue;
            }
            try {
                Bukkit.getUnsafe().loadAdvancement(key, json(s, true));
                ok++;
            } catch (Exception first) {
                try {
                    Bukkit.getUnsafe().loadAdvancement(key, json(s, false));
                    ok++;
                } catch (Exception second) {
                    plugin.getLogger().warning("Не удалось загрузить достижение " + s.id() + ": " + second.getMessage());
                }
            }
        }
        plugin.getLogger().info("Достижения астрала: " + ok + "/" + specs.size());
    }

    private String json(Spec s, boolean spriteBackground) {
        StringBuilder b = new StringBuilder(512);
        b.append("{\"display\":{\"icon\":{\"id\":\"").append(s.icon()).append("\"},")
                .append("\"title\":\"").append(s.title()).append("\",")
                .append("\"description\":\"").append(s.desc()).append("\",")
                .append("\"frame\":\"").append(s.frame()).append("\",")
                .append("\"show_toast\":true,\"announce_to_chat\":").append(s.chat());
        if (s.parent() == null) {
            b.append(",\"background\":\"")
                    .append(spriteBackground ? "minecraft:block/calcite" : "minecraft:textures/block/calcite.png")
                    .append("\"");
        }
        b.append("},");
        if (s.parent() != null) b.append("\"parent\":\"astralshard:").append(s.parent()).append("\",");
        b.append("\"criteria\":{\"unlock\":{\"trigger\":\"minecraft:impossible\"}}}");
        return b.toString();
    }

    public void grant(Player p, String id) {
        Advancement a = Bukkit.getAdvancement(new NamespacedKey(plugin, id));
        if (a == null) return;
        AdvancementProgress prog = p.getAdvancementProgress(a);
        if (!prog.isDone()) prog.awardCriteria("unlock");
    }

    private boolean done(Player p, String id) {
        Advancement a = Bukkit.getAdvancement(new NamespacedKey(plugin, id));
        return a != null && p.getAdvancementProgress(a).isDone();
    }

    /** Открытие данжей по близости; зовётся из тика атмосферы для игроков в астрале. */
    public void tickPlayer(Player p) {
        Location l = p.getLocation();
        check(p, l, AstralStructures.TEMPLE_X, AstralStructures.TEMPLE_Z, 42, "temple",
                483, 79, 480, "Храм Памяти");
        if (l.getY() >= 195) {
            check(p, l, AstralStructures.TOWER_X, AstralStructures.TOWER_Z, 16, "tower",
                    AstralStructures.TOWER_X + 4, 200, AstralStructures.TOWER_Z, "Башня Падения");
        }
        check(p, l, AstralStructures.LAKE_X, AstralStructures.LAKE_Z, AstralStructures.LAKE_R, "lake",
                AstralStructures.LAKE_X + 3, 63, AstralStructures.LAKE_Z + 3, "Озеро Тишины");
        check(p, l, AstralStructures.CITY_X, AstralStructures.CITY_Z, 48, "city",
                AstralStructures.CITY_X, 69, AstralStructures.CITY_Z + 6, "Город Грёз");
    }

    private void check(Player p, Location l, int sx, int sz, int radius, String id,
                       int chestX, int chestY, int chestZ, String name) {
        double dx = l.getX() - sx;
        double dz = l.getZ() - sz;
        if (dx * dx + dz * dz > (double) radius * radius) return;
        if (done(p, id)) return;
        grant(p, id);
        Msgs.title(p, "<white>" + name + "</white>", "<gray>Ещё одно место, которое сон не смог забыть.</gray>");
        if (done(p, "temple") && done(p, "tower") && done(p, "lake") && done(p, "city")) {
            grant(p, "all_dungeons");
        }
        placeChestOnce(id, chestX, chestY, chestZ, name, p);
    }

    /** Сундук Памяти появляется один раз — для первооткрывателя данжа. */
    private void placeChestOnce(String id, int x, int y, int z, String name, Player finder) {
        String flag = "chests." + id;
        if (plugin.data().getBoolean(flag, false)) return;
        World w = plugin.astralWorld();
        if (w == null) return;
        Block b = w.getBlockAt(x, y, z);
        b.setType(Material.CHEST);
        if (b.getState() instanceof Chest chest) {
            chest.getBlockInventory().addItem(
                    plugin.items().astralSand(3),
                    plugin.items().memoryFragment());
        }
        plugin.data().set(flag, true);
        plugin.saveData();
        Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<gold>" + finder.getName() + "</gold> <gray>первым нашёл</gray> <white>"
                + name + "</white><gray>! Внутри ждёт Сундук Памяти.</gray>"));
    }
}
