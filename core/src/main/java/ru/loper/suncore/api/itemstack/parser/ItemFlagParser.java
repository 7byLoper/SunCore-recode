package ru.loper.suncore.api.itemstack.parser;

import lombok.experimental.UtilityClass;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemFlag;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Разбор {@link ItemFlag} с поддержкой переименований между версиями
 * ({@code HIDE_POTION_EFFECTS} -> {@code HIDE_ADDITIONAL_TOOLTIP} на 1.20.5+).
 */
@UtilityClass
public class ItemFlagParser {

    public @Nullable ItemFlag parse(@Nullable String flagName) {
        if (flagName == null || flagName.isBlank()) {
            return null;
        }

        String normalized = flagName.trim().toUpperCase(Locale.ROOT);
        if (normalized.equals("HIDE_POTION_EFFECTS")) {
            ItemFlag modern = byName("HIDE_ADDITIONAL_TOOLTIP");
            if (modern != null) {
                return modern;
            }
        } else if (normalized.equals("HIDE_ADDITIONAL_TOOLTIP") || normalized.equals("HIDE_POTION_CONTENTS")) {
            ItemFlag legacy = byName("HIDE_POTION_EFFECTS");
            if (legacy != null) {
                return legacy;
            }
        }

        ItemFlag flag = byName(normalized);
        if (flag == null) {
            Bukkit.getLogger().warning("Неизвестный флаг предмета: " + flagName);
        }
        return flag;
    }

    /**
     * @return имя флага скрытия эффектов зелья, актуальное для текущей версии сервера
     */
    public String potionEffectsFlagName() {
        return byName("HIDE_POTION_EFFECTS") != null
                ? "HIDE_POTION_EFFECTS"
                : "HIDE_ADDITIONAL_TOOLTIP";
    }

    /**
     * Собирает флаги из обоих поддерживаемых ключей конфигурации: {@code item_flags} и {@code flags}.
     */
    public String[] fromSection(ConfigurationSection section) {
        return Stream.of(section.getStringList("item_flags"), section.getStringList("flags"))
                .flatMap(Collection::stream)
                .toArray(String[]::new);
    }

    private @Nullable ItemFlag byName(String name) {
        try {
            return ItemFlag.valueOf(name);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
