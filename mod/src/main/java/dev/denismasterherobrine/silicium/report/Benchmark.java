package dev.denismasterherobrine.silicium.report;

import dev.denismasterherobrine.silicium.modules.CompatModules;
import dev.denismasterherobrine.silicium.cache.CacheRelease;
import dev.denismasterherobrine.silicium.config.SiliciumConfig;
import dev.denismasterherobrine.silicium.core.CoremodBridge;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.SiliciumBootstrap;
import dev.denismasterherobrine.silicium.ingredient.IngredientRelease;
import dev.denismasterherobrine.silicium.jvm.JarChecksums;
import dev.denismasterherobrine.silicium.jvm.MemoryGovernor;
import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
import dev.denismasterherobrine.silicium.nested.NestedJars;
import dev.denismasterherobrine.silicium.lambda.LazyLambdas;
import dev.denismasterherobrine.silicium.share.ValueSharing;
import dev.denismasterherobrine.silicium.structure.StructureUpgradeCache;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import javax.management.ObjectName;
import dev.denismasterherobrine.silicium.platform.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Benchmark {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");

    public static final boolean ENABLED = Boolean.getBoolean("silicium.benchmark");
    public static final boolean EXIT = Boolean.getBoolean("silicium.benchmark.exit");
    public static final boolean SELFTEST = Boolean.getBoolean("silicium.benchmark.selftest");
    public static final boolean PLAY = Boolean.getBoolean("silicium.benchmark.play");
    public static final boolean RELOAD = !"false".equals(System.getProperty("silicium.benchmark.reload"));
    private static final int SETTLE_SECONDS = Integer.getInteger("silicium.benchmark.settleSeconds", 45);
    public static final boolean JFR = ENABLED && Boolean.getBoolean("silicium.benchmark.jfr");
    private static volatile jdk.jfr.Recording loadRecording;
    private static volatile double loadAllocationRate = -1;

    private static volatile boolean started;
    private static volatile long LOADED_AT_MILLIS;

    private Benchmark() {
    }

    public static void markLoaded() {
        if (LOADED_AT_MILLIS == 0) {
            LOADED_AT_MILLIS = System.currentTimeMillis();
            jdk.jfr.Recording recording = loadRecording;
            if (recording != null) {
                loadRecording = null;
                try {
                    loadAllocationRate = AllocationReport.stop(recording, label("load", side())).megabytesPerSecond();
                } catch (Throwable t) {
                    LOGGER.warn("[Silicium] Benchmark: allocation profile of loading failed", t);
                }
            }
        }
    }

    public static void startLoadRecording() {
        if (JFR && loadRecording == null && LOADED_AT_MILLIS == 0) {
            try {
                loadRecording = AllocationReport.start();
            } catch (Throwable t) {
                LOGGER.warn("[Silicium] Benchmark: could not start Flight Recorder", t);
            }
        }
    }

    private static String side() {
        return Platform.client() ? "client" : "server";
    }

    public static String label(String phase, String side) {
        String base = System.getProperty("silicium.benchmark.label", SiliciumConfig.get().disableAll() ? "baseline" : "silicium");
        return (phase.isEmpty() ? base : base + "-" + phase) + "-" + side;
    }

    public static int settleSeconds() {
        return SETTLE_SECONDS;
    }

    public static void start(String side, Consumer<Map<String, Object>> extra, Runnable finish) {
        if (!ENABLED || started) {
            return;
        }
        started = true;
        markLoaded();
        Thread thread = new Thread(() -> {
            try {
                LOGGER.info("[Silicium] Benchmark: game loaded, measuring in {} s", SETTLE_SECONDS);
                Thread.sleep(SETTLE_SECONDS * 1000L);
                measure("", side, extra);
            } catch (Throwable t) {
                LOGGER.error("[Silicium] Benchmark failed", t);
            }
            finish.run();
        }, "Silicium Benchmark");
        thread.setDaemon(true);
        thread.start();
    }

    public static void measure(String phase, String side, Consumer<Map<String, Object>> extra) throws IOException {
        measure(phase, side, extra, Map.of());
    }

    public static void measure(String phase, String side, Consumer<Map<String, Object>> extra, Map<String, Object> before) throws IOException {
        String base = System.getProperty("silicium.benchmark.label", SiliciumConfig.get().disableAll() ? "baseline" : "silicium");
        String label = phase.isEmpty() ? base : base + "-" + phase;
        MemorySnapshot memory = MemorySnapshot.afterGc();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("label", label);
        result.put("phase", phase.isEmpty() ? "title" : phase);
        result.put("side", side);
        result.put("time", LocalDateTime.now().toString());
        result.put("loadSeconds", LOADED_AT_MILLIS > 0
                ? (LOADED_AT_MILLIS - ManagementFactory.getRuntimeMXBean().getStartTime()) / 1000.0 : -1);
        result.put("heapUsed", memory.heapUsed());
        result.put("heapCommitted", memory.heapCommitted());
        result.put("metaspaceUsed", memory.metaspaceUsed());
        result.put("nonHeapUsed", memory.nonHeapUsed());
        result.put("directBytes", memory.directBytes());
        for (java.lang.management.BufferPoolMXBean pool : ManagementFactory.getPlatformMXBeans(java.lang.management.BufferPoolMXBean.class)) {
            result.put("bufferPool." + pool.getName().replace(' ', '_'), Math.max(0, pool.getMemoryUsed()));
        }
        result.put("residentBytes", memory.residentBytes());
        result.put("classesLoaded", ManagementFactory.getClassLoadingMXBean().getLoadedClassCount());
        for (Feature feature : Feature.values()) {
            result.put("feature." + feature.id(), FeatureManager.status(feature).source().name());
        }
        SiliciumBootstrap.addBenchmarkFigures(result);
        CoremodBridge.addBenchmarkFigures(result);
        MemoryReturn.addBenchmarkFigures(result);
        MemoryGovernor.addBenchmarkFigures(result);
        CacheRelease.addBenchmarkFigures(result);
        JarChecksums.addBenchmarkFigures(result);
        NestedJars.addBenchmarkFigures(result);
        IngredientRelease.addBenchmarkFigures(result);
        StructureUpgradeCache.addBenchmarkFigures(result);
        ValueSharing.addBenchmarkFigures(result);
        LazyLambdas.addBenchmarkFigures(result);
        //? if lambdas {
        /*dev.denismasterherobrine.silicium.lambda.LambdaPatching.addBenchmarkFigures(result);
        *///?}
        CompatModules.addFigures(result);
        PeakProbe.addBenchmarkFigures(result);
        Probes.addNativeMemoryFigures(result);
        Probes.addDataFixerFigures(result);
        if (loadAllocationRate >= 0) {
            result.put("loadAllocMBps", loadAllocationRate);
        }
        result.putAll(before);
        extra.accept(result);

        Path dir = Platform.gameDir();
        Files.writeString(dir.resolve("silicium-benchmark.jsonl"), toJson(result) + System.lineSeparator(), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        Files.writeString(dir.resolve("silicium-histogram-" + label + "-" + side + ".txt"), classHistogram(), StandardCharsets.UTF_8);
        String dumpPhase = System.getProperty("silicium.benchmark.heapdumpPhase", "");
        if (Boolean.getBoolean("silicium.benchmark.heapdump") && (dumpPhase.isEmpty() || dumpPhase.equals(phase.isEmpty() ? "title" : phase))) {
            Path dump = dir.resolve("silicium-heap-" + label + "-" + side + ".hprof");
            Files.deleteIfExists(dump);
            ManagementFactory.getPlatformMXBean(com.sun.management.HotSpotDiagnosticMXBean.class).dumpHeap(dump.toString(), true);
            LOGGER.info("[Silicium] Heap dump written to {}", dump);
        }
        LOGGER.info("[Silicium] Benchmark [{}]: heap {} after GC, metaspace {}, process {}", label,
                MemorySnapshot.mb(memory.heapUsed()), MemorySnapshot.mb(memory.metaspaceUsed()), MemorySnapshot.mb(memory.residentBytes()));
    }

    private static String classHistogram() {
        try {
            Object text = ManagementFactory.getPlatformMBeanServer().invoke(
                    new ObjectName("com.sun.management:type=DiagnosticCommand"), "gcClassHistogram",
                    new Object[] {new String[0]}, new String[] {String[].class.getName()});
            return String.valueOf(text);
        } catch (Exception e) {
            return "class histogram unavailable: " + e;
        }
    }

    private static String toJson(Map<String, Object> map) {
        StringBuilder out = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if (!first) {
                out.append(',');
            }
            first = false;
            out.append('"').append(escape(entry.getKey())).append("\":");
            Object value = entry.getValue();
            if (value instanceof Number || value instanceof Boolean) {
                out.append(value);
            } else {
                out.append('"').append(escape(String.valueOf(value))).append('"');
            }
        }
        return out.append('}').toString();
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
