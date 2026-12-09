package ru.loper.suncore.api.itemstack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.jetbrains.annotations.Nullable;
import ru.loper.suncore.api.colorize.TextFormatter;
import ru.loper.suncore.api.itemstack.parser.AttributeParser;
import ru.loper.suncore.api.itemstack.parser.EnchantmentParser;
import ru.loper.suncore.api.itemstack.parser.ItemConfigParser;
import ru.loper.suncore.api.itemstack.parser.ItemFlagParser;
import ru.loper.suncore.api.itemstack.parser.PotionParser;
import ru.loper.suncore.api.itemstack.parser.SlotGroup;

/**
 * Fluent-обёртка над {@link ItemStack}.
 *
 * <p>Весь разбор конфигурации вынесен в {@code ru.loper.suncore.api.itemstack.parser}.
 * Текстовые поля всегда проходят через {@link TextFormatter}: MiniMessage, legacy-коды,
 * PlaceholderAPI и внешние резолверы плейсхолдеров.</p>
 */
public class ItemBuilder {

    private final ItemStack item;

    public ItemBuilder(@Nullable ItemStack item) {
        this.item = item != null ? item.clone() : new ItemStack(Material.AIR);
    }

    public ItemBuilder(@Nullable Material material) {
        this.item = new ItemStack(material != null ? material : Material.AIR);
    }

    public static ItemBuilder fromConfig(@Nullable ConfigurationSection section) {
        return ItemConfigParser.read(section, null);
    }

    /**
     * Передавайте {@code player}, если предмет содержит плейсхолдеры конкретного игрока.
     */
    public static ItemBuilder fromConfig(@Nullable ConfigurationSection section, @Nullable OfflinePlayer player) {
        return ItemConfigParser.read(section, player);
    }

    public static List<AttributeData> parseAttributes(@Nullable List<String> attributeStrings) {
        return AttributeParser.parseStrings(attributeStrings);
    }

    public static @Nullable AttributeData parseAttributeString(@Nullable String value) {
        return AttributeParser.parseString(value);
    }

    public ItemMeta meta() {
        return item.getItemMeta();
    }

    public ItemBuilder meta(@Nullable ItemMeta meta) {
        item.setItemMeta(meta);
        return this;
    }

    public ItemBuilder material(@Nullable Material material) {
        item.setType(material != null ? material : Material.AIR);
        return this;
    }

    public Material material() {
        return item.getType();
    }

    public ItemBuilder amount(int amount) {
        item.setAmount(Math.max(1, Math.min(amount, item.getMaxStackSize())));
        return this;
    }

    public int amount() {
        return item.getAmount();
    }

    public ItemBuilder model(int model) {
        ItemMeta meta = meta();
        if (meta == null) return this;
        meta.setCustomModelData(model);
        return meta(meta);
    }

    public ItemBuilder unbreakable(boolean unbreakable) {
        ItemMeta meta = meta();
        if (meta == null) return this;
        meta.setUnbreakable(unbreakable);
        return meta(meta);
    }

    public ItemBuilder color(@Nullable Color color) {
        ItemMeta meta = meta();
        if (meta == null || color == null) return this;

        if (meta instanceof LeatherArmorMeta leatherMeta) {
            leatherMeta.setColor(color);
        } else if (meta instanceof PotionMeta potionMeta) {
            potionMeta.setColor(color);
        }
        return meta(meta);
    }

    /**
     * Помечает предмет как «нельзя ставить». {@code placed = true} снимает пометку.
     */
    public ItemBuilder placed(boolean placed) {
        return placed
                ? removeNamespacedKey(ItemStackServices.placedKey())
                : namespacedKey(ItemStackServices.placedKey(), PersistentDataType.STRING, "value");
    }

    public ItemBuilder glow(boolean isGlow) {
        ItemMeta meta = meta();
        Enchantment unbreaking = EnchantmentParser.unbreaking();
        if (meta == null || unbreaking == null) {
            return this;
        }

        if (isGlow) {
            meta.addEnchant(unbreaking, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        } else {
            meta.removeEnchant(unbreaking);
            meta.removeItemFlags(ItemFlag.HIDE_ENCHANTS);
        }

        return meta(meta);
    }

    public ItemBuilder flags(@Nullable ItemFlag... itemFlags) {
        ItemMeta meta = meta();
        if (meta == null || itemFlags == null) return this;
        meta.addItemFlags(itemFlags);
        return meta(meta);
    }

    public ItemBuilder flags(@Nullable String... itemFlags) {
        ItemMeta meta = meta();
        if (meta == null || itemFlags == null) return this;

        Arrays.stream(itemFlags)
                .map(ItemFlagParser::parse)
                .filter(Objects::nonNull)
                .forEach(meta::addItemFlags);
        return meta(meta);
    }

    public ItemBuilder hideAttributes() {
        return flags("HIDE_ATTRIBUTES", "HIDE_DYE", ItemFlagParser.potionEffectsFlagName());
    }

    public ItemBuilder hideEnchants() {
        return flags(ItemFlag.HIDE_ENCHANTS);
    }

    public ItemBuilder hideEffects() {
        return flags(ItemFlagParser.potionEffectsFlagName());
    }

    public ItemBuilder enchantment(@Nullable Enchantment enchantment, int level) {
        ItemMeta meta = meta();
        if (meta == null || enchantment == null) return this;
        meta.addEnchant(enchantment, level, true);
        return meta(meta);
    }

    /**
     * Применяет зачарования из строк {@code [namespace:]key:level}.
     */
    public ItemBuilder enchantments(@Nullable List<String> enchantments) {
        if (enchantments == null || enchantments.isEmpty()) return this;

        ItemMeta meta = meta();
        if (meta == null) return this;

        for (String raw : enchantments) {
            EnchantmentParser.ParsedEnchantment parsed = EnchantmentParser.parse(raw);
            if (parsed != null) {
                meta.addEnchant(parsed.enchantment(), parsed.level(), true);
            }
        }
        return meta(meta);
    }

    public ItemBuilder attributes(@Nullable List<String> attributes) {
        return addAttributes(AttributeParser.parseStrings(attributes));
    }

    public ItemBuilder attributesFromConfig(@Nullable List<?> attributes) {
        return addAttributes(AttributeParser.parseAny(attributes));
    }

    public ItemBuilder addAttributes(@Nullable List<AttributeData> attributes) {
        if (attributes == null || attributes.isEmpty()) return this;

        ItemMeta meta = meta();
        if (meta == null) return this;

        for (AttributeData data : attributes) {
            if (data == null || data.attribute() == null || data.operation() == null) {
                continue;
            }
            applyAttribute(meta, data);
        }
        return meta(meta);
    }

    public ItemBuilder potionEffects(@Nullable List<String> effects) {
        return potionEffectsFromConfig(effects == null ? null : new ArrayList<>(effects));
    }

    public ItemBuilder potionEffectsFromConfig(@Nullable List<?> effects) {
        if (effects == null || effects.isEmpty()) return this;

        ItemMeta meta = meta();
        if (!(meta instanceof PotionMeta potionMeta)) return this;

        for (PotionEffect effect : PotionParser.parseEffects(effects)) {
            potionMeta.addCustomEffect(effect, true);
        }
        return meta(potionMeta);
    }

    public String name() {
        ItemMeta meta = meta();
        return meta != null && meta.hasDisplayName() ? meta.getDisplayName() : "";
    }

    public Component componentName() {
        ItemMeta meta = meta();
        if (meta == null || !meta.hasDisplayName() || meta.displayName() == null) {
            return Component.empty();
        }
        return meta.displayName();
    }

    public ItemBuilder name(@Nullable String name) {
        return name(name, null);
    }

    public ItemBuilder name(@Nullable String name, @Nullable OfflinePlayer player) {
        ItemMeta meta = meta();
        if (meta == null || name == null) return this;
        meta.displayName(itemText(TextFormatter.component(player, name)));
        return meta(meta);
    }

    public ItemBuilder name(@Nullable String name, @Nullable OfflinePlayer player, Map<String, ?> replacements) {
        ItemMeta meta = meta();
        if (meta == null || name == null) return this;
        meta.displayName(itemText(TextFormatter.component(player, name, replacements)));
        return meta(meta);
    }

    public ItemBuilder name(@Nullable Component name) {
        ItemMeta meta = meta();
        if (meta == null || name == null) return this;
        meta.displayName(itemText(name));
        return meta(meta);
    }

    public List<String> lore() {
        ItemMeta meta = meta();
        return meta != null && meta.getLore() != null ? meta.getLore() : new ArrayList<>();
    }

    public List<Component> componentLore() {
        ItemMeta meta = meta();
        if (meta == null || meta.lore() == null) {
            return new ArrayList<>();
        }
        return new ArrayList<>(meta.lore());
    }

    public ItemBuilder lore(@Nullable List<String> lore) {
        return lore(lore, null);
    }

    public ItemBuilder lore(@Nullable List<String> lore, @Nullable OfflinePlayer player) {
        ItemMeta meta = meta();
        if (meta == null || lore == null) return this;
        meta.lore(TextFormatter.components(player, lore).stream()
                .map(this::itemText)
                .toList());
        return meta(meta);
    }

    public ItemBuilder lore(@Nullable List<String> lore, @Nullable OfflinePlayer player, Map<String, ?> replacements) {
        ItemMeta meta = meta();
        if (meta == null || lore == null) return this;
        meta.lore(TextFormatter.components(player, lore, replacements).stream()
                .map(this::itemText)
                .toList());
        return meta(meta);
    }

    public ItemBuilder lore(@Nullable Component... lore) {
        return lore == null ? this : componentLore(Arrays.asList(lore));
    }

    public ItemBuilder componentLore(@Nullable List<Component> lore) {
        ItemMeta meta = meta();
        if (meta == null || lore == null) return this;
        meta.lore(lore.stream().filter(Objects::nonNull).map(this::itemText).toList());
        return meta(meta);
    }

    public ItemBuilder addLore(@Nullable String... lore) {
        return addLore(null, lore);
    }

    public ItemBuilder addLore(@Nullable OfflinePlayer player, @Nullable String... lore) {
        return lore == null ? this : insertLore(renderLore(player, Arrays.asList(lore)), false);
    }

    public ItemBuilder addLore(@Nullable List<String> lore) {
        return addLore(lore, null);
    }

    public ItemBuilder addLore(@Nullable List<String> lore, @Nullable OfflinePlayer player) {
        return lore == null ? this : insertLore(renderLore(player, lore), false);
    }

    public ItemBuilder addLore(@Nullable Component... lore) {
        return lore == null ? this : addComponentLore(Arrays.asList(lore));
    }

    public ItemBuilder addComponentLore(@Nullable List<Component> lore) {
        return lore == null
                ? this
                : insertLore(lore.stream().filter(Objects::nonNull).toList(), false);
    }

    public ItemBuilder addLoreAbove(@Nullable String... lore) {
        return addLoreAbove(null, lore);
    }

    public ItemBuilder addLoreAbove(@Nullable OfflinePlayer player, @Nullable String... lore) {
        return lore == null ? this : insertLore(renderLore(player, Arrays.asList(lore)), true);
    }

    public ItemBuilder addLoreAbove(@Nullable Component... lore) {
        return lore == null ? this : addComponentLoreAbove(Arrays.asList(lore));
    }

    public ItemBuilder addComponentLoreAbove(@Nullable List<Component> lore) {
        return lore == null
                ? this
                : insertLore(lore.stream().filter(Objects::nonNull).toList(), true);
    }

    public <T, Z> ItemBuilder namespacedKey(NamespacedKey key, PersistentDataType<T, Z> type, Z value) {
        ItemMeta meta = meta();
        if (meta == null || key == null || type == null || value == null) return this;
        meta.getPersistentDataContainer().set(key, type, value);
        return meta(meta);
    }

    public <T, Z> @Nullable Z getNamespacedKey(NamespacedKey key, PersistentDataType<T, Z> type) {
        ItemMeta meta = meta();
        if (meta == null || key == null || type == null) return null;
        return meta.getPersistentDataContainer().get(key, type);
    }

    public <T, Z> boolean hasNamespacedKey(NamespacedKey key, PersistentDataType<T, Z> type) {
        ItemMeta meta = meta();
        if (meta == null || key == null || type == null) return false;
        return meta.getPersistentDataContainer().has(key, type);
    }

    public ItemBuilder removeNamespacedKey(NamespacedKey key) {
        ItemMeta meta = meta();
        if (meta == null || key == null) return this;
        meta.getPersistentDataContainer().remove(key);
        return meta(meta);
    }

    public ItemBuilder save(@Nullable ConfigurationSection section) {
        ItemConfigParser.write(this, section);
        return this;
    }

    public ItemStack build() {
        return item.clone();
    }

    private List<Component> renderLore(@Nullable OfflinePlayer player, List<String> lore) {
        return lore.stream()
                .filter(Objects::nonNull)
                .map(line -> itemText(TextFormatter.component(player, line)))
                .toList();
    }

    private ItemBuilder insertLore(List<Component> lore, boolean above) {
        ItemMeta meta = meta();
        if (meta == null || lore.isEmpty()) return this;

        List<Component> current = componentLore();
        List<Component> renderedLore = lore.stream().map(this::itemText).toList();
        if (above) {
            current.addAll(0, renderedLore);
        } else {
            current.addAll(renderedLore);
        }
        meta.lore(current);
        return meta(meta);
    }

    private Component itemText(Component component) {
        return component.decoration(TextDecoration.ITALIC, false);
    }

    private void applyAttribute(ItemMeta meta, AttributeData data) {
        NamespacedKey baseKey =
                data.key() != null ? data.key() : new NamespacedKey("suncore", "item_attribute/" + UUID.randomUUID());

        AttributeModifier modern = AttributeParser.createModernModifier(baseKey, data);
        if (modern != null) {
            addModifier(meta, data.attribute(), modern, baseKey.toString());
            return;
        }

        List<EquipmentSlot> slots = data.slotGroup().legacySlots();
        if (slots.isEmpty()) {
            Bukkit.getLogger()
                    .warning("Слот '" + data.slotGroup().configName() + "' не поддерживается на Minecraft "
                            + Bukkit.getBukkitVersion());
            return;
        }

        int index = 0;
        for (EquipmentSlot slot : slots) {
            NamespacedKey modifierKey = baseKey;
            if (slots.size() > 1) {
                NamespacedKey suffixed =
                        NamespacedKey.fromString(baseKey.getNamespace() + ":" + baseKey.getKey() + "/" + index++);
                if (suffixed != null) {
                    modifierKey = suffixed;
                }
            }

            AttributeModifier legacy = AttributeParser.createLegacyModifier(modifierKey, data, slot);
            if (legacy != null) {
                addModifier(meta, data.attribute(), legacy, modifierKey.toString());
            }
        }
    }

    private void addModifier(ItemMeta meta, Attribute attribute, AttributeModifier modifier, String modifierId) {
        try {
            meta.addAttributeModifier(attribute, modifier);
        } catch (IllegalArgumentException exception) {
            Bukkit.getLogger()
                    .warning("Не удалось добавить атрибут " + AttributeParser.serializeAttributeKey(attribute)
                            + " с id " + modifierId + ": " + exception.getMessage());
        }
    }

    /**
     * Описание одного модификатора атрибута.
     */
    public static final class AttributeData {
        private final NamespacedKey key;
        private final EquipmentSlot slot;
        private final SlotGroup slotGroup;
        private final Attribute attribute;
        private final AttributeModifier.Operation operation;
        private final double value;

        public AttributeData(
                @Nullable EquipmentSlot slot,
                Attribute attribute,
                AttributeModifier.Operation operation,
                double value) {
            this(null, SlotGroup.fromSlot(slot), attribute, operation, value);
        }

        public AttributeData(@Nullable EquipmentSlot slot, Attribute attribute, double value) {
            this(slot, attribute, AttributeModifier.Operation.ADD_NUMBER, value);
        }

        public AttributeData(
                @Nullable NamespacedKey key,
                @Nullable SlotGroup slotGroup,
                Attribute attribute,
                @Nullable AttributeModifier.Operation operation,
                double value) {
            this.key = key;
            this.slotGroup = slotGroup == null ? SlotGroup.ANY : slotGroup;
            this.slot = this.slotGroup.exactSlot();
            this.attribute = attribute;
            this.operation = operation == null ? AttributeModifier.Operation.ADD_NUMBER : operation;
            this.value = value;
        }

        public @Nullable NamespacedKey key() {
            return key;
        }

        public @Nullable EquipmentSlot slot() {
            return slot;
        }

        public SlotGroup slotGroup() {
            return slotGroup;
        }

        public Attribute attribute() {
            return attribute;
        }

        public AttributeModifier.Operation operation() {
            return operation;
        }

        public double value() {
            return value;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof AttributeData data)) return false;
            return Double.compare(value, data.value) == 0
                    && slotGroup == data.slotGroup
                    && Objects.equals(attribute, data.attribute)
                    && operation == data.operation;
        }

        @Override
        public int hashCode() {
            return Objects.hash(slotGroup, attribute, operation, value);
        }

        @Override
        public String toString() {
            return AttributeParser.serializeAttributeKey(attribute)
                    + ":" + slotGroup.configName()
                    + ":" + operation.name().toLowerCase(java.util.Locale.ROOT)
                    + ":" + value;
        }
    }
}
