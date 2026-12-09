package ru.loper.suncore.config.settings;

import org.bukkit.configuration.ConfigurationSection;

import java.time.DateTimeException;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.logging.Logger;

public record AutoRestartSettings(boolean enabled, ZoneId zoneId, List<LocalTime> restartTimes,
                                  Map<Integer, List<String>> actions) {
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    public static AutoRestartSettings fromSection(ConfigurationSection section, Logger logger) {
        if (section == null) {
            return new AutoRestartSettings(false, ZoneId.systemDefault(), List.of(), Map.of());
        }

        ZoneId zoneId = parseZoneId(section.getString("timezone", "Europe/Moscow"), logger);
        List<LocalTime> restartTimes = parseRestartTimes(section.getStringList("restart-times"), logger);
        Map<Integer, List<String>> actions = parseActions(section.getConfigurationSection("times"), logger);

        return new AutoRestartSettings(
                section.getBoolean("enabled", false),
                zoneId,
                restartTimes,
                actions
        );
    }

    private static ZoneId parseZoneId(String value, Logger logger) {
        try {
            return ZoneId.of(value);
        } catch (DateTimeException exception) {
            logger.warning("[AutoRestart] Некорректная таймзона '" + value + "'. Используется Europe/Moscow.");
            return ZoneId.of("Europe/Moscow");
        }
    }

    private static List<LocalTime> parseRestartTimes(List<String> values, Logger logger) {
        List<LocalTime> result = new ArrayList<>();
        for (String value : values) {
            try {
                result.add(LocalTime.parse(value, TIME_FORMAT));
            } catch (DateTimeParseException exception) {
                logger.warning("[AutoRestart] Некорректное время рестарта '" + value + "'. Ожидается HH:mm.");
            }
        }

        return result.stream().distinct()
                .sorted()
                .toList();
    }

    private static Map<Integer, List<String>> parseActions(ConfigurationSection section, Logger logger) {
        if (section == null) {
            return Map.of();
        }

        Map<Integer, List<String>> result = new LinkedHashMap<>();
        for (String key : section.getKeys(false)) {
            try {
                int seconds = Integer.parseInt(key);
                if (seconds < 0) {
                    throw new NumberFormatException();
                }
                result.put(seconds, List.copyOf(section.getStringList(key)));
            } catch (NumberFormatException exception) {
                logger.warning("[AutoRestart] Ключ times.'" + key + "' должен быть неотрицательным числом секунд.");
            }
        }

        return result.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.reverseOrder()))
                .collect(LinkedHashMap::new, (map, entry) -> map.put(entry.getKey(), entry.getValue()), LinkedHashMap::putAll);
    }
}
