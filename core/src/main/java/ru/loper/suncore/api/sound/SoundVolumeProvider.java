package ru.loper.suncore.api.sound;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Источник персонального коэффициента громкости.
 *
 * <p>SunCore не знает, откуда сборка берёт настройку звука. Плагин настроек регистрирует
 * свою реализацию через {@link SoundPlayer#volumeProvider(SoundVolumeProvider)}; пока провайдер
 * не задан, коэффициент равен {@code 1.0}.</p>
 */
@FunctionalInterface
public interface SoundVolumeProvider {

    /**
     * @return множитель громкости в диапазоне {@code [0.0, 1.0]}; значения вне диапазона обрезаются
     */
    float multiplier(@NotNull Player player);
}
