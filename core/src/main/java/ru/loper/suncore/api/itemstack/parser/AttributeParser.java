package ru.loper.suncore.api.itemstack.parser;

import lombok.experimental.UtilityClass;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.inventory.EquipmentSlot;
import org.jetbrains.annotations.Nullable;
import ru.loper.suncore.api.itemstack.ItemBuilder;
import ru.loper.suncore.api.utilities.VersionHelper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Разбор и сериализация атрибутов предмета.
 *
 * <p>Поддерживаются два формата записи в конфиге.</p>
 *
 * <p>Строковый:</p>
 * <pre>
 * slot:attribute:value
 * slot:attribute:operation:value
 * mainhand:minecraft:attack_damage:percent:10
 * </pre>
 *
 * <p>Секцией:</p>
 * <pre>
 * - slot: mainhand
 *   attribute: attack_damage
 *   operation: percent
 *   value: 10
 *   id: myplugin:sword_damage
 * </pre>
 *
 * <p>Операции: {@code value} (плоское число), {@code percent} (проценты к базе),
 * {@code multiply_percent} (мультипликативные проценты), а также «сырые» имена Bukkit.</p>
 */
@UtilityClass
public class AttributeParser {

    public List<ItemBuilder.AttributeData> parseStrings(@Nullable List<String> attributeStrings) {
        if (attributeStrings == null || attributeStrings.isEmpty()) {
            return Collections.emptyList();
        }

        return attributeStrings.stream()
                .map(AttributeParser::parseString)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }

    /**
     * Разбирает список, элементы которого могут быть строками или секциями.
     */
    public List<ItemBuilder.AttributeData> parseAny(@Nullable List<?> attributes) {
        if (attributes == null || attributes.isEmpty()) {
            return Collections.emptyList();
        }

        List<ItemBuilder.AttributeData> parsed = new ArrayList<>(attributes.size());
        for (Object rawAttribute : attributes) {
            ItemBuilder.AttributeData data = parse(rawAttribute);
            if (data != null) {
                parsed.add(data);
            }
        }
        return parsed;
    }

    public @Nullable ItemBuilder.AttributeData parse(@Nullable Object rawAttribute) {
        if (rawAttribute instanceof String string) {
            return parseString(string);
        }

        if (!(rawAttribute instanceof Map<?, ?> map)) {
            Bukkit.getLogger().warning("Неверный формат атрибута: " + rawAttribute);
            return null;
        }

        try {
            String attributeName = ConfigValues.string(map, "attribute", ConfigValues.string(map, "name", null));
            if (attributeName == null || attributeName.isBlank()) {
                Bukkit.getLogger().warning("У атрибута не указан attribute: " + rawAttribute);
                return null;
            }

            SlotGroup slotGroup = SlotGroup.parse(ConfigValues.string(map, "slot", "mainhand"));
            Attribute attribute = parseAttribute(attributeName);
            if (slotGroup == null || attribute == null) {
                Bukkit.getLogger().warning("Не удалось разобрать атрибут: " + rawAttribute);
                return null;
            }

            String operationName = ConfigValues.string(map, "operation", ConfigValues.string(map, "type", "value"));
            ParsedOperation operation = parseOperation(operationName);
            if (operation == null) {
                Bukkit.getLogger().warning("Неизвестная операция атрибута: " + operationName);
                return null;
            }

            Object rawValue = map.containsKey("value") ? map.get("value") : map.get("amount");
            if (rawValue == null) {
                Bukkit.getLogger().warning("У атрибута не указан value/amount: " + rawAttribute);
                return null;
            }

            double configuredValue = ConfigValues.toDouble(rawValue);
            double modifierAmount = operation.percentInput() ? configuredValue / 100.0D : configuredValue;

            NamespacedKey key = parseModifierKey(ConfigValues.string(map, "id", ConfigValues.string(map, "key", null)));
            return new ItemBuilder.AttributeData(key, slotGroup, attribute, operation.operation(), modifierAmount);
        } catch (RuntimeException exception) {
            Bukkit.getLogger().warning("Ошибка при разборе атрибута " + rawAttribute + ": " + exception.getMessage());
            return null;
        }
    }

    public @Nullable ItemBuilder.AttributeData parseString(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        try {
            String[] parts = value.trim().split(":");
            if (parts.length < 3) {
                Bukkit.getLogger().warning("Неверный формат атрибута: " + value);
                return null;
            }

            SlotGroup slotGroup = SlotGroup.parse(parts[0]);
            if (slotGroup == null) {
                Bukkit.getLogger().warning("Неизвестный слот атрибута: " + parts[0]);
                return null;
            }

            int valueIndex = parts.length - 1;
            double configuredValue = Double.parseDouble(parts[valueIndex]);

            ParsedOperation operation = null;
            int operationIndex = valueIndex - 1;
            if (operationIndex > 0) {
                operation = parseOperation(parts[operationIndex]);
            }

            int attributeEnd = operation != null ? operationIndex : valueIndex;
            if (attributeEnd <= 1) {
                Bukkit.getLogger().warning("Не указан attribute в строке: " + value);
                return null;
            }

            String attributeName = String.join(":", Arrays.copyOfRange(parts, 1, attributeEnd));
            Attribute attribute = parseAttribute(attributeName);
            if (attribute == null) {
                Bukkit.getLogger().warning("Неизвестный атрибут: " + attributeName);
                return null;
            }

            if (operation == null) {
                operation = new ParsedOperation(AttributeModifier.Operation.ADD_NUMBER, false);
            }

            double modifierAmount = operation.percentInput() ? configuredValue / 100.0D : configuredValue;
            return new ItemBuilder.AttributeData(null, slotGroup, attribute, operation.operation(), modifierAmount);
        } catch (RuntimeException exception) {
            Bukkit.getLogger().warning("Неверный формат атрибута '" + value + "': " + exception.getMessage());
            return null;
        }
    }

    /**
     * Ищет атрибут по имени с учётом переезда на registry в 1.20.5+
     * и старого префикса {@code GENERIC_}.
     */
    public @Nullable Attribute parseAttribute(@Nullable String attributeName) {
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
            case "JUMP_STRENGTH" -> candidates.add("HORSE_JUMP_STRENGTH");
            case "SPAWN_REINFORCEMENTS" -> candidates.add("ZOMBIE_SPAWN_REINFORCEMENTS");
            default -> {
            }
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

    public @Nullable ParsedOperation parseOperation(@Nullable String operationName) {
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

    public @Nullable NamespacedKey parseModifierKey(@Nullable String rawKey) {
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

    /**
     * Создаёт модификатор через {@code EquipmentSlotGroup} (1.20.5+).
     *
     * @return модификатор или {@code null}, если API версии сервера его не поддерживает
     */
    public @Nullable AttributeModifier createModernModifier(NamespacedKey key, ItemBuilder.AttributeData data) {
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

    /**
     * Создаёт модификатор через устаревший UUID-конструктор (до 1.20.5).
     * UUID детерминированно выводится из ключа, чтобы повторная сборка предмета
     * не плодила дубликаты модификаторов.
     */
    public @Nullable AttributeModifier createLegacyModifier(NamespacedKey key, ItemBuilder.AttributeData data,
                                                            @Nullable EquipmentSlot slot) {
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

    public Map<String, Object> serialize(Attribute attribute, AttributeModifier modifier) {
        Map<String, Object> serialized = new LinkedHashMap<>();
        serialized.put("id", modifierId(modifier));
        serialized.put("slot", modifierSlotGroup(modifier));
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

    public String serializeAttributeKey(Attribute attribute) {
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

    private String canonicalizeAttributeKey(String key) {
        return key.toLowerCase(Locale.ROOT)
                .replace("minecraft:generic.", "minecraft:")
                .replace("minecraft:horse.jump_strength", "minecraft:jump_strength")
                .replace("minecraft:zombie.spawn_reinforcements", "minecraft:spawn_reinforcements");
    }

    private String modifierId(AttributeModifier modifier) {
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
        } catch (RuntimeException | LinkageError ignored) {
            return "suncore:attribute_" + UUID.randomUUID();
        }
    }

    private String modifierSlotGroup(AttributeModifier modifier) {
        try {
            Method getSlotGroup = modifier.getClass().getMethod("getSlotGroup");
            Object group = getSlotGroup.invoke(modifier);
            if (group != null) {
                return modernSlotGroupName(group);
            }
        } catch (ReflectiveOperationException ignored) {
        }

        try {
            return SlotGroup.fromSlot(modifier.getSlot()).configName();
        } catch (RuntimeException | LinkageError ignored) {
            return SlotGroup.ANY.configName();
        }
    }

    private String modernSlotGroupName(Object group) {
        Class<?> type = group.getClass();
        for (SlotGroup slotGroup : SlotGroup.values()) {
            try {
                Object constant = type.getField(slotGroup.apiName()).get(null);
                if (group.equals(constant)) {
                    return slotGroup.configName();
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }
        return SlotGroup.ANY.configName();
    }

    /**
     * Операция модификатора вместе с признаком «значение задано в процентах».
     */
    public record ParsedOperation(AttributeModifier.Operation operation, boolean percentInput) {
    }
}
