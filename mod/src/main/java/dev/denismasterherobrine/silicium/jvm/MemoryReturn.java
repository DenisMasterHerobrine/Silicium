package dev.denismasterherobrine.silicium.jvm;

import dev.denismasterherobrine.silicium.analysis.MergedClasses;
import dev.denismasterherobrine.silicium.cache.CacheRelease;
import dev.denismasterherobrine.silicium.config.SiliciumConfig;
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.Releasable;
import dev.denismasterherobrine.silicium.nested.NestedJars;
import dev.denismasterherobrine.silicium.report.MemorySnapshot;
import dev.denismasterherobrine.silicium.scandata.ScanDataRelease;
import dev.denismasterherobrine.silicium.share.BlockCacheSharing;
import dev.denismasterherobrine.silicium.share.TemplateSharing;
import dev.denismasterherobrine.silicium.share.ValueSharing;
import java.lang.invoke.MethodHandles;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MemoryReturn {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final long IDLE_INTERVAL_NANOS = TimeUnit.MINUTES.toNanos(3);
    private static final int AFTER_LOADING_DELAY_SECONDS = 3;
    private static final int NATIVE_RETRIM_DELAY_SECONDS = 40;
    private static final long WORTH_A_PAUSE = 128L << 20;
    private static final long WORTH_A_TRIM = 16L << 20;

    private static volatile HeapTuning tuning;
    private static volatile boolean loading = true;
    private static volatile boolean startedUp;
    private static volatile boolean adviceLogged;
    private static volatile long lastCollectNanos;
    private static volatile long loadPeakUsedAfterGc = -1;
    private static volatile long loadPeakCommitted = -1;
    private static volatile String lastResult;
    private static final AtomicInteger COLLECTIONS = new AtomicInteger();
    private static final AtomicLong RETURNED = new AtomicLong();
    private static final AtomicLong NATIVE_FREED = new AtomicLong();
    private static final List<Runnable> IDLE_TASKS = new CopyOnWriteArrayList<>();
    private static final List<Runnable> AFTER_LOADING_TASKS = new CopyOnWriteArrayList<>();

    private MemoryReturn() {
    }

    public static void init() {
        GcWatcher.onCollection(() -> {
            if (loading) {
                HeapAdvisor.loadingCollection();
            }
        });
        // Not before start-up is over: Mixin still applies configs, and DataFixerUpper may not exist yet.
        MemoryGovernor.register(Releasable.of("mixin data", Releasable.Cost.FREE, () -> {
            if (startedUp) {
                MixinDataRelease.release();
            }
            return null;
        }));
        MemoryGovernor.register(Releasable.of("DataFixerUpper caches", Releasable.Cost.CHEAP, () -> {
            long entries = startedUp ? CacheRelease.release("low-RAM mode") : 0;
            return entries > 0 ? entries + " entries" : null;
        }));
        MemoryGovernor.register(Releasable.of("DataFixerUpper rules", Releasable.Cost.HITCH,
                () -> startedUp ? CacheRelease.releaseRules() : null));
        AFTER_LOADING_TASKS.add(TransformStoreCleanup::release);
        IDLE_TASKS.add(TransformStoreCleanup::release);
        AFTER_LOADING_TASKS.add(TransformStoreCleanup::shareAuditTrail);
        IDLE_TASKS.add(TransformStoreCleanup::shareAuditTrail);
        IDLE_TASKS.add(ScanDataRelease::releaseUnusedAtIdle);
        IDLE_TASKS.add(BlockCacheSharing::forgetIfIdle);
        IDLE_TASKS.add(ValueSharing::forgetIfIdle);
        AFTER_LOADING_TASKS.add(MemoryReturn::scheduleTableCleanup);
        AFTER_LOADING_TASKS.add(MergedClasses::forgetUnused);
        MemoryGovernor.install();
        // Last: the JVM's notification thread must never be the first to load a Silicium class (deadlock).
        preload(HeapAdvisor.class, GcWatcher.class);
        GcWatcher.install();
    }

    private static volatile boolean tableCleanupScheduled;

    private static void scheduleTableCleanup() {
        if (tableCleanupScheduled) {
            return;
        }
        tableCleanupScheduled = true;
        Background.scheduleRepeating(() -> {
            BlockCacheSharing.forgetIfIdle();
            ValueSharing.forgetIfIdle();
            TemplateSharing.forgetIfIdle();
            trimWhilePlaying();
        }, 2, TimeUnit.MINUTES);
    }

    private static void preload(Class<?>... classes) {
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        for (Class<?> type : classes) {
            try {
                lookup.ensureInitialized(type);
            } catch (IllegalAccessException e) {
                // Same module and public: cannot happen; the class literal has loaded it anyway
            }
        }
    }

    private static HeapTuning tuning() {
        HeapTuning t = tuning;
        if (t == null) {
            synchronized (MemoryReturn.class) {
                t = tuning;
                if (t == null) {
                    tuning = t = HeapTuning.inspect();
                }
            }
        }
        return t;
    }

    static long minHeapBytes() {
        return tuning().minHeapBytes;
    }

    public static List<String> jvmNotes() {
        HeapTuning t = tuning();
        List<String> notes = new ArrayList<>();
        notes.add("collector: " + t.collectorName);
        if (t.canShrinkHeap()) {
            notes.add(String.format(Locale.ROOT, "after loading the heap keeps at most %d%% free (JVM default %s)",
                    SiliciumConfig.get().maxFreeHeapPercent(), t.originalRatios()));
        }
        notes.addAll(t.notes());
        return notes;
    }

    public static boolean isLoading() {
        return loading;
    }

    public static void loadingStarted() {
        loading = true;
        FeatureManager.Status status = FeatureManager.peek(Feature.MEMORY_RETURN);
        if (status != null && status.enabled() && tuning != null) {
            Background.execute(() -> tuning().relax());
        }
    }

    public static void loadingFinished(String what) {
        loading = false;
        startedUp = true;
        long peak = GcWatcher.peakUsedAfterGc();
        long peakCommitted = GcWatcher.peakCommitted();
        if (loadPeakUsedAfterGc < 0) {
            loadPeakUsedAfterGc = peak;
            loadPeakCommitted = peakCommitted;
        }
        GcWatcher.resetPeaks();
        LOGGER.info("[Silicium] Peak heap use while {}: {} after a collection, {} committed", what,
                MemorySnapshot.mb(peak), MemorySnapshot.mb(peakCommitted));
        if (!adviceLogged) {
            adviceLogged = true;
            Background.execute(HeapAdvisor::logAdvice);
        }
        NestedJars.sweepLater(what);
        Background.execute(() -> runAll(AFTER_LOADING_TASKS, "After-loading task"));
        CacheRelease.start();
        Background.schedule(() -> collect(what, true), AFTER_LOADING_DELAY_SECONDS, TimeUnit.SECONDS);
        Background.schedule(MemoryReturn::retrimNative, NATIVE_RETRIM_DELAY_SECONDS, TimeUnit.SECONDS);
    }

    public static void onIdle(Runnable task) {
        IDLE_TASKS.add(task);
    }

    public static void afterLoading(Runnable task) {
        AFTER_LOADING_TASKS.add(task);
    }

    private static void runIdleTasks() {
        runAll(IDLE_TASKS, "Idle task");
    }

    private static void runAll(List<Runnable> tasks, String what) {
        for (Runnable task : tasks) {
            try {
                task.run();
            } catch (Throwable t) {
                LOGGER.warn("[Silicium] {} failed", what, t);
            }
        }
    }

    public static void released(String what) {
        if (loading) {
            return;
        }
        Background.schedule(() -> {
            if (!loading) {
                runIdleTasks();
                collect(what, false);
            }
        }, AFTER_LOADING_DELAY_SECONDS, TimeUnit.SECONDS);
    }

    public static void idle(String what) {
        if (loading) {
            return;
        }
        Background.execute(() -> {
            if (loading) {
                return;
            }
            runIdleTasks();
            MixinDataRelease.release();
            MemoryGovernor.idle();
            long releasedEntries = CacheRelease.release(what);
            if (System.nanoTime() - lastCollectNanos < IDLE_INTERVAL_NANOS) {
                return;
            }
            if (releasedEntries > 0 || worthCollecting()) {
                collect(what, false);
            } else {
                lastCollectNanos = System.nanoTime();
                retrimNative();
            }
        });
    }

    // The native allocators keep freed memory until they are told to give it back.
    public static void nativeFreed(long bytes, boolean last) {
        if (NATIVE_FREED.addAndGet(bytes) >= WORTH_A_TRIM && last) {
            NATIVE_FREED.set(0);
            Background.execute(MemoryReturn::trimWhilePlaying);
        }
    }

    private static void trimWhilePlaying() {
        if (loading || !FeatureManager.isEnabled(Feature.MEMORY_RETURN)) {
            return;
        }
        long start = System.nanoTime();
        List<String> trimmed = NativeTrim.trimRegistered();
        if (!trimmed.isEmpty()) {
            LOGGER.debug("[Silicium] Trimmed native allocators in {} ms: {}", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start),
                    String.join("; ", trimmed));
        }
    }

    private static boolean worthCollecting() {
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        long live = GcWatcher.lastUsedAfterGc();
        if (live < 0) {
            live = heap.getUsed();
        }
        HeapTuning t = tuning();
        long target = Math.max(t.minHeapBytes, live * 100 / (100 - MemoryGovernor.maxFreeHeapPercent()));
        long excess = heap.getCommitted() - target;
        return excess >= Math.max(WORTH_A_PAUSE, heap.getCommitted() / 8);
    }

    private static void collect(String reason, boolean afterLoading) {
        try {
            if (loading) {
                return;
            }
            CacheRelease.release(reason);
            MixinDataRelease.release();
            if (!FeatureManager.isEnabled(Feature.MEMORY_RETURN)) {
                return;
            }
            HeapTuning t = tuning();
            t.tighten(MemoryGovernor.maxFreeHeapPercent());
            MemoryUsage before = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
            long rssBefore = MemorySnapshot.take().residentBytes();
            long pauseMillis = -1;
            // Half a second in a large pack: not for a heap that is as small as -Xms lets it be. After loading the live data is measured as well.
            boolean canShrink = before.getCommitted() - t.minHeapBytes >= WORTH_A_PAUSE;
            if (t.canCollect() && t.collector != HeapTuning.Collector.RETURNS_BY_ITSELF && (afterLoading || canShrink)) {
                long start = System.nanoTime();
                System.gc();
                pauseMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            }
            lastCollectNanos = System.nanoTime();
            if (afterLoading && pauseMillis >= 0) {
                HeapAdvisor.loaded(ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed());
            }
            List<String> trimmed = NativeTrim.trimAll();
            Thread.sleep(1000L);
            MemoryUsage after = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
            long rssAfter = MemorySnapshot.take().residentBytes();
            long returned = Math.max(0, before.getCommitted() - after.getCommitted());
            RETURNED.addAndGet(returned);
            COLLECTIONS.incrementAndGet();
            String result = String.format(Locale.ROOT, "after %s: heap %d -> %d MB committed%s (%d MB in use), process %s -> %s%s%s",
                    reason, before.getCommitted() >> 20, after.getCommitted() >> 20,
                    after.getCommitted() <= t.minHeapBytes ? String.format(Locale.ROOT, ", not less because of -Xms%dM", t.minHeapBytes >> 20) : "",
                    after.getUsed() >> 20,
                    MemorySnapshot.mb(rssBefore), MemorySnapshot.mb(rssAfter),
                    pauseMillis >= 0 ? ", collection took " + pauseMillis + " ms" : "",
                    trimmed.isEmpty() ? "" : "; native: " + String.join("; ", trimmed));
            lastResult = result;
            if (afterLoading || returned > 0) {
                LOGGER.info("[Silicium] Returned memory to the OS {}", result);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Throwable t) {
            LOGGER.warn("[Silicium] Returning memory to the OS failed", t);
        }
    }

    private static void retrimNative() {
        if (loading || !FeatureManager.isEnabled(Feature.MEMORY_RETURN)) {
            return;
        }
        List<String> trimmed = NativeTrim.trimAll();
        if (!trimmed.isEmpty()) {
            LOGGER.debug("[Silicium] Trimmed native allocators: {}", String.join("; ", trimmed));
        }
    }

    public static List<String> statusLines() {
        List<String> lines = new ArrayList<>();
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        lines.add(String.format(Locale.ROOT, "Heap committed %d MB of %d MB max, %s in use after the last collection",
                heap.getCommitted() >> 20, heap.getMax() >> 20, MemorySnapshot.mb(GcWatcher.lastUsedAfterGc())));
        if (COLLECTIONS.get() > 0) {
            lines.add(String.format(Locale.ROOT, "Returned %d MB to the OS in %d collections; last %s",
                    RETURNED.get() >> 20, COLLECTIONS.get(), lastResult));
        }
        if (loadPeakUsedAfterGc >= 0) {
            lines.add("Peak while loading: " + MemorySnapshot.mb(loadPeakUsedAfterGc) + " after a collection, "
                    + MemorySnapshot.mb(loadPeakCommitted) + " committed");
        }
        return lines;
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("transformLookupEntriesRemoved", TransformStoreCleanup.removed());
        result.put("auditTrailActivitiesShared", TransformStoreCleanup.auditShared());
        result.put("scanDataReReleases", ScanDataRelease.reReleases());
        result.put("loadPeakUsedAfterGc", loadPeakUsedAfterGc);
        result.put("loadPeakCommitted", loadPeakCommitted);
        result.put("peakUsedAfterGcSinceLoad", GcWatcher.peakUsedAfterGc());
        result.put("memoryReturnCollections", COLLECTIONS.get());
        result.put("memoryReturnedBytes", RETURNED.get());
    }
}
