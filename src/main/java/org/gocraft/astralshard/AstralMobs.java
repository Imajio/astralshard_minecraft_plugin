package org.gocraft.astralshard;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Husk;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Player;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Stray;
import org.bukkit.entity.Warden;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Население астрала. В самом мире снов естественно живут только Стражи Тишины —
 * вардены с призрачным контуром (свечение как от спектральной стрелы).
 * Прочие «астральные монстры» (kinds) используются только в яви — у Шрама Эпизода III.
 */
public final class AstralMobs {

    record Kind(String id, Class<? extends Mob> cls, String display) {}

    private final AstralShard plugin;
    private BukkitTask spawner;
    private BukkitTask touch;
    private final Map<UUID, Long> touchCooldown = new HashMap<>();

    private final List<Kind> kinds = List.of(
            new Kind("shadow", Zombie.class, "<dark_gray>Тень Забытого</dark_gray>"),
            new Kind("ash", Husk.class, "<gray>Пепел Памяти</gray>"),
            new Kind("echo", Skeleton.class, "<white>Эхо Стража</white>"),
            new Kind("frost", Stray.class, "<aqua>Иней Забвения</aqua>"),
            new Kind("shard", Enderman.class, "<light_purple>Блуждающий Осколок</light_purple>"),
            new Kind("nightmare", Phantom.class, "<dark_purple>Кошмар Астрала</dark_purple>")
    );

    public AstralMobs(AstralShard plugin) {
        this.plugin = plugin;
    }

    public void startTasks() {
        long period = plugin.getConfig().getLong("astral.mob-spawn-period-ticks", 900L);
        spawner = Bukkit.getScheduler().runTaskTimer(plugin, this::spawnTick, period, period);
        touch = Bukkit.getScheduler().runTaskTimer(plugin, this::touchTick, 10L, 10L);
    }

    private void spawnTick() {
        World astral = plugin.astralWorld();
        if (astral == null) return;
        List<Player> dreamers = new java.util.ArrayList<>(astral.getPlayers());
        dreamers.removeIf(pl -> plugin.souls().inIntro(pl)); // новичков в Храме не трогаем
        if (dreamers.isEmpty()) return;
        var rnd = ThreadLocalRandom.current();

        // Стражи Тишины: глобальный бюджет ~0.4 на спящего (2-3 стража на 6-7 игроков)
        double perPlayer = plugin.getConfig().getDouble("astral.wardens-per-player", 0.4);
        int budget = Math.max(1, (int) Math.round(dreamers.size() * perPlayer));
        long wardens = astral.getEntitiesByClass(Warden.class).stream()
                .filter(w -> !w.getPersistentDataContainer().has(plugin.bossKey, PersistentDataType.STRING))
                .count();
        if (wardens < budget) {
            Player near = dreamers.get(rnd.nextInt(dreamers.size()));
            int dx = rnd.nextInt(18, 31) * (rnd.nextBoolean() ? 1 : -1);
            int dz = rnd.nextInt(18, 31) * (rnd.nextBoolean() ? 1 : -1);
            spawnWarden(plugin.dreams().surface(astral,
                    near.getLocation().getBlockX() + dx, near.getLocation().getBlockZ() + dz));
        }

        // Кошмары Астрала: фантомы кружат над спящими
        int phantomCap = plugin.getConfig().getInt("astral.phantom-cap-per-player", 2);
        for (Player p : dreamers) {
            long phantoms = astral.getNearbyEntities(p.getLocation(), 48, 40, 48).stream()
                    .filter(e -> e instanceof Phantom)
                    .count();
            if (phantoms < phantomCap && rnd.nextInt(100) < 45) spawnPhantom(p.getLocation());

            // Тени Грёз обитают только в Городе
            double cdx = p.getLocation().getX() - AstralStructures.CITY_X;
            double cdz = p.getLocation().getZ() - AstralStructures.CITY_Z;
            if (cdx * cdx + cdz * cdz < 48.0 * 48.0) {
                long shadows = astral.getNearbyEntities(p.getLocation(), 40, 24, 40).stream()
                        .filter(e -> "shadow".equals(e.getPersistentDataContainer().get(plugin.mobKey, PersistentDataType.STRING)))
                        .count();
                if (shadows < 2) {
                    int sx = p.getLocation().getBlockX() + rnd.nextInt(8, 21) * (rnd.nextBoolean() ? 1 : -1);
                    int sz = p.getLocation().getBlockZ() + rnd.nextInt(8, 21) * (rnd.nextBoolean() ? 1 : -1);
                    spawnShadow(plugin.dreams().surface(astral, sx, sz));
                }
            }
        }
    }

    /** Страж: слепой и глухой смотритель сна. Смертелен только при касании. */
    public Warden spawnWarden(Location at) {
        World w = at.getWorld();
        Warden warden = w.spawn(at, Warden.class);
        warden.customName(Msgs.mm("<white>Страж</white>"));
        warden.setCustomNameVisible(true);
        warden.getPersistentDataContainer().set(plugin.mobKey, PersistentDataType.STRING, "warden");
        warden.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, PotionEffect.INFINITE_DURATION, 0, true, false));
        w.spawnParticle(Particle.SCULK_SOUL, at, 25, 0.6, 1.2, 0.6, 0.05);
        w.playSound(at, Sound.ENTITY_WARDEN_EMERGE, 0.6f, 0.8f);
        return warden;
    }

    /**
     * Страж ничего не видит, не слышит и не чувствует, поэтому сам не атакует.
     * Но столкнуться с ним телом — смерть с одного удара, во что бы ты ни был одет.
     */
    private void touchTick() {
        World astral = plugin.astralWorld();
        if (astral == null) return;
        long now = System.currentTimeMillis();
        for (Warden warden : astral.getEntitiesByClass(Warden.class)) {
            // Астрал-босс — не Страж: он видит, слышит и не убивает касанием
            if (warden.getPersistentDataContainer().has(plugin.bossKey, PersistentDataType.STRING)) continue;
            for (Player p : astral.getPlayers()) {
                warden.clearAnger(p); // злость не копится: Страж не воспринимает мир
                if (plugin.souls().inIntro(p)) continue; // новичок в Храме неприкосновенен
                if (p.getGameMode() != GameMode.SURVIVAL && p.getGameMode() != GameMode.ADVENTURE) continue;
                double dx = p.getLocation().getX() - warden.getLocation().getX();
                double dz = p.getLocation().getZ() - warden.getLocation().getZ();
                double dy = Math.abs(p.getLocation().getY() - warden.getLocation().getY());
                if (dx * dx + dz * dz <= 1.4 * 1.4 && dy <= 2.8) {
                    Long last = touchCooldown.get(p.getUniqueId());
                    if (last != null && now - last < 1000L) continue;
                    touchCooldown.put(p.getUniqueId(), now);
                    p.damage(10000.0, warden);
                    astral.playSound(p.getLocation(), Sound.ENTITY_WARDEN_ATTACK_IMPACT, 1f, 0.7f);
                    astral.spawnParticle(Particle.SONIC_BOOM, p.getLocation().clone().add(0, 1, 0), 1);
                }
            }
        }
    }

    /** Кошмар Астрала: фантом в тёмном небе над спящим. */
    public Phantom spawnPhantom(Location around) {
        var rnd = ThreadLocalRandom.current();
        Location at = around.clone().add(rnd.nextInt(-10, 11), rnd.nextInt(14, 21), rnd.nextInt(-10, 11));
        Phantom ph = at.getWorld().spawn(at, Phantom.class);
        ph.customName(Msgs.mm("<dark_purple>Кошмар Астрала</dark_purple>"));
        ph.setCustomNameVisible(true);
        ph.setSize(1 + rnd.nextInt(2));
        ph.getPersistentDataContainer().set(plugin.mobKey, PersistentDataType.STRING, "nightmare");
        return ph;
    }

    /** Астрал — голодный бог мёртвого сна (босс нашествий и финала). */
    public Warden spawnAstralBoss(Location at, double health, double scale) {
        World w = at.getWorld();
        Warden astral = w.spawn(at, Warden.class);
        astral.customName(Msgs.mm("<dark_red><b>Астрал</b></dark_red>"));
        astral.setCustomNameVisible(true);
        astral.setPersistent(false);
        astral.setRemoveWhenFarAway(false);
        astral.getPersistentDataContainer().set(plugin.bossKey, PersistentDataType.STRING, "astral");
        setAttr(astral, Attribute.MAX_HEALTH, health);
        astral.setHealth(health);
        setAttr(astral, Attribute.SCALE, scale);
        setAttr(astral, Attribute.KNOCKBACK_RESISTANCE, 1.0);
        setAttr(astral, Attribute.FOLLOW_RANGE, 64.0);
        w.spawnParticle(Particle.SCULK_SOUL, at.clone().add(0, 1.5, 0), 80, 1.0, 1.6, 1.0, 0.08);
        w.playSound(at, Sound.ENTITY_WITHER_SPAWN, 1f, 0.4f);
        return astral;
    }

    private void setAttr(Warden w, Attribute attr, double value) {
        AttributeInstance inst = w.getAttribute(attr);
        if (inst != null) inst.setBaseValue(value);
    }

    /** Из разлома в явь выходят только обитатели астрала: Кошмары, Тени и редкие Стражи. */
    public Mob spawnRiftMob(Location at) {
        var rnd = ThreadLocalRandom.current();
        int roll = rnd.nextInt(100);
        Mob m;
        if (roll < 45) {
            Phantom ph = spawnPhantom(at);
            ph.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, PotionEffect.INFINITE_DURATION, 0, true, false));
            m = ph;
        } else if (roll < 90) {
            m = spawnShadow(at);
        } else {
            m = spawnWarden(at); // редкий Страж, вырвавшийся из сна
        }
        // существа астрала светятся и в яви
        m.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, PotionEffect.INFINITE_DURATION, 0, true, false));
        at.getWorld().spawnParticle(Particle.REVERSE_PORTAL, at.clone().add(0, 1, 0), 40, 0.5, 1.0, 0.5, 0.1);
        return m;
    }

    /** Тень Грёз: безмолвный обитатель Города. */
    public Enderman spawnShadow(Location at) {
        Enderman shade = at.getWorld().spawn(at, Enderman.class);
        shade.customName(Msgs.mm("<dark_gray>Тень Грёз</dark_gray>"));
        shade.setCustomNameVisible(true);
        shade.setSilent(true);
        shade.getPersistentDataContainer().set(plugin.mobKey, PersistentDataType.STRING, "shadow");
        return shade;
    }

    /** Спавн астрального монстра; kindId == null — случайный вид. */
    public Mob spawnAstralMob(Location at, String kindId) {
        var rnd = ThreadLocalRandom.current();
        Kind kind = null;
        if (kindId != null) {
            for (Kind k : kinds) if (k.id().equals(kindId)) kind = k;
        }
        if (kind == null) kind = kinds.get(rnd.nextInt(kinds.size()));
        World w = at.getWorld();
        Mob mob = create(w, at, kind.cls());
        mob.customName(Msgs.mm(kind.display()));
        mob.setCustomNameVisible(true);
        mob.getPersistentDataContainer().set(plugin.mobKey, PersistentDataType.STRING, kind.id());
        mob.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, PotionEffect.INFINITE_DURATION, 0, true, false));
        if (mob instanceof Phantom ph) ph.setSize(2);
        w.spawnParticle(Particle.SCULK_SOUL, at, 20, 0.5, 1.0, 0.5, 0.05);
        w.playSound(at, Sound.ENTITY_VEX_AMBIENT, 0.7f, 0.5f);
        return mob;
    }

    private Mob create(World w, Location at, Class<? extends Mob> cls) {
        return w.spawn(at, cls);
    }

    /** Дроп астрального песка и «последние слова». Вызывается из Listeners. */
    public void handleDeath(EntityDeathEvent event) {
        String kind = event.getEntity().getPersistentDataContainer().get(plugin.mobKey, PersistentDataType.STRING);
        if (kind == null) return;
        if (event.getEntity() instanceof Warden && event.getEntity().getKiller() != null) {
            plugin.advancements().grant(event.getEntity().getKiller(), "kill_warden");
        }
        var rnd = ThreadLocalRandom.current();
        int chance = plugin.getConfig().getInt("astral.sand-drop-chance", 25);
        if (rnd.nextInt(100) < chance) event.getDrops().add(plugin.items().astralSand(1));
        Player killer = event.getEntity().getKiller();
        if (killer != null && rnd.nextInt(100) < 35) {
            String word = Msgs.pick(plugin.getConfig().getStringList("astral.mob-last-words"), "запомни нас…");
            Msgs.send(killer, "<dark_gray>Тень рассыпается пеплом… <gray>«" + word + "»</gray></dark_gray>");
        }
        event.getEntity().getWorld().spawnParticle(Particle.SOUL,
                event.getEntity().getLocation().clone().add(0, 1, 0), 12, 0.4, 0.6, 0.4, 0.02);
    }

    /** Шёпот при ударе астрального монстра. Вызывается из Listeners. */
    public void handleHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player p)) return;
        if (!(event.getDamager() instanceof LivingEntity le)) return;
        if (!le.getPersistentDataContainer().has(plugin.mobKey, PersistentDataType.STRING)) return;
        if (ThreadLocalRandom.current().nextInt(100) < 18) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 50, 0, true, false));
            Msgs.action(p, "<dark_red>Холод чужой памяти прожигает тебя…</dark_red>");
        }
    }
}
