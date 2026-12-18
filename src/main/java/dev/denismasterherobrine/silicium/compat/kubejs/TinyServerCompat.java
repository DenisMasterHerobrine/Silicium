package dev.denismasterherobrine.silicium.compat.kubejs;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.util.concurrent.atomic.AtomicLong;

public final class TinyServerCompat {
    private static final long PAUSE_MILLIS = 5;
    private static final ThreadLocal<Boolean> LOOP_THREAD = new ThreadLocal<>();
    private static final AtomicLong PAUSES = new AtomicLong();

    private TinyServerCompat() {
    }

    public static void loopStarted() {
        LOOP_THREAD.set(Boolean.TRUE);
    }

    public static void beforeRound() {
        if (LOOP_THREAD.get() != Boolean.TRUE || !enabled()) {
            return;
        }
        PAUSES.incrementAndGet();
        try {
            Thread.sleep(PAUSE_MILLIS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static boolean enabled() {
        FeatureManager.Status status = FeatureManager.peek(Feature.KUBEJS_COMPAT);
        return status != null && status.enabled() && !FeatureManager.isRuntimeDisabled(Feature.KUBEJS_COMPAT);
    }

    public static long pauses() {
        return PAUSES.get();
    }
}
