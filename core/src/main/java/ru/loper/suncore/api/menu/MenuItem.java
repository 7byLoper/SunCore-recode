package ru.loper.suncore.api.menu;

import lombok.Data;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.loper.suncore.api.itemstack.ItemBuilder;

@Data
public class MenuItem {
    private final ConfigurationSection section;
    private final ItemBuilder itemBuilder;

    private final @NotNull String action;
    private final int slot;

    public static MenuItem fromSection(@NotNull ConfigurationSection section) {
        final ItemBuilder itemBuilder = ItemBuilder.fromConfig(section);

        final String action = section.getString("action", "");
        final int slot = section.getInt("slot");

        return new MenuItem(section, itemBuilder, action, slot);
    }

    public ItemBuilder getItemBuilder() {
        return new ItemBuilder(itemBuilder.build());
    }

    /**
     * Builds the configured item for a concrete viewer so MiniMessage/PAPI/theme placeholders
     * are resolved with the same pipeline as messages and menu titles.
     */
    public ItemBuilder getItemBuilder(@Nullable OfflinePlayer player) {
        return ItemBuilder.fromConfig(section, player);
    }

    public String getActionName() {
        return action.split(":")[0].toLowerCase();
    }

    public String getActionValue() {
        var action = this.action.split(":");
        return action.length > 1 ? action[1] : "";
    }
}
