package org.gocraft.astralshard;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.entity.Warden;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

/**
 * Нашествие Астрала: голодный бог сна выходит из Пустоши и идёт к Храму Душ.
 * Игроки должны войти в сон и убить его до того, как он дойдёт. Если Астрал
 * доберётся до Храма — он съест случайную душу (окончательная смерть владельца).
 * Прекращается навсегда после финального изгнания (episodes.final-done).
 */
public final class AstralSiege {

    private final AstralShard plugin;
    private Warden boss;
    private BossBar bar;
    private BukkitTask task;
    private double lastDist = Double.MAX_VALUE;
    private int stuck;
    private int emptyTicks;
    /** Чанк-тикеты вокруг босса: без игроков рядом чанки бы выгрузились и Астрал исчез. */
    private final java.util.Set<Long> tickets = new java.util.HashSet<>();

    public AstralSiege(AstralShard plugin) {
        this.plugin = plugin;
    }

    public boolean active() {
        return boss != null;
    }

    public boolean isBoss(org.bukkit.entity.Entity e) {
        return boss != null && e.getUniqueId().equals(boss.getUniqueId());
    }

    public void showBar(Player p) {
        if (bar != null) p.showBossBar(bar);
    }

    /** auto=true — автозапуск планировщиком (требует хотя бы одну душу в Храме). */
    public boolean start(CommandSender by, boolean auto) {
        if (active()) {
            if (by != null) Msgs.send(by, "<gray>Астрал уже идёт к Храму.</gray>");
            return false;
        }
        if (plugin.data().getBoolean("episodes.final-done", false)) {
            if (by != null) Msgs.send(by, "<gray>Мир снов чист: Астрал уничтожен навсегда.</gray>");
            return false;
        }
        World astral = plugin.astralWorld();
        if (astral == null) {
            if (by != null) Msgs.send(by, "<red>Мир снов недоступен.</red>");
            return false;
        }
        if (auto && plugin.souls().urnCount() == 0) return false;

        Location temple0 = plugin.souls().templeCenter();
        double ang = Math.atan2(-temple0.getZ(), -temple0.getX()); // со стороны сердца сна
        int sx = temple0.getBlockX() + (int) (Math.cos(ang) * 120);
        int sz = temple0.getBlockZ() + (int) (Math.sin(ang) * 120);
        Location at = plugin.dreams().surface(astral, sx, sz);
        double hp = plugin.getConfig().getDouble("siege.boss-health", 600.0);
        boss = plugin.mobs().spawnAstralBoss(at, hp, 2.5);
        lastDist = Double.MAX_VALUE;
        stuck = 0;
        emptyTicks = 0;
        ticketAround(at);

        bar = BossBar.bossBar(Msgs.mm("<dark_red>Астрал идёт к Храму Душ</dark_red>"), 1f,
                BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<dark_red><b>⚠ АСТРАЛ ИДЁТ К ХРАМУ ДУШ!</b></dark_red> "
                + "<gray>Он голоден. Войдите в сон (<white>кровать</white> или <white>/dreamworld</white>) и остановите его. "
                + "Если он дойдёт — съест чью-то душу <dark_red>навсегда</dark_red>.</gray>"));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showBossBar(bar);
            Msgs.title(p, "<dark_red>Астрал вышел на охоту</dark_red>", "<gray>Защитите Храм Душ!</gray>");
            p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.8f, 0.4f);
        }
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 40L, 40L);
        return true;
    }

    private void tick() {
        if (boss == null) return;
        if (!boss.isValid() || boss.isDead()) { // страховка: смерть обрабатывается в onEntityDeath
            cleanup();
            return;
        }
        World astral = plugin.astralWorld();
        Location temple = plugin.souls().templeCenter();
        if (astral == null || temple == null) {
            vanish();
            return;
        }
        // Храм парит — считаем дистанцию по горизонтали
        double ddx = boss.getLocation().getX() - temple.getX();
        double ddz = boss.getLocation().getZ() - temple.getZ();
        double dist = Math.sqrt(ddx * ddx + ddz * ddz);
        ticketAround(boss.getLocation());

        AttributeInstance maxHp = boss.getAttribute(Attribute.MAX_HEALTH);
        double max = maxHp != null ? maxHp.getValue() : 600.0;
        bar.progress((float) Math.max(0.0, Math.min(1.0, boss.getHealth() / max)));
        for (Player p : astral.getPlayers()) {
            Msgs.action(p, "<dark_red>Астрал</dark_red> <gray>в <white>" + (int) dist + " м</white> от Храма Душ</gray>");
        }

        // Никто не защищает сон — Астрал дойдёт сам
        if (astral.getPlayers().isEmpty()) {
            emptyTicks += 40;
            if (emptyTicks >= 2400) {
                breach();
                return;
            }
        } else {
            emptyTicks = 0;
        }

        if (dist <= plugin.getConfig().getDouble("siege.reach-distance", 14.0)) {
            breach();
            return;
        }

        // Пока его не бьют — он идёт к земле под Парящим Храмом
        if (boss.getTarget() == null) {
            Location ground = plugin.dreams().surface(astral, temple.getBlockX(), temple.getBlockZ());
            boss.getPathfinder().moveTo(ground, 1.2);
        }

        // Застрял — рывок сквозь сон
        if (lastDist - dist < 0.5) {
            if (++stuck >= 4) {
                Vector dir = temple.toVector().subtract(boss.getLocation().toVector()).setY(0).normalize();
                Location hop = plugin.dreams().surface(astral,
                        boss.getLocation().getBlockX() + (int) (dir.getX() * 8),
                        boss.getLocation().getBlockZ() + (int) (dir.getZ() * 8));
                astral.spawnParticle(Particle.PORTAL, boss.getLocation().add(0, 1.5, 0), 60, 0.6, 1.2, 0.6, 0.4);
                boss.teleport(hop);
                astral.playSound(hop, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 0.4f);
                stuck = 0;
            }
        } else {
            stuck = 0;
        }
        lastDist = dist;
    }

    /** Астрал дошёл до Храма. */
    private void breach() {
        Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<dark_red><b>Астрал добрался до Храма Душ!</b></dark_red>"));
        boolean ate = plugin.souls().eatRandomSoul();
        if (!ate) {
            Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<gray>…но не нашёл ни одной души и взвыл от голода. Он вернётся.</gray>"));
        } else {
            Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<gray>Насытившись, Астрал растворился во тьме. Он вернётся за остальными.</gray>"));
        }
        vanish();
    }

    /** Смерть Астрала во время нашествия (из Listeners). */
    public void onEntityDeath(EntityDeathEvent e) {
        if (!active() || !isBoss(e.getEntity())) return;
        e.getDrops().add(plugin.items().astralSand(4));
        Player killer = e.getEntity().getKiller();
        Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<gold><b>Астрал рассеян"
                + (killer != null ? " — добивающий удар нанёс " + killer.getName() : "") + "!</b></gold> "
                + "<gray>Души целы… пока. Пройдите эпизоды и изгоните его навсегда (<white>/astral status</white>).</gray>"));
        cleanup();
    }

    private void vanish() {
        if (boss != null && boss.isValid()) {
            boss.getWorld().spawnParticle(Particle.SCULK_SOUL, boss.getLocation().add(0, 1.5, 0), 80, 0.8, 1.4, 0.8, 0.1);
            boss.remove();
        }
        cleanup();
    }

    public void cancel(CommandSender by) {
        if (!active()) return;
        vanish();
        if (by != null) Msgs.send(by, "<gray>Нашествие Астрала остановлено.</gray>");
    }

    public void shutdown() {
        if (active()) vanish();
    }

    private void cleanup() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (bar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(bar);
            bar = null;
        }
        boss = null;
        World astral = plugin.astralWorld();
        if (astral != null) astral.removePluginChunkTickets(plugin);
        tickets.clear();
    }

    /** Держим 3x3 чанка вокруг Астрала загруженными, стирая отставшие тикеты. */
    private void ticketAround(Location loc) {
        World w = loc.getWorld();
        int cx = loc.getBlockX() >> 4;
        int cz = loc.getBlockZ() >> 4;
        java.util.Set<Long> fresh = new java.util.HashSet<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                long key = (((long) (cx + dx)) << 32) ^ ((cz + dz) & 0xFFFFFFFFL);
                fresh.add(key);
                if (tickets.add(key)) w.addPluginChunkTicket(cx + dx, cz + dz, plugin);
            }
        }
        tickets.removeIf(key -> {
            if (fresh.contains(key)) return false;
            w.removePluginChunkTicket((int) (key >> 32), (int) (key & 0xFFFFFFFFL), plugin);
            return true;
        });
    }
}
