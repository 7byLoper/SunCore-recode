package ru.loper.suncore.api.command;

import java.util.List;
import org.bukkit.command.CommandExecutor;
import org.bukkit.plugin.Plugin;

public interface CommandRegistrar {
    void registerCommand(String commandName, CommandExecutor executor, Plugin plugin);

    void registerCommand(String commandName, List<String> aliases, CommandExecutor executor, Plugin plugin);
}
