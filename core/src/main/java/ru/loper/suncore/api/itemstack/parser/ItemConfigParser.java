package ru.loper.suncore.api.itemstack.parser;

import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.experimental.UtilityClass;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.jetbrains.annotations.Nullable;
import ru.loper.suncore.api.colorize.StringColorize;
import ru.loper.suncore.api.itemstack.ItemBuilder;

/**
 * Чтение и запись предмета в секцию конфигурации.
 *
 * <p>Поддерживаемые ключи: {@code material}, {@code amount}, {@code display_name}, {@code lore},
 * {@code unbreakable}, {@code placed}, {@code glow}, {@code model_data}, {@code color},
 * {@code hide_attributes}, {@code hide_enchantments}, {@code hide_effects},
 * {@code item_flags}/{@code flags}, {@code enchantments}, {@code attributes},
 * {@code potion_type}, {@code potion_duration_scale}, {@code potion_custom_name}, {@code effects}.</p>
 */
@UtilityClass
public class ItemConfigParser {

    public ItemBuilder read(@Nullable ConfigurationSection section, @Nullable OfflinePlayer player) {
        if (section == null) {
            return new ItemBuilder(Material.AIR);
        }

        ItemBuilder builder = new ItemBuilder(MaterialParser.toItemStack(section.getString("material", "AIR")));

        builder.name(section.getString("display_name", ""), player)
                .lore(section.getStringList("lore"), player)
                .unbreakable(section.getBoolean("unbreakable"))
                .placed(section.getBoolean("placed", true));

        if (section.getBoolean("glow")) {
            builder.glow(true);
        }

        if (section.contains("model_data")) {
            builder.model(section.getInt("model_data"));
        }

        if (section.getBoolean("hide_attributes")) {
            builder.hideAttributes();
        }

        if (section.getBoolean("hide_enchantments")) {
            builder.hideEnchants();
        }

        if (section.getBoolean("hide_effects")) {
            builder.hideEffects();
        }

        builder.flags(ItemFlagParser.fromSection(section));

        Color color = ColorParser.parse(section.getString("color"));
        if (color != null) {
            builder.color(color);
        }

        builder.addAttributes(AttributeParser.parseAny(section.getList("attributes")))
                .enchantments(section.getStringList("enchantments"));

        applyPotion(builder, section);

        if (section.contains("amount")) {
            builder.amount(section.getInt("amount", 1));
        }

        return builder;
    }

    public void write(ItemBuilder builder, @Nullable ConfigurationSection section) {
        if (section == null) {
            return;
        }

        section.set("material", builder.material().name());
        section.set("amount", builder.amount());

        ItemMeta meta = builder.meta();
        if (meta == null) {
            return;
        }

        section.set(
                "display_name",
                meta.hasDisplayName() ? StringColorize.convertMinecraftColorCodes(builder.name()) : null);

        section.set(
                "lore",
                meta.hasLore()
                        ? builder.lore().stream()
                                .map(StringColorize::convertMinecraftColorCodes)
                                .toList()
                        : null);

        section.set("model_data", meta.hasCustomModelData() ? meta.getCustomModelData() : null);

        Set<ItemFlag> flags = meta.getItemFlags();
        section.set(
                "item_flags",
                flags.isEmpty() ? null : flags.stream().map(ItemFlag::name).toList());

        Map<Enchantment, Integer> enchants = meta.getEnchants();
        section.set(
                "enchantments",
                enchants.isEmpty()
                        ? null
                        : enchants.entrySet().stream()
                                .map(entry -> {
                                    NamespacedKey key = entry.getKey().getKey();
                                    return key.getNamespace() + ":" + key.getKey() + ":" + entry.getValue();
                                })
                                .toList());

        section.set(
                "attributes",
                meta.hasAttributeModifiers()
                        ? meta.getAttributeModifiers().entries().stream()
                                .map(entry -> AttributeParser.serialize(entry.getKey(), entry.getValue()))
                                .toList()
                        : null);

        writeColor(section, meta);

        if (meta instanceof PotionMeta potionMeta) {
            PotionParser.save(section, potionMeta);
        } else {
            PotionParser.clear(section);
        }

        Enchantment unbreaking = EnchantmentParser.unbreaking();
        section.set(
                "glow",
                unbreaking != null
                        && meta.hasEnchant(unbreaking)
                        && meta.getEnchantLevel(unbreaking) == 1
                        && meta.hasItemFlag(ItemFlag.HIDE_ENCHANTS));

        section.set("unbreakable", meta.isUnbreakable() ? true : null);
    }

    private void applyPotion(ItemBuilder builder, ConfigurationSection section) {
        ItemMeta meta = builder.meta();
        if (!(meta instanceof PotionMeta potionMeta)) {
            return;
        }

        PotionParser.applySection(potionMeta, section);
        builder.meta(potionMeta);
    }

    private void writeColor(ConfigurationSection section, ItemMeta meta) {
        Color color = null;
        if (meta instanceof LeatherArmorMeta leatherMeta) {
            color = leatherMeta.getColor();
        } else if (meta instanceof PotionMeta potionMeta) {
            color = potionMeta.getColor();
        }

        section.set("color", color == null ? null : ColorParser.serialize(color));
    }

    /**
     * Список ключей, которые пишет {@link #write}. Полезно, чтобы очистить секцию перед перезаписью.
     */
    public List<String> managedKeys() {
        return List.of(
                "material",
                "amount",
                "display_name",
                "lore",
                "model_data",
                "item_flags",
                "flags",
                "enchantments",
                "attributes",
                "color",
                "glow",
                "unbreakable",
                "placed",
                "model_data",
                "potion_type",
                "potion_duration_scale",
                "potion_custom_name",
                "effects");
    }
}
