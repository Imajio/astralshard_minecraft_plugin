package org.gocraft.astralshard;

import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Явная таблица эффектов вместо registry-lookup — стабильна между версиями API. */
public final class Effects {

    private static final Map<String, PotionEffectType> BY_NAME = new HashMap<>();

    static {
        BY_NAME.put("SPEED", PotionEffectType.SPEED);
        BY_NAME.put("SLOWNESS", PotionEffectType.SLOWNESS);
        BY_NAME.put("HASTE", PotionEffectType.HASTE);
        BY_NAME.put("MINING_FATIGUE", PotionEffectType.MINING_FATIGUE);
        BY_NAME.put("STRENGTH", PotionEffectType.STRENGTH);
        BY_NAME.put("JUMP_BOOST", PotionEffectType.JUMP_BOOST);
        BY_NAME.put("NAUSEA", PotionEffectType.NAUSEA);
        BY_NAME.put("REGENERATION", PotionEffectType.REGENERATION);
        BY_NAME.put("RESISTANCE", PotionEffectType.RESISTANCE);
        BY_NAME.put("FIRE_RESISTANCE", PotionEffectType.FIRE_RESISTANCE);
        BY_NAME.put("INVISIBILITY", PotionEffectType.INVISIBILITY);
        BY_NAME.put("BLINDNESS", PotionEffectType.BLINDNESS);
        BY_NAME.put("NIGHT_VISION", PotionEffectType.NIGHT_VISION);
        BY_NAME.put("HUNGER", PotionEffectType.HUNGER);
        BY_NAME.put("WEAKNESS", PotionEffectType.WEAKNESS);
        BY_NAME.put("GLOWING", PotionEffectType.GLOWING);
        BY_NAME.put("LEVITATION", PotionEffectType.LEVITATION);
        BY_NAME.put("LUCK", PotionEffectType.LUCK);
        BY_NAME.put("UNLUCK", PotionEffectType.UNLUCK);
        BY_NAME.put("SLOW_FALLING", PotionEffectType.SLOW_FALLING);
        BY_NAME.put("DARKNESS", PotionEffectType.DARKNESS);
        BY_NAME.put("ABSORPTION", PotionEffectType.ABSORPTION);
    }

    public static PotionEffectType byName(String name) {
        if (name == null) return null;
        return BY_NAME.get(name.trim().toUpperCase(Locale.ROOT));
    }

    private Effects() {}
}
