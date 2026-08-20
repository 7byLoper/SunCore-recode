package ru.loper.suncore.api.menu;

import lombok.Data;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.loper.suncore.api.itemstack.ItemBuilder;

import java.util.List;
import java.util.Locale;
import java.util.Map;

@Data
public class MenuItem {
    private final ConfigurationSection section;

    private final @NotNull String action;
    private final int slot;
    private final List<Integer> slots;

    public static MenuItem fromSection(@NotNull ConfigurationSection section) {
        String action = section.getString("action", "");
        int slot = section.getInt("slot", -1);

        List<Integer> slots = section.getIntegerList("slots");
        if (slots.isEmpty() && slot >= 0) {
            slots = List.of(slot);
        }

        return new MenuItem(section, action == null ? "" : action, slot, List.copyOf(slots));
    }

    public ItemBuilder getItemBuilder() {
        return getItemBuilder(null);
    }

    /**
     * Собирает предмет под конкретного зрителя, чтобы MiniMessage и плейсхолдеры
     * раскрывались тем же пайплайном, что и сообщения с заголовками меню.
     */
    public ItemBuilder getItemBuilder(@Nullable OfflinePlayer player) {
        return ItemBuilder.fromConfig(section, player);
    }

    public ItemBuilder getItemBuilder(@Nullable OfflinePlayer player, @NotNull Map<String, ?> replacements) {
        return ItemBuilder.fromConfig(section, player)
                .name(section.getString("display_name", ""), player, replacements)
                .lore(section.getStringList("lore"), player, replacements);
    }

    public String getActionName() {
        return action.split(":")[0].toLowerCase(Locale.ROOT);
    }

    public String getActionValue() {
        int separator = action.indexOf(':');
        return separator < 0 ? "" : action.substring(separator + 1);
    }
}
