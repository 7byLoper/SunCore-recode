package ru.loper.suncore.api.itemstack.parser;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.bukkit.inventory.EquipmentSlot;
import org.jetbrains.annotations.Nullable;

/**
 * Группа слотов атрибута. На 1.20.5+ мапится в {@code EquipmentSlotGroup},
 * на старых версиях разворачивается в набор {@link EquipmentSlot}.
 */
public enum SlotGroup {
    MAINHAND("mainhand", "MAINHAND"),
    OFFHAND("offhand", "OFFHAND"),
    HAND("hands", "HAND"),
    HEAD("head", "HEAD"),
    CHEST("chest", "CHEST"),
    LEGS("legs", "LEGS"),
    FEET("feet", "FEET"),
    ARMOR("armor", "ARMOR"),
    SADDLE("saddle", "SADDLE"),
    ANY("any", "ANY");

    private final String configName;
    private final String apiName;

    SlotGroup(String configName, String apiName) {
        this.configName = configName;
        this.apiName = apiName;
    }

    /**
     * Разбирает название слота из конфига. Поддерживаются человеческие синонимы
     * ({@code helmet}, {@code boots}, {@code hand}) и дефисы вместо подчёркиваний.
     */
    public static @Nullable SlotGroup parse(@Nullable String slotName) {
        if (slotName == null) {
            return null;
        }

        return switch (slotName.trim().toLowerCase(Locale.ROOT).replace('-', '_')) {
            case "hand", "mainhand", "main_hand" -> MAINHAND;
            case "offhand", "off_hand" -> OFFHAND;
            case "hands", "both_hands" -> HAND;
            case "head", "helmet" -> HEAD;
            case "chest", "chestplate", "body" -> CHEST;
            case "legs", "leggings" -> LEGS;
            case "feet", "boots" -> FEET;
            case "armor" -> ARMOR;
            case "saddle" -> SADDLE;
            case "any", "all" -> ANY;
            default -> null;
        };
    }

    public static SlotGroup fromSlot(@Nullable EquipmentSlot slot) {
        if (slot == null) {
            return ANY;
        }

        return switch (slot) {
            case HAND -> MAINHAND;
            case OFF_HAND -> OFFHAND;
            case HEAD -> HEAD;
            case CHEST -> CHEST;
            case LEGS -> LEGS;
            case FEET -> FEET;
            default -> ANY;
        };
    }

    /**
     * @return единственный точный слот группы или {@code null}, если группа охватывает несколько слотов
     */
    public @Nullable EquipmentSlot exactSlot() {
        return switch (this) {
            case MAINHAND -> EquipmentSlot.HAND;
            case OFFHAND -> EquipmentSlot.OFF_HAND;
            case HEAD -> EquipmentSlot.HEAD;
            case CHEST -> EquipmentSlot.CHEST;
            case LEGS -> EquipmentSlot.LEGS;
            case FEET -> EquipmentSlot.FEET;
            default -> null;
        };
    }

    /**
     * Разворачивает группу в слоты для версий без {@code EquipmentSlotGroup}.
     * Единственный элемент {@code null} означает «любой слот».
     */
    public List<EquipmentSlot> legacySlots() {
        return switch (this) {
            case MAINHAND -> Collections.singletonList(EquipmentSlot.HAND);
            case OFFHAND -> Collections.singletonList(EquipmentSlot.OFF_HAND);
            case HEAD -> Collections.singletonList(EquipmentSlot.HEAD);
            case CHEST -> Collections.singletonList(EquipmentSlot.CHEST);
            case LEGS -> Collections.singletonList(EquipmentSlot.LEGS);
            case FEET -> Collections.singletonList(EquipmentSlot.FEET);
            case HAND -> Arrays.asList(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND);
            case ARMOR ->
                Arrays.asList(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
            case ANY -> Collections.singletonList(null);
            case SADDLE -> Collections.emptyList();
        };
    }

    public String configName() {
        return configName;
    }

    public String apiName() {
        return apiName;
    }
}
