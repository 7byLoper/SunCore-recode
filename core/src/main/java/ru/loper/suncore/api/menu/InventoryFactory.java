package ru.loper.suncore.api.menu;

import java.lang.reflect.Method;
import lombok.experimental.UtilityClass;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.loper.suncore.api.colorize.ComponentColorize;
import ru.loper.suncore.api.colorize.TextFormatter;

/**
 * Создание инвентарей с заголовком, отрендеренным через {@link TextFormatter}.
 *
 * <p>На Paper заголовок передаётся как Adventure Component, поэтому градиенты и hex
 * не теряются. На чистом Spigot используется legacy-строка.</p>
 */
@UtilityClass
public class InventoryFactory {
    private static final int MIN_SIZE = 9;
    private static final int MAX_SIZE = 54;

    private static volatile Method componentFactory;
    private static volatile boolean componentFactoryResolved;

    public Inventory create(
            @NotNull InventoryHolder holder, int size, @Nullable OfflinePlayer viewer, @Nullable String title) {
        return create(holder, size, TextFormatter.component(viewer, title));
    }

    public Inventory create(@NotNull InventoryHolder holder, int size, @NotNull Component title) {
        int safeSize = normalizeSize(size);

        Method factory = resolveComponentFactory();
        if (factory != null) {
            try {
                Object created = factory.invoke(null, holder, safeSize, title);
                if (created instanceof Inventory inventory) {
                    return inventory;
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {
                componentFactory = null;
            }
        }

        return Bukkit.createInventory(holder, safeSize, ComponentColorize.convertLegacyString(title));
    }

    public Inventory create(
            @NotNull InventoryHolder holder,
            @NotNull InventoryType type,
            @Nullable OfflinePlayer viewer,
            @Nullable String title) {
        Component rendered = TextFormatter.component(viewer, title);
        try {
            Method factory = Bukkit.class.getMethod(
                    "createInventory", InventoryHolder.class, InventoryType.class, Component.class);
            Object created = factory.invoke(null, holder, type, rendered);
            if (created instanceof Inventory inventory) {
                return inventory;
            }
        } catch (ReflectiveOperationException | LinkageError ignored) {
        }

        return Bukkit.createInventory(holder, type, ComponentColorize.convertLegacyString(rendered));
    }

    /**
     * Приводит размер к допустимому: кратный 9, от 9 до 54.
     */
    public int normalizeSize(int size) {
        int clamped = Math.max(MIN_SIZE, Math.min(MAX_SIZE, size));
        int remainder = clamped % 9;
        if (remainder == 0) {
            return clamped;
        }
        return Math.min(MAX_SIZE, clamped + (9 - remainder));
    }

    private @Nullable Method resolveComponentFactory() {
        if (componentFactoryResolved) {
            return componentFactory;
        }

        synchronized (InventoryFactory.class) {
            if (componentFactoryResolved) {
                return componentFactory;
            }

            try {
                componentFactory =
                        Bukkit.class.getMethod("createInventory", InventoryHolder.class, int.class, Component.class);
            } catch (NoSuchMethodException | LinkageError ignored) {
                componentFactory = null;
            }
            componentFactoryResolved = true;
            return componentFactory;
        }
    }
}
