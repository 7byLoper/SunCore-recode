package ru.loper.suncore.api.placeholder;

import lombok.experimental.UtilityClass;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Реестр внешних резолверов плейсхолдеров.
 *
 * <p>SunCore не знает ни про один конкретный плагин: тему оформления, настройки звука и любые
 * другие источники значений регистрирует сам плагин-владелец. Резолверы применяются на каждом
 * проходе {@link ru.loper.suncore.api.colorize.TextFormatter#placeholders} — до PlaceholderAPI,
 * поэтому их результат может содержать обычные {@code %papi%} плейсхолдеры.</p>
 */
@UtilityClass
public class PlaceholderService {
    private final Map<String, PlaceholderResolver> RESOLVERS = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private volatile List<PlaceholderResolver> snapshot = List.of();

    /**
     * Регистрирует резолвер под уникальным идентификатором. Повторная регистрация того же
     * идентификатора заменяет предыдущий резолвер — это делает вызов безопасным при /reload плагина.
     *
     * @param id       идентификатор владельца, обычно имя плагина
     * @param resolver резолвер
     */
    public void register(@NotNull String id, @NotNull PlaceholderResolver resolver) {
        synchronized (RESOLVERS) {
            RESOLVERS.put(id, resolver);
            rebuildSnapshot();
        }
    }

    public void unregister(@NotNull String id) {
        synchronized (RESOLVERS) {
            if (RESOLVERS.remove(id) != null) {
                rebuildSnapshot();
            }
        }
    }

    public boolean isRegistered(@NotNull String id) {
        synchronized (RESOLVERS) {
            return RESOLVERS.containsKey(id);
        }
    }

    public @NotNull Set<String> registered() {
        synchronized (RESOLVERS) {
            return Set.copyOf(RESOLVERS.keySet());
        }
    }

    public void clear() {
        synchronized (RESOLVERS) {
            RESOLVERS.clear();
            snapshot = List.of();
        }
    }

    /**
     * Применяет все зарегистрированные резолверы к строке.
     * Падение одного резолвера не ломает рендер: строка проходит дальше без его замен.
     */
    public @NotNull String apply(@Nullable OfflinePlayer player, @Nullable String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }

        List<PlaceholderResolver> resolvers = snapshot;
        if (resolvers.isEmpty()) {
            return input;
        }

        String rendered = input;
        for (PlaceholderResolver resolver : resolvers) {
            try {
                String next = resolver.resolve(player, rendered);
                if (next != null) {
                    rendered = next;
                }
            } catch (RuntimeException | LinkageError exception) {
                Bukkit.getLogger().warning("[SunCore] Резолвер плейсхолдеров упал: " + exception.getMessage());
            }
        }
        return rendered;
    }

    private void rebuildSnapshot() {
        snapshot = List.copyOf(new ArrayList<>(RESOLVERS.values()));
    }
}
