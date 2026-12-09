package ru.loper.suncore.api.sound;

import java.util.Locale;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import ru.loper.suncore.api.colorize.TextFormatter;

/**
 * Готовая реализация {@link SoundVolumeProvider} поверх плейсхолдера.
 *
 * <p>Плагин настроек подключает свою настройку одной строкой, без правок SunCore:</p>
 * <pre>{@code
 * SoundPlayer.volumeProvider(new PlaceholderSoundVolumeProvider("%myplugin_setting_sound-volume%"));
 * }</pre>
 *
 * <p>Значение трактуется как проценты: {@code 0..100}. Если плейсхолдер не раскрылся или
 * не является числом, используется {@code 1.0}.</p>
 */
public final class PlaceholderSoundVolumeProvider implements SoundVolumeProvider {
    private final String placeholder;
    private final float scale;

    public PlaceholderSoundVolumeProvider(@NotNull String placeholder) {
        this(placeholder, 100.0F);
    }

    /**
     * @param placeholder плейсхолдер со значением громкости
     * @param scale       значение, соответствующее максимальной громкости (100 для процентов, 1 для доли)
     */
    public PlaceholderSoundVolumeProvider(@NotNull String placeholder, float scale) {
        this.placeholder = placeholder;
        this.scale = scale <= 0.0F ? 100.0F : scale;
    }

    @Override
    public float multiplier(@NotNull Player player) {
        String rendered = TextFormatter.placeholders(player, placeholder);
        if (rendered.isBlank() || rendered.equals(placeholder)) {
            return 1.0F;
        }

        try {
            String normalized =
                    rendered.trim().toLowerCase(Locale.ROOT).replace("%", "").replace(',', '.');
            return Float.parseFloat(normalized) / scale;
        } catch (NumberFormatException ignored) {
            return 1.0F;
        }
    }
}
