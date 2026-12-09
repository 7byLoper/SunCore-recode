package ru.loper.suncore.api.command.executor;

import java.util.Collections;
import java.util.List;
import lombok.Getter;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.loper.suncore.api.colorize.TextFormatter;
import ru.loper.suncore.api.command.BuildableCommandWrapper;
import ru.loper.suncore.api.command.CommandServices;
import ru.loper.suncore.api.command.register.CommandRegister;

@Getter
public abstract class BaseCommandExecutor extends SmartCommandExecutor {
    private final String name;
    private final String permission;
    private final List<String> aliases;

    public BaseCommandExecutor(Plugin plugin) {
        this();
        CommandServices.registrar().registerCommand(name, aliases, this, plugin);
    }

    public BaseCommandExecutor() {
        CommandRegister register = getClass().getAnnotation(CommandRegister.class);
        if (register == null) {
            throw new IllegalStateException(
                    "Аннотация @CommandRegister отсутствует у " + getClass().getName());
        }

        this.name = register.name();
        this.permission = register.permission();
        this.aliases = List.of(register.aliases());
    }

    public BaseCommandExecutor(Plugin plugin, String name, String permission) {
        this.name = name;
        this.permission = permission;
        this.aliases = List.of();

        CommandServices.registrar().registerCommand(name, this, plugin);
    }

    public BaseCommandExecutor(Plugin plugin, String name, String permission, List<String> aliases) {
        this.name = name;
        this.permission = permission;
        this.aliases = aliases;

        CommandServices.registrar().registerCommand(name, aliases, this, plugin);
    }

    public BaseCommandExecutor(String name, String permission, List<String> aliases) {
        this.name = name;
        this.permission = permission;
        this.aliases = aliases;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (permission != null && !permission.isEmpty() && !sender.hasPermission(permission)) {
            sendNoPermissionsMessage(sender);
            return true;
        }

        if (args.length == 0) {
            handleNoArguments(sender);
            return true;
        }

        BuildableCommandWrapper subCommand = getCommandByLabel(args[0]);
        if (subCommand == null) {
            handleNoSubCommand(sender, args);
            return true;
        }

        if (!subCommand.hasPermission(sender)) {
            sendNoPermissionsMessage(sender);
            return true;
        }

        subCommand.command().handle(sender, args);
        return true;
    }

    private void sendNoPermissionsMessage(@NotNull CommandSender sender) {
        String noPermissionsMessage = getNoPermissionMessage();
        if (noPermissionsMessage == null || noPermissionsMessage.isEmpty()) {
            return;
        }

        TextFormatter.send(sender, noPermissionsMessage);
    }

    @Override
    public @Nullable List<String> onTabComplete(
            @NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            return Collections.emptyList();
        }

        if (args.length == 1) {
            return getFilteredSubCommandAliases(args[0], sender);
        }

        BuildableCommandWrapper subCommand = getCommandByLabel(args[0]);
        if (subCommand == null
                || !subCommand.hasPermission(sender)
                || !subCommand.command().hasTabComplete(sender)) {
            return Collections.emptyList();
        }

        List<String> suggestions = subCommand.command().tabComplete(sender, args);
        if (suggestions == null || suggestions.isEmpty()) {
            return Collections.emptyList();
        }

        String input = args[args.length - 1].toLowerCase(java.util.Locale.ROOT);
        return suggestions.stream()
                .filter(java.util.Objects::nonNull)
                .filter(value -> value.toLowerCase(java.util.Locale.ROOT).startsWith(input))
                .distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    public abstract String getNoPermissionMessage();

    public abstract void registerWrappers();

    public void handleNoArguments(@NotNull CommandSender sender) {
        // no handled
    }

    public void handleNoSubCommand(@NotNull CommandSender sender, @NotNull String[] args) {
        // no handled
    }
}
