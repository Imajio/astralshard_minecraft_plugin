package org.gocraft.astralshard;

import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

public final class Items {

    public static final String SAND_OF_FORGOTTEN = "sand_of_forgotten";
    public static final String ASTRAL_SAND = "astral_sand";
    public static final String MEMORY_FRAGMENT = "memory_fragment";
    public static final String NAME_PAPER = "name_paper";
    public static final String SOUL_URN = "soul_urn";

    private final NamespacedKey idKey;
    private final NamespacedKey nameKey;
    private final NamespacedKey ownerKey;

    public Items(AstralShard plugin) {
        idKey = new NamespacedKey(plugin, "item_id");
        nameKey = new NamespacedKey(plugin, "name_id");
        ownerKey = new NamespacedKey(plugin, "urn_owner");
    }

    public ItemStack astralSand(int amount) {
        return make(Material.SOUL_SAND, amount, ASTRAL_SAND,
                "<light_purple>Астральный песок</light_purple>",
                List.of("<gray>Тёплый, как чужое воспоминание.</gray>",
                        "<dark_gray>Им можно запечатать астральные шрамы.</dark_gray>"),
                true);
    }

    public ItemStack memoryFragment() {
        return make(Material.PAPER, 1, MEMORY_FRAGMENT,
                "<aqua>Фрагмент памяти</aqua>",
                List.of("<gray>Обрывок мира, которого больше нет.</gray>"),
                true);
    }

    /** Урна Души — ставится в Храме Душ и привязывается к владельцу. */
    public ItemStack soulUrn(org.bukkit.entity.Player owner) {
        ItemStack it = make(Material.DECORATED_POT, 1, SOUL_URN,
                "<light_purple>Урна Души</light_purple>",
                List.of("<gray>Внутри — душа " + owner.getName() + ".</gray>",
                        "<dark_gray>Поставь её (ПКМ) в Храме Душ.</dark_gray>",
                        "<dark_red>Если Астрал съест её — смерть будет окончательной.</dark_red>"),
                true);
        it.editMeta(m -> m.getPersistentDataContainer()
                .set(ownerKey, PersistentDataType.STRING, owner.getUniqueId().toString()));
        return it;
    }

    /** Владелец урны или null. */
    public java.util.UUID urnOwner(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        String s = it.getItemMeta().getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
        if (s == null) return null;
        try {
            return java.util.UUID.fromString(s);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public ItemStack namePaper(String name) {
        ItemStack it = make(Material.PAPER, 1, NAME_PAPER,
                "<yellow>Имя: " + name + "</yellow>",
                List.of("<gray>Одно из четырёх забытых имён.</gray>",
                        "<dark_gray>Отнеси Проводнику у Башни.</dark_gray>"),
                false);
        it.editMeta(m -> m.getPersistentDataContainer().set(nameKey, PersistentDataType.STRING, name));
        return it;
    }

    private ItemStack make(Material mat, int amount, String id, String name, List<String> lore, boolean glint) {
        ItemStack it = new ItemStack(mat, amount);
        it.editMeta(m -> {
            m.displayName(Msgs.mm(name).decoration(TextDecoration.ITALIC, false));
            m.lore(lore.stream()
                    .map(s -> Msgs.mm(s).decoration(TextDecoration.ITALIC, false))
                    .toList());
            if (glint) m.setEnchantmentGlintOverride(true);
            m.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, id);
        });
        return it;
    }

    /** Идентификатор нашего предмета или null. */
    public String id(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
    }

    /** Имя на «бумаге с именем» или null. */
    public String nameOn(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(nameKey, PersistentDataType.STRING);
    }
}
