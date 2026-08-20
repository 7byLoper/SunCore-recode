package ru.loper.suncore.api.itemstack.parser;

import lombok.experimental.UtilityClass;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.jetbrains.annotations.Nullable;

/**
 * Разбор поля {@code color} для кожаной брони и зелий.
 * Поддерживаются форматы {@code #RRGGBB} и {@code r,g,b}.
 */
@UtilityClass
public class ColorParser {

    public @Nullable Color parse(@Nullable String colorString) {
        if (colorString == null || colorString.isBlank()) {
            return null;
        }

        String trimmed = colorString.trim();
        try {
            if (trimmed.startsWith("#")) {
                return Color.fromRGB(Integer.parseInt(trimmed.substring(1), 16));
            }

            String[] rgb = trimmed.split(",");
            if (rgb.length != 3) {
                Bukkit.getLogger().warning("Неверный формат цвета: " + colorString);
                return null;
            }

            return Color.fromRGB(
                    Integer.parseInt(rgb[0].trim()),
                    Integer.parseInt(rgb[1].trim()),
                    Integer.parseInt(rgb[2].trim())
            );
        } catch (IllegalArgumentException exception) {
            Bukkit.getLogger().warning("Неверный цвет '" + colorString + "': " + exception.getMessage());
            return null;
        }
    }

    /**
     * @return цвет в формате {@code r,g,b} для сохранения в конфигурацию
     */
    public String serialize(Color color) {
        return color.getRed() + "," + color.getGreen() + "," + color.getBlue();
    }
}
