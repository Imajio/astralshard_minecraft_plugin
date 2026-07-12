package org.gocraft.astralshard;

import io.papermc.paper.ban.BanListType;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Храм Душ — Храм Памяти и его крипта, хранилище урн с душами игроков.
 * Первый вход на сервер: игрок просыпается в Храме, получает Урну Души,
 * ставит её (привязка) и лишь затем просыпается в яви. Если Астрал доберётся
 * до Храма и съест душу — её владелец становится бесплотным (бан — окончательная смерть).
 */
public final class SoulTemple {

    private final AstralShard plugin;
    /** Шаг пошаговой инструкции интро на игрока: 0 — взять урну, 1 — поставить её. */
    private final Map<UUID, Integer> introStep = new HashMap<>();

    public SoulTemple(AstralShard plugin) {
        this.plugin = plugin;
    }

    // ---------- Состояние ----------

    public boolean hasUrn(UUID id) {
        return plugin.data().contains("souls." + id + ".urn");
    }

    /** Игрок в «интро»: ещё не сохранил душу и находится в мире снов. */
    public boolean inIntro(Player p) {
        return plugin.inAstral(p) && !hasUrn(p.getUniqueId());
    }

    public int urnCount() {
        ConfigurationSection s = plugin.data().getConfigurationSection("souls");
        return s == null ? 0 : s.getKeys(false).size();
    }

    public Location templeCenter() {
        World a = plugin.astralWorld();
        return a == null ? null
                : new Location(a, AstralStructures.SANCTUM_TEMPLE_X + 0.5,
                        AstralStructures.SANCTUM_TEMPLE_Y + 1.0, AstralStructures.SANCTUM_TEMPLE_Z + 0.5);
    }

    /** Точка пробуждения новичка — зал урн Парящего Храма. */
    public Location introSpawn() {
        World a = plugin.astralWorld();
        return a == null ? null
                : new Location(a, AstralStructures.SANCTUM_TEMPLE_X - 4.5,
                        AstralStructures.SANCTUM_TEMPLE_Y + 1.0, AstralStructures.SANCTUM_TEMPLE_Z + 0.5, -90f, 0f);
    }

    public boolean isInsideTemple(Location l) {
        World a = plugin.astralWorld();
        if (a == null || !l.getWorld().getUID().equals(a.getUID())) return false;
        double dx = l.getX() - AstralStructures.SANCTUM_TEMPLE_X;
        double dz = l.getZ() - AstralStructures.SANCTUM_TEMPLE_Z;
        return dx * dx + dz * dz <= 20.0 * 20.0
                && l.getY() >= AstralStructures.SANCTUM_TEMPLE_Y - 10
                && l.getY() <= AstralStructures.SANCTUM_TEMPLE_Y + 25;
    }

    // ---------- Интро первого входа: строго пошаговые инструкции ----------
    //  Шаг 0 (взять урну) -> игрок берёт урну в руку -> Шаг 1 (поставить урну)
    //  -> игрок ставит урну -> bindUrn() шлёт подтверждение и будит в яви.
    //  Следующая инструкция уходит только после выполнения предыдущей — не по таймеру.

    /** Пробуждение в Храме Душ. Инструкции идут по очереди, а не все разом. */
    public void beginIntro(Player p) {
        Location spawn = introSpawn();
        if (spawn == null) return;
        p.teleport(spawn);
        p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 20 * 3600, 0, true, false));
        giveUrnIfMissing(p);
        introStep.put(p.getUniqueId(), 0);
        Msgs.title(p, "<dark_purple>Храм Душ</dark_purple>", "<gray>Парящее святилище. Астрал уже ищет тебя…</gray>");
        Bukkit.getScheduler().runTaskLater(plugin, () -> sendStep(p, 0), 40L);
    }

    /** Шлёт инструкцию текущего шага — только если игрок всё ещё на нём. */
    private void sendStep(Player p, int step) {
        if (!p.isOnline() || hasUrn(p.getUniqueId())) return;
        if (introStep.getOrDefault(p.getUniqueId(), -1) != step) return; // шаг уже пройден
        switch (step) {
            case 0 -> {
                Msgs.send(p, "<gray>Ты — пробуждённая душа из осколка погибшего мира. Ты в «Святилище» — храме, парящем над Пустошью. Прежде чем жить в яви, душу нужно сохранить.</gray>");
                Msgs.send(p, "<white>Шаг 1.</white> <gray>В твоём инвентаре — <light_purple>Урна Души</light_purple>. Возьми её в руку.</gray>");
            }
            case 1 -> {
                Msgs.send(p, "<white>Шаг 2.</white> <gray>Теперь поставь урну (<white>ПКМ</white>) в любом месте зала Храма — рядом с пьедесталом или у стен.</gray>");
                Msgs.send(p, "<dark_red>Помни:</dark_red> <gray>если Астрал доберётся до Храма и съест твою душу — ты умрёшь <dark_red>окончательно</dark_red>. Защищай Храм.</gray>");
            }
        }
    }

    /** Игрок взял Урну Души в руку — продвигает интро с шага 0 на шаг 1. */
    public void onHeldChange(Player p, ItemStack held) {
        if (!inIntro(p)) return;
        if (introStep.getOrDefault(p.getUniqueId(), -1) != 0) return;
        if (!Items.SOUL_URN.equals(plugin.items().id(held))) return;
        introStep.put(p.getUniqueId(), 1);
        sendStep(p, 1);
    }

    public void giveUrnIfMissing(Player p) {
        for (var it : p.getInventory().getContents()) {
            if (Items.SOUL_URN.equals(plugin.items().id(it))) return;
        }
        p.getInventory().addItem(plugin.items().soulUrn(p));
    }

    /** Новичок ушёл из Храма, не поставив урну, — сон возвращает его и напоминает текущий шаг. */
    public void returnToTemple(Player p) {
        Location spawn = introSpawn();
        if (spawn == null) return;
        p.teleport(spawn);
        giveUrnIfMissing(p);
        Msgs.send(p, "<gray>Сон не отпустит тебя, пока душа не в урне.</gray>");
        sendStep(p, introStep.getOrDefault(p.getUniqueId(), 0));
    }

    // ---------- Привязка урны ----------

    public void bindUrn(Player p, Block block) {
        String key = "souls." + p.getUniqueId();
        plugin.data().set(key + ".urn", block.getX() + ";" + block.getY() + ";" + block.getZ());
        plugin.data().set(key + ".name", p.getName());
        plugin.saveData();
        introStep.remove(p.getUniqueId());
        World w = block.getWorld();
        w.spawnParticle(Particle.SOUL, block.getLocation().add(0.5, 0.8, 0.5), 30, 0.3, 0.4, 0.3, 0.02);
        w.playSound(block.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_SET_SPAWN, 1f, 0.7f);
        Msgs.title(p, "<light_purple>Душа сохранена</light_purple>", "<gray>Урна привязана к тебе.</gray>");
        Msgs.send(p, "<green>✔ Урна установлена.</green> <gray>Твоя душа теперь хранится в Храме Душ.</gray>");
        Msgs.send(p, "<gray>Когда Астрал пойдёт за душами — вернись в сон и защити Храм.</gray>");
        Bukkit.getScheduler().runTaskLater(plugin, () -> wakeToReality(p), 90L);
    }

    private void wakeToReality(Player p) {
        if (!p.isOnline() || !plugin.inAstral(p)) return;
        plugin.dreams().clearDreamEffects(p);
        p.teleport(plugin.mainWorld().getSpawnLocation());
        Msgs.title(p, "<gold>Ты просыпаешься в яви</gold>", "<gray>Твоё выживание начинается.</gray>");
        Msgs.send(p, "<gray>Сон в кровати или <white>/dreamworld</white> вернёт тебя в астрал. <white>/astral help</white> — подсказки.</gray>");
        Msgs.send(p, "<dark_red>Астрал идёт за душами. Будь готов вернуться и встать на защиту Храма.</dark_red>");
    }

    // ---------- Урны: защита и поедание ----------

    /** Привязана ли эта урна к чьей-то душе. */
    public boolean isBoundUrn(Block b) {
        World a = plugin.astralWorld();
        if (a == null || !b.getWorld().getUID().equals(a.getUID())) return false;
        String pos = b.getX() + ";" + b.getY() + ";" + b.getZ();
        ConfigurationSection s = plugin.data().getConfigurationSection("souls");
        if (s == null) return false;
        for (String key : s.getKeys(false)) {
            if (pos.equals(plugin.data().getString("souls." + key + ".urn"))) return true;
        }
        return false;
    }

    /** Астрал пожирает случайную душу из Храма. false — душ нет. */
    public boolean eatRandomSoul() {
        ConfigurationSection s = plugin.data().getConfigurationSection("souls");
        if (s == null || s.getKeys(false).isEmpty()) return false;
        List<String> keys = new ArrayList<>(s.getKeys(false));
        String key = keys.get(ThreadLocalRandom.current().nextInt(keys.size()));
        String urn = plugin.data().getString("souls." + key + ".urn");
        String name = plugin.data().getString("souls." + key + ".name", "???");
        plugin.data().set("souls." + key, null);
        plugin.saveData();

        World a = plugin.astralWorld();
        if (a != null && urn != null) {
            String[] parts = urn.split(";");
            Block b = a.getBlockAt(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
            b.setType(Material.AIR);
            a.spawnParticle(Particle.SCULK_SOUL, b.getLocation().add(0.5, 0.5, 0.5), 80, 0.5, 0.8, 0.5, 0.1);
            a.playSound(b.getLocation(), Sound.ENTITY_WARDEN_SONIC_BOOM, 1f, 0.4f);
        }
        try {
            condemn(UUID.fromString(key), name);
        } catch (IllegalArgumentException ignored) {
        }
        return true;
    }

    /** Бесплотность: владелец съеденной души окончательно мёртв. */
    private void condemn(UUID id, String name) {
        Bukkit.broadcast(Msgs.mm(Msgs.PREFIX + "<dark_red><b>Астрал сожрал душу " + name + ".</b></dark_red> <gray>"
                + name + " стал бесплотным — его больше нет среди живых.</gray>"));
        boolean ban = plugin.getConfig().getBoolean("souls.ban-on-eaten", true);
        String reason = "☠ Астрал поглотил твою душу. Ты окончательно мёртв.";
        Player online = Bukkit.getPlayer(id);
        if (online != null) {
            Msgs.title(online, "<dark_red>Твоя душа съедена</dark_red>", "<gray>Тело становится бесплотным…</gray>");
            online.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 120, 0, false, false));
            online.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, 100, 0, false, false));
            online.playSound(online.getLocation(), Sound.ENTITY_ELDER_GUARDIAN_CURSE, 1f, 0.4f);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (ban) banProfile(id, reason);
                if (online.isOnline()) online.kick(Msgs.mm("<dark_red>" + reason + "</dark_red>"));
            }, 90L);
        } else if (ban) {
            banProfile(id, reason);
        }
    }

    private void banProfile(UUID id, String reason) {
        try {
            OfflinePlayer op = Bukkit.getOfflinePlayer(id);
            Bukkit.getBanList(BanListType.PROFILE).addBan(op.getPlayerProfile(), reason, (java.util.Date) null, "Астрал");
        } catch (Exception ex) {
            plugin.getLogger().warning("Не удалось забанить " + id + ": " + ex.getMessage());
        }
    }

    /** Админ возвращает съеденную душу: разбан + новая урна при следующем входе. */
    public void revive(String name) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(name);
        try {
            Bukkit.getBanList(BanListType.PROFILE).pardon(op.getPlayerProfile());
        } catch (Exception ignored) {
        }
        ConfigurationSection s = plugin.data().getConfigurationSection("souls");
        if (s != null) {
            for (String key : new ArrayList<>(s.getKeys(false))) {
                if (name.equalsIgnoreCase(plugin.data().getString("souls." + key + ".name"))) {
                    plugin.data().set("souls." + key, null);
                }
            }
        }
        plugin.saveData();
    }
}
