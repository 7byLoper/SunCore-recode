package ru.loper.suncore.api.itemstack.parser;

import lombok.experimental.UtilityClass;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Разбор зачарований из строк вида {@code [namespace:]key:level}.
 * Поддерживаются кастомные неймспейсы (например {@code sunenchants:vampirism})
 * и старые Bukkit-имена ({@code DAMAGE_ALL}).
 */
@UtilityClass
public class EnchantmentParser {

    /**
     * Разбирает строку {@code [namespace:]key:level}.
     * Уровнем считается последний сегмент, всё остальное — ключ зачарования,
     * поэтому неймспейс с двоеточием разбирается корректно.
     *
     * @return пара зачарование/уровень или {@code null}, если строка некорректна
     */
    public @Nullable ParsedEnchantment parse(@Nullable String enchantmentString) {
        if (enchantmentString == null || enchantmentString.isBlank()) {
            return null;
        }

        String trimmed = enchantmentString.trim();
        int separator = trimmed.lastIndexOf(':');
        if (separator <= 0 || separator == trimmed.length() - 1) {
            Bukkit.getLogger().warning("Неверный формат зачарования: " + enchantmentString);
            return null;
        }

        String name = trimmed.substring(0, separator);
        int level;
        try {
            level = Integer.parseInt(trimmed.substring(separator + 1).trim());
        } catch (NumberFormatException exception) {
            Bukkit.getLogger().warning("Неверный уровень зачарования в: " + enchantmentString);
            return null;
        }

        Enchantment enchantment = byName(name);
        if (enchantment == null) {
            Bukkit.getLogger().warning("Неизвестное зачарование: " + name);
            return null;
        }

        return new ParsedEnchantment(enchantment, level);
    }

    /**
     * Находит зачарование по ключу или по старому Bukkit-имени.
     */
    public @Nullable Enchantment byName(@Nullable String name) {
        if (name == null || name.isBlank()) {
            return null;
        }

        String trimmed = name.trim();
        String normalized = trimmed.toLowerCase(Locale.ROOT).replace(' ', '_');
        if (normalized.startsWith("minecraft:")) {
            normalized = normalized.substring("minecraft:".length());
        }

        normalized = modernName(normalized);

        NamespacedKey key = normalized.contains(":")
                ? NamespacedKey.fromString(normalized)
                : NamespacedKey.minecraft(normalized);

        if (key != null) {
            Enchantment enchantment = Enchantment.getByKey(key);
            if (enchantment != null) {
                return enchantment;
            }
        }

        try {
            return Enchantment.getByName(trimmed.toUpperCase(Locale.ROOT));
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /**
     * @return зачарование «Неразрушимость», используемое как носитель эффекта свечения
     */
    public @Nullable Enchantment unbreaking() {
        return Enchantment.getByKey(NamespacedKey.minecraft("unbreaking"));
    }

    private String modernName(String normalized) {
        return switch (normalized.toUpperCase(Locale.ROOT)) {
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
            case "SWEEPING_EDGE" -> "sweeping_edge";
            default -> normalized;
        };
    }

    /**
     * Результат разбора строки зачарования.
     */
    public record ParsedEnchantment(Enchantment enchantment, int level) {
    }
}
