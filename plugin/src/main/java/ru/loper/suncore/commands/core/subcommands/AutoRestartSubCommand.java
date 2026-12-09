package ru.loper.suncore.commands.core.subcommands;

import lombok.RequiredArgsConstructor;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;
import ru.loper.suncore.api.colorize.TextFormatter;
import ru.loper.suncore.api.command.BuildableCommand;
import ru.loper.suncore.api.command.register.SubCommandRegister;
import ru.loper.suncore.autorestart.AutoRestart;
import ru.loper.suncore.config.CoreConfigManager;
import ru.loper.suncore.config.settings.AutoRestartSettings;

import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

@RequiredArgsConstructor
@SubCommandRegister(permission = "suncore.command.autorestart", aliases = "autorestart")
public class AutoRestartSubCommand implements BuildableCommand {
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter STATUS_TIME_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm z");

    private final CoreConfigManager configManager;
    private final AutoRestart autoRestart;

    @Override
    public void handle(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 2) {
            sendUsage(sender);
            return;
        }

        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "enable" -> setEnabled(sender, true);
            case "disable" -> setEnabled(sender, false);
            case "now" -> scheduleNow(sender, args);
            case "status" -> sendStatus(sender);
            default -> sendUsage(sender);
        }
    }

    private void setEnabled(CommandSender sender, boolean enabled) {
        configManager.setAutoRestartEnabled(enabled);
        if (enabled) {
            autoRestart.schedule(configManager.getAutoRestartSettings());
            TextFormatter.send(sender, configManager.getMessagesSettings().getAutoRestartEnabled());
        } else {
            autoRestart.cancel();
            TextFormatter.send(sender, configManager.getMessagesSettings().getAutoRestartDisabled());
        }
    }

    private void scheduleNow(CommandSender sender, String[] args) {
        if (args.length != 3) {
            sendUsage(sender);
            return;
        }

        LocalTime time;
        try {
            time = LocalTime.parse(args[2], TIME_FORMAT);
        } catch (DateTimeParseException exception) {
            TextFormatter.send(sender, configManager.getMessagesSettings().getAutoRestartInvalidTime());
            return;
        }

        ZonedDateTime restartAt = autoRestart.scheduleNow(configManager.getAutoRestartSettings(), time);
        TextFormatter.send(
                sender,
                configManager.getMessagesSettings().getAutoRestartScheduled(),
                Map.of("time", STATUS_TIME_FORMAT.format(restartAt)));
    }

    private void sendStatus(CommandSender sender) {
        AutoRestartSettings settings = configManager.getAutoRestartSettings();
        ZonedDateTime nextRestart = autoRestart.getNextRestart();
        String state = settings.enabled()
                ? configManager.getMessagesSettings().getAutoRestartStatusEnabled()
                : configManager.getMessagesSettings().getAutoRestartStatusDisabled();
        String next = nextRestart == null
                ? configManager.getMessagesSettings().getAutoRestartNotScheduled()
                : TextFormatter.replace(
                configManager.getMessagesSettings().getAutoRestartNextScheduled(),
                Map.of("time", STATUS_TIME_FORMAT.format(nextRestart)));
        TextFormatter.send(
                sender, configManager.getMessagesSettings().getAutoRestartStatus(), Map.of("status", state, "next", next));
    }

    private void sendUsage(CommandSender sender) {
        TextFormatter.send(sender, configManager.getMessagesSettings().getAutoRestartUsage());
    }

    @Override
    public List<String> tabComplete(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length == 2) {
            return Stream.of("enable", "disable", "now", "status")
                    .filter(value -> value.startsWith(args[1].toLowerCase(Locale.ROOT)))
                    .toList();
        }

        if (args.length == 3 && args[1].equalsIgnoreCase("now")) {
            return Stream.of("00:00", "06:00", "12:00", "18:00")
                    .filter(value -> value.startsWith(args[2]))
                    .toList();
        }

        return Collections.emptyList();
    }
}
