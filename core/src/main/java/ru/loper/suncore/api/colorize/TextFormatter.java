package ru.loper.suncore.api.colorize;

import lombok.experimental.UtilityClass;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;
import ru.loper.suncore.api.CoreService;
import ru.loper.suncore.api.scheduler.SchedulerServices;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Единая точка рендера текста для плагинов Sun*.
 *
 * <p>Порядок обработки намеренно одинаков для сообщений, меню, предметов и голограмм:
 * локальные плейсхолдеры -> PlaceholderAPI (несколько ограниченных проходов для вложенных
 * theme/settings placeholder'ов) -> MiniMessage/legacy compatibility.</p>
 */
@UtilityClass
public class TextFormatter {
    private static final int MAX_PLACEHOLDER_PASSES = 4;
    private static final Pattern THEME_PLACEHOLDER = Pattern.compile("%theme_([^%]+)%", Pattern.CASE_INSENSITIVE);
    private static final Map<String, String> DEFAULT_THEME = Map.ofEntries(
            Map.entry("name", "Красочная тема"),
            Map.entry("color-1", "<#FF0000>"),
            Map.entry("color-2", "<#FF6600>"),
            Map.entry("color-3", "<#FFFFE6>"),
            Map.entry("color-status", "<#FFFF00>"),
            Map.entry("material-1", "RED_STAINED_GLASS_PANE"),
            Map.entry("material-2", "ORANGE_STAINED_GLASS_PANE"),
            Map.entry("tab-color-1", "<#FF1A1A>"),
            Map.entry("tab-color-2", "<#990000>"),
            Map.entry("scoreboard-color-1", "<#990000>"),
            Map.entry("scoreboard-color-2", "<#FF6600>"),
            Map.entry("gradient", "<gradient:#FF0000:#990000>"),
            Map.entry("tab-gradient", "<gradient:#FF1A1A:#990000>"),
            Map.entry("tab-gradient-2", "<gradient:#990000:#FF1A1A>"),
            Map.entry("scoreboard-gradient", "<gradient:#FF1A1A:#990000>"),
            Map.entry("gradient-close", "</gradient>"),
            Map.entry("tab-icon-color", "<#FF1A1A>"),
            Map.entry("tab-title-color", "<#FF0000>"),
            Map.entry("tab-border-color", "<#990000>"),
            Map.entry("scoreboard-icon-color", "<#FF6600>"),
            Map.entry("scoreboard-title-color", "<#FF0000>"),
            Map.entry("scoreboard-border-color", "<#FF1A1A>"),
            Map.entry("menu-panel-1", "RED_STAINED_GLASS_PANE"),
            Map.entry("menu-panel-2", "ORANGE_STAINED_GLASS_PANE"),
            Map.entry("menu-background-color", "<#FF0000>"),
            Map.entry("tab-brand-color", "<#FF0000>"),
            Map.entry("tab-info-color", "<#FFFFE6>"),
            Map.entry("tab-highlight-color", "<#FF6600>"),
            Map.entry("scoreboard-label-color", "<#FFFFE6>"),
            Map.entry("scoreboard-player-color", "<#FF9900>"),
            Map.entry("scoreboard-rank-icon-color", "<#00FFFF>"),
            Map.entry("scoreboard-rank-value-color", "<#5CFF62>"),
            Map.entry("scoreboard-money-color", "<#FFFF1A>"),
            Map.entry("scoreboard-token-color", "<#00FF00>"),
            Map.entry("scoreboard-section-color", "<#FF9900>"),
            Map.entry("scoreboard-kills-color", "<#FFFF33>"),
            Map.entry("scoreboard-deaths-color", "<#FF3300>"),
            Map.entry("scoreboard-playtime-color", "<#3399FF>"),
            Map.entry("scoreboard-donate-command-color", "<#66FF33>")
    );
    private static final Set<Integer> INVALID_TEXT_WARNINGS = ConcurrentHashMap.newKeySet();
    private static volatile long themeFileModified = Long.MIN_VALUE;
    private static volatile Map<String, String> consoleTheme = DEFAULT_THEME;

    public String placeholders(@Nullable OfflinePlayer player, @Nullable String input) {
        if (input == null || input.isEmpty()) {
            return input == null ? "" : input;
        }

        if (!isPlaceholderApiAvailable()) {
            return player == null ? resolveConsoleTheme(input) : input;
        }

        String rendered = input;
        for (int pass = 0; pass < MAX_PLACEHOLDER_PASSES; pass++) {
            String next;
            try {
                next = PlaceholderAPI.setPlaceholders(player, rendered);
            } catch (RuntimeException | LinkageError exception) {
                return player == null ? resolveConsoleTheme(rendered) : rendered;
            }

            if (Objects.equals(next, rendered)) {
                break;
            }
            rendered = next;
        }
        return player == null ? resolveConsoleTheme(rendered) : rendered;
    }

    public String placeholders(@Nullable OfflinePlayer player, @Nullable String input, Map<String, ?> replacements) {
        return placeholders(player, replace(input, replacements));
    }

    /**
     * Безопасно парсит MiniMessage/legacy, но намеренно НЕ вызывает PlaceholderAPI.
     * Используется для шаблонов, которые сохраняются как Component и будут окончательно
     * отрендерены позже под конкретного viewer.
     */
    public Component componentRaw(@Nullable String input) {
        return parseComponent(input == null ? "" : input);
    }

    public Component component(@Nullable OfflinePlayer player, @Nullable String input) {
        return parseComponent(placeholders(player, input));
    }

    public Component component(@Nullable OfflinePlayer player, @Nullable String input, Map<String, ?> replacements) {
        return parseComponent(placeholders(player, input, replacements));
    }

    public List<Component> components(@Nullable OfflinePlayer player, List<String> input) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        return input.stream().map(line -> component(player, line)).toList();
    }

    public String miniMessage(@Nullable OfflinePlayer player, @Nullable String input) {
        return ComponentColorize.convertMiniMessage(component(player, input));
    }

    public String legacy(@Nullable OfflinePlayer player, @Nullable String input) {
        return ComponentColorize.convertLegacyString(component(player, input));
    }

    public void send(CommandSender sender, @Nullable String input) {
        if (sender == null || input == null || input.isEmpty()) {
            return;
        }

        // PlaceholderAPI expansions and CommandSender#sendMessage may touch Bukkit state.
        // Future callbacks are allowed to call this helper: the actual rendering is
        // deferred to the server thread instead of leaking Bukkit work into DB workers.
        if (!Bukkit.isPrimaryThread()) {
            Plugin core = Bukkit.getPluginManager().getPlugin("SunCore");
            if (core != null && core.isEnabled()) {
                try {
                    SchedulerServices.clientScheduler().runTask(CoreService.coreInstance(), () -> send(sender, input));
                    return;
                } catch (RuntimeException ignored) {
                    // Scheduler may already be stopping. Fall through for console only.
                }
            }

            if (sender instanceof Player) {
                return;
            }
        }

        OfflinePlayer context = sender instanceof Player player ? player : null;
        try {
            sender.sendMessage(component(context, input));
        } catch (NoSuchMethodError | AbstractMethodError error) {
            // Совместимость со старыми Bukkit/Paper, где CommandSender Adventure API отсутствует.
            sender.sendMessage(legacy(context, input));
        }
    }

    public String replace(@Nullable String input, Map<String, ?> replacements) {
        if (input == null || input.isEmpty() || replacements == null || replacements.isEmpty()) {
            return input == null ? "" : input;
        }

        String rendered = input;
        for (Map.Entry<String, ?> entry : replacements.entrySet()) {
            String key = entry.getKey();
            if (key == null || key.isEmpty()) {
                continue;
            }
            String value = String.valueOf(entry.getValue() == null ? "" : entry.getValue());
            rendered = rendered
                    .replace("{" + key + "}", value)
                    .replace("%" + key + "%", value);
        }
        return rendered;
    }

    private Component parseComponent(String rendered) {
        if (rendered == null || rendered.isEmpty()) {
            return Component.empty();
        }

        try {
            return ComponentColorize.fromMiniMessages(rendered);
        } catch (RuntimeException exception) {
            int warningKey = 31 * rendered.hashCode() + exception.getClass().getName().hashCode();
            if (INVALID_TEXT_WARNINGS.add(warningKey)) {
                try {
                    Bukkit.getLogger().warning(
                            "[SunCore] Некорректный MiniMessage. Строка отправлена без форматирования: "
                                    + exception.getMessage()
                    );
                } catch (RuntimeException ignored) {
                    // Сервер уже может находиться в процессе остановки.
                }
            }
            return Component.text(rendered);
        }
    }

    private String resolveConsoleTheme(String input) {
        if (input == null || input.isEmpty() || !input.contains("%theme_")) {
            return input == null ? "" : input;
        }

        Map<String, String> values = consoleThemeValues();
        Matcher matcher = THEME_PLACEHOLDER.matcher(input);
        StringBuffer output = new StringBuffer(input.length());
        while (matcher.find()) {
            String key = matcher.group(1).toLowerCase(Locale.ROOT);
            String replacement = values.get(key);
            matcher.appendReplacement(output, Matcher.quoteReplacement(replacement == null ? "" : replacement));
        }
        matcher.appendTail(output);
        return output.toString();
    }

    private Map<String, String> consoleThemeValues() {
        Plugin settings = Bukkit.getPluginManager().getPlugin("SunFunSettings");
        if (settings == null) {
            return consoleTheme;
        }

        File file = new File(settings.getDataFolder(), "themes.yml");
        if (!file.isFile()) {
            return consoleTheme;
        }

        long modified = file.lastModified();
        if (modified == themeFileModified) {
            return consoleTheme;
        }

        synchronized (TextFormatter.class) {
            if (modified == themeFileModified) {
                return consoleTheme;
            }

            YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
            String defaultTheme = config.getString("default", "colorful");
            ConfigurationSection section = config.getConfigurationSection("themes." + defaultTheme + ".placeholders");
            if (section == null) {
                section = config.getConfigurationSection("themes.colorful.placeholders");
            }

            Map<String, String> loaded = new HashMap<>(DEFAULT_THEME);
            if (section != null) {
                for (String key : section.getKeys(false)) {
                    String value = section.getString(key);
                    if (value != null && !value.isBlank()) {
                        loaded.put(key.toLowerCase(Locale.ROOT), value);
                    }
                }
            }
            consoleTheme = Map.copyOf(loaded);
            themeFileModified = modified;
            return consoleTheme;
        }
    }

    private boolean isPlaceholderApiAvailable() {
        try {
            return Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI");
        } catch (RuntimeException exception) {
            return false;
        }
    }
}
