package ru.loper.suncore.commands.core.subcommands;

import lombok.RequiredArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import ru.loper.suncore.api.colorize.TextFormatter;
import ru.loper.suncore.api.command.BuildableCommand;
import ru.loper.suncore.api.command.register.SubCommandRegister;
import ru.loper.suncore.api.config.CustomConfig;
import ru.loper.suncore.config.CoreConfigManager;
import ru.loper.suncore.security.TelegramNotifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

@RequiredArgsConstructor
@SubCommandRegister(permission = "suncore.command.security", aliases = "security")
public class SecuritySubCommand implements BuildableCommand {

    private final CoreConfigManager configManager;
    private final TelegramNotifier telegramNotifier;

    @Override
    public void handle(@NotNull CommandSender commandSender, @NotNull String[] args) {
        if (!(commandSender instanceof ConsoleCommandSender) || !configManager.getSecuritySettings().isAllowCommand()) {
            TextFormatter.send(commandSender, configManager.getMessagesSettings().getNoPermission());
            return;
        }

        if (args.length < 4 || !args[1].equalsIgnoreCase("allow")) {
            TextFormatter.send(commandSender, configManager.getMessagesSettings().getSecurityUsage());
            return;
        }

        allowSecurityRule(commandSender, args);
    }

    private void allowSecurityRule(CommandSender commandSender, String[] args) {
        final String pluginName = args[2];
        final String action = args[3].toUpperCase(Locale.ROOT);

        final CustomConfig securityConfig = configManager.getCustomConfig("modules/security.yml");
        ConfigurationSection permsSection = securityConfig.getConfig().getConfigurationSection("permissions");

        if (permsSection == null) {
            permsSection = securityConfig.getConfig().createSection("permissions");
        }

        List<String> pluginPerms = permsSection.getStringList(pluginName);
        if (pluginPerms.isEmpty()) {
            pluginPerms = new ArrayList<>();
        }

        Map<String, String> replacements = Map.of("plugin", pluginName, "action", action);

        if (pluginPerms.contains(action)) {
            TextFormatter.send(commandSender, configManager.getMessagesSettings().getSecurityAlreadyAdded(), replacements);
            return;
        }

        pluginPerms.add(action);
        permsSection.set(pluginName, pluginPerms);
        securityConfig.saveConfig();
        configManager.loadValues();

        TextFormatter.send(commandSender, configManager.getMessagesSettings().getSecurityAdd(), replacements);

        if (configManager.getSecuritySettings().isEnableTelegram()) {
            telegramNotifier.sendMessage(TextFormatter.replace(
                    configManager.getSecuritySettings().getTelegramAddRuleMessage(), replacements));
        }
    }

    @Override
    public List<String> tabComplete(@NotNull CommandSender commandSender, @NotNull String[] args) {
        if (args.length == 2) {
            return Stream.of("allow")
                    .filter(s -> s.startsWith(args[1].toLowerCase(Locale.ROOT)))
                    .toList();
        }

        if (args.length == 3 && args[1].equalsIgnoreCase("allow")) {
            return Stream.of(Bukkit.getPluginManager().getPlugins())
                    .map(Plugin::getName)
                    .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT)))
                    .toList();
        }

        if (args.length == 4 && args[1].equalsIgnoreCase("allow")) {
            return Stream.of("ALL", "FILE_WRITE", "NETWORK_OUT", "PLUGIN_LIST_READ")
                    .filter(s -> s.toLowerCase(Locale.ROOT).startsWith(args[3].toLowerCase(Locale.ROOT)))
                    .toList();
        }

        return Collections.emptyList();
    }

    @Override
    public boolean hasTabComplete(@NotNull CommandSender commandSender) {
        return commandSender instanceof ConsoleCommandSender;
    }
}