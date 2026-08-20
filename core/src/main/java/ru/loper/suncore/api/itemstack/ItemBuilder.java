package ru.loper.suncore.api.itemstack;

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
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionData;
import org.bukkit.potion.PotionType;
import org.jetbrains.annotations.Nullable;
import net.kyori.adventure.text.Component;
import ru.loper.suncore.api.colorize.StringColorize;
import ru.loper.suncore.api.colorize.TextFormatter;
import ru.loper.suncore.api.utilities.VersionHelper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@SuppressWarnings("ALL")
public class ItemBuilder {

    private final ItemStack item;

    /**
     * Конструктор ItemBuilder на основе существующего ItemStack.
     *
     * @param item ItemStack для модификации (создаётся клон, чтобы не изменять оригинал)
     */
    public ItemBuilder(ItemStack item) {
        this.item = item != null ? item.clone() : new ItemStack(Material.AIR);
    }

    /**
     * Конструктор ItemBuilder с указанным материалом.
     *
     * @param material Тип материала для нового ItemStack
     */
    public ItemBuilder(Material material) {
        this.item = new ItemStack(material != null ? material : Material.AIR);
    }

    /**
     * Создаёт ItemBuilder на основе секции конфигурации.
     *
     * @param section Секция конфигурации, содержащая данные о предмете
     * @return Новый экземпляр ItemBuilder с параметрами из конфига
     */
    public static ItemBuilder fromConfig(ConfigurationSection section) {
        return fromConfig(section, null);
    }

    /**
     * Создаёт ItemBuilder из конфига с единым MiniMessage/PlaceholderAPI рендером.
     * Передавайте player, когда предмет содержит %theme_*% или другие player placeholders.
     */
    public static ItemBuilder fromConfig(ConfigurationSection section, OfflinePlayer player) {
        if (section == null) {
            return new ItemBuilder(Material.AIR);
        }

        String materialStr = section.getString("material", "AIR");
        ItemBuilder builder = materialStr.startsWith("basehead-") ?
                new ItemBuilder(SkullUtils.getSkullByBase64EncodedTextureUrl(materialStr.replace("basehead-", ""))) :
                new ItemBuilder(parseMaterial(materialStr));

        builder.name(section.getString("display_name", ""), player)
                .lore(section.getStringList("lore"), player)
                .unbreakable(section.getBoolean("unbreakable"))
                .placed(section.getBoolean("placed", true));

        if (!section.getBoolean("placed", true)) {
            builder.placed(false);
        }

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

        builder.flags(itemFlags(section));

        if (section.contains("color")) {
            String colorStr = section.getString("color");
            if (colorStr != null && !colorStr.isEmpty()) {
                try {
                    if (colorStr.startsWith("#")) {
                        int hex = Integer.parseInt(colorStr.substring(1), 16);
                        builder.color(Color.fromRGB(hex));
                    } else {
                        String[] rgb = colorStr.split(",");
                        if (rgb.length == 3) {
                            int r = Integer.parseInt(rgb[0].trim());
                            int g = Integer.parseInt(rgb[1].trim());
                            int b = Integer.parseInt(rgb[2].trim());
                            builder.color(Color.fromRGB(r, g, b));
                        }
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }

        List<?> attributes = section.getList("attributes");
        if (attributes != null && !attributes.isEmpty()) {
            builder.attributesFromConfig(attributes);
        }

        List<String> enchantments = section.getStringList("enchantments");
        if (!enchantments.isEmpty()) {
            builder.enchantments(enchantments);
        }

        builder.configurePotionMeta(section);

        List<?> effects = section.getList("effects");
        if (effects != null && !effects.isEmpty()) {
            builder.potionEffectsFromConfig(effects);
        }

        if (section.contains("amount")) {
            builder.amount(section.getInt("amount", 1));
        }

        return builder;
    }

    /**
     * Безопасно парсит строку материала, возвращая AIR при неверном формате.
     *
     * @param materialStr Название материала для парсинга
     * @return Спарсенный Material или AIR, если материал неверный
     */
    private static Material parseMaterial(String materialStr) {
        try {
            return Material.valueOf(materialStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            Bukkit.getLogger().warning("Неверный материал: " + materialStr);
            return Material.AIR;
        }
    }

    /**
     * Парсит строки атрибутов. Поддерживаются форматы:
     * slot:attribute:value
     * slot:attribute:operation:value
     *
     * В attribute можно использовать namespaced key, например minecraft:attack_damage.
     * Для operation доступны как Bukkit-операции, так и удобные алиасы value/percent/multiply_percent.
     */
    public static List<AttributeData> parseAttributes(List<String> attributeStrings) {
        if (attributeStrings == null || attributeStrings.isEmpty()) {
            return Collections.emptyList();
        }

        return attributeStrings.stream()
                .map(ItemBuilder::parseAttributeString)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }

    public ItemBuilder attributesFromConfig(List<?> attributes) {
        if (attributes == null || attributes.isEmpty()) {
            return this;
        }

        List<AttributeData> parsed = new ArrayList<>();
        for (Object rawAttribute : attributes) {
            AttributeData data = parseAttributeObject(rawAttribute);
            if (data != null) {
                parsed.add(data);
            }
        }

        return addAttributes(parsed);
    }

    private static AttributeData parseAttributeObject(Object rawAttribute) {
        if (rawAttribute instanceof String string) {
            return parseAttributeString(string);
        }

        if (!(rawAttribute instanceof Map<?, ?> map)) {
            Bukkit.getLogger().warning("Неверный формат атрибута: " + rawAttribute);
            return null;
        }

        try {
            String attributeName = stringValue(map, "attribute", stringValue(map, "name", null));
            if (attributeName == null || attributeName.isBlank()) {
                Bukkit.getLogger().warning("У атрибута не указан attribute: " + rawAttribute);
                return null;
            }

            SlotGroup slotGroup = parseSlotGroup(stringValue(map, "slot", "mainhand"));
            Attribute attribute = parseAttribute(attributeName);
            if (slotGroup == null || attribute == null) {
                Bukkit.getLogger().warning("Не удалось разобрать атрибут: " + rawAttribute);
                return null;
            }

            String operationName = stringValue(map, "operation", stringValue(map, "type", "value"));
            ParsedOperation parsedOperation = parseOperationData(operationName);
            if (parsedOperation == null) {
                Bukkit.getLogger().warning("Неизвестная операция атрибута: " + operationName);
                return null;
            }

            Object rawValue = map.containsKey("value") ? map.get("value") : map.get("amount");
            if (rawValue == null) {
                Bukkit.getLogger().warning("У атрибута не указан value/amount: " + rawAttribute);
                return null;
            }

            double configuredValue = doubleValue(rawValue);
            double modifierAmount = parsedOperation.percentInput()
                    ? configuredValue / 100.0D
                    : configuredValue;

            NamespacedKey key = parseModifierKey(stringValue(map, "id", stringValue(map, "key", null)));
            return new AttributeData(key, slotGroup, attribute, parsedOperation.operation(), modifierAmount);
        } catch (Exception exception) {
            Bukkit.getLogger().warning("Ошибка при разборе атрибута " + rawAttribute + ": " + exception.getMessage());
            return null;
        }
    }

    /**
     * Парсит строковый атрибут с поддержкой namespaced attribute key.
     * Примеры:
     * hand:attack_damage:value:5
     * mainhand:minecraft:attack_damage:percent:10
     * armor:armor:multiply_percent:15
     */
    public static AttributeData parseAttributeString(String str) {
        if (str == null || str.isBlank()) {
            return null;
        }

        try {
            String[] parts = str.trim().split(":");
            if (parts.length < 3) {
                Bukkit.getLogger().warning("Неверный формат атрибута: " + str);
                return null;
            }

            SlotGroup slotGroup = parseSlotGroup(parts[0]);
            if (slotGroup == null) {
                Bukkit.getLogger().warning("Неизвестный слот атрибута: " + parts[0]);
                return null;
            }

            int valueIndex = parts.length - 1;
            double configuredValue = Double.parseDouble(parts[valueIndex]);

            ParsedOperation parsedOperation = null;
            int operationIndex = valueIndex - 1;
            if (operationIndex > 0) {
                parsedOperation = parseOperationData(parts[operationIndex]);
            }

            int attributeEnd = parsedOperation != null ? operationIndex : valueIndex;
            if (attributeEnd <= 1) {
                Bukkit.getLogger().warning("Не указан attribute в строке: " + str);
                return null;
            }

            String attributeName = String.join(":", Arrays.copyOfRange(parts, 1, attributeEnd));
            Attribute attribute = parseAttribute(attributeName);
            if (attribute == null) {
                Bukkit.getLogger().warning("Неизвестный атрибут: " + attributeName);
                return null;
            }

            if (parsedOperation == null) {
                parsedOperation = new ParsedOperation(AttributeModifier.Operation.ADD_NUMBER, false);
            }

            double modifierAmount = parsedOperation.percentInput()
                    ? configuredValue / 100.0D
                    : configuredValue;

            return new AttributeData(null, slotGroup, attribute, parsedOperation.operation(), modifierAmount);
        } catch (Exception exception) {
            Bukkit.getLogger().warning("Неверный формат атрибута '" + str + "': " + exception.getMessage());
            return null;
        }
    }

    private static SlotGroup parseSlotGroup(String slotName) {
        if (slotName == null) {
            return null;
        }

        return switch (slotName.trim().toLowerCase(Locale.ROOT).replace('-', '_')) {
            case "hand", "mainhand", "main_hand" -> SlotGroup.MAINHAND;
            case "offhand", "off_hand" -> SlotGroup.OFFHAND;
            case "hands", "both_hands" -> SlotGroup.HAND;
            case "head", "helmet" -> SlotGroup.HEAD;
            case "chest", "chestplate", "body" -> SlotGroup.CHEST;
            case "legs", "leggings" -> SlotGroup.LEGS;
            case "feet", "boots" -> SlotGroup.FEET;
            case "armor" -> SlotGroup.ARMOR;
            case "saddle" -> SlotGroup.SADDLE;
            case "any", "all" -> SlotGroup.ANY;
            default -> null;
        };
    }

    private static EquipmentSlot parseExactSlot(SlotGroup group) {
        if (group == SlotGroup.MAINHAND) return EquipmentSlot.HAND;
        if (group == SlotGroup.OFFHAND) return EquipmentSlot.OFF_HAND;
        if (group == SlotGroup.HEAD) return EquipmentSlot.HEAD;
        if (group == SlotGroup.CHEST) return EquipmentSlot.CHEST;
        if (group == SlotGroup.LEGS) return EquipmentSlot.LEGS;
        if (group == SlotGroup.FEET) return EquipmentSlot.FEET;
        return null;
    }

    private static SlotGroup toSlotGroup(EquipmentSlot slot) {
        if (slot == null) return SlotGroup.ANY;

        return switch (slot) {
            case HAND -> SlotGroup.MAINHAND;
            case OFF_HAND -> SlotGroup.OFFHAND;
            case HEAD -> SlotGroup.HEAD;
            case CHEST -> SlotGroup.CHEST;
            case LEGS -> SlotGroup.LEGS;
            case FEET -> SlotGroup.FEET;
            default -> SlotGroup.ANY;
        };
    }

    private static List<EquipmentSlot> legacySlots(SlotGroup group) {
        if (group == null) {
            return Collections.emptyList();
        }

        return switch (group) {
            case MAINHAND -> Collections.singletonList(EquipmentSlot.HAND);
            case OFFHAND -> Collections.singletonList(EquipmentSlot.OFF_HAND);
            case HEAD -> Collections.singletonList(EquipmentSlot.HEAD);
            case CHEST -> Collections.singletonList(EquipmentSlot.CHEST);
            case LEGS -> Collections.singletonList(EquipmentSlot.LEGS);
            case FEET -> Collections.singletonList(EquipmentSlot.FEET);
            case HAND -> Arrays.asList(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND);
            case ARMOR -> Arrays.asList(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
            case ANY -> Collections.singletonList(null);
            case SADDLE -> Collections.emptyList();
        };
    }

    private static Attribute parseAttribute(String attributeName) {
        if (attributeName == null || attributeName.isBlank()) {
            return null;
        }

        String normalized = attributeName.trim().toLowerCase(Locale.ROOT)
                .replace(' ', '_')
                .replace('-', '_');

        if (normalized.startsWith("minecraft:")) {
            normalized = normalized.substring("minecraft:".length());
        }
        normalized = normalized.replace('.', '_');

        LinkedHashSet<String> candidates = new LinkedHashSet<>();
        String upper = normalized.toUpperCase(Locale.ROOT);
        candidates.add(upper);

        if (upper.startsWith("GENERIC_")) {
            candidates.add(upper.substring("GENERIC_".length()));
        } else {
            candidates.add("GENERIC_" + upper);
        }

        switch (upper) {
            case "MAX_HEALTH" -> candidates.add("GENERIC_MAX_HEALTH");
            case "FOLLOW_RANGE" -> candidates.add("GENERIC_FOLLOW_RANGE");
            case "KNOCKBACK_RESISTANCE" -> candidates.add("GENERIC_KNOCKBACK_RESISTANCE");
            case "MOVEMENT_SPEED" -> candidates.add("GENERIC_MOVEMENT_SPEED");
            case "FLYING_SPEED" -> candidates.add("GENERIC_FLYING_SPEED");
            case "ATTACK_DAMAGE" -> candidates.add("GENERIC_ATTACK_DAMAGE");
            case "ATTACK_KNOCKBACK" -> candidates.add("GENERIC_ATTACK_KNOCKBACK");
            case "ATTACK_SPEED" -> candidates.add("GENERIC_ATTACK_SPEED");
            case "ARMOR" -> candidates.add("GENERIC_ARMOR");
            case "ARMOR_TOUGHNESS" -> candidates.add("GENERIC_ARMOR_TOUGHNESS");
            case "LUCK" -> candidates.add("GENERIC_LUCK");
            case "JUMP_STRENGTH" -> candidates.add("HORSE_JUMP_STRENGTH");
            case "SPAWN_REINFORCEMENTS" -> candidates.add("ZOMBIE_SPAWN_REINFORCEMENTS");
        }

        for (String candidate : candidates) {
            try {
                Method valueOf = Attribute.class.getMethod("valueOf", String.class);
                Object value = valueOf.invoke(null, candidate);
                if (value instanceof Attribute attribute) {
                    return attribute;
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }

        // 1.20.5+ attributes are registry-backed and new attributes may not exist in old enums.
        try {
            Class<?> registryClass = Class.forName("org.bukkit.Registry");
            Object registry = registryClass.getField("ATTRIBUTE").get(null);
            Method getMethod = registry.getClass().getMethod("get", NamespacedKey.class);
            Object result = getMethod.invoke(registry, NamespacedKey.minecraft(normalized));
            if (result instanceof Attribute attribute) {
                return attribute;
            }
        } catch (ReflectiveOperationException | LinkageError ignored) {
        }

        return null;
    }

    private static ParsedOperation parseOperationData(String operationName) {
        if (operationName == null) {
            return null;
        }

        String normalized = operationName.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        return switch (normalized) {
            case "value", "number", "add", "add_number" ->
                    new ParsedOperation(AttributeModifier.Operation.ADD_NUMBER, false);
            case "percent", "percentage", "add_percent" ->
                    new ParsedOperation(AttributeModifier.Operation.ADD_SCALAR, true);
            case "scalar", "add_scalar" ->
                    new ParsedOperation(AttributeModifier.Operation.ADD_SCALAR, false);
            case "multiply_percent", "percent_multiply", "multiply_percentage" ->
                    new ParsedOperation(AttributeModifier.Operation.MULTIPLY_SCALAR_1, true);
            case "multiply", "multiply_scalar", "multiply_scalar_1" ->
                    new ParsedOperation(AttributeModifier.Operation.MULTIPLY_SCALAR_1, false);
            default -> null;
        };
    }

    private static String[] itemFlags(ConfigurationSection section) {
        return Stream.of(section.getStringList("item_flags"), section.getStringList("flags"))
                .flatMap(Collection::stream)
                .toArray(String[]::new);
    }

    /**
     * Применяет строковые potion effects.
     * Старый формат type:duration:amplifier сохраняется.
     * Новый формат: [namespace:]type:duration:amplifier:ambient:particles:icon.
     */
    public ItemBuilder potionEffects(List<String> effects) {
        if (effects == null || effects.isEmpty()) {
            return this;
        }

        return potionEffectsFromConfig(new ArrayList<>(effects));
    }

    public ItemBuilder potionEffectsFromConfig(List<?> effects) {
        if (effects == null || effects.isEmpty()) {
            return this;
        }

        ItemMeta meta = meta();
        if (!(meta instanceof PotionMeta potionMeta)) {
            return this;
        }

        for (Object rawEffect : effects) {
            PotionEffect effect = parsePotionEffect(rawEffect);
            if (effect != null) {
                potionMeta.addCustomEffect(effect, true);
            }
        }

        return meta(potionMeta);
    }

    private static PotionEffect parsePotionEffect(Object rawEffect) {
        if (rawEffect instanceof String string) {
            return parsePotionEffectString(string);
        }

        if (!(rawEffect instanceof Map<?, ?> map)) {
            Bukkit.getLogger().warning("Неверный формат эффекта: " + rawEffect);
            return null;
        }

        try {
            String effectName = stringValue(map, "type", stringValue(map, "effect", null));
            PotionEffectType type = parsePotionEffectType(effectName);
            if (type == null) {
                Bukkit.getLogger().warning("Неизвестный тип эффекта: " + effectName);
                return null;
            }

            int duration;
            if (map.containsKey("duration_seconds")) {
                duration = (int) Math.round(doubleValue(map.get("duration_seconds")) * 20.0D);
            } else {
                duration = parseDuration(map.get("duration"));
            }

            int amplifier;
            if (map.containsKey("amplifier")) {
                amplifier = intValue(map.get("amplifier"));
            } else if (map.containsKey("level")) {
                amplifier = Math.max(0, intValue(map.get("level")) - 1);
            } else {
                amplifier = 0;
            }

            boolean ambient = booleanValue(map.get("ambient"), false);
            boolean particles = booleanValue(map.get("particles"), true);
            boolean icon = booleanValue(map.get("icon"), true);

            return new PotionEffect(type, duration, amplifier, ambient, particles, icon);
        } catch (Exception exception) {
            Bukkit.getLogger().warning("Ошибка при разборе эффекта " + rawEffect + ": " + exception.getMessage());
            return null;
        }
    }

    private static PotionEffect parsePotionEffectString(String effectString) {
        if (effectString == null || effectString.isBlank()) {
            return null;
        }

        try {
            String[] parts = effectString.trim().split(":");
            boolean extended = parts.length >= 6
                    && isBoolean(parts[parts.length - 1])
                    && isBoolean(parts[parts.length - 2])
                    && isBoolean(parts[parts.length - 3]);

            int tailSize = extended ? 5 : 2;
            int typeEnd = parts.length - tailSize;
            if (typeEnd <= 0) {
                Bukkit.getLogger().warning("Неверный формат эффекта: " + effectString);
                return null;
            }

            String typeName = String.join(":", Arrays.copyOfRange(parts, 0, typeEnd));
            PotionEffectType type = parsePotionEffectType(typeName);
            if (type == null) {
                Bukkit.getLogger().warning("Неизвестный тип эффекта: " + typeName);
                return null;
            }

            int duration = parseDuration(parts[typeEnd]);
            int amplifier = Integer.parseInt(parts[typeEnd + 1]);
            boolean ambient = extended && Boolean.parseBoolean(parts[typeEnd + 2]);
            boolean particles = !extended || Boolean.parseBoolean(parts[typeEnd + 3]);
            boolean icon = !extended || Boolean.parseBoolean(parts[typeEnd + 4]);

            return new PotionEffect(type, duration, amplifier, ambient, particles, icon);
        } catch (Exception exception) {
            Bukkit.getLogger().warning("Ошибка при разборе эффекта '" + effectString + "': " + exception.getMessage());
            return null;
        }
    }

    private static PotionEffectType parsePotionEffectType(String effectName) {
        if (effectName == null || effectName.isBlank()) {
            return null;
        }

        String normalized = effectName.trim().toLowerCase(Locale.ROOT)
                .replace(' ', '_')
                .replace('-', '_');
        if (normalized.startsWith("minecraft:")) {
            normalized = normalized.substring("minecraft:".length());
        }

        String legacyName = switch (normalized) {
            case "slowness" -> "SLOW";
            case "haste" -> "FAST_DIGGING";
            case "mining_fatigue" -> "SLOW_DIGGING";
            case "strength" -> "INCREASE_DAMAGE";
            case "instant_health" -> "HEAL";
            case "instant_damage" -> "HARM";
            case "jump_boost" -> "JUMP";
            case "nausea" -> "CONFUSION";
            case "resistance" -> "DAMAGE_RESISTANCE";
            default -> normalized.toUpperCase(Locale.ROOT);
        };

        PotionEffectType byName = PotionEffectType.getByName(legacyName);
        if (byName != null) {
            return byName;
        }

        // Modern names are registry keys. getByKey exists on old Bukkit too, but reflection
        // avoids hard-linking the method if a fork removes/deprecates it differently.
        try {
            Method getByKey = PotionEffectType.class.getMethod("getByKey", NamespacedKey.class);
            Object value = getByKey.invoke(null, NamespacedKey.minecraft(normalized));
            if (value instanceof PotionEffectType effectType) {
                return effectType;
            }
        } catch (ReflectiveOperationException ignored) {
        }

        return PotionEffectType.getByName(normalized.toUpperCase(Locale.ROOT));
    }

    private static int parseDuration(Object rawDuration) {
        if (rawDuration == null) {
            return 0;
        }

        if (rawDuration instanceof Number number) {
            return number.intValue();
        }

        String value = String.valueOf(rawDuration).trim().toLowerCase(Locale.ROOT);
        if (value.equals("infinite") || value.equals("infinity") || value.equals("inf")) {
            return infinitePotionDuration();
        }
        if (value.endsWith("s")) {
            return (int) Math.round(Double.parseDouble(value.substring(0, value.length() - 1)) * 20.0D);
        }
        if (value.endsWith("t")) {
            return Integer.parseInt(value.substring(0, value.length() - 1));
        }
        return Integer.parseInt(value);
    }

    private ItemBuilder configurePotionMeta(ConfigurationSection section) {
        ItemMeta meta = meta();
        if (!(meta instanceof PotionMeta potionMeta)) {
            return this;
        }

        if (section.contains("potion_type")) {
            setBasePotionTypeCompat(potionMeta, section.getString("potion_type"));
        }

        if (section.contains("potion_duration_scale")) {
            invokeOptional(potionMeta, "setDurationScale", new Class<?>[]{float.class},
                    (float) section.getDouble("potion_duration_scale"));
        }

        if (section.contains("potion_custom_name")) {
            invokeOptional(potionMeta, "setCustomName", new Class<?>[]{String.class},
                    section.getString("potion_custom_name"));
        }

        return meta(potionMeta);
    }

    private static PotionType parsePotionType(String potionTypeName) {
        if (potionTypeName == null || potionTypeName.isBlank()) {
            return null;
        }

        String name = normalizePotionTypeName(potionTypeName);
        try {
            return PotionType.valueOf(name);
        } catch (IllegalArgumentException ignored) {
        }

        String modernAlias = switch (name) {
            case "SPEED" -> "SWIFTNESS";
            case "JUMP" -> "LEAPING";
            case "INSTANT_HEAL" -> "HEALING";
            case "INSTANT_DAMAGE" -> "HARMING";
            case "REGEN" -> "REGENERATION";
            default -> name;
        };

        try {
            return PotionType.valueOf(modernAlias);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static String normalizePotionTypeName(String potionTypeName) {
        String normalized = potionTypeName.trim().toUpperCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_');
        if (normalized.startsWith("MINECRAFT:")) {
            normalized = normalized.substring("MINECRAFT:".length());
        }
        return normalized;
    }

    private static void setBasePotionTypeCompat(PotionMeta potionMeta, String rawType) {
        if (rawType == null || rawType.isBlank()) {
            return;
        }

        // 1.20.5+ stores extended/strong variants directly in PotionType.
        try {
            Method setBasePotionType = potionMeta.getClass().getMethod("setBasePotionType", PotionType.class);
            PotionType modernType = parsePotionType(rawType);
            if (modernType != null) {
                setBasePotionType.invoke(potionMeta, modernType);
                return;
            }
        } catch (NoSuchMethodException ignored) {
            // 1.16.5-1.20.4: PotionData API.
        } catch (ReflectiveOperationException exception) {
            Bukkit.getLogger().warning("Не удалось установить potion_type '" + rawType + "': " + exception.getMessage());
            return;
        }

        LegacyPotionSpec spec = parseLegacyPotionSpec(rawType);
        if (spec == null) {
            Bukkit.getLogger().warning("Неизвестный potion_type для версии " + Bukkit.getBukkitVersion() + ": " + rawType);
            return;
        }

        try {
            potionMeta.setBasePotionData(new PotionData(spec.type(), spec.extended(), spec.upgraded()));
        } catch (IllegalArgumentException exception) {
            Bukkit.getLogger().warning("Некорректный potion_type '" + rawType + "': " + exception.getMessage());
        }
    }

    private static LegacyPotionSpec parseLegacyPotionSpec(String rawType) {
        String name = normalizePotionTypeName(rawType);
        boolean extended = name.startsWith("LONG_");
        boolean upgraded = name.startsWith("STRONG_");
        if (extended || upgraded) {
            name = name.substring(name.indexOf('_') + 1);
        }

        name = switch (name) {
            case "SWIFTNESS" -> "SPEED";
            case "LEAPING" -> "JUMP";
            case "HEALING" -> "INSTANT_HEAL";
            case "HARMING" -> "INSTANT_DAMAGE";
            case "REGENERATION" -> "REGEN";
            default -> name;
        };

        try {
            PotionType type = PotionType.valueOf(name);
            if (extended && !type.isExtendable()) {
                return null;
            }
            if (upgraded && !type.isUpgradeable()) {
                return null;
            }
            return new LegacyPotionSpec(type, extended, upgraded);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static int infinitePotionDuration() {
        try {
            Field field = PotionEffect.class.getField("INFINITE_DURATION");
            return field.getInt(null);
        } catch (ReflectiveOperationException ignored) {
            return Integer.MAX_VALUE;
        }
    }

    private static boolean isInfinitePotionEffect(PotionEffect effect) {
        try {
            Method method = PotionEffect.class.getMethod("isInfinite");
            return Boolean.TRUE.equals(method.invoke(effect));
        } catch (ReflectiveOperationException ignored) {
            return effect.getDuration() < 0 || effect.getDuration() == Integer.MAX_VALUE;
        }
    }

    private static Object invokeOptional(Object target, String methodName, Class<?>[] parameterTypes, Object... args) {
        try {
            Method method = target.getClass().getMethod(methodName, parameterTypes);
            return method.invoke(target, args);
        } catch (NoSuchMethodException ignored) {
            return null;
        } catch (ReflectiveOperationException exception) {
            Bukkit.getLogger().warning("Ошибка вызова " + methodName + ": " + exception.getMessage());
            return null;
        }
    }

    private static NamespacedKey parseModifierKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return null;
        }

        String normalized = rawKey.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        NamespacedKey key = normalized.contains(":")
                ? NamespacedKey.fromString(normalized)
                : NamespacedKey.fromString("suncore:" + normalized);

        if (key == null) {
            Bukkit.getLogger().warning("Неверный id модификатора атрибута: " + rawKey);
        }
        return key;
    }

    private static String stringValue(Map<?, ?> map, String key, String defaultValue) {
        Object value = map.get(key);
        return value == null ? defaultValue : String.valueOf(value);
    }

    private static double doubleValue(Object value) {
        return value instanceof Number number
                ? number.doubleValue()
                : Double.parseDouble(String.valueOf(value));
    }

    private static int intValue(Object value) {
        return value instanceof Number number
                ? number.intValue()
                : Integer.parseInt(String.valueOf(value));
    }

    private static boolean booleanValue(Object value, boolean defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        if (value instanceof Boolean booleanValue) {
            return booleanValue;
        }
        return Boolean.parseBoolean(String.valueOf(value));
    }

    private static boolean isBoolean(String value) {
        return "true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value);
    }

    private record ParsedOperation(AttributeModifier.Operation operation, boolean percentInput) {
    }

    /**
     * Устанавливает, помечен ли предмет как размещённый.
     *
     * @param placed Флаг, указывающий, размещён ли предмет
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder placed(boolean placed) {
        if (!placed) {
            return namespacedKey(ItemStackServices.placedKey(), PersistentDataType.STRING, "value");
        }

        return removeNamespacedKey(ItemStackServices.placedKey());
    }

    /**
     * Применяет несколько зачарований из списка строк в формате "[namespace:]key:level".
     *
     * @param enchantments Список строк с зачарованиями
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder enchantments(List<String> enchantments) {
        if (enchantments == null) return this;
        enchantments.forEach(this::applyEnchantment);
        return this;
    }

    /**
     * Применяет одно зачарование из строки в формате "[namespace:]key:level".
     *
     * @param enchantmentStr Строка с зачарованием для парсинга и применения
     */
    private void applyEnchantment(String enchantmentStr) {
        try {
            String[] parts = enchantmentStr.split(":");
            if (parts.length < 2) {
                Bukkit.getLogger().warning("Неверный формат зачарования: " + enchantmentStr);
                return;
            }

            String enchantName;
            int level;
            if (parts.length == 3) {
                enchantName = parts[0] + ":" + parts[1];
                level = Integer.parseInt(parts[2]);
            } else {
                enchantName = parts[0];
                level = Integer.parseInt(parts[1]);
            }

            Enchantment enchantment = getEnchantmentByName(enchantName);
            if (enchantment == null) {
                Bukkit.getLogger().warning("Неизвестное зачарование: " + enchantName);
                return;
            }

            enchantment(enchantment, level);
        } catch (NumberFormatException e) {
            Bukkit.getLogger().warning("Неверный уровень зачарования в: " + enchantmentStr);
        } catch (Exception e) {
            Bukkit.getLogger().warning("Ошибка при разборе зачарования: " + enchantmentStr);
        }
    }

    /**
     * Находит зачарование по имени или ключу (с поддержкой кастомных неймспейсов).
     *
     * @param name Имя зачарования (может включать неймспейс, например, "suncore:custom_enchant" или "protection")
     * @return Enchantment или null, если не найдено
     */
    private Enchantment getEnchantmentByName(String name) {
        if (name == null || name.isBlank()) return null;

        String normalized = name.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        if (normalized.startsWith("minecraft:")) {
            normalized = normalized.substring("minecraft:".length());
        }

        normalized = switch (normalized.toUpperCase(Locale.ROOT)) {
            case "PROTECTION_ENVIRONMENTAL" -> "protection";
            case "PROTECTION_FIRE" -> "fire_protection";
            case "PROTECTION_FALL" -> "feather_falling";
            case "PROTECTION_EXPLOSIONS" -> "blast_protection";
            case "PROTECTION_PROJECTILE" -> "projectile_protection";
            case "OXYGEN" -> "respiration";
            case "WATER_WORKER" -> "aqua_affinity";
            case "DAMAGE_ALL" -> "sharpness";
            case "DAMAGE_UNDEAD" -> "smite";
            case "DAMAGE_ARTHROPODS" -> "bane_of_arthropods";
            case "LOOT_BONUS_MOBS" -> "looting";
            case "DIG_SPEED" -> "efficiency";
            case "DURABILITY" -> "unbreaking";
            case "LOOT_BONUS_BLOCKS" -> "fortune";
            case "ARROW_DAMAGE" -> "power";
            case "ARROW_KNOCKBACK" -> "punch";
            case "ARROW_FIRE" -> "flame";
            case "ARROW_INFINITE" -> "infinity";
            case "LUCK" -> "luck_of_the_sea";
            default -> normalized;
        };

        NamespacedKey key = NamespacedKey.minecraft(normalized);
        Enchantment enchantment = Enchantment.getByKey(key);
        if (enchantment != null) {
            return enchantment;
        }

        try {
            return Enchantment.getByName(name.toUpperCase(Locale.ROOT));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Enchantment unbreakingEnchantment() {
        return Enchantment.getByKey(NamespacedKey.minecraft("unbreaking"));
    }

    /**
     * Применяет несколько атрибутов из строкового формата.
     */
    public ItemBuilder attributes(List<String> attributes) {
        if (attributes == null) return this;
        return addAttributes(parseAttributes(attributes));
    }

    /**
     * Добавляет атрибуты через современный NamespacedKey-конструктор AttributeModifier.
     */
    public ItemBuilder addAttributes(List<AttributeData> attributes) {
        if (attributes == null || attributes.isEmpty()) return this;

        ItemMeta meta = meta();
        if (meta == null) return this;

        for (AttributeData data : attributes) {
            if (data == null || data.attribute() == null || data.operation() == null || data.slotGroup() == null) {
                continue;
            }

            NamespacedKey baseKey = data.key() != null
                    ? data.key()
                    : new NamespacedKey("suncore", "item_attribute/" + UUID.randomUUID());

            AttributeModifier modernModifier = createModernAttributeModifier(baseKey, data);
            if (modernModifier != null) {
                addAttributeModifier(meta, data.attribute(), modernModifier, baseKey.toString());
                continue;
            }

            List<EquipmentSlot> slots = legacySlots(data.slotGroup());
            if (slots.isEmpty()) {
                Bukkit.getLogger().warning("Слот '" + data.slotGroup().configName()
                        + "' не поддерживается на Minecraft " + Bukkit.getBukkitVersion());
                continue;
            }

            int index = 0;
            for (EquipmentSlot slot : slots) {
                String suffix = slots.size() > 1 ? "/" + index++ : "";
                NamespacedKey modifierKey = suffix.isEmpty()
                        ? baseKey
                        : NamespacedKey.fromString(baseKey.getNamespace() + ":" + baseKey.getKey() + suffix);

                if (modifierKey == null) {
                    modifierKey = baseKey;
                }

                AttributeModifier legacyModifier = createLegacyAttributeModifier(modifierKey, data, slot);
                if (legacyModifier != null) {
                    addAttributeModifier(meta, data.attribute(), legacyModifier, modifierKey.toString());
                }
            }
        }

        return meta(meta);
    }

    private static void addAttributeModifier(ItemMeta meta, Attribute attribute,
                                             AttributeModifier modifier, String modifierId) {
        try {
            meta.addAttributeModifier(attribute, modifier);
        } catch (IllegalArgumentException exception) {
            Bukkit.getLogger().warning("Не удалось добавить атрибут " + serializeAttributeKey(attribute)
                    + " с id " + modifierId + ": " + exception.getMessage());
        }
    }

    private static AttributeModifier createModernAttributeModifier(NamespacedKey key, AttributeData data) {
        if (!VersionHelper.HAS_EQUIPMENT_SLOT_GROUP) {
            return null;
        }

        try {
            Class<?> slotGroupClass = Class.forName("org.bukkit.inventory.EquipmentSlotGroup");
            Object slotGroup = slotGroupClass.getField(data.slotGroup().apiName()).get(null);
            Constructor<AttributeModifier> constructor = AttributeModifier.class.getConstructor(
                    NamespacedKey.class,
                    double.class,
                    AttributeModifier.Operation.class,
                    slotGroupClass
            );
            return constructor.newInstance(key, data.value(), data.operation(), slotGroup);
        } catch (ReflectiveOperationException | LinkageError exception) {
            return null;
        }
    }

    private static AttributeModifier createLegacyAttributeModifier(NamespacedKey key, AttributeData data,
                                                                     EquipmentSlot slot) {
        try {
            Constructor<AttributeModifier> constructor = AttributeModifier.class.getConstructor(
                    UUID.class,
                    String.class,
                    double.class,
                    AttributeModifier.Operation.class,
                    EquipmentSlot.class
            );
            UUID uuid = UUID.nameUUIDFromBytes(key.toString().getBytes(StandardCharsets.UTF_8));
            return constructor.newInstance(uuid, key.toString(), data.value(), data.operation(), slot);
        } catch (ReflectiveOperationException | LinkageError exception) {
            Bukkit.getLogger().warning("Не удалось создать AttributeModifier для " + key
                    + " на Minecraft " + Bukkit.getBukkitVersion() + ": " + exception.getMessage());
            return null;
        }
    }

    /**
     * Получает ItemMeta текущего предмета.
     *
     * @return ItemMeta или null, если не применимо
     */
    public ItemMeta meta() {
        return item.getItemMeta();
    }

    /**
     * Устанавливает ItemMeta для текущего предмета.
     *
     * @param meta ItemMeta для установки
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder meta(ItemMeta meta) {
        item.setItemMeta(meta);
        return this;
    }

    /**
     * Устанавливает пользовательские данные модели для предмета.
     *
     * @param model Значение пользовательских данных модели
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder model(int model) {
        ItemMeta meta = meta();
        if (meta == null) return this;
        meta.setCustomModelData(model);
        return meta(meta);
    }

    /**
     * Добавляет флаги предмета.
     *
     * @param itemFlags Флаги предмета для добавления
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder flags(ItemFlag... itemFlags) {
        ItemMeta meta = meta();
        if (meta == null || itemFlags == null) return this;
        meta.addItemFlags(itemFlags);
        return meta(meta);
    }

    /**
     * Добавляет флаги предмета из строковых представлений.
     *
     * @param itemFlags Названия флагов предмета для добавления
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder flags(String... itemFlags) {
        ItemMeta meta = meta();
        if (meta == null || itemFlags == null) return this;
        Arrays.stream(itemFlags)
                .filter(Objects::nonNull)
                .map(ItemBuilder::parseItemFlag)
                .filter(Objects::nonNull)
                .forEach(meta::addItemFlags);
        return meta(meta);
    }

    private static ItemFlag parseItemFlag(String flagName) {
        if (flagName == null || flagName.isBlank()) {
            return null;
        }

        String normalized = flagName.trim().toUpperCase(Locale.ROOT);
        if (normalized.equals("HIDE_POTION_EFFECTS")) {
            ItemFlag modern = itemFlagByName("HIDE_ADDITIONAL_TOOLTIP");
            if (modern != null) {
                return modern;
            }
        } else if (normalized.equals("HIDE_ADDITIONAL_TOOLTIP") || normalized.equals("HIDE_POTION_CONTENTS")) {
            ItemFlag legacy = itemFlagByName("HIDE_POTION_EFFECTS");
            if (legacy != null) {
                return legacy;
            }
        }

        ItemFlag flag = itemFlagByName(normalized);
        if (flag == null) {
            Bukkit.getLogger().warning("Неизвестный флаг предмета: " + flagName);
        }
        return flag;
    }

    private static ItemFlag itemFlagByName(String name) {
        try {
            return ItemFlag.valueOf(name);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static String potionEffectsFlagName() {
        return itemFlagByName("HIDE_POTION_EFFECTS") != null
                ? "HIDE_POTION_EFFECTS"
                : "HIDE_ADDITIONAL_TOOLTIP";
    }

    /**
     * Добавляет зачарование к предмету.
     *
     * @param enchantment Зачарование для добавления
     * @param level       Уровень зачарования
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder enchantment(Enchantment enchantment, int level) {
        if (enchantment == null) return this;
        ItemMeta meta = meta();
        if (meta == null) return this;
        meta.addEnchant(enchantment, level, true);
        return meta(meta);
    }

    /**
     * Получает отображаемое имя предмета.
     *
     * @return Отображаемое имя или пустая строка, если не установлено
     */
    public String name() {
        ItemMeta meta = meta();
        return meta != null && meta.hasDisplayName() ? meta.getDisplayName() : "";
    }

    /**
     * Устанавливает отображаемое имя предмета.
     *
     * @param name Отображаемое имя для установки
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder name(String name) {
        return name(name, null);
    }

    public ItemBuilder name(String name, OfflinePlayer player) {
        ItemMeta meta = meta();
        if (meta == null || name == null) return this;
        meta.displayName(TextFormatter.component(player, name));
        return meta(meta);
    }

    /**
     * Получает отображаемое имя предмета в формате Adventure Component.
     *
     * @return Component отображаемого имени или пустой Component, если имя не установлено
     */
    public Component componentName() {
        ItemMeta meta = meta();
        if (meta == null || !meta.hasDisplayName() || meta.displayName() == null) {
            return Component.empty();
        }

        return meta.displayName();
    }

    /**
     * Устанавливает отображаемое имя предмета из Adventure Component.
     *
     * @param name Component отображаемого имени
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder name(Component name) {
        ItemMeta meta = meta();
        if (meta == null || name == null) return this;
        meta.displayName(name);
        return meta(meta);
    }

    /**
     * Получает описание (lore) предмета.
     *
     * @return Список строк описания или пустой список, если не установлено
     */
    public List<String> lore() {
        ItemMeta meta = meta();
        return meta != null && meta.getLore() != null ? meta.getLore() : new ArrayList<>();
    }

    /**
     * Получает описание предмета в формате Adventure Component.
     *
     * @return Список компонентов описания или пустой список, если описание не установлено
     */
    public List<Component> componentLore() {
        ItemMeta meta = meta();
        if (meta == null || meta.lore() == null) {
            return new ArrayList<>();
        }

        return new ArrayList<>(meta.lore());
    }

    /**
     * Устанавливает описание (lore) предмета.
     *
     * @param lore Список строк описания для установки
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder lore(List<String> lore) {
        return lore(lore, null);
    }

    public ItemBuilder lore(List<String> lore, OfflinePlayer player) {
        ItemMeta meta = meta();
        if (meta == null || lore == null) {
            return this;
        }

        meta.lore(TextFormatter.components(player, lore));
        return meta(meta);
    }

    /**
     * Устанавливает описание предмета из Adventure Component.
     *
     * @param lore Компоненты описания для установки
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder lore(Component... lore) {
        if (lore == null) {
            return this;
        }

        return componentLore(Arrays.asList(lore));
    }

    /**
     * Устанавливает описание предмета из списка Adventure Component.
     *
     * @param lore Компоненты описания для установки
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder componentLore(List<Component> lore) {
        ItemMeta meta = meta();
        if (meta == null || lore == null) {
            return this;
        }

        meta.lore(lore.stream().filter(Objects::nonNull).collect(Collectors.toList()));
        return meta(meta);
    }

    /**
     * Добавляет строки описания к существующему описанию.
     *
     * @param lore Строки описания для добавления
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder addLore(String... lore) {
        return addLore(null, lore);
    }

    public ItemBuilder addLore(@Nullable OfflinePlayer player, String... lore) {
        if (lore == null) {
            return this;
        }

        ItemMeta meta = meta();
        if (meta == null) {
            return this;
        }

        List<Component> currentLore = componentLore();
        currentLore.addAll(Arrays.stream(lore)
                .filter(Objects::nonNull)
                .map(line -> TextFormatter.component(player, line))
                .toList());
        meta.lore(currentLore);

        return meta(meta);
    }

    /**
     * Добавляет строки описания к существующему описанию.
     *
     * @param lore Строки описания для добавления
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder addLore(List<String> lore) {
        return addLore(lore, null);
    }

    public ItemBuilder addLore(List<String> lore, @Nullable OfflinePlayer player) {
        if (lore == null) {
            return this;
        }

        ItemMeta meta = meta();
        if (meta == null) {
            return this;
        }

        List<Component> currentLore = componentLore();
        currentLore.addAll(lore.stream()
                .filter(Objects::nonNull)
                .map(line -> TextFormatter.component(player, line))
                .toList());
        meta.lore(currentLore);

        return meta(meta);
    }

    /**
     * Добавляет компоненты описания к существующему описанию.
     *
     * @param lore Компоненты описания для добавления
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder addLore(Component... lore) {
        if (lore == null) {
            return this;
        }

        return addComponentLore(Arrays.asList(lore));
    }

    /**
     * Добавляет список Adventure Component к существующему описанию.
     *
     * @param lore Компоненты описания для добавления
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder addComponentLore(List<Component> lore) {
        ItemMeta meta = meta();
        if (meta == null || lore == null) {
            return this;
        }

        List<Component> currentLore = componentLore();
        currentLore.addAll(lore.stream().filter(Objects::nonNull).collect(Collectors.toList()));
        meta.lore(currentLore);

        return meta(meta);
    }

    /**
     * Добавляет строки описания перед существующим описанием.
     *
     * @param lore Строки описания для добавления в начало
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder addLoreAbove(String... lore) {
        return addLoreAbove(null, lore);
    }

    public ItemBuilder addLoreAbove(@Nullable OfflinePlayer player, String... lore) {
        if (lore == null) {
            return this;
        }

        ItemMeta meta = meta();
        if (meta == null) {
            return this;
        }

        List<Component> currentLore = componentLore();
        List<Component> toAdd = Arrays.stream(lore)
                .filter(Objects::nonNull)
                .map(line -> TextFormatter.component(player, line))
                .toList();
        currentLore.addAll(0, toAdd);
        meta.lore(currentLore);

        return meta(meta);
    }

    /**
     * Добавляет компоненты описания перед существующим описанием.
     *
     * @param lore Компоненты описания для добавления в начало
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder addLoreAbove(Component... lore) {
        if (lore == null) {
            return this;
        }

        return addComponentLoreAbove(Arrays.asList(lore));
    }

    /**
     * Добавляет список Adventure Component перед существующим описанием.
     *
     * @param lore Компоненты описания для добавления в начало
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder addComponentLoreAbove(List<Component> lore) {
        ItemMeta meta = meta();
        if (meta == null || lore == null) {
            return this;
        }

        List<Component> currentLore = componentLore();
        currentLore.addAll(0, lore.stream().filter(Objects::nonNull).collect(Collectors.toList()));
        meta.lore(currentLore);

        return meta(meta);
    }

    /**
     * Устанавливает цвет для предметов кожаной брони или зелий.
     *
     * @param color Цвет для установки
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder color(Color color) {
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
     * Скрывает атрибуты предмета.
     *
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder hideAttributes() {
        return flags("HIDE_ATTRIBUTES", "HIDE_DYE", potionEffectsFlagName());
    }

    /**
     * Скрывает зачарования предмета.
     *
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder hideEnchants() {
        return flags(ItemFlag.HIDE_ENCHANTS);
    }

    /**
     * Скрывает эффекты предмета.
     *
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder hideEffects() {
        return flags(potionEffectsFlagName());
    }

    /**
     * Устанавливает, является ли предмет неразрушаемым.
     *
     * @param unbreakable Флаг неразрушаемости
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder unbreakable(boolean unbreakable) {
        ItemMeta meta = meta();
        if (meta == null) return this;
        meta.setUnbreakable(unbreakable);
        return meta(meta);
    }

    /**
     * Устанавливает количество предметов в стеке.
     *
     * @param amount Количество для установки
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder amount(int amount) {
        item.setAmount(Math.max(1, Math.min(amount, item.getMaxStackSize())));
        return this;
    }

    /**
     * Устанавливает материал предмета.
     *
     * @param material Материал для установки
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder material(Material material) {
        item.setType(material != null ? material : Material.AIR);
        return this;
    }

    /**
     * Получает текущий материал предмета.
     *
     * @return Текущий Material
     */
    public Material material() {
        return item.getType();
    }

    /**
     * Получает текущее количество предметов в стеке.
     *
     * @return Текущее количество
     */
    public int amount() {
        return item.getAmount();
    }

    /**
     * Применяет эффект свечения к предмету.
     *
     * @param isGlow Флаг применения эффекта свечения
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder glow(boolean isGlow) {
        ItemMeta meta = meta();
        if (meta == null) {
            return this;
        }

        Enchantment unbreaking = unbreakingEnchantment();
        if (unbreaking == null) {
            return this;
        }

        if (isGlow) {
            meta.addEnchant(unbreaking, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        } else {
            meta.removeEnchant(unbreaking);
            meta.removeItemFlags(ItemFlag.HIDE_ENCHANTS);
        }

        meta(meta);
        return hideEnchants();
    }

    /**
     * Добавляет пару ключ-значение постоянных данных к предмету.
     *
     * @param key   NamespacedKey для данных
     * @param type  Тип постоянных данных
     * @param value Значение для установки
     * @param <T>   Примитивный тип
     * @param <Z>   Сложный тип
     * @return Этот экземпляр ItemBuilder
     */
    public <T, Z> ItemBuilder namespacedKey(NamespacedKey key, PersistentDataType<T, Z> type, Z value) {
        ItemMeta meta = meta();
        if (meta == null || key == null || type == null || value == null) return this;
        meta.getPersistentDataContainer().set(key, type, value);
        return meta(meta);
    }

    /**
     * Получает значение постоянных данных предмета.
     *
     * @param key  NamespacedKey для запроса
     * @param type Тип постоянных данных
     * @param <T>  Примитивный тип
     * @param <Z>  Сложный тип
     * @return Значение или null, если не найдено
     */
    public <T, Z> Z getNamespacedKey(NamespacedKey key, PersistentDataType<T, Z> type) {
        ItemMeta meta = meta();
        if (meta == null || key == null || type == null) return null;
        return meta.getPersistentDataContainer().get(key, type);
    }

    /**
     * Проверяет, есть ли ключ постоянных данных.
     *
     * @param key  NamespacedKey для проверки
     * @param type Тип постоянных данных
     * @param <T>  Примитивный тип
     * @param <Z>  Сложный тип
     * @return True, если ключ существует, иначе false
     */
    public <T, Z> boolean hasNamespacedKey(NamespacedKey key, PersistentDataType<T, Z> type) {
        ItemMeta meta = meta();
        if (meta == null || key == null || type == null) return false;
        return meta.getPersistentDataContainer().has(key, type);
    }

    /**
     * Удаляет ключ постоянных данных из предмета.
     *
     * @param key NamespacedKey для удаления
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder removeNamespacedKey(NamespacedKey key) {
        ItemMeta meta = meta();
        if (meta == null || key == null) return this;
        meta.getPersistentDataContainer().remove(key);
        return meta(meta);
    }

    /**
     * Сохраняет свойства предмета в секцию конфигурации.
     *
     * @param section Секция конфигурации для сохранения
     * @return Этот экземпляр ItemBuilder
     */
    public ItemBuilder save(ConfigurationSection section) {
        if (section == null) return this;

        section.set("material", item.getType().name());
        section.set("amount", item.getAmount());

        ItemMeta meta = meta();
        if (meta != null) {
            if (meta.hasDisplayName()) {
                section.set("display_name", StringColorize.convertMinecraftColorCodes(name()));
            }

            if (meta.hasLore()) {
                section.set("lore", lore().stream().map(StringColorize::convertMinecraftColorCodes).collect(Collectors.toList()));
            }

            if (meta.hasCustomModelData()) {
                section.set("model_data", meta.getCustomModelData());
            }

            Set<ItemFlag> flags = meta.getItemFlags();
            if (!flags.isEmpty()) {
                section.set("item_flags", flags.stream()
                        .map(ItemFlag::name)
                        .collect(Collectors.toList()));
            }

            if (!meta.getEnchants().isEmpty()) {
                List<String> enchantList = meta.getEnchants().entrySet().stream()
                        .map(entry -> {
                            NamespacedKey key = entry.getKey().getKey();
                            return key.getNamespace() + ":" + key.getKey() + ":" + entry.getValue();
                        })
                        .collect(Collectors.toList());
                section.set("enchantments", enchantList);
            }

            if (meta.hasAttributeModifiers()) {
                List<Map<String, Object>> attributes = meta.getAttributeModifiers().entries().stream()
                        .map(entry -> serializeAttribute(entry.getKey(), entry.getValue()))
                        .collect(Collectors.toList());
                section.set("attributes", attributes);
            } else {
                section.set("attributes", null);
            }

            if (meta instanceof LeatherArmorMeta leatherMeta) {
                Color color = leatherMeta.getColor();
                section.set("color", String.format("%d,%d,%d", color.getRed(), color.getGreen(), color.getBlue()));
            } else if (meta instanceof PotionMeta potionMeta && potionMeta.getColor() != null) {
                Color color = potionMeta.getColor();
                section.set("color", String.format("%d,%d,%d", color.getRed(), color.getGreen(), color.getBlue()));
            }

            if (meta instanceof PotionMeta potionMeta) {
                savePotionMeta(section, potionMeta);
            } else {
                section.set("effects", null);
                section.set("potion_type", null);
                section.set("potion_duration_scale", null);
                section.set("potion_custom_name", null);
            }

            Enchantment unbreaking = unbreakingEnchantment();
            section.set("glow", unbreaking != null
                    && meta.hasEnchant(unbreaking)
                    && meta.getEnchantLevel(unbreaking) == 1
                    && meta.hasItemFlag(ItemFlag.HIDE_ENCHANTS));

            if (meta.isUnbreakable()) {
                section.set("unbreakable", true);
            }
        }

        return this;
    }

    /**
     * Создаёт и возвращает финальный ItemStack.
     *
     * @return Клонированный ItemStack со всеми модификациями
     */
    public ItemStack build() {
        return item.clone();
    }

    private static Map<String, Object> serializeAttribute(Attribute attribute, AttributeModifier modifier) {
        Map<String, Object> serialized = new LinkedHashMap<>();
        serialized.put("id", getModifierId(modifier));
        serialized.put("slot", getModifierSlotGroup(modifier));
        serialized.put("attribute", serializeAttributeKey(attribute));

        switch (modifier.getOperation()) {
            case ADD_NUMBER -> {
                serialized.put("operation", "value");
                serialized.put("value", modifier.getAmount());
            }
            case ADD_SCALAR -> {
                serialized.put("operation", "percent");
                serialized.put("value", modifier.getAmount() * 100.0D);
            }
            case MULTIPLY_SCALAR_1 -> {
                serialized.put("operation", "multiply_percent");
                serialized.put("value", modifier.getAmount() * 100.0D);
            }
        }

        return serialized;
    }

    private static String getModifierId(AttributeModifier modifier) {
        try {
            Method getKey = modifier.getClass().getMethod("getKey");
            Object key = getKey.invoke(modifier);
            if (key instanceof NamespacedKey namespacedKey) {
                return namespacedKey.toString();
            }
        } catch (ReflectiveOperationException ignored) {
        }

        String name = modifier.getName();
        if (name != null && NamespacedKey.fromString(name) != null) {
            return name;
        }

        try {
            return "suncore:legacy_" + modifier.getUniqueId().toString().toLowerCase(Locale.ROOT);
        } catch (Throwable ignored) {
            return "suncore:attribute_" + UUID.randomUUID();
        }
    }

    private static String getModifierSlotGroup(AttributeModifier modifier) {
        try {
            Method getSlotGroup = modifier.getClass().getMethod("getSlotGroup");
            Object group = getSlotGroup.invoke(modifier);
            if (group != null) {
                return modernSlotGroupName(group);
            }
        } catch (ReflectiveOperationException ignored) {
        }

        try {
            return toSlotGroup(modifier.getSlot()).configName();
        } catch (Throwable ignored) {
            return "any";
        }
    }

    private static String modernSlotGroupName(Object group) {
        try {
            Class<?> type = group.getClass();
            for (SlotGroup slotGroup : SlotGroup.values()) {
                try {
                    Object constant = type.getField(slotGroup.apiName()).get(null);
                    if (group.equals(constant)) {
                        return slotGroup.configName();
                    }
                } catch (NoSuchFieldException ignored) {
                }
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return "any";
    }

    private static String serializeAttributeKey(Attribute attribute) {
        String name = null;
        try {
            Method nameMethod = attribute.getClass().getMethod("name");
            Object value = nameMethod.invoke(attribute);
            if (value != null) {
                name = String.valueOf(value);
            }
        } catch (ReflectiveOperationException ignored) {
        }

        if (name == null) {
            try {
                Method getKey = attribute.getClass().getMethod("getKey");
                Object key = getKey.invoke(attribute);
                return key instanceof NamespacedKey namespacedKey
                        ? canonicalizeAttributeKey(namespacedKey.toString())
                        : String.valueOf(attribute);
            } catch (ReflectiveOperationException exception) {
                return String.valueOf(attribute);
            }
        }

        name = name.toUpperCase(Locale.ROOT);
        if (name.startsWith("GENERIC_")) {
            name = name.substring("GENERIC_".length());
        } else if (name.equals("HORSE_JUMP_STRENGTH")) {
            name = "JUMP_STRENGTH";
        } else if (name.equals("ZOMBIE_SPAWN_REINFORCEMENTS")) {
            name = "SPAWN_REINFORCEMENTS";
        }

        return "minecraft:" + name.toLowerCase(Locale.ROOT);
    }

    private static String canonicalizeAttributeKey(String key) {
        String normalized = key.toLowerCase(Locale.ROOT);
        normalized = normalized.replace("minecraft:generic.", "minecraft:");
        normalized = normalized.replace("minecraft:horse.jump_strength", "minecraft:jump_strength");
        normalized = normalized.replace("minecraft:zombie.spawn_reinforcements", "minecraft:spawn_reinforcements");
        return normalized;
    }

    private static void savePotionMeta(ConfigurationSection section, PotionMeta potionMeta) {
        section.set("potion_type", getBasePotionTypeCompat(potionMeta));

        Object hasDurationScale = invokeOptional(potionMeta, "hasDurationScale", new Class<?>[0]);
        if (Boolean.TRUE.equals(hasDurationScale)) {
            section.set("potion_duration_scale",
                    invokeOptional(potionMeta, "getDurationScale", new Class<?>[0]));
        } else {
            section.set("potion_duration_scale", null);
        }

        Object hasCustomName = invokeOptional(potionMeta, "hasCustomName", new Class<?>[0]);
        if (Boolean.TRUE.equals(hasCustomName)) {
            section.set("potion_custom_name",
                    invokeOptional(potionMeta, "getCustomName", new Class<?>[0]));
        } else {
            section.set("potion_custom_name", null);
        }

        if (!potionMeta.hasCustomEffects()) {
            section.set("effects", null);
            return;
        }

        List<Map<String, Object>> effects = potionMeta.getCustomEffects().stream()
                .map(ItemBuilder::serializePotionEffect)
                .collect(Collectors.toList());
        section.set("effects", effects);
    }

    private static String getBasePotionTypeCompat(PotionMeta potionMeta) {
        try {
            Method hasBasePotionType = potionMeta.getClass().getMethod("hasBasePotionType");
            if (Boolean.TRUE.equals(hasBasePotionType.invoke(potionMeta))) {
                Method getBasePotionType = potionMeta.getClass().getMethod("getBasePotionType");
                Object type = getBasePotionType.invoke(potionMeta);
                if (type instanceof PotionType potionType) {
                    return "minecraft:" + potionType.name().toLowerCase(Locale.ROOT);
                }
            }
        } catch (NoSuchMethodException ignored) {
        } catch (ReflectiveOperationException exception) {
            Bukkit.getLogger().warning("Не удалось сохранить base potion type: " + exception.getMessage());
        }

        try {
            PotionData data = potionMeta.getBasePotionData();
            if (data == null || data.getType() == null) {
                return null;
            }

            String base = switch (data.getType().name()) {
                case "SPEED" -> "swiftness";
                case "JUMP" -> "leaping";
                case "INSTANT_HEAL" -> "healing";
                case "INSTANT_DAMAGE" -> "harming";
                case "REGEN" -> "regeneration";
                default -> data.getType().name().toLowerCase(Locale.ROOT);
            };

            if (data.isExtended()) {
                base = "long_" + base;
            } else if (data.isUpgraded()) {
                base = "strong_" + base;
            }
            return "minecraft:" + base;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Map<String, Object> serializePotionEffect(PotionEffect effect) {
        Map<String, Object> serialized = new LinkedHashMap<>();
        serialized.put("type", serializePotionEffectType(effect.getType()));
        serialized.put("duration", isInfinitePotionEffect(effect) ? "infinite" : effect.getDuration());
        serialized.put("amplifier", effect.getAmplifier());
        serialized.put("ambient", effect.isAmbient());
        serialized.put("particles", effect.hasParticles());
        serialized.put("icon", effect.hasIcon());
        return serialized;
    }

    private static String serializePotionEffectType(PotionEffectType type) {
        try {
            Method getKey = type.getClass().getMethod("getKey");
            Object key = getKey.invoke(type);
            if (key instanceof NamespacedKey namespacedKey) {
                return namespacedKey.toString();
            }
        } catch (ReflectiveOperationException ignored) {
        }

        String name = type.getName();
        if (name == null) {
            return "minecraft:unknown";
        }

        String modern = switch (name.toUpperCase(Locale.ROOT)) {
            case "SLOW" -> "slowness";
            case "FAST_DIGGING" -> "haste";
            case "SLOW_DIGGING" -> "mining_fatigue";
            case "INCREASE_DAMAGE" -> "strength";
            case "HEAL" -> "instant_health";
            case "HARM" -> "instant_damage";
            case "JUMP" -> "jump_boost";
            case "CONFUSION" -> "nausea";
            case "DAMAGE_RESISTANCE" -> "resistance";
            default -> name.toLowerCase(Locale.ROOT);
        };
        return "minecraft:" + modern;
    }

    private enum SlotGroup {
        MAINHAND("mainhand", "MAINHAND"),
        OFFHAND("offhand", "OFFHAND"),
        HAND("hands", "HAND"),
        HEAD("head", "HEAD"),
        CHEST("chest", "CHEST"),
        LEGS("legs", "LEGS"),
        FEET("feet", "FEET"),
        ARMOR("armor", "ARMOR"),
        SADDLE("saddle", "SADDLE"),
        ANY("any", "ANY");

        private final String configName;
        private final String apiName;

        SlotGroup(String configName, String apiName) {
            this.configName = configName;
            this.apiName = apiName;
        }

        public String configName() {
            return configName;
        }

        public String apiName() {
            return apiName;
        }
    }

    private record LegacyPotionSpec(PotionType type, boolean extended, boolean upgraded) {
    }

    /**
     * Данные атрибута. Старые конструкторы через EquipmentSlot сохранены для совместимости.
     */
    public static final class AttributeData {
        private final NamespacedKey key;
        private final EquipmentSlot slot;
        private final SlotGroup slotGroup;
        private final Attribute attribute;
        private final AttributeModifier.Operation operation;
        private final double value;

        public AttributeData(EquipmentSlot slot, Attribute attribute, AttributeModifier.Operation operation, double value) {
            this(null, toSlotGroup(slot), attribute, operation, value);
        }

        public AttributeData(EquipmentSlot slot, Attribute attribute, double value) {
            this(slot, attribute, AttributeModifier.Operation.ADD_NUMBER, value);
        }

        private AttributeData(SlotGroup slotGroup, Attribute attribute,
                              AttributeModifier.Operation operation, double value) {
            this(null, slotGroup, attribute, operation, value);
        }

        private AttributeData(NamespacedKey key, SlotGroup slotGroup, Attribute attribute,
                              AttributeModifier.Operation operation, double value) {
            this.key = key;
            this.slotGroup = slotGroup == null ? SlotGroup.ANY : slotGroup;
            this.slot = parseExactSlot(this.slotGroup);
            this.attribute = attribute;
            this.operation = operation == null ? AttributeModifier.Operation.ADD_NUMBER : operation;
            this.value = value;
        }

        public NamespacedKey key() {
            return key;
        }

        public EquipmentSlot slot() {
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
    }
}
