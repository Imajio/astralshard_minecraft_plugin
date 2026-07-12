package org.gocraft.astralshard;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Allay;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Player;
import org.bukkit.entity.Stray;
import org.bukkit.entity.Warden;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Сюжетный цикл: Эпизод 1 «Первый зов», Эпизод 2 «Память Башни»,
 * Эпизод 3 «Астральный Шрам», Финал «Возвращение Хранителя».
 */
public final class Episodes {

    public enum State { NONE, EP1, EP2, EP3, FINAL_WAIT, FINAL_FIGHT }

    private final AstralShard plugin;
    private State state = State.NONE;

    // Эпизод 1
    private Location ep1Start;
    private Location ep1Exit;
    private RiftManager.Rift ep1Rift;
    private final Set<UUID> ep1Escaped = new HashSet<>();
    private BukkitTask ep1Task;

    // Эпизод 2
    private Location towerReal;
    private Location towerAstral;
    private Allay guide;
    private final List<Mob> keepers = new ArrayList<>();
    private BukkitTask towerParticles;

    // Эпизод 3
    private Location rift;
    private RiftManager.Rift scar;
    private int riftTickCounter;
    private BukkitTask riftTask;

    // Финал
    private Warden boss;
    private BossBar bossBar;
    private BukkitTask bossTask;
    private final Set<Integer> thresholds = new HashSet<>();

    public Episodes(AstralShard plugin) {
        this.plugin = plugin;
    }

    public State state() { return state; }

    /** Куда попадает игрок, входящий в сон во время эпизода. */
    public Location arrivalOverride() {
        return switch (state) {
            case EP1 -> ep1Start;
            case FINAL_WAIT, FINAL_FIGHT -> arena();
            default -> null;
        };
    }

    private Location arena() {
        World a = plugin.astralWorld();
        if (a == null) return null;
        Location s = a.getSpawnLocation();
        return plugin.dreams().surface(a, s.getBlockX(), s.getBlockZ());
    }

    public void onDreamEnter(Player p, DreamManager.Cause cause) {
        if (state == State.FINAL_WAIT) spawnBoss();
        else if (state == State.FINAL_FIGHT && bossBar != null) p.showBossBar(bossBar);
    }

    private boolean ensureIdle(CommandSender by) {
        if (state != State.NONE) {
            Msgs.send(by, "<red>Сначала завершите текущий эпизод: /astral stop</red>");
            return false;
        }
        if (plugin.astralWorld() == null) {
            Msgs.send(by, "<red>Мир снов недоступен — эпизод невозможен.</red>");
            return false;
        }
        return true;
    }

    // ==================== Эпизод 1: Первый зов ====================

    public boolean startEpisode1(CommandSender by) {
        if (!ensureIdle(by)) return false;
        World astral = plugin.astralWorld();
        state = State.EP1;
        ep1Escaped.clear();
        var rnd = ThreadLocalRandom.current();
        Location spawn = astral.getSpawnLocation();
        double angle = rnd.nextDouble() * Math.PI * 2;
        int dist = plugin.getConfig().getInt("episodes.ep1.exit-distance", 250);
        ep1Start = plugin.dreams().surface(astral, spawn.getBlockX(), spawn.getBlockZ());
        // выход из Сна 0 — такой же разлом в земле, как и все разломы плагина; только на суше
        ep1Exit = null;
        for (int d = dist; d >= 40 && ep1Exit == null; d -= 30) {
            Location candidate = plugin.rifts().findLandSpot(astral,
                    spawn.getBlockX() + (int) (Math.cos(angle) * d),
                    spawn.getBlockZ() + (int) (Math.sin(angle) * d), 25, 20);
            if (candidate != null && candidate.distance(ep1Start) > 35) ep1Exit = candidate;
        }
        if (ep1Exit == null) {
            ep1Exit = plugin.dreams().surface(astral,
                    spawn.getBlockX() + (int) (Math.cos(angle) * 60),
                    spawn.getBlockZ() + (int) (Math.sin(angle) * 60));
        }
        ep1Rift = plugin.rifts().open(ep1Exit, RiftManager.Type.ASTRAL_EXIT, 0, 6);
        Bukkit.broadcast(Msgs.mm(Msgs.PREFIX
                + "<dark_purple><b>Эпизод I: Первый зов.</b></dark_purple> <gray>Коллективное засыпание — все души затягивает в Сон 0…</gray>"));
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (plugin.souls().inIntro(p)) continue; // новичок ещё сохраняет душу
            Msgs.title(p, "<dark_purple>Первый зов</dark_purple>", "<gray>Выберись из астрального леса до рассвета.</gray>");
            if (!plugin.dreams().isDreaming(p)) {
                plugin.dreams().enterDream(p, DreamManager.Cause.EPISODE, ep1Start);
            } else {
                p.teleport(ep1Start);
            }
            p.setCompassTarget(ep1Exit);
            Msgs.send(p, "<gray>Компас укажет путь к разлому-выходу. Шагни в трещину до рассвета — награда ждёт успевших.</gray>");
        }
        ep1Task = Bukkit.getScheduler().runTaskTimer(plugin, this::ep1Tick, 40L, 40L);
        return true;
    }

    private void ep1Tick() {
        if (state != State.EP1) return;
        World astral = plugin.astralWorld();
        for (Player p : astral.getPlayers()) {
            if (ep1Escaped.contains(p.getUniqueId())) continue;
            double d = p.getLocation().distance(ep1Exit);
            Msgs.action(p, "<gray>До разлома-выхода:</gray> <white>" + (int) d + " м</white>");
        }
    }

    /** Игрок шагнул в разлом-выход (зовёт RiftManager перед пробуждением). */
    public void onRiftExit(Player p, RiftManager.Rift r) {
        if (state != State.EP1 || ep1Rift == null || r != ep1Rift) return;
        if (!ep1Escaped.add(p.getUniqueId())) return;
        p.getInventory().addItem(plugin.items().astralSand(3));
        plugin.advancements().grant(p, "sand");
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.4f);
        Msgs.title(p, "<gold>Ты выбрался!</gold>", "<gray>Песок Забытых остаётся в твоей ладони…</gray>");
        Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<gold>" + p.getName() + "</gold> <gray>шагнул в разлом и выбрался из Сна 0!</gray>"));
    }

    private void cleanupEp1() {
        if (ep1Task != null) { ep1Task.cancel(); ep1Task = null; }
        if (ep1Rift != null) { plugin.rifts().close(ep1Rift, true); ep1Rift = null; }
        ep1Start = null;
        ep1Exit = null;
    }

    // ==================== Эпизод 2: Память Башни ====================

    public boolean startEpisode2(CommandSender by) {
        if (!ensureIdle(by)) return false;
        World astral = plugin.astralWorld();
        state = State.EP2;
        var cfg = plugin.getConfig();
        Location ms = plugin.mainWorld().getSpawnLocation();
        towerReal = plugin.dreams().surface(plugin.mainWorld(),
                ms.getBlockX() + cfg.getInt("episodes.ep2.tower-offset-x", 180),
                ms.getBlockZ() + cfg.getInt("episodes.ep2.tower-offset-z", -140));
        towerAstral = plugin.dreams().surface(astral, towerReal.getBlockX(), towerReal.getBlockZ());

        // Фантом башни в реальном мире — столб света
        towerParticles = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            World w = towerReal.getWorld();
            for (int y = 0; y < 24; y += 2) {
                w.spawnParticle(Particle.END_ROD, towerReal.clone().add(0, y, 0), 4, 1.2, 0.4, 1.2, 0.0);
            }
        }, 0L, 40L);

        List<String> names = cfg.getStringList("episodes.ep2.names");
        if (names.size() < 4) names = List.of("Элиара", "Ворн", "Сайрит", "Мгла");

        guide = astral.spawn(towerAstral.clone().add(0, 1, 0), Allay.class);
        guide.customName(Msgs.mm("<aqua>Проводник</aqua>"));
        guide.setCustomNameVisible(true);
        guide.setInvulnerable(true);
        guide.setPersistent(false);
        guide.setGravity(false);
        guide.setAI(false);
        guide.setSilent(true);
        guide.getPersistentDataContainer().set(plugin.npcKey, PersistentDataType.STRING, "guide");

        keepers.clear();
        var rnd = ThreadLocalRandom.current();
        for (int i = 0; i < 4; i++) {
            double ang = rnd.nextDouble() * Math.PI * 2;
            int d = rnd.nextInt(35, 70);
            Location kl = plugin.dreams().surface(astral,
                    towerAstral.getBlockX() + (int) (Math.cos(ang) * d),
                    towerAstral.getBlockZ() + (int) (Math.sin(ang) * d));
            Class<? extends Monster> cls = (i % 2 == 0) ? Stray.class : WitherSkeleton.class;
            Mob k = astral.spawn(kl, cls);
            k.customName(Msgs.mm("<yellow>Хранитель Имени</yellow>"));
            k.setCustomNameVisible(true);
            k.setPersistent(false);
            k.setRemoveWhenFarAway(false);
            AttributeInstance hp = k.getAttribute(Attribute.MAX_HEALTH);
            if (hp != null) { hp.setBaseValue(40.0); k.setHealth(40.0); }
            k.getPersistentDataContainer().set(plugin.keeperKey, PersistentDataType.STRING, names.get(i));
            keepers.add(k);
        }

        Bukkit.broadcast(Msgs.mm(Msgs.PREFIX
                + "<dark_purple><b>Эпизод II: Память Башни.</b></dark_purple> <gray>Фантом башни проступил в мире ("
                + towerReal.getBlockX() + ", " + towerReal.getBlockZ()
                + "). Во сне она цела: найдите четыре имени и верните их Проводнику.</gray>"));
        return true;
    }

    public void onGuideInteract(Player p) {
        if (state != State.EP2 || guide == null) return;
        Set<String> have = new HashSet<>();
        for (ItemStack it : p.getInventory().getContents()) {
            String n = plugin.items().nameOn(it);
            if (n != null) have.add(n);
        }
        if (have.size() >= 4) {
            for (ItemStack it : p.getInventory().getContents()) {
                if (it != null && plugin.items().nameOn(it) != null) it.setAmount(0);
            }
            p.getInventory().addItem(plugin.items().memoryFragment());
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            Msgs.title(p, "<aqua>Память возвращена</aqua>", "<gray>Башня вспомнила свои имена.</gray>");
            Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<aqua>" + p.getName()
                    + "</aqua> <gray>вернул Башне четыре имени. Фрагмент памяти восстановлен!</gray>"));
            plugin.data().set("episodes.done2", true);
            plugin.saveData();
            cleanupEp2();
            state = State.NONE;
        } else {
            String line = Msgs.pick(plugin.getConfig().getStringList("episodes.ep2.guide-lines"),
                    "Имена… верни имена.");
            Msgs.raw(p, "<aqua>Проводник:</aqua> <gray>«" + line + "»</gray>");
            Msgs.send(p, "<gray>Собрано имён: <white>" + have.size() + " / 4</white></gray>");
        }
    }

    private void cleanupEp2() {
        if (towerParticles != null) { towerParticles.cancel(); towerParticles = null; }
        if (guide != null) { guide.remove(); guide = null; }
        for (Mob k : keepers) if (k.isValid()) k.remove();
        keepers.clear();
        towerReal = null;
        towerAstral = null;
    }

    // ==================== Эпизод 3: Астральный Шрам ====================

    public boolean startEpisode3(CommandSender by) {
        if (!ensureIdle(by)) return false;
        state = State.EP3;
        riftTickCounter = 0;
        var rnd = ThreadLocalRandom.current();
        Location ms = plugin.mainWorld().getSpawnLocation();
        int dist = plugin.getConfig().getInt("episodes.ep3.rift-distance", 150);
        // Шрам вскрывается только на суше — перебираем направления
        rift = null;
        for (int attempt = 0; attempt < 8 && rift == null; attempt++) {
            double ang = rnd.nextDouble() * Math.PI * 2;
            rift = plugin.rifts().findLandSpot(plugin.mainWorld(),
                    ms.getBlockX() + (int) (Math.cos(ang) * dist),
                    ms.getBlockZ() + (int) (Math.sin(ang) * dist), 45, 25);
        }
        if (rift == null) {
            state = State.NONE;
            Msgs.send(by, "<red>Не нашлось суши для Шрама рядом со спауном — попробуйте ещё раз.</red>");
            return false;
        }
        int half = plugin.getConfig().getInt("episodes.ep3.rift-half", 12); // большой разлом
        scar = plugin.rifts().open(rift, RiftManager.Type.SCAR, 0, half);
        int total = plugin.rifts().totalEmbers(scar);
        Bukkit.broadcast(Msgs.mm(Msgs.PREFIX
                + "<dark_purple><b>Эпизод III: Астральный Шрам.</b></dark_purple> <gray>Огромная трещина пробилась в явь ("
                + rift.getBlockX() + ", " + rift.getBlockZ() + "). Астрал сочится днём! В ней <white>" + total
                + "</white> незакрытых ран — полностью запечатайте их астральным песком (ПКМ у разлома), чтобы стянуть Шрам.</gray>"));
        for (Player p : Bukkit.getOnlinePlayers()) p.setCompassTarget(rift);
        riftTask = Bukkit.getScheduler().runTaskTimer(plugin, this::riftTick, 0L, 20L);
        return true;
    }

    private void riftTick() {
        if (state != State.EP3 || rift == null) return;
        World w = rift.getWorld();
        // партиклы и звук разлома ведёт RiftManager; здесь — только вылазки из него
        riftTickCounter++;
        if (riftTickCounter % 30 == 0) {
            long near = w.getNearbyEntities(rift, 24, 16, 24).stream()
                    .filter(en -> en.getPersistentDataContainer().has(plugin.mobKey, PersistentDataType.STRING))
                    .count();
            if (near < 5) {
                Location at = plugin.rifts().findLandSpot(w, rift.getBlockX(), rift.getBlockZ(), 8, 10);
                if (at == null) at = rift.clone();
                plugin.mobs().spawnRiftMob(at); // из Шрама выходят только обитатели астрала
            }
        }
    }

    /** ПКМ с астральным песком возле трещины. Вызывается из Listeners. */
    public void onRiftUse(Player p, ItemStack inHand) {
        if (state != State.EP3 || scar == null) return;
        if (!p.getWorld().getUID().equals(rift.getWorld().getUID())) return;
        String id = plugin.items().id(inHand);
        if (id == null || (!id.equals(Items.ASTRAL_SAND) && !id.equals(Items.SAND_OF_FORGOTTEN))) return;
        if (!plugin.rifts().sealNearest(scar, p.getLocation(), 8)) return; // рядом нет ран — песок цел
        inHand.setAmount(inHand.getAmount() - 1);
        int total = plugin.rifts().totalEmbers(scar);
        int remaining = plugin.rifts().remainingEmbers(scar);
        if (remaining <= 0) {
            Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<gold>" + p.getName()
                    + "</gold> <gray>полностью запечатал Астральный Шрам! Он больше не исчезнет — теперь это</gray> "
                    + "<light_purple>Врата в астрал</light_purple><gray>.</gray>"));
            p.getInventory().addItem(plugin.items().memoryFragment());
            p.addPotionEffect(new PotionEffect(PotionEffectType.LUCK, 20 * 600, 0, false, true));
            plugin.data().set("episodes.done3", true);
            plugin.saveData();
            plugin.rifts().convertToGate(scar);
            if (riftTask != null) { riftTask.cancel(); riftTask = null; }
            scar = null;
            rift = null;
            state = State.NONE;
        } else {
            Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<gray>Шрам стягивается… <white>("
                    + (total - remaining) + " / " + total + ")</white></gray>"));
        }
    }

    private void cleanupEp3() {
        if (riftTask != null) { riftTask.cancel(); riftTask = null; }
        if (scar != null) { plugin.rifts().close(scar, true); scar = null; } // рельеф срастается (эпизод прерван)
        rift = null;
    }

    // ==================== Финал: Возвращение Хранителя ====================

    public boolean startFinal(CommandSender by) {
        if (!ensureIdle(by)) return false;
        boolean d1 = plugin.data().getBoolean("episodes.done1", false);
        boolean d2 = plugin.data().getBoolean("episodes.done2", false);
        boolean d3 = plugin.data().getBoolean("episodes.done3", false);
        if (!(d1 && d2 && d3)) {
            String missing = (d1 ? "" : "I ") + (d2 ? "" : "II ") + (d3 ? "" : "III");
            Msgs.send(by, "<red>Изгнать Астрала можно, лишь пройдя все эпизоды.</red> <gray>Не пройдены: <white>"
                    + missing.trim() + "</white></gray>");
            return false;
        }
        state = State.FINAL_WAIT;
        Bukkit.broadcast(Msgs.mm(Msgs.PREFIX
                + "<dark_red><b>Финал: Изгнание Астрала.</b></dark_red> <gray>Пожиратель душ ждёт в следующем сне. "
                + "Войдите в сон все вместе — и покончите с ним навсегда.</gray>"));
        for (Player p : Bukkit.getOnlinePlayers()) {
            Msgs.title(p, "<dark_red>Астрал ждёт во сне</dark_red>", "<gray>Изгоните его — или он будет пожирать души вечно.</gray>");
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 0.6f);
        }
        return true;
    }

    private void spawnBoss() {
        World astral = plugin.astralWorld();
        if (astral == null || state != State.FINAL_WAIT) return;
        state = State.FINAL_FIGHT;
        thresholds.clear();
        Location center = arena();
        Location at = plugin.dreams().surface(astral, center.getBlockX() + 6, center.getBlockZ() + 6);

        boss = plugin.mobs().spawnAstralBoss(at, plugin.getConfig().getDouble("final.boss-health", 300.0), 2.0);
        setAttr(boss, Attribute.MOVEMENT_SPEED, 0.34);

        bossBar = BossBar.bossBar(Msgs.mm("<dark_red>Астрал</dark_red>"), 1f,
                BossBar.Color.RED, BossBar.Overlay.NOTCHED_10);
        for (Player p : astral.getPlayers()) {
            p.showBossBar(bossBar);
            Msgs.title(p, "<dark_red>Астрал</dark_red>", "<gray>«Вы пришли отдать души сами?»</gray>");
        }
        astral.spawnParticle(Particle.SOUL_FIRE_FLAME, at.clone().add(0, 1, 0), 60, 1, 2, 1, 0.05);
        bossTask = Bukkit.getScheduler().runTaskTimer(plugin, this::bossTick, 100L, 300L);
    }

    private void setAttr(Mob mob, Attribute attr, double value) {
        AttributeInstance inst = mob.getAttribute(attr);
        if (inst != null) inst.setBaseValue(value);
    }

    private void bossTick() {
        if (state != State.FINAL_FIGHT || boss == null || boss.isDead()) return;
        updateBossBar();
        List<String> quotes = plugin.getConfig().getStringList("final.quotes");
        if (!quotes.isEmpty()) {
            String q = quotes.get(ThreadLocalRandom.current().nextInt(quotes.size()));
            for (Player p : plugin.astralWorld().getPlayers()) {
                Msgs.raw(p, "<dark_red>Астрал:</dark_red> <gray>«" + q + "»</gray>");
            }
        }
    }

    /** Вызывается через тик после удара по боссу. */
    public void onBossDamaged() {
        if (state != State.FINAL_FIGHT || boss == null || boss.isDead()) return;
        updateBossBar();
        AttributeInstance inst = boss.getAttribute(Attribute.MAX_HEALTH);
        double max = inst != null ? inst.getValue() : 300.0;
        double frac = boss.getHealth() / max;
        if (frac <= 0.75 && thresholds.add(75)) {
            phase("Тысячу лет я ел воспоминания. Ваши души вкуснее!", 2);
        }
        if (frac <= 0.5 && thresholds.add(50)) {
            phase("Я — голод этого сна. Меня не убить!", 3);
            boss.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, PotionEffect.INFINITE_DURATION, 1, true, false));
        }
        if (frac <= 0.25 && thresholds.add(25)) {
            phase("Отдайте души — и спите вечно!", 0);
            boss.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, PotionEffect.INFINITE_DURATION, 0, true, false));
        }
    }

    private void phase(String quote, int phantoms) {
        World astral = plugin.astralWorld();
        for (Player p : astral.getPlayers()) {
            Msgs.raw(p, "<dark_red>Астрал:</dark_red> <gray>«" + quote + "»</gray>");
            p.playSound(p.getLocation(), Sound.ENTITY_WITHER_HURT, 0.8f, 0.5f);
        }
        for (int i = 0; i < phantoms; i++) {
            Phantom ph = astral.spawn(boss.getLocation().clone().add(0, 12, 0), Phantom.class);
            ph.customName(Msgs.mm("<dark_purple>Кошмар Астрала</dark_purple>"));
            ph.setCustomNameVisible(true);
            ph.setSize(3);
            ph.setPersistent(false);
            ph.getPersistentDataContainer().set(plugin.mobKey, PersistentDataType.STRING, "nightmare");
        }
    }

    private void updateBossBar() {
        if (bossBar == null || boss == null) return;
        AttributeInstance inst = boss.getAttribute(Attribute.MAX_HEALTH);
        double max = inst != null ? inst.getValue() : 300.0;
        float frac = (float) Math.max(0.0, Math.min(1.0, boss.getHealth() / max));
        bossBar.progress(frac);
    }

    public void onEntityDeath(EntityDeathEvent e) {
        String keeperName = e.getEntity().getPersistentDataContainer().get(plugin.keeperKey, PersistentDataType.STRING);
        if (keeperName != null) {
            e.getDrops().add(plugin.items().namePaper(keeperName));
            Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<yellow>Хранитель Имени пал. Имя «" + keeperName + "» свободно.</yellow>"));
            return;
        }
        if (boss != null && e.getEntity().getUniqueId().equals(boss.getUniqueId())) {
            onBossDeath(e.getEntity().getKiller());
        }
    }

    private void onBossDeath(Player killer) {
        state = State.NONE;
        if (bossTask != null) { bossTask.cancel(); bossTask = null; }
        World astral = plugin.astralWorld();
        Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<gold><b>АСТРАЛ УНИЧТОЖЕН"
                + (killer != null ? " — последний удар нанёс " + killer.getName() : "") + "!</b></gold> "
                + "<gray>Мир снов чист, души в Храме — в безопасности навсегда. Спать теперь можно как обычно. "
                + "Врата запечатанного Шрама (Эпизод III) теперь ведут на Плато Реальности — очищенный мир снов.</gray>"));
        plugin.data().set("episodes.final-done", true);
        plugin.data().set("plateau-unlocked", true);
        List<String> titled = new ArrayList<>(plugin.data().getStringList("titled"));
        if (astral != null) {
            for (Player p : astral.getPlayers()) {
                if (bossBar != null) p.hideBossBar(bossBar);
                if (!titled.contains(p.getUniqueId().toString())) titled.add(p.getUniqueId().toString());
                applyTitle(p);
                plugin.advancements().grant(p, "final");
                Msgs.title(p, "<gold>Пробуждённый</gold>", "<yellow>Титул получен. Плато Реальности открыто.</yellow>");
                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            }
        }
        plugin.data().set("titled", titled);
        plugin.saveData();
        ensurePlateauBuilt();
        bossBar = null;
        boss = null;
        Bukkit.getScheduler().runTaskLater(plugin,
                () -> plugin.dreams().wakeAll(DreamManager.WakeReason.VICTORY), 200L);
    }

    // ==================== Плато Реальности ====================

    public boolean plateauUnlocked() {
        return plugin.data().getBoolean("plateau-unlocked", false);
    }

    public boolean isTitled(UUID id) {
        return plugin.data().getStringList("titled").contains(id.toString());
    }

    public void applyTitle(Player p) {
        p.playerListName(Component.text(p.getName()).append(Msgs.mm(" <gold>✦</gold>")));
    }

    public Location plateauLocation() {
        World astral = plugin.astralWorld();
        if (astral == null) return null;
        var c = plugin.getConfig();
        return new Location(astral, c.getInt("plateau.x", 0) + 0.5, c.getInt("plateau.y", 220), c.getInt("plateau.z", 0) + 0.5);
    }

    public void ensurePlateauBuilt() {
        if (plugin.data().getBoolean("plateau-built", false)) return;
        Location c = plateauLocation();
        if (c == null) return;
        World w = c.getWorld();
        int cx = c.getBlockX(), cy = c.getBlockY(), cz = c.getBlockZ();
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                w.getBlockAt(cx + dx, cy - 1, cz + dz).setType(Material.SMOOTH_QUARTZ);
                for (int dy = 0; dy <= 3; dy++) {
                    w.getBlockAt(cx + dx, cy + dy, cz + dz).setType(Material.AIR);
                }
            }
        }
        for (int[] corner : new int[][]{{-6, -6}, {-6, 6}, {6, -6}, {6, 6}}) {
            w.getBlockAt(cx + corner[0], cy - 1, cz + corner[1]).setType(Material.SEA_LANTERN);
        }
        w.getBlockAt(cx, cy - 1, cz).setType(Material.LODESTONE);
        plugin.data().set("plateau-built", true);
        plugin.saveData();
    }

    // ==================== Служебное ====================

    public void onDawn() {
        switch (state) {
            case EP1 -> {
                Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<dark_purple>Эпизод I завершён.</dark_purple> <gray>Из Сна 0 выбрались: <white>"
                        + ep1Escaped.size() + "</white>. Песок Забытых — у спасшихся.</gray>"));
                plugin.data().set("episodes.done1", true);
                plugin.saveData();
                cleanupEp1();
                state = State.NONE;
            }
            case FINAL_FIGHT -> {
                Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<dark_red>Астрал ускользнул с рассветом. Он ждёт вас в следующем сне…</dark_red>"));
                removeBoss();
                state = State.FINAL_WAIT;
            }
            default -> {}
        }
    }

    private void removeBoss() {
        if (bossTask != null) { bossTask.cancel(); bossTask = null; }
        if (bossBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(bossBar);
            bossBar = null;
        }
        if (boss != null) {
            if (boss.isValid()) boss.remove();
            boss = null;
        }
        thresholds.clear();
    }

    public void stopCurrent(CommandSender by) {
        switch (state) {
            case EP1 -> cleanupEp1();
            case EP2 -> cleanupEp2();
            case EP3 -> cleanupEp3();
            case FINAL_WAIT, FINAL_FIGHT -> removeBoss();
            default -> {}
        }
        state = State.NONE;
        Msgs.send(by, "<gray>Текущий эпизод остановлен.</gray>");
    }

    public void shutdown() {
        cleanupEp1();
        cleanupEp2();
        cleanupEp3();
        removeBoss();
        state = State.NONE;
    }

    public String statusLine() {
        String ep = switch (state) {
            case NONE -> "нет активного эпизода";
            case EP1 -> "Эпизод I: Первый зов";
            case EP2 -> "Эпизод II: Память Башни";
            case EP3 -> "Эпизод III: Астральный Шрам";
            case FINAL_WAIT -> "Финал: Астрал ждёт в следующем сне";
            case FINAL_FIGHT -> "Финал: идёт бой с Астралом";
        };
        return ep + " | пройдено: "
                + (plugin.data().getBoolean("episodes.done1", false) ? "I " : "")
                + (plugin.data().getBoolean("episodes.done2", false) ? "II " : "")
                + (plugin.data().getBoolean("episodes.done3", false) ? "III " : "")
                + (plugin.data().getBoolean("episodes.final-done", false) ? "Финал" : "");
    }
}
