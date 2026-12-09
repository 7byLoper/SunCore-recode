package ru.loper.suncore.api.menu.impl;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import ru.loper.suncore.api.CoreService;
import ru.loper.suncore.api.scheduler.SchedulerServices;

/**
 * Menu with asynchronous data preparation and strictly synchronous Bukkit UI rendering.
 *
 * <p>Only {@link #prepareAsync(Player)} may perform asynchronous work. Inventory/ItemStack/ItemMeta
 * operations always run on the server scheduler.</p>
 */
public abstract class AsyncMenu extends AbstractMenu {
    private final AtomicLong showSequence = new AtomicLong();

    @Override
    public void show(@NotNull Player player) {
        long sequence = showSequence.incrementAndGet();
        opennerPlayer = player;
        menuInventory = createInventory();

        CompletableFuture<Void> preparation;
        try {
            preparation = prepareAsync(player);
        } catch (RuntimeException exception) {
            preparation = CompletableFuture.failedFuture(exception);
        }
        if (preparation == null) {
            preparation = CompletableFuture.completedFuture(null);
        }

        preparation.whenComplete((ignored, throwable) -> SchedulerServices.clientScheduler()
                .runTask(CoreService.coreInstance(), () -> finishOpen(player, sequence, throwable)));
    }

    /**
     * Load database/network/cache data here. Do not touch Bukkit inventory/meta API from this method.
     */
    protected CompletableFuture<Void> prepareAsync(@NotNull Player player) {
        return CompletableFuture.completedFuture(null);
    }

    private void finishOpen(Player player, long sequence, Throwable throwable) {
        if (sequence != showSequence.get() || !player.isOnline()) {
            return;
        }

        if (throwable != null) {
            Throwable cause = unwrap(throwable);
            CoreService.coreInstance()
                    .getLogger()
                    .log(
                            Level.WARNING,
                            "Не удалось полностью подготовить меню "
                                    + getClass().getSimpleName() + " для " + player.getName()
                                    + ". Открывается безопасный fallback.",
                            cause);
        }

        try {
            populateInventory();
            player.openInventory(menuInventory);
        } catch (RuntimeException exception) {
            CoreService.coreInstance()
                    .getLogger()
                    .log(
                            Level.WARNING,
                            "Ошибка отрисовки меню " + getClass().getSimpleName() + " для " + player.getName(),
                            exception);
        }
    }

    private Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while (current instanceof CompletionException && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }
}
