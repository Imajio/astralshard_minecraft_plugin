package org.gocraft.astralshard;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.boss.BossBar;
import org.bukkit.boss.DragonBattle;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EnderDragon;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;

/**
 * «Астральный Осколок» — мир погиб 1000 лет назад, остался лишь сон.
 * Сон = телепорт в астральную копию мира; эпизоды сюжета и повторяемые ивенты.
 */
public final class AstralShard extends JavaPlugin {

    private Items items;
    private DreamManager dreams;
    private AstralMobs mobs;
    private Episodes episodes;
    private EventScheduler events;
    private AstralAdvancements advancements;
    private AstralLoot loot;
    private SoulTemple souls;
    private AstralSiege siege;
    private RiftManager rifts;

    private BukkitTask dragonGuardTask;

    private File dataFile;
    private YamlConfiguration data;

    private World mainWorld;
    private World astralWorld;

    public NamespacedKey mobKey;
    public NamespacedKey npcKey;
    public NamespacedKey keeperKey;
    public NamespacedKey bossKey;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        mobKey = new NamespacedKey(this, "astral_mob");
        npcKey = new NamespacedKey(this, "astral_npc");
        keeperKey = new NamespacedKey(this, "name_keeper");
        bossKey = new NamespacedKey(this, "dream_keeper_boss");

        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);

        mainWorld = Bukkit.getWorlds().get(0);
        astralWorld = setupAstralWorld();

        items = new Items(this);
        dreams = new DreamManager(this);
        mobs = new AstralMobs(this);
        episodes = new Episodes(this);
        events = new EventScheduler(this);
        advancements = new AstralAdvancements(this);
        advancements.ensureLoaded();
        loot = new AstralLoot(this);
        souls = new SoulTemple(this);
        siege = new AstralSiege(this);
        rifts = new RiftManager(this);

        getServer().getPluginManager().registerEvents(new Listeners(this), this);

        SimpleCommands simple = new SimpleCommands(this);
        PluginCommand dream = getCommand("dreamworld");
        if (dream != null) dream.setExecutor(simple);
        PluginCommand wake = getCommand("wake");
        if (wake != null) wake.setExecutor(simple);
        AstralCommand root = new AstralCommand(this);
        PluginCommand astral = getCommand("astral");
        if (astral != null) {
            astral.setExecutor(root);
            astral.setTabCompleter(root);
        }

        cleanupLeftovers();
        dreams.startTasks();
        mobs.startTasks();
        events.start();
        rifts.start();

        // Дракон/портал энда инициализируются лениво (не при createWorld(), а когда
        // измерение реально начинает тикать — обычно с первым вошедшим игроком),
        // поэтому одноразовой чистки при старте недостаточно — гоняем её и дальше.
        dragonGuardTask = Bukkit.getScheduler().runTaskTimer(this, this::enforceCleanEnd, 100L, 200L);

        getLogger().info("«Астральный Осколок» пробуждается. Мир снов: "
                + (astralWorld == null ? "НЕДОСТУПЕН" : astralWorld.getName()));
    }

    @Override
    public void onDisable() {
        if (dragonGuardTask != null) dragonGuardTask.cancel();
        if (siege != null) siege.shutdown();
        if (episodes != null) episodes.shutdown();
        if (rifts != null) rifts.shutdown(); // срастить все открытые разломы
        if (data != null) saveData();
    }

    private World setupAstralWorld() {
        String name = getConfig().getString("astral.world-name", "astral_dream_world_1");
        WorldCreator creator = new WorldCreator(name);
        // Основа — энд-измерение (ради тёмного неба), рельеф полностью кастомный (см. ASTRAL_WORLD.md).
        // Классический Энд основного мира не затрагивается.
        creator.environment(World.Environment.THE_END);
        creator.generator(new AstralWorldGenerator());
        creator.biomeProvider(new AstralBiomeProvider());
        if (getConfig().getBoolean("astral.copy-main-seed", true)) creator.seed(mainWorld.getSeed());
        World w = creator.createWorld();
        if (w == null) {
            getLogger().severe("Не удалось создать/загрузить мир снов '" + name + "' — механика сна отключена.");
            return null;
        }
        int sy = w.getHighestBlockYAt(0, 0);
        if (sy > w.getMinHeight()) w.setSpawnLocation(0, sy + 1, 0);
        cleanseEnd(w);
        return w;
    }

    /**
     * В этом сне дракону и порталу не место. Дракон-файт энда инициализируется лениво —
     * обычно не раньше, чем измерение реально начнёт тикать (первый вошедший игрок), —
     * поэтому вызывается не только один раз при создании мира, но и периодически
     * ({@link #dragonGuardTask}), и мгновенно при добавлении дракона в мир (Listeners).
     */
    void cleanseEnd(World w) {
        boolean found = false;
        for (EnderDragon dragon : w.getEntitiesByClass(EnderDragon.class)) {
            dragon.remove();
            found = true;
        }
        for (EnderCrystal crystal : w.getEntitiesByClass(EnderCrystal.class)) {
            crystal.remove();
            found = true;
        }
        DragonBattle battle = w.getEnderDragonBattle();
        if (battle == null) return; // ещё не инициализирована — подчистим на следующем проходе
        try {
            EnderDragon tracked = battle.getEnderDragon();
            if (tracked != null) {
                tracked.remove();
                found = true;
            }
            // Говорим внутренней логике файта «дракон уже побеждён» — это подавляет
            // ванильный авто-спавн дракона при первом входе в свежее End-измерение.
            battle.setPreviouslyKilled(true);
            BossBar bar = battle.getBossBar();
            if (bar != null && !bar.getPlayers().isEmpty()) {
                bar.removeAll();
                bar.setVisible(false);
                found = true;
            }
        } catch (Exception ignored) {
        }
        org.bukkit.Location portal = battle.getEndPortalLocation();
        if (portal == null) return;
        int px = portal.getBlockX(), py = portal.getBlockY(), pz = portal.getBlockZ();
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                for (int dy = -3; dy <= 10; dy++) {
                    var b = w.getBlockAt(px + dx, py + dy, pz + dz);
                    org.bukkit.Material type = b.getType();
                    if (type == org.bukkit.Material.BEDROCK || type == org.bukkit.Material.END_PORTAL
                            || type == org.bukkit.Material.TORCH || type == org.bukkit.Material.WALL_TORCH) {
                        b.setType(dy < 0 ? org.bukkit.Material.END_STONE : org.bukkit.Material.AIR, false);
                        found = true;
                    }
                }
            }
        }
        if (found) getLogger().info("Астрал очищен: дракон/портал изгнаны из сна (" + px + ", " + py + ", " + pz + ").");
    }

    /** Периодическая и событийная страховка — вызывается из Listeners и таймера. */
    public void enforceCleanEnd() {
        if (astralWorld != null) cleanseEnd(astralWorld);
    }

    /** Удаляет сущностей эпизодов, оставшихся от прошлых запусков. */
    private void cleanupLeftovers() {
        if (astralWorld == null) return;
        for (Entity e : astralWorld.getEntities()) {
            var pdc = e.getPersistentDataContainer();
            if (pdc.has(npcKey, PersistentDataType.STRING)
                    || pdc.has(keeperKey, PersistentDataType.STRING)
                    || pdc.has(bossKey, PersistentDataType.STRING)) {
                e.remove();
            }
        }
    }

    public void saveData() {
        try {
            data.save(dataFile);
        } catch (IOException ex) {
            getLogger().warning("Не удалось сохранить data.yml: " + ex.getMessage());
        }
    }

    public Items items() { return items; }
    public AstralAdvancements advancements() { return advancements; }
    public AstralLoot loot() { return loot; }
    public SoulTemple souls() { return souls; }
    public AstralSiege siege() { return siege; }
    public RiftManager rifts() { return rifts; }
    public DreamManager dreams() { return dreams; }
    public AstralMobs mobs() { return mobs; }
    public Episodes episodes() { return episodes; }
    public EventScheduler events() { return events; }
    public YamlConfiguration data() { return data; }
    public World mainWorld() { return mainWorld; }
    public World astralWorld() { return astralWorld; }

    public boolean inAstral(Entity e) {
        return astralWorld != null && e.getWorld().getUID().equals(astralWorld.getUID());
    }
}
