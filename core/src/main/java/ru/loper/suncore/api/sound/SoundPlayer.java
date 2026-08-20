package ru.loper.suncore.api.sound;

import lombok.experimental.UtilityClass;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;
import ru.loper.suncore.api.CoreService;
import ru.loper.suncore.api.scheduler.SchedulerServices;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Общий проигрыватель звуков с персональным коэффициентом громкости.
 *
 * <p>Источник коэффициента задаёт сборка через {@link #volumeProvider(SoundVolumeProvider)};
 * пока провайдер не зарегистрирован, коэффициент равен 1.0.</p>
 */
@UtilityClass
public class SoundPlayer {
    private static final long CACHE_TTL_MILLIS = 2_000L;
    private static final Map<UUID, CachedVolume> VOLUME_CACHE = new ConcurrentHashMap<>();
    private static volatile SoundVolumeProvider volumeProvider;

    /**
     * Регистрирует источник персональной громкости и сбрасывает кэш.
     * Передайте {@code null}, чтобы вернуться к громкости без изменений.
     */
    public void volumeProvider(@Nullable SoundVolumeProvider provider) {
        volumeProvider = provider;
        VOLUME_CACHE.clear();
    }

    public @Nullable SoundVolumeProvider volumeProvider() {
        return volumeProvider;
    }

    public void play(Player player, Sound sound, float volume, float pitch) {
        if (player == null || sound == null || volume <= 0.0F) {
            return;
        }
        dispatch(() -> playNow(player, player.getLocation(), sound, volume, pitch));
    }

    public void play(Player player, Location location, Sound sound, float volume, float pitch) {
        if (player == null || location == null || sound == null || volume <= 0.0F) {
            return;
        }
        Location snapshot = location.clone();
        dispatch(() -> playNow(player, snapshot, sound, volume, pitch));
    }

    public void play(Player player, String sound, float volume, float pitch) {
        if (player == null || sound == null || sound.isBlank() || volume <= 0.0F) {
            return;
        }
        dispatch(() -> playNow(player, player.getLocation(), sound, volume, pitch));
    }

    public void play(Player player, Location location, String sound, float volume, float pitch) {
        if (player == null || location == null || sound == null || sound.isBlank() || volume <= 0.0F) {
            return;
        }
        Location snapshot = location.clone();
        dispatch(() -> playNow(player, snapshot, sound, volume, pitch));
    }

    /**
     * Эквивалент World#playSound, но громкость рассчитывается отдельно для каждого игрока.
     */
    public void play(Location location, Sound sound, float volume, float pitch) {
        if (location == null || sound == null || volume <= 0.0F) {
            return;
        }
        Location snapshot = location.clone();
        dispatch(() -> playWorldNow(snapshot, sound, volume, pitch));
    }

    public void play(Location location, String sound, float volume, float pitch) {
        if (location == null || sound == null || sound.isBlank() || volume <= 0.0F) {
            return;
        }
        Location snapshot = location.clone();
        dispatch(() -> playWorldNow(snapshot, sound, volume, pitch));
    }

    public float volumeMultiplier(Player player) {
        if (player == null) {
            return 1.0F;
        }

        long now = System.currentTimeMillis();
        CachedVolume cached = VOLUME_CACHE.get(player.getUniqueId());
        if (cached != null && cached.expiresAt() > now) {
            return cached.multiplier();
        }

        float multiplier = resolveMultiplier(player);
        VOLUME_CACHE.put(player.getUniqueId(), new CachedVolume(multiplier, now + CACHE_TTL_MILLIS));
        return multiplier;
    }

    public void invalidate(Player player) {
        if (player != null) {
            VOLUME_CACHE.remove(player.getUniqueId());
        }
    }

    private float adjustedVolume(Player player, float volume) {
        return Math.max(0.0F, volume * volumeMultiplier(player));
    }

    private float resolveMultiplier(Player player) {
        SoundVolumeProvider provider = volumeProvider;
        if (provider == null) {
            return 1.0F;
        }

        try {
            return Math.max(0.0F, Math.min(1.0F, provider.multiplier(player)));
        } catch (RuntimeException | LinkageError exception) {
            return 1.0F;
        }
    }

    private void playNow(Player player, Location location, Sound sound, float volume, float pitch) {
        if (!player.isOnline()) {
            return;
        }
        float adjusted = adjustedVolume(player, volume);
        if (adjusted > 0.0F) {
            player.playSound(location, sound, adjusted, pitch);
        }
    }

    private void playNow(Player player, Location location, String sound, float volume, float pitch) {
        if (!player.isOnline()) {
            return;
        }
        float adjusted = adjustedVolume(player, volume);
        if (adjusted > 0.0F) {
            player.playSound(location, sound, adjusted, pitch);
        }
    }

    private void playWorldNow(Location location, Sound sound, float volume, float pitch) {
        World world = location.getWorld();
        if (world == null) {
            return;
        }
        double radius = 16.0D * Math.max(1.0D, volume);
        double radiusSquared = radius * radius;
        for (Player player : world.getPlayers()) {
            if (player.getLocation().distanceSquared(location) <= radiusSquared) {
                playNow(player, location, sound, volume, pitch);
            }
        }
    }

    private void playWorldNow(Location location, String sound, float volume, float pitch) {
        World world = location.getWorld();
        if (world == null) {
            return;
        }
        double radius = 16.0D * Math.max(1.0D, volume);
        double radiusSquared = radius * radius;
        for (Player player : world.getPlayers()) {
            if (player.getLocation().distanceSquared(location) <= radiusSquared) {
                playNow(player, location, sound, volume, pitch);
            }
        }
    }

    private void dispatch(Runnable action) {
        if (Bukkit.isPrimaryThread()) {
            action.run();
            return;
        }
        try {
            SchedulerServices.clientScheduler().runTask(CoreService.coreInstance(), action);
        } catch (RuntimeException ignored) {
            // Server/SunCore is already stopping; silently drop non-critical audio.
        }
    }

    private record CachedVolume(float multiplier, long expiresAt) {
    }
}
