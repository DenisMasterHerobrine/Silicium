package dev.denismasterherobrine.silicium.jvm;

import com.sun.management.GarbageCollectionNotificationInfo;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import javax.management.Notification;
import javax.management.NotificationEmitter;
import javax.management.NotificationListener;
import javax.management.openmbean.CompositeData;

public final class GcWatcher {
    private static final AtomicLong LAST_USED_AFTER_GC = new AtomicLong(-1);
    private static final AtomicLong PEAK_USED_AFTER_GC = new AtomicLong(-1);
    private static final AtomicLong PEAK_COMMITTED = new AtomicLong(-1);
    private static final AtomicLong COLLECTIONS = new AtomicLong();
    private static final int HISTORY = 64;
    private static final long[] HISTORY_USED = new long[HISTORY];
    private static final long[] HISTORY_NANOS = new long[HISTORY];
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile Set<String> heapPools = Set.of();
    private static volatile boolean installed;

    private GcWatcher() {
    }

    public static synchronized void install() {
        if (installed) {
            return;
        }
        installed = true;
        try {
            heapPools = ManagementFactory.getMemoryPoolMXBeans().stream()
                    .filter(pool -> pool.getType() == MemoryType.HEAP)
                    .map(MemoryPoolMXBean::getName)
                    .collect(Collectors.toUnmodifiableSet());
            NotificationListener listener = GcWatcher::onNotification;
            for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
                if (gc instanceof NotificationEmitter emitter) {
                    emitter.addNotificationListener(listener, null, null);
                }
            }
        } catch (Throwable ignored) {
            // Without notifications the figures stay unknown (-1)
        }
    }

    private static void onNotification(Notification notification, Object handback) {
        if (!GarbageCollectionNotificationInfo.GARBAGE_COLLECTION_NOTIFICATION.equals(notification.getType())) {
            return;
        }
        GarbageCollectionNotificationInfo info = GarbageCollectionNotificationInfo.from((CompositeData) notification.getUserData());
        long used = 0;
        long committed = 0;
        for (Map.Entry<String, MemoryUsage> pool : info.getGcInfo().getMemoryUsageAfterGc().entrySet()) {
            if (heapPools.contains(pool.getKey())) {
                used += pool.getValue().getUsed();
                committed += pool.getValue().getCommitted();
            }
        }
        if (used <= 0) {
            return; // ZGC and Shenandoah also report their pauses, without any figures
        }
        long count = COLLECTIONS.incrementAndGet();
        LAST_USED_AFTER_GC.set(used);
        PEAK_USED_AFTER_GC.accumulateAndGet(used, Math::max);
        PEAK_COMMITTED.accumulateAndGet(committed, Math::max);
        synchronized (HISTORY_USED) {
            int slot = (int) (count % HISTORY);
            HISTORY_USED[slot] = used;
            HISTORY_NANOS[slot] = System.nanoTime();
        }
        for (Runnable listener : LISTENERS) {
            listener.run();
        }
    }

    // Runs on the JVM's notification thread: keep it short.
    public static void onCollection(Runnable listener) {
        LISTENERS.add(listener);
    }

    public static long liveEstimate(long windowNanos) {
        long now = System.nanoTime();
        long lowest = Long.MAX_VALUE;
        synchronized (HISTORY_USED) {
            for (int i = 0; i < HISTORY; i++) {
                if (HISTORY_NANOS[i] != 0 && now - HISTORY_NANOS[i] <= windowNanos) {
                    lowest = Math.min(lowest, HISTORY_USED[i]);
                }
            }
        }
        return lowest == Long.MAX_VALUE ? -1 : lowest;
    }

    public static long lastUsedAfterGc() {
        return LAST_USED_AFTER_GC.get();
    }

    public static long peakUsedAfterGc() {
        return PEAK_USED_AFTER_GC.get();
    }

    public static long peakCommitted() {
        return PEAK_COMMITTED.get();
    }

    public static long collections() {
        return COLLECTIONS.get();
    }

    public static void resetPeaks() {
        PEAK_USED_AFTER_GC.set(LAST_USED_AFTER_GC.get());
        PEAK_COMMITTED.set(ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getCommitted());
    }
}
