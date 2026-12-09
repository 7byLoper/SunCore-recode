package ru.loper.suncore.scheduler.bukkit;

import java.util.Set;
import org.bukkit.scheduler.BukkitTask;
import ru.loper.suncore.api.scheduler.CoreTask;

public class BukkitCoreTask implements CoreTask {
    private final BukkitTask task;
    private final Set<CoreTask> trackedTasks;
    private volatile boolean cancelled;

    public BukkitCoreTask(BukkitTask task) {
        this(task, null);
    }

    BukkitCoreTask(BukkitTask task, Set<CoreTask> trackedTasks) {
        this.task = task;
        this.trackedTasks = trackedTasks;
    }

    @Override
    public void cancel() {
        cancelled = true;
        try {
            task.cancel();
        } finally {
            if (trackedTasks != null) {
                trackedTasks.remove(this);
            }
        }
    }

    @Override
    public boolean isCancelled() {
        return cancelled || task.isCancelled();
    }
}
