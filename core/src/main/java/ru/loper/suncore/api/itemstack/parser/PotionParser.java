package ru.loper.suncore.api.itemstack.parser;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.experimental.UtilityClass;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionData;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.jetbrains.annotations.Nullable;

/**
 * Разбор и сохранение зельевой части предмета.
 *
 * <p>Эффект строкой: {@code [namespace:]type:duration:amplifier}
 * или {@code [namespace:]type:duration:amplifier:ambient:particles:icon}.
 * Эффект секцией: ключи {@code type}, {@code duration}/{@code duration_seconds},
 * {@code amplifier}/{@code level}, {@code ambient}, {@code particles}, {@code icon}.
 * Длительность принимает тики, {@code 30s}, {@code 600t} и {@code infinite}.</p>
 */
@UtilityClass
public class PotionParser {

    public List<PotionEffect> parseEffects(@Nullable List<?> effects) {
        if (effects == null || effects.isEmpty()) {
            return List.of();
        }

        List<PotionEffect> parsed = new ArrayList<>(effects.size());
        for (Object rawEffect : effects) {
            PotionEffect effect = parseEffect(rawEffect);
            if (effect != null) {
                parsed.add(effect);
            }
        }
        return parsed;
    }

    public @Nullable PotionEffect parseEffect(@Nullable Object rawEffect) {
        if (rawEffect instanceof String string) {
            return parseEffectString(string);
        }

        if (!(rawEffect instanceof Map<?, ?> map)) {
            Bukkit.getLogger().warning("Неверный формат эффекта: " + rawEffect);
            return null;
        }

        try {
            String effectName = ConfigValues.string(map, "type", ConfigValues.string(map, "effect", null));
            PotionEffectType type = parseEffectType(effectName);
            if (type == null) {
                Bukkit.getLogger().warning("Неизвестный тип эффекта: " + effectName);
                return null;
            }

            int duration = map.containsKey("duration_seconds")
                    ? (int) Math.round(ConfigValues.toDouble(map.get("duration_seconds")) * 20.0D)
                    : parseDuration(map.get("duration"));

            int amplifier;
            if (map.containsKey("amplifier")) {
                amplifier = ConfigValues.toInt(map.get("amplifier"));
            } else if (map.containsKey("level")) {
                amplifier = Math.max(0, ConfigValues.toInt(map.get("level")) - 1);
            } else {
                amplifier = 0;
            }

            return new PotionEffect(
                    type,
                    duration,
                    amplifier,
                    ConfigValues.toBoolean(map.get("ambient"), false),
                    ConfigValues.toBoolean(map.get("particles"), true),
                    ConfigValues.toBoolean(map.get("icon"), true));
        } catch (RuntimeException exception) {
            Bukkit.getLogger().warning("Ошибка при разборе эффекта " + rawEffect + ": " + exception.getMessage());
            return null;
        }
    }

    public @Nullable PotionEffect parseEffectString(@Nullable String effectString) {
        if (effectString == null || effectString.isBlank()) {
            return null;
        }

        try {
            String[] parts = effectString.trim().split(":");
            boolean extended = parts.length >= 6
                    && ConfigValues.isBoolean(parts[parts.length - 1])
                    && ConfigValues.isBoolean(parts[parts.length - 2])
                    && ConfigValues.isBoolean(parts[parts.length - 3]);

            int typeEnd = parts.length - (extended ? 5 : 2);
            if (typeEnd <= 0) {
                Bukkit.getLogger().warning("Неверный формат эффекта: " + effectString);
                return null;
            }

            String typeName = String.join(":", Arrays.copyOfRange(parts, 0, typeEnd));
            PotionEffectType type = parseEffectType(typeName);
            if (type == null) {
                Bukkit.getLogger().warning("Неизвестный тип эффекта: " + typeName);
                return null;
            }

            return new PotionEffect(
                    type,
                    parseDuration(parts[typeEnd]),
                    Integer.parseInt(parts[typeEnd + 1]),
                    extended && Boolean.parseBoolean(parts[typeEnd + 2]),
                    !extended || Boolean.parseBoolean(parts[typeEnd + 3]),
                    !extended || Boolean.parseBoolean(parts[typeEnd + 4]));
        } catch (RuntimeException exception) {
            Bukkit.getLogger().warning("Ошибка при разборе эффекта '" + effectString + "': " + exception.getMessage());
            return null;
        }
    }

    public @Nullable PotionEffectType parseEffectType(@Nullable String effectName) {
        if (effectName == null || effectName.isBlank()) {
            return null;
        }

        String normalized =
                effectName.trim().toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        if (normalized.startsWith("minecraft:")) {
            normalized = normalized.substring("minecraft:".length());
        }

        String legacyName =
                switch (normalized) {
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

    public int parseDuration(@Nullable Object rawDuration) {
        if (rawDuration == null) {
            return 0;
        }

        if (rawDuration instanceof Number number) {
            return number.intValue();
        }

        String value = String.valueOf(rawDuration).trim().toLowerCase(Locale.ROOT);
        if (value.equals("infinite") || value.equals("infinity") || value.equals("inf")) {
            return infiniteDuration();
        }
        if (value.endsWith("s")) {
            return (int) Math.round(Double.parseDouble(value.substring(0, value.length() - 1)) * 20.0D);
        }
        if (value.endsWith("t")) {
            return Integer.parseInt(value.substring(0, value.length() - 1));
        }
        return Integer.parseInt(value);
    }

    public void applyBaseType(PotionMeta potionMeta, @Nullable String rawType) {
        if (rawType == null || rawType.isBlank()) {
            return;
        }

        try {
            Method setBasePotionType = PotionMeta.class.getMethod("setBasePotionType", PotionType.class);
            PotionType modernType = parseType(rawType);
            if (modernType != null) {
                setBasePotionType.invoke(potionMeta, modernType);
                return;
            }
        } catch (NoSuchMethodException ignored) {
        } catch (ReflectiveOperationException exception) {
            Bukkit.getLogger()
                    .warning("Не удалось установить potion_type '" + rawType + "': " + exception.getMessage());
            return;
        }

        LegacyPotionSpec spec = parseLegacySpec(rawType);
        if (spec == null) {
            Bukkit.getLogger()
                    .warning("Неизвестный potion_type для версии " + Bukkit.getBukkitVersion() + ": " + rawType);
            return;
        }

        try {
            potionMeta.setBasePotionData(new PotionData(spec.type(), spec.extended(), spec.upgraded()));
        } catch (IllegalArgumentException exception) {
            Bukkit.getLogger().warning("Некорректный potion_type '" + rawType + "': " + exception.getMessage());
        }
    }

    public void applySection(PotionMeta potionMeta, ConfigurationSection section) {
        if (section.contains("potion_type")) {
            applyBaseType(potionMeta, section.getString("potion_type"));
        }

        if (section.contains("potion_duration_scale")) {
            ConfigValues.invokeOptional(potionMeta, "setDurationScale", new Class<?>[] {float.class}, (float)
                    section.getDouble("potion_duration_scale"));
        }

        if (section.contains("potion_custom_name")) {
            ConfigValues.invokeOptional(
                    potionMeta,
                    "setCustomName",
                    new Class<?>[] {String.class},
                    section.getString("potion_custom_name"));
        }

        for (PotionEffect effect : parseEffects(section.getList("effects"))) {
            potionMeta.addCustomEffect(effect, true);
        }
    }

    public void save(ConfigurationSection section, PotionMeta potionMeta) {
        section.set("potion_type", baseTypeName(potionMeta));

        Object hasDurationScale = ConfigValues.invokeOptional(potionMeta, "hasDurationScale", new Class<?>[0]);
        section.set(
                "potion_duration_scale",
                Boolean.TRUE.equals(hasDurationScale)
                        ? ConfigValues.invokeOptional(potionMeta, "getDurationScale", new Class<?>[0])
                        : null);

        Object hasCustomName = ConfigValues.invokeOptional(potionMeta, "hasCustomName", new Class<?>[0]);
        section.set(
                "potion_custom_name",
                Boolean.TRUE.equals(hasCustomName)
                        ? ConfigValues.invokeOptional(potionMeta, "getCustomName", new Class<?>[0])
                        : null);

        if (!potionMeta.hasCustomEffects()) {
            section.set("effects", null);
            return;
        }

        section.set(
                "effects",
                potionMeta.getCustomEffects().stream()
                        .map(PotionParser::serializeEffect)
                        .toList());
    }

    public void clear(ConfigurationSection section) {
        section.set("effects", null);
        section.set("potion_type", null);
        section.set("potion_duration_scale", null);
        section.set("potion_custom_name", null);
    }

    public boolean isInfinite(PotionEffect effect) {
        try {
            Method method = PotionEffect.class.getMethod("isInfinite");
            return Boolean.TRUE.equals(method.invoke(effect));
        } catch (ReflectiveOperationException ignored) {
            return effect.getDuration() < 0 || effect.getDuration() == Integer.MAX_VALUE;
        }
    }

    private @Nullable PotionType parseType(String potionTypeName) {
        if (potionTypeName.isBlank()) {
            return null;
        }

        String name = normalizeTypeName(potionTypeName);
        try {
            return PotionType.valueOf(name);
        } catch (IllegalArgumentException ignored) {
        }

        String modernAlias =
                switch (name) {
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

    private String normalizeTypeName(String potionTypeName) {
        String normalized =
                potionTypeName.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        return normalized.startsWith("MINECRAFT:") ? normalized.substring("MINECRAFT:".length()) : normalized;
    }

    private @Nullable LegacyPotionSpec parseLegacySpec(String rawType) {
        String name = normalizeTypeName(rawType);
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
            if ((extended && !type.isExtendable()) || (upgraded && !type.isUpgradeable())) {
                return null;
            }
            return new LegacyPotionSpec(type, extended, upgraded);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private int infiniteDuration() {
        try {
            Field field = PotionEffect.class.getField("INFINITE_DURATION");
            return field.getInt(null);
        } catch (ReflectiveOperationException ignored) {
            return Integer.MAX_VALUE;
        }
    }

    private @Nullable String baseTypeName(PotionMeta potionMeta) {
        try {
            Method hasBasePotionType = PotionMeta.class.getMethod("hasBasePotionType");
            if (Boolean.TRUE.equals(hasBasePotionType.invoke(potionMeta))) {
                Method getBasePotionType = PotionMeta.class.getMethod("getBasePotionType");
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

            String base =
                    switch (data.getType().name()) {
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
        } catch (RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    private Map<String, Object> serializeEffect(PotionEffect effect) {
        Map<String, Object> serialized = new LinkedHashMap<>();
        serialized.put("type", serializeEffectType(effect.getType()));
        serialized.put("duration", isInfinite(effect) ? "infinite" : effect.getDuration());
        serialized.put("amplifier", effect.getAmplifier());
        serialized.put("ambient", effect.isAmbient());
        serialized.put("particles", effect.hasParticles());
        serialized.put("icon", effect.hasIcon());
        return serialized;
    }

    private String serializeEffectType(PotionEffectType type) {
        try {
            Method getKey = PotionEffectType.class.getMethod("getKey");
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

        String modern =
                switch (name.toUpperCase(Locale.ROOT)) {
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

    private record LegacyPotionSpec(PotionType type, boolean extended, boolean upgraded) {}
}
