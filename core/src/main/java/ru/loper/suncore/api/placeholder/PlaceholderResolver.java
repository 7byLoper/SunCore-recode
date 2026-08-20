package ru.loper.suncore.api.placeholder;

import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Внешний резолвер плейсхолдеров.
 *
 * <p>Позволяет любому плагину подмешать свои плейсхолдеры в общий пайплайн
 * {@link ru.loper.suncore.api.colorize.TextFormatter} — сообщения, меню, предметы и голограммы
 * начнут понимать их без правок SunCore. Резолвер вызывается и для консоли
 * ({@code player == null}), поэтому не должен требовать наличия игрока.</p>
 */
@FunctionalInterface
public interface PlaceholderResolver {

    /**
     * @param player контекст рендера или {@code null}, если текст рендерится для консоли
     * @param input  строка на текущем шаге пайплайна, никогда не {@code null}
     * @return строка с заменёнными плейсхолдерами; вернуть {@code input}, если заменять нечего
     */
    @NotNull
    String resolve(@Nullable OfflinePlayer player, @NotNull String input);
}
