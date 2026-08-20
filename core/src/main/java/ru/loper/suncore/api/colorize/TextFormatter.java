package ru.loper.suncore.api.colorize;

import lombok.experimental.UtilityClass;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import ru.loper.suncore.api.CoreService;
import ru.loper.suncore.api.placeholder.PlaceholderService;
import ru.loper.suncore.api.scheduler.SchedulerServices;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Единая точка рендера текста для плагинов Sun*.
 *
 * <p>Порядок обработки намеренно одинаков для сообщений, меню, предметов и голограмм:
 * локальные замены {@code {key}}/{@code %key%} -> внешние резолверы
 * ({@link PlaceholderService}) -> PlaceholderAPI -> MiniMessage/legacy. Резолверы и PAPI
 * прогоняются в несколько ограниченных проходов, чтобы работали вложенные плейсхолдеры.</p>
 *
 * <p>Класс не знает ни про один конкретный плагин: всё, что специфично для сборки
 * (темы оформления, настройки игрока), подключается через {@link PlaceholderService}.</p>
 */
@UtilityClass
public class TextFormatter {
    private static final int MAX_PLACEHOLDER_PASSES = 4;
    private static final Set<Integer> INVALID_TEXT_WARNINGS = ConcurrentHashMap.newKeySet();

    /**
     * Прогоняет строку через внешние резолверы и PlaceholderAPI, но не парсит MiniMessage.
     */
    public String placeholders(@Nullable OfflinePlayer player, @Nullable String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }

        boolean placeholderApi = isPlaceholderApiAvailable();
        String rendered = input;

        for (int pass = 0; pass < MAX_PLACEHOLDER_PASSES; pass++) {
            String next = PlaceholderService.apply(player, rendered);

            if (placeholderApi) {
                try {
                    next = PlaceholderAPI.setPlaceholders(player, next);
                } catch (RuntimeException | LinkageError exception) {
                    // PAPI-расширение упало: отдаём то, что успели отрендерить.
                    return next;
                }
            }

            if (Objects.equals(next, rendered)) {
                break;
            }
            rendered = next;
        }
        return rendered;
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

    public List<Component> components(@Nullable OfflinePlayer player, @Nullable List<String> input) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        return input.stream().map(line -> component(player, line)).toList();
    }

    public List<Component> components(@Nullable OfflinePlayer player, @Nullable List<String> input,
                                      Map<String, ?> replacements) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        return input.stream().map(line -> component(player, line, replacements)).toList();
    }

    public String miniMessage(@Nullable OfflinePlayer player, @Nullable String input) {
        return ComponentColorize.convertMiniMessage(component(player, input));
    }

    public String legacy(@Nullable OfflinePlayer player, @Nullable String input) {
        return ComponentColorize.convertLegacyString(component(player, input));
    }

    public String legacy(@Nullable OfflinePlayer player, @Nullable String input, Map<String, ?> replacements) {
        return ComponentColorize.convertLegacyString(component(player, input, replacements));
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

    /**
     * Отправляет сообщение с локальными заменами. Основной способ отвечать из команд:
     * {@code TextFormatter.send(sender, messages.getGiveSuccess(), Map.of("player", target.getName()))}.
     */
    public void send(CommandSender sender, @Nullable String input, Map<String, ?> replacements) {
        send(sender, replace(input, replacements));
    }

    public void send(CommandSender sender, @Nullable List<String> input) {
        if (sender == null || input == null || input.isEmpty()) {
            return;
        }
        input.forEach(line -> send(sender, line));
    }

    public void send(CommandSender sender, @Nullable List<String> input, Map<String, ?> replacements) {
        if (sender == null || input == null || input.isEmpty()) {
            return;
        }
        input.forEach(line -> send(sender, line, replacements));
    }

    /**
     * Подставляет локальные значения в оба поддерживаемых синтаксиса: {@code {key}} и {@code %key%}.
     */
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

    public List<String> replace(@Nullable List<String> input, Map<String, ?> replacements) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        return input.stream().map(line -> replace(line, replacements)).toList();
    }

    private Component parseComponent(@NotNull String rendered) {
        if (rendered.isEmpty()) {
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

    private boolean isPlaceholderApiAvailable() {
        try {
            return Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI");
        } catch (RuntimeException exception) {
            return false;
        }
    }
}
