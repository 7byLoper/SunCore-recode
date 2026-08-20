package ru.loper.suncore.api.database;

import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Bounded database executor per plugin. SQL never falls back to the Bukkit main thread.
 */
public final class PluginDatabaseExecutor {
    private static final int WORKER_THREADS = 4;
    private static final int QUEUE_CAPACITY = 1024;
    private static final int OVERFLOW_QUEUE_CAPACITY = 2048;
    private static final long SHUTDOWN_TIMEOUT_SECONDS = 10L;
    private static final long SHUTDOWN_ALL_TIMEOUT_SECONDS = 30L;
    private static final long WARNING_INTERVAL_MILLIS = 30_000L;

    private static final Map<Plugin, ExecutorService> EXECUTORS = new ConcurrentHashMap<>();
    private static final Map<Plugin, ExecutorService> OVERFLOW_EXECUTORS = new ConcurrentHashMap<>();

    private PluginDatabaseExecutor() {
    }

    public static ExecutorService get(Class<?> pluginClass) {
        Plugin plugin = JavaPlugin.getProvidingPlugin(pluginClass);
        return EXECUTORS.computeIfAbsent(plugin, PluginDatabaseExecutor::create);
    }

    public static void shutdown(Class<?> pluginClass) {
        shutdown(JavaPlugin.getProvidingPlugin(pluginClass));
    }

    public static void shutdownAll() {
        Collection<ExecutorService> executors = new ArrayList<>(EXECUTORS.values());
        executors.addAll(OVERFLOW_EXECUTORS.values());
        EXECUTORS.clear();
        OVERFLOW_EXECUTORS.clear();
        shutdownExecutors(executors, SHUTDOWN_ALL_TIMEOUT_SECONDS);
    }

    private static ExecutorService create(Plugin plugin) {
        return new ThreadPoolExecutor(
                WORKER_THREADS,
                WORKER_THREADS,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY),
                new DatabaseThreadFactory(plugin, plugin.getName() + "-Database-"),
                new BackpressurePolicy(plugin)
        );
    }

    private static ExecutorService overflow(Plugin plugin) {
        return OVERFLOW_EXECUTORS.computeIfAbsent(plugin, key -> {
            ThreadPoolExecutor executor = new ThreadPoolExecutor(
                    1,
                    4,
                    60L,
                    TimeUnit.SECONDS,
                    new ArrayBlockingQueue<>(OVERFLOW_QUEUE_CAPACITY),
                    new DatabaseThreadFactory(plugin, plugin.getName() + "-DatabaseOverflow-"),
                    new ThreadPoolExecutor.AbortPolicy()
            );
            executor.allowCoreThreadTimeOut(true);
            return executor;
        });
    }

    private static void shutdown(Plugin plugin) {
        Collection<ExecutorService> executors = new ArrayList<>(2);
        ExecutorService primary = EXECUTORS.remove(plugin);
        ExecutorService overflow = OVERFLOW_EXECUTORS.remove(plugin);
        if (primary != null) executors.add(primary);
        if (overflow != null) executors.add(overflow);
        shutdownExecutors(executors, SHUTDOWN_TIMEOUT_SECONDS);
    }

    private static void shutdownExecutors(Collection<ExecutorService> executors, long timeoutSeconds) {
        executors.forEach(ExecutorService::shutdown);
        boolean interrupted = false;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);

        for (ExecutorService executor : executors) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0L) {
                executor.shutdownNow();
                continue;
            }
            try {
                if (!executor.awaitTermination(remaining, TimeUnit.NANOSECONDS)) {
                    executor.shutdownNow();
                }
            } catch (InterruptedException exception) {
                interrupted = true;
                executor.shutdownNow();
            }
        }

        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class DatabaseThreadFactory implements ThreadFactory {
        private final Plugin plugin;
        private final String prefix;
        private final AtomicInteger counter = new AtomicInteger();

        private DatabaseThreadFactory(Plugin plugin, String prefix) {
            this.plugin = plugin;
            this.prefix = prefix;
        }

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, prefix + counter.incrementAndGet());
            thread.setDaemon(true);
            thread.setUncaughtExceptionHandler((ignored, throwable) ->
                    plugin.getLogger().warning("Необработанная ошибка DB worker: " + throwable.getMessage()));
            return thread;
        }
    }

    private static final class BackpressurePolicy implements RejectedExecutionHandler {
        private final Plugin plugin;
        private final AtomicLong lastWarning = new AtomicLong();

        private BackpressurePolicy(Plugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public void rejectedExecution(Runnable runnable, ThreadPoolExecutor executor) {
            if (executor.isShutdown()) {
                throw new RejectedExecutionException("Database executor is shut down");
            }

            long now = System.currentTimeMillis();
            long previous = lastWarning.get();
            if (now - previous >= WARNING_INTERVAL_MILLIS && lastWarning.compareAndSet(previous, now)) {
                plugin.getLogger().warning(
                        "Очередь БД переполнена (" + QUEUE_CAPACITY + "). Задачи временно перенесены в аварийный async executor."
                );
            }

            try {
                overflow(plugin).execute(runnable);
            } catch (RejectedExecutionException exception) {
                plugin.getLogger().warning(
                        "Аварийная очередь БД также переполнена (" + OVERFLOW_QUEUE_CAPACITY
                                + "). Новая операция отклонена вместо неограниченного роста памяти."
                );
                throw new RejectedExecutionException("Database overflow executor is unavailable or full", exception);
            }
        }
    }
}
