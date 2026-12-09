package ru.loper.suncore.api.itemstack.parser;

import java.util.Locale;
import lombok.experimental.UtilityClass;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.loper.suncore.api.itemstack.SkullUtils;

/**
 * Разбор поля {@code material} конфигурации предмета.
 */
@UtilityClass
public class MaterialParser {
    private static final String BASE_HEAD_PREFIX = "basehead-";

    /**
     * @return материал или {@link Material#AIR}, если строка не распознана
     */
    public @NotNull Material parse(@Nullable String materialName) {
        if (materialName == null || materialName.isBlank()) {
            return Material.AIR;
        }

        String normalized = materialName.trim().toUpperCase(Locale.ROOT);
        if (normalized.startsWith("MINECRAFT:")) {
            normalized = normalized.substring("MINECRAFT:".length());
        }

        Material material = Material.matchMaterial(normalized);
        if (material != null) {
            return material;
        }

        Bukkit.getLogger().warning("Неверный материал: " + materialName);
        return Material.AIR;
    }

    public boolean isBaseHead(@Nullable String materialName) {
        return materialName != null
                && materialName.trim().toLowerCase(Locale.ROOT).startsWith(BASE_HEAD_PREFIX);
    }

    /**
     * Создаёт стак по строке материала: голова по base64-текстуре или обычный материал.
     */
    public @NotNull ItemStack toItemStack(@Nullable String materialName) {
        if (isBaseHead(materialName)) {
            String texture = materialName.trim().substring(BASE_HEAD_PREFIX.length());
            ItemStack skull = SkullUtils.getSkullByBase64EncodedTextureUrl(texture);
            if (skull != null) {
                return skull;
            }
            Bukkit.getLogger().warning("Не удалось построить голову по текстуре: " + materialName);
            return new ItemStack(Material.PLAYER_HEAD);
        }

        return new ItemStack(parse(materialName));
    }
}
