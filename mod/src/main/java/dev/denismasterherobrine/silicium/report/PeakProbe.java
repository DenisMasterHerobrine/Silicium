package dev.denismasterherobrine.silicium.report;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import dev.denismasterherobrine.silicium.platform.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class PeakProbe {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    public static final boolean ENABLED = Boolean.getBoolean("silicium.benchmark") && Boolean.getBoolean("silicium.benchmark.peakProbe");
    private static final Set<String> DUMP_AT = Set.copyOf(List.of(System.getProperty("silicium.benchmark.heapdumpAt", "").split(",")));
    private static final Map<String, Long> LIVE = new LinkedHashMap<>();

    private PeakProbe() {
    }

    public static void milestone(String name) {
        if (!ENABLED) {
            return;
        }
        String key;
        synchronized (LIVE) {
            key = name;
            for (int n = 2; LIVE.containsKey(key); n++) {
                key = name + "#" + n;
            }
            LIVE.put(key, -1L);
        }
        long started = System.nanoTime();
        System.gc();
        long live = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
        synchronized (LIVE) {
            LIVE.put(key, live);
        }
        LOGGER.info("[Silicium] Peak probe: {} MB live at {} (collection took {} ms, thread {})", live >> 20, key,
                (System.nanoTime() - started) / 1_000_000, Thread.currentThread().getName());
        if (DUMP_AT.contains(name) || DUMP_AT.contains(key)) {
            dump(key);
        }
    }

    public static long peak() {
        synchronized (LIVE) {
            return LIVE.values().stream().mapToLong(Long::longValue).max().orElse(-1);
        }
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        if (!ENABLED) {
            return;
        }
        synchronized (LIVE) {
            LIVE.forEach((key, live) -> result.put("live." + key, live));
        }
        result.put("loadLivePeak", peak());
    }

    private static void dump(String key) {
        try {
            Path dump = Platform.gameDir().resolve("silicium-heap-at-" + key.replace('#', '_') + ".hprof");
            Files.deleteIfExists(dump);
            ManagementFactory.getPlatformMXBean(com.sun.management.HotSpotDiagnosticMXBean.class).dumpHeap(dump.toString(), true);
            LOGGER.info("[Silicium] Peak probe: heap dump written to {}", dump);
        } catch (Exception e) {
            LOGGER.warn("[Silicium] Peak probe: heap dump at {} failed", key, e);
        }
    }
}
