package org.gocraft.astralshard;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import io.papermc.paper.event.player.PlayerDeepSleepEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Player;
import org.bukkit.entity.Shulker;
import org.bukkit.entity.Warden;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import io.papermc.paper.event.entity.WardenAngerChangeEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.GenericGameEvent;
import org.bukkit.event.world.PortalCreateEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.event.player.PlayerBedEnterEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class Listeners implements Listener {

    private final AstralShard plugin;
    private final Set<UUID> diedInDream = new HashSet<>();

    public Listeners(AstralShard plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onBedEnter(PlayerBedEnterEvent e) {
        if (plugin.events().isSleeplessActive()) {
            e.setCancelled(true);
            Msgs.send(e.getPlayer(), "<red>Сон не приходит… Эта ночь принадлежит теням.</red>");
            return;
        }
        if (plugin.inAstral(e.getPlayer())) {
            e.setCancelled(true);
            Msgs.send(e.getPlayer(), "<gray>Во сне нельзя уснуть глубже.</gray>");
        }
    }

    @EventHandler
    public void onDeepSleep(PlayerDeepSleepEvent e) {
        if (!plugin.getConfig().getBoolean("astral.enter-on-sleep", true)) return;
        // Астрал уничтожен: сон снова просто скипает ночь, как в ванили —
        // единственный путь в очищенный сон (Плато) теперь Врата
        if (plugin.data().getBoolean("episodes.final-done", false)) return;
        Player p = e.getPlayer();
        if (plugin.inAstral(p)) return;
        e.setCancelled(true);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline() && !plugin.inAstral(p)) {
                plugin.dreams().enterDream(p, DreamManager.Cause.BED, null);
            }
        });
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (!plugin.inAstral(p)) return;
        diedInDream.add(p.getUniqueId());
        // смерть обнуляет злость Стражей на игрока — агр не должен переживать смерть
        for (Warden w : p.getWorld().getEntitiesByClass(Warden.class)) {
            if (!w.getPersistentDataContainer().has(plugin.bossKey, PersistentDataType.STRING)) w.clearAnger(p);
        }
        if (plugin.getConfig().getBoolean("astral.keep-inventory-on-dream-death", true)) {
            e.setKeepInventory(true);
            e.getDrops().clear();
            e.setKeepLevel(true);
            e.setDroppedExp(0);
        }
        e.deathMessage(null);
        Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<gray>" + p.getName() + " умер во сне — и проснулся.</gray>"));
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        if (!plugin.souls().hasUrn(p.getUniqueId())) {
            // душа не сохранена — возвращаем в Храм Душ
            diedInDream.remove(p.getUniqueId());
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline() && !plugin.souls().hasUrn(p.getUniqueId())) plugin.souls().beginIntro(p);
            }, 5L);
            return;
        }
        if (!diedInDream.remove(p.getUniqueId())) return;
        Location ret = plugin.dreams().getReturnLocation(p.getUniqueId());
        if (ret != null) e.setRespawnLocation(ret);
        plugin.dreams().clearReturnLocation(p.getUniqueId());
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) plugin.dreams().afterWake(p, DreamManager.WakeReason.DEATH);
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (plugin.episodes().isTitled(p.getUniqueId())) plugin.episodes().applyTitle(p);
        if (plugin.siege().active()) plugin.siege().showBar(p);
        if (!plugin.souls().hasUrn(p.getUniqueId())) {
            // душа ещё не сохранена — пробуждение в Храме Душ
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline() && !plugin.souls().hasUrn(p.getUniqueId())) plugin.souls().beginIntro(p);
            }, 20L);
            return;
        }
        if (plugin.inAstral(p)) {
            if (!plugin.dreams().hasReturnLocation(p.getUniqueId())) {
                // страховка: игрок в астрале без точки возврата — будим на спаун
                plugin.dreams().wake(p, DreamManager.WakeReason.ADMIN);
            } else {
                Msgs.send(p, "<gray>Ты всё ещё во сне. <white>/wake</white> — проснуться.</gray>");
            }
        }
    }

    /** Взял Урну Души в руку — двигает пошаговое интро дальше. */
    @EventHandler
    public void onHeldItem(PlayerItemHeldEvent e) {
        ItemStack next = e.getPlayer().getInventory().getItem(e.getNewSlot());
        plugin.souls().onHeldChange(e.getPlayer(), next);
    }

    /** Установка Урны Души в Храме. */
    @EventHandler
    public void onBlockPlace(BlockPlaceEvent e) {
        ItemStack it = e.getItemInHand();
        if (!Items.SOUL_URN.equals(plugin.items().id(it))) return;
        Player p = e.getPlayer();
        java.util.UUID owner = plugin.items().urnOwner(it);
        if (owner == null || !owner.equals(p.getUniqueId())) {
            e.setCancelled(true);
            Msgs.send(p, "<red>Эта урна хранит чужую душу — её нельзя ставить.</red>");
            return;
        }
        if (plugin.souls().hasUrn(owner)) {
            e.setCancelled(true);
            Msgs.send(p, "<gray>Твоя душа уже хранится в Храме.</gray>");
            return;
        }
        if (!plugin.souls().isInsideTemple(e.getBlockPlaced().getLocation())) {
            e.setCancelled(true);
            Msgs.send(p, "<red>Урну Души можно поставить только в Парящем Храме Святилища.</red> <gray>Вернись в белый зал.</gray>");
            return;
        }
        plugin.souls().bindUrn(p, e.getBlockPlaced());
    }

    /** Урны Душ неприкосновенны — пожрать душу может только Астрал. */
    @EventHandler
    public void onUrnBreak(BlockBreakEvent e) {
        if (e.getBlock().getType() != Material.DECORATED_POT) return;
        if (plugin.souls().isBoundUrn(e.getBlock())) {
            e.setCancelled(true);
            Msgs.send(e.getPlayer(), "<red>Урны Душ неприкосновенны. Только Астрал может пожрать душу.</red>");
        }
    }

    @EventHandler
    public void onUrnChange(EntityChangeBlockEvent e) {
        if (e.getBlock().getType() == Material.DECORATED_POT && plugin.souls().isBoundUrn(e.getBlock())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onEntityExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> b.getType() == Material.DECORATED_POT && plugin.souls().isBoundUrn(b));
    }

    @EventHandler
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> b.getType() == Material.DECORATED_POT && plugin.souls().isBoundUrn(b));
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent e) {
        plugin.mobs().handleDeath(e);
        plugin.siege().onEntityDeath(e);
        plugin.episodes().onEntityDeath(e);
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent e) {
        // Касание Стража смертельно — броня не спасает (Астрал-босс бьёт обычно)
        if (e.getDamager() instanceof Warden && e.getEntity() instanceof Player victim && plugin.inAstral(victim)
                && !e.getDamager().getPersistentDataContainer().has(plugin.bossKey, PersistentDataType.STRING)) {
            e.setDamage(10000.0);
        }
        plugin.mobs().handleHit(e);
        if (e.getEntity().getPersistentDataContainer().has(plugin.bossKey, PersistentDataType.STRING)) {
            Bukkit.getScheduler().runTask(plugin, () -> plugin.episodes().onBossDamaged());
        }
    }

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getRightClicked().getPersistentDataContainer().has(plugin.npcKey, PersistentDataType.STRING)) {
            e.setCancelled(true);
            plugin.episodes().onGuideInteract(e.getPlayer());
        }
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        String id = plugin.items().id(e.getItem().getItemStack());
        if (Items.ASTRAL_SAND.equals(id) || Items.SAND_OF_FORGOTTEN.equals(id)) {
            plugin.advancements().grant(p, "sand");
        }
    }

    /**
     * Последний рубеж против атрибутики энда: файт энда спавнит дракона и кристаллы
     * напрямую (level.addFreshEntity), минуя CreatureSpawnEvent — это событие ловит
     * ЛЮБОЕ добавление сущности в мир и не отменяемо, поэтому сущность сносится
     * мгновенно, а не через отмену спавна.
     */
    @EventHandler
    public void onEntityAddToWorld(EntityAddToWorldEvent e) {
        if (!plugin.inAstral(e.getEntity())) return;
        if (!(e.getEntity() instanceof EnderDragon) && !(e.getEntity() instanceof EnderCrystal)) return;
        e.getEntity().remove();
        // портал/боссбар файта могут появиться тем же тиком — подчищаем следом
        Bukkit.getScheduler().runTask(plugin, plugin::enforceCleanEnd);
    }

    /**
     * Ни один портал — включая обсидиановую площадку прибытия в энд (END_PLATFORM,
     * ставится ванилью на фиксированных координатах в обход генератора чанков) —
     * не должен появляться в мире снов. Из него нет выхода: только Врата (RiftManager).
     */
    @EventHandler
    public void onPortalCreate(PortalCreateEvent e) {
        World a = plugin.astralWorld();
        if (a != null && e.getWorld().getUID().equals(a.getUID())) e.setCancelled(true);
    }

    /** Файт энда лениво инициализируется при полной загрузке измерения — подчищаем и здесь. */
    @EventHandler
    public void onWorldLoad(WorldLoadEvent e) {
        if (plugin.astralWorld() != null && e.getWorld().getUID().equals(plugin.astralWorld().getUID())) {
            plugin.enforceCleanEnd();
        }
    }

    /**
     * В астрале естественно не спавнится никто, кроме созданий сна (наши CUSTOM-спавны),
     * шалкеров городов энда и яиц. Дракону в этом сне не место вовсе.
     * Все, кто вошёл в сон, получают призрачный контур — свечение как от спектральной стрелы.
     */
    @EventHandler
    public void onCreatureSpawn(CreatureSpawnEvent e) {
        if (!plugin.inAstral(e.getEntity())) return;
        if (e.getEntity() instanceof EnderDragon) {
            e.setCancelled(true);
            return;
        }
        boolean allowed = switch (e.getSpawnReason()) {
            case CUSTOM, COMMAND, SPAWNER_EGG, DISPENSE_EGG -> true;
            default -> e.getEntity() instanceof Shulker; // жители городов энда
        };
        if (!allowed) {
            e.setCancelled(true);
            return;
        }
        e.getEntity().addPotionEffect(new PotionEffect(PotionEffectType.GLOWING,
                PotionEffect.INFINITE_DURATION, 0, true, false));
    }

    /** Страж слеп: целей у него не бывает вовсе. Астрал-босс — зрячий. */
    @EventHandler
    public void onWardenTarget(EntityTargetEvent e) {
        if (!(e.getEntity() instanceof Warden) || !plugin.inAstral(e.getEntity())) return;
        if (e.getEntity().getPersistentDataContainer().has(plugin.bossKey, PersistentDataType.STRING)) return;
        e.setCancelled(true);
    }

    /**
     * Фикс: Страж не копит злость вовсе — раньше агр переживал смерть игрока,
     * и при возвращении в астрал Страж всё ещё «помнил» его.
     */
    @EventHandler
    public void onWardenAnger(WardenAngerChangeEvent e) {
        if (!plugin.inAstral(e.getEntity())) return;
        if (e.getEntity().getPersistentDataContainer().has(plugin.bossKey, PersistentDataType.STRING)) return;
        e.setCancelled(true);
    }

    /** Страж глух и бесчувственен: игровые вибрации в астрале не существуют. */
    @EventHandler
    public void onGameEvent(GenericGameEvent e) {
        World astral = plugin.astralWorld();
        if (astral != null && e.getWorld().getUID().equals(astral.getUID())) e.setCancelled(true);
    }

    /** Наполнение лут-сундуков данжей при первой генерации чанка. */
    @EventHandler
    public void onChunkLoad(ChunkLoadEvent e) {
        plugin.loot().onChunkLoad(e);
    }

    /** Из сна нет порталов — ни выхода, ни врат. */
    @EventHandler
    public void onPlayerPortal(PlayerPortalEvent e) {
        if (plugin.inAstral(e.getPlayer())) {
            e.setCancelled(true);
            Msgs.send(e.getPlayer(), "<gray>Порталы во сне никуда не ведут. Проснуться: <white>/wake</white></gray>");
        }
    }

    @EventHandler
    public void onEntityPortal(EntityPortalEvent e) {
        if (plugin.inAstral(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack it = e.getPlayer().getInventory().getItemInMainHand();
        if (it.getType() == Material.AIR) return;
        plugin.episodes().onRiftUse(e.getPlayer(), it);
    }
}
