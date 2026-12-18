package dev.denismasterherobrine.silicium.core;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Background {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final ScheduledExecutorService EXECUTOR = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Silicium Housekeeping");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY + 1);
        return thread;
    });

    private Background() {
    }

    public static void execute(Runnable task) {
        EXECUTOR.execute(guarded(task));
    }

    public static void schedule(Runnable task, long delay, TimeUnit unit) {
        EXECUTOR.schedule(guarded(task), delay, unit);
    }

    public static void scheduleRepeating(Runnable task, long period, TimeUnit unit) {
        EXECUTOR.scheduleWithFixedDelay(guarded(task), period, period, unit);
    }

    private static Runnable guarded(Runnable task) {
        return () -> {
            try {
                task.run();
            } catch (Throwable t) {
                LOGGER.warn("[Silicium] Background task failed", t);
            }
        };
    }
}
