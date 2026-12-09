package ru.loper.suncore.api.menu;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.loper.suncore.api.colorize.TextFormatter;
import ru.loper.suncore.api.itemstack.parser.MaterialParser;

@Data
public class MenuSettings {
    private final String title;
    private final int size;

    private final Map<Material, List<Integer>> decoration;
    private final List<MenuItem> items;

    private final ConfigurationSection section;

    public static MenuSettings fromSection(@NotNull ConfigurationSection section) {
        String title = section.getString("title", "");
        int size = InventoryFactory.normalizeSize(section.getInt("size", 9));

        Map<Material, List<Integer>> decoration = new LinkedHashMap<>();
        ConfigurationSection decorSection = section.getConfigurationSection("decoration");
        if (decorSection != null) {
            for (String key : decorSection.getKeys(false)) {
                Material material = MaterialParser.parse(key);
                if (material == Material.AIR) {
                    Bukkit.getLogger()
                            .warning("Некорректный материал декорации в " + section.getCurrentPath() + ": " + key);
                    continue;
                }
                decoration.put(material, decorSection.getIntegerList(key));
            }
        }

        List<MenuItem> items = new ArrayList<>();
        ConfigurationSection itemsSection = section.getConfigurationSection("items");
        if (itemsSection != null) {
            for (String key : itemsSection.getKeys(false)) {
                ConfigurationSection itemSection = itemsSection.getConfigurationSection(key);
                if (itemSection != null) {
                    items.add(MenuItem.fromSection(itemSection));
                }
            }
        }

        return new MenuSettings(title == null ? "" : title, size, decoration, items, section);
    }

    /**
     * Заголовок с раскрытыми плейсхолдерами конкретного зрителя.
     */
    public String getTitle(@Nullable OfflinePlayer player) {
        return TextFormatter.legacy(player, title);
    }

    public Map<Material, List<Integer>> getDecoration() {
        return Collections.unmodifiableMap(decoration);
    }

    public List<MenuItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    public @Nullable MenuItem getItem(@NotNull String key) {
        ConfigurationSection itemsSection = section.getConfigurationSection("items");
        ConfigurationSection itemSection = itemsSection == null ? null : itemsSection.getConfigurationSection(key);
        return itemSection == null ? null : MenuItem.fromSection(itemSection);
    }
}
