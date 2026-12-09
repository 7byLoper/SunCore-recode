package ru.loper.suncore.autorestart;

import lombok.Getter;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import ru.loper.suncore.api.colorize.TextFormatter;
import ru.loper.suncore.api.scheduler.CoreTask;
import ru.loper.suncore.api.scheduler.SchedulerServices;
import ru.loper.suncore.config.settings.AutoRestartSettings;

import java.time.Duration;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class AutoRestart {
    private final Plugin plugin;
    private final List<CoreTask> scheduledTasks = new ArrayList<>();
    @Getter
    private ZonedDateTime nextRestart;

    public AutoRestart(Plugin plugin) {
        this.plugin = plugin;
    }

    public void schedule(AutoRestartSettings settings) {
        cancel();
        if (!settings.enabled() || settings.restartTimes().isEmpty()) {
            return;
        }

        ZonedDateTime now = ZonedDateTime.now(settings.zoneId());
        for (LocalTime restartTime : settings.restartTimes()) {
            ZonedDateTime restartAt = now.with(restartTime);
            if (!restartAt.isAfter(now)) {
                restartAt = restartAt.plusDays(1);
            }

            scheduleRestart(settings, restartAt);
            if (nextRestart == null || restartAt.isBefore(nextRestart)) {
                nextRestart = restartAt;
            }
        }
    }

    public ZonedDateTime scheduleNow(AutoRestartSettings settings, LocalTime restartTime) {
        cancel();

        ZonedDateTime now = ZonedDateTime.now(settings.zoneId());
        ZonedDateTime restartAt = now.with(restartTime);
        if (!restartAt.isAfter(now)) {
            restartAt = restartAt.plusDays(1);
        }

        scheduleRestart(settings, restartAt);
        nextRestart = restartAt;
        return restartAt;
    }

    public void cancel() {
        for (CoreTask task : scheduledTasks) {
            task.cancel();
        }

        scheduledTasks.clear();
        nextRestart = null;
    }

    private void scheduleRestart(AutoRestartSettings settings, ZonedDateTime restartAt) {
        long restartDelayTicks = ticksUntil(restartAt, settings);
        for (Map.Entry<Integer, List<String>> entry : settings.actions().entrySet()) {
            int secondsBeforeRestart = entry.getKey();
            long actionDelayTicks = restartDelayTicks - secondsBeforeRestart * 20L;
            if (secondsBeforeRestart == 0 || actionDelayTicks < 0) {
                continue;
            }

            schedule(entry.getValue(), actionDelayTicks, secondsBeforeRestart);
        }

        scheduledTasks.add(SchedulerServices.clientScheduler().runTaskLater(
                plugin,
                () -> {
                    execute(settings.actions().getOrDefault(0, List.of()), 0);
                    Bukkit.shutdown();
                },
                restartDelayTicks));
    }

    private long ticksUntil(ZonedDateTime restartAt, AutoRestartSettings settings) {
        long milliseconds = Math.max(1L, Duration.between(ZonedDateTime.now(settings.zoneId()), restartAt).toMillis());
        return (milliseconds + 49L) / 50L;
    }

    private void schedule(List<String> actions, long delayTicks, int secondsBeforeRestart) {
        scheduledTasks.add(SchedulerServices.clientScheduler().runTaskLater(
                plugin, () -> execute(actions, secondsBeforeRestart), delayTicks));
    }

    private void execute(List<String> actions, int secondsBeforeRestart) {
        Map<String, Object> replacements = Map.of("seconds", secondsBeforeRestart);
        for (String action : actions) {
            execute(action, replacements);
        }
    }

    private void execute(String rawAction, Map<String, Object> replacements) {
        if (rawAction == null || rawAction.isBlank() || !rawAction.startsWith("[")) {
            plugin.getLogger().warning("[AutoRestart] Некорректный action: " + rawAction);
            return;
        }

        int closingBracket = rawAction.indexOf(']');
        if (closingBracket <= 1) {
            plugin.getLogger().warning("[AutoRestart] Некорректный action: " + rawAction);
            return;
        }

        String type = rawAction.substring(1, closingBracket).trim().toLowerCase(Locale.ROOT);
        String value = rawAction.substring(closingBracket + 1).trim();
        switch (type) {
            case "message" ->
                    Bukkit.getOnlinePlayers().forEach(player -> TextFormatter.send(player, value, replacements));
            case "actionbar" -> Bukkit.getOnlinePlayers().forEach(
                    player -> player.sendActionBar(TextFormatter.component(player, value, replacements)));
            case "title" -> sendTitle(value, replacements);
            case "sound" -> playSound(value);
            case "command" -> dispatchCommand(value, replacements);
            default -> plugin.getLogger().warning("[AutoRestart] Неизвестный тип action: " + type);
        }
    }

    private void sendTitle(String value, Map<String, Object> replacements) {
        String[] parts = value.split("\\|", 2);
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.showTitle(Title.title(
                    TextFormatter.component(player, parts[0].trim(), replacements),
                    TextFormatter.component(player, parts.length == 2 ? parts[1].trim() : "", replacements)));
        }
    }

    private void playSound(String value) {
        String[] parts = value.split("\\s+");
        if (parts.length == 0 || parts[0].isBlank()) {
            return;
        }

        float volume = parseFloat(parts, 1, 1.0F);
        float pitch = parseFloat(parts, 2, 1.0F);
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.playSound(player.getLocation(), parts[0], volume, pitch);
        }
    }

    private float parseFloat(String[] values, int index, float defaultValue) {
        if (values.length <= index) {
            return defaultValue;
        }
        try {
            return Float.parseFloat(values[index]);
        } catch (NumberFormatException exception) {
            return defaultValue;
        }
    }

    private void dispatchCommand(String command, Map<String, Object> replacements) {
        String rendered = TextFormatter.placeholders(null, TextFormatter.replace(command, replacements));
        if (!rendered.isBlank()) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), rendered.startsWith("/") ? rendered.substring(1) : rendered);
        }
    }
}
