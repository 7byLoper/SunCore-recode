package ru.loper.suncore.scheduler.bukkit;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import ru.loper.suncore.api.scheduler.CoreScheduler;
import ru.loper.suncore.api.scheduler.CoreTask;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class BukkitScheduler implements CoreScheduler {
    private final Set<CoreTask> tasks = ConcurrentHashMap.newKeySet();

    @Override
    public CoreTask runTask(Plugin plugin, Runnable task) {
        return runTaskLater(plugin, task, 0L);
    }

    @Override
    public CoreTask runTaskLater(Plugin plugin, Runnable task, long delayTicks) {
        final TrackedRunnable runnable = new TrackedRunnable(task);
        final CoreTask tracked = track(Bukkit.getScheduler().runTaskLater(plugin, runnable, delayTicks));
        runnable.bind(tracked);
        return tracked;
    }

    @Override
    public CoreTask runTaskTimer(Plugin plugin, Runnable task, long delayTicks, long periodTicks) {
        BukkitTask bukkitTask = Bukkit.getScheduler().runTaskTimer(plugin, task, delayTicks, periodTicks);
        return track(bukkitTask);
    }

    @Override
    public CoreTask runTaskAsynchronously(Plugin plugin, Runnable task) {
        return runTaskLaterAsynchronously(plugin, task, 0L);
    }

    @Override
    public CoreTask runTaskLaterAsynchronously(Plugin plugin, Runnable task, long delayTicks) {
        final TrackedRunnable runnable = new TrackedRunnable(task);
        final CoreTask tracked = track(Bukkit.getScheduler().runTaskLaterAsynchronously(plugin, runnable, delayTicks));
        runnable.bind(tracked);
        return tracked;
    }

    @Override
    public CoreTask runTaskTimerAsynchronously(Plugin plugin, Runnable task, long delayTicks, long periodTicks) {
        BukkitTask bukkitTask = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, task, delayTicks, periodTicks);
        return track(bukkitTask);
    }

    @Override
    public void shutdown() {
        for (CoreTask bukkitTask : tasks) {
            try {
                if (!bukkitTask.isCancelled()) {
                    bukkitTask.cancel();
                }
            } catch (Throwable ignored) {
            }
        }

        tasks.clear();
    }

    private CoreTask track(BukkitTask bukkitTask) {
        final CoreTask task = new BukkitCoreTask(bukkitTask, tasks);
        tasks.add(task);
        return task;
    }

    private final class TrackedRunnable implements Runnable {
        private final Runnable delegate;
        private volatile CoreTask handle;
        private volatile boolean completed;

        private TrackedRunnable(Runnable delegate) {
            this.delegate = java.util.Objects.requireNonNull(delegate, "task");
        }

        private void bind(CoreTask task) {
            handle = task;
            if (completed) {
                tasks.remove(task);
            }
        }

        @Override
        public void run() {
            try {
                delegate.run();
            } finally {
                completed = true;
                final CoreTask task = handle;
                if (task != null) {
                    tasks.remove(task);
                }
            }
        }
    }
}
