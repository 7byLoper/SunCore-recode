package ru.loper.suncore.commands.core.subcommands;

import lombok.RequiredArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import ru.loper.suncore.api.colorize.TextFormatter;
import ru.loper.suncore.api.command.BuildableCommand;
import ru.loper.suncore.api.command.register.SubCommandRegister;
import ru.loper.suncore.config.CoreConfigManager;
import ru.loper.suncore.config.settings.MessagesSettings;
import ru.loper.suncore.manager.SavedInventoryManager;
import ru.loper.suncore.menu.invsave.InvSaveMenu;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

@RequiredArgsConstructor
@SubCommandRegister(permission = "suncore.command.inv-save", aliases = "inv-save")
public class InvSaveSubCommand implements BuildableCommand {
    private static final List<String> ACTIONS = List.of("create", "edit", "give", "delete");

    private final CoreConfigManager configManager;

    @Override
    public void handle(@NotNull CommandSender sender, @NotNull String[] args) {
        MessagesSettings messages = configManager.getMessagesSettings();

        if (args.length < 2) {
            TextFormatter.send(sender, messages.getInvSaveUsage());
            return;
        }

        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "create" -> handleCreate(sender, args);
            case "edit" -> handleEdit(sender, args);
            case "give" -> handleGive(sender, args);
            case "delete", "remove" -> handleDelete(sender, args);
            default -> TextFormatter.send(sender, messages.getInvSaveUnknownAction());
        }
    }

    private void handleCreate(CommandSender sender, String[] args) {
        MessagesSettings messages = configManager.getMessagesSettings();

        if (!(sender instanceof Player player)) {
            TextFormatter.send(sender, messages.getInvSaveOnlyPlayer());
            return;
        }

        String name = readInventoryName(sender, args);
        if (name == null) {
            return;
        }

        SavedInventoryManager inventoryManager = configManager.getSavedInventoryManager();

        if (inventoryManager.exists(name)) {
            TextFormatter.send(sender, messages.getInvSaveAlreadyExists(), Map.of("name", name));
            return;
        }

        if (!inventoryManager.create(name)) {
            TextFormatter.send(sender, messages.getInvSaveOperationError(), Map.of("name", name));
            return;
        }

        ItemStack[] contents = inventoryManager.load(name)
                .orElseGet(() -> new ItemStack[SavedInventoryManager.INVENTORY_SIZE]);

        new InvSaveMenu(name, contents, inventoryManager, messages).show(player);
        TextFormatter.send(sender, messages.getInvSaveCreateOpened(), Map.of("name", name));
    }

    private void handleEdit(CommandSender sender, String[] args) {
        MessagesSettings messages = configManager.getMessagesSettings();

        if (!(sender instanceof Player player)) {
            TextFormatter.send(sender, messages.getInvSaveOnlyPlayer());
            return;
        }

        String name = readInventoryName(sender, args);
        if (name == null) {
            return;
        }

        SavedInventoryManager inventoryManager = configManager.getSavedInventoryManager();

        if (!inventoryManager.exists(name)) {
            TextFormatter.send(sender, messages.getInvSaveNotFound(), Map.of("name", name));
            return;
        }

        Optional<ItemStack[]> contents = inventoryManager.load(name);
        if (contents.isEmpty()) {
            TextFormatter.send(sender, messages.getInvSaveOperationError(), Map.of("name", name));
            return;
        }

        new InvSaveMenu(name, contents.get(), inventoryManager, messages).show(player);
        TextFormatter.send(sender, messages.getInvSaveEditOpened(), Map.of("name", name));
    }

    private void handleDelete(CommandSender sender, String[] args) {
        MessagesSettings messages = configManager.getMessagesSettings();
        String name = readInventoryName(sender, args);
        if (name == null) {
            return;
        }

        SavedInventoryManager inventoryManager = configManager.getSavedInventoryManager();

        if (!inventoryManager.exists(name)) {
            TextFormatter.send(sender, messages.getInvSaveNotFound(), Map.of("name", name));
            return;
        }

        if (!inventoryManager.delete(name)) {
            TextFormatter.send(sender, messages.getInvSaveOperationError(), Map.of("name", name));
            return;
        }

        TextFormatter.send(sender, messages.getInvSaveDeleteSuccess(), Map.of("name", name));
    }

    private void handleGive(CommandSender sender, String[] args) {
        MessagesSettings messages = configManager.getMessagesSettings();
        String name = readInventoryName(sender, args);
        if (name == null) {
            return;
        }

        Player target = resolveTarget(sender, args);
        if (target == null) {
            return;
        }

        SavedInventoryManager inventoryManager = configManager.getSavedInventoryManager();

        if (!inventoryManager.exists(name)) {
            TextFormatter.send(sender, messages.getInvSaveNotFound(), Map.of("name", name));
            return;
        }

        Optional<ItemStack[]> contents = inventoryManager.load(name);
        if (contents.isEmpty()) {
            TextFormatter.send(sender, messages.getInvSaveOperationError(), Map.of("name", name));
            return;
        }

        int droppedAmount = inventoryManager.give(target, contents.get());

        TextFormatter.send(sender, messages.getInvSaveGiveSuccess(),
                Map.of("name", name, "player", target.getName()));

        if (droppedAmount > 0) {
            TextFormatter.send(sender, messages.getInvSaveDropped(),
                    Map.of("amount", droppedAmount, "player", target.getName()));
        }
    }

    private String readInventoryName(CommandSender sender, String[] args) {
        MessagesSettings messages = configManager.getMessagesSettings();

        if (args.length < 3) {
            TextFormatter.send(sender, messages.getInvSaveUsage());
            return null;
        }

        SavedInventoryManager inventoryManager = configManager.getSavedInventoryManager();
        String name = inventoryManager.normalizeName(args[2]);

        if (!inventoryManager.isValidName(name)) {
            TextFormatter.send(sender, messages.getInvSaveInvalidName());
            return null;
        }

        return name;
    }

    private Player resolveTarget(CommandSender sender, String[] args) {
        MessagesSettings messages = configManager.getMessagesSettings();

        if (args.length < 4) {
            if (sender instanceof Player player) {
                return player;
            }

            TextFormatter.send(sender, messages.getInvSaveTargetRequired());
            return null;
        }

        Player target = Bukkit.getPlayerExact(args[3]);
        if (target == null) {
            TextFormatter.send(sender, messages.getInvSavePlayerNotFound(), Map.of("player", args[3]));
        }

        return target;
    }

    @Override
    public List<String> tabComplete(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length == 2) {
            return filter(ACTIONS.stream(), args[1]);
        }

        if (args.length == 3) {
            String action = args[1].toLowerCase(Locale.ROOT);
            if (action.equals("edit") || action.equals("give") || action.equals("delete") || action.equals("remove")) {
                return filter(configManager.getSavedInventoryManager().getInventoryNames().stream(), args[2]);
            }
        }

        if (args.length == 4 && args[1].equalsIgnoreCase("give")) {
            return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName), args[3]);
        }

        return Collections.emptyList();
    }

    private List<String> filter(Stream<String> values, String prefix) {
        String normalizedPrefix = prefix.toLowerCase(Locale.ROOT);

        return values
                .filter(value -> value.toLowerCase(Locale.ROOT).startsWith(normalizedPrefix))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }
}
