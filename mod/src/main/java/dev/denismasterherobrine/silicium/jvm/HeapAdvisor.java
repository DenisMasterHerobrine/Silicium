package dev.denismasterherobrine.silicium.jvm;

import com.sun.management.HotSpotDiagnosticMXBean;
import dev.denismasterherobrine.silicium.config.SiliciumConfig;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import dev.denismasterherobrine.silicium.platform.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class HeapAdvisor {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String FILE = "memory-profile.properties";
    private static final long LIVE_WINDOW_NANOS = TimeUnit.SECONDS.toNanos(30);
    private static final long MB = 1L << 20;

    private static volatile long loadPeak;
    private static volatile long afterLoad;
    private static volatile long inWorld;
    private static volatile Properties saved;
    private static volatile String key;

    private HeapAdvisor() {
    }

    private static boolean recording() {
        return !SiliciumConfig.get().disableAll();
    }

    static void loadingCollection() {
        long live = GcWatcher.liveEstimate(LIVE_WINDOW_NANOS);
        if (live > loadPeak) {
            loadPeak = live;
        }
    }

    static void loaded(long liveBytes) {
        if (recording()) {
            afterLoad = Math.max(afterLoad, liveBytes);
            save();
        }
    }

    public static void inWorld() {
        long live = GcWatcher.liveEstimate(LIVE_WINDOW_NANOS);
        if (live > inWorld && recording()) {
            inWorld = live;
            save();
        }
    }

    public static void logAdvice() {
        for (String line : advice()) {
            LOGGER.info("[Silicium] Memory advice: {}", line);
        }
    }

    public static List<String> advice() {
        List<String> lines = new ArrayList<>();
        long max = Runtime.getRuntime().maxMemory();
        long total = physicalMemory();
        Properties profile = profile();
        long peak = Math.max(loadPeak, parse(profile, "loadPeak"));
        long world = Math.max(inWorld, parse(profile, "inWorld"));
        long loaded = Math.max(afterLoad, parse(profile, "afterLoad"));
        boolean complete = world > 0 && loaded > 0;
        // Without a world only a lower limit
        long needed = roundUp(Math.max(peak * 5 / 4, Math.max(world, loaded) * 3 / 2), 256 * MB);
        if (complete) {
            lines.add(String.format(Locale.ROOT, "this modpack used about %d MB while loading, %d MB after loading and %d MB in a world; "
                    + "a heap of about %d MB fits it (-Xmx is %d MB)", peak / MB, loaded / MB, world / MB, needed / MB, max / MB));
        } else {
            lines.add("this modpack was not measured in a world yet; the heap size it needs follows on the start after that");
        }
        if (max < needed) {
            lines.add(String.format(Locale.ROOT, "-Xmx%dM is tight for this modpack: expect long pauses or running out of memory; "
                    + "-Xmx%dM or more is safer", max / MB, needed / MB));
        } else if (complete && total > 0 && max > needed + 2048 * MB && max > total / 2) {
            lines.add(String.format(Locale.ROOT, "-Xmx%dM is much more than this modpack needs on a computer with %d MB of RAM: "
                    + "a smaller heap such as -Xmx%dM leaves memory for the system and the graphics driver", max / MB, total / MB,
                    needed / MB));
        }
        if (total > 0 && max > total * 3 / 4) {
            lines.add(String.format(Locale.ROOT, "-Xmx (%d MB) is more than three quarters of this computer's memory (%d MB): "
                    + "the system may start swapping", max / MB, total / MB));
        }
        lines.addAll(minimumAdvice(MemoryReturn.minHeapBytes(), Math.max(loaded, world)));
        lines.addAll(flagAdvice());
        lines.addAll(modAdvice());
        return lines;
    }

    // The heap never gets smaller than -Xms, whatever is free in it.
    private static List<String> minimumAdvice(long minHeap, long used) {
        long kept = used * 100 / (100 - MemoryGovernor.maxFreeHeapPercent());
        if (used <= 0 || minHeap <= kept + 256 * MB) {
            return List.of();
        }
        return List.of(String.format(Locale.ROOT, "-Xms%dM keeps %d MB of RAM for the heap even while this modpack uses only %d MB of it: with -Xms512M "
                + "Silicium can give about %d MB back to the system once the game has loaded", minHeap / MB, minHeap / MB, used / MB, (minHeap - kept) / MB));
    }

    private static List<String> modAdvice() {
        List<String> lines = new ArrayList<>();
        try {
            if (Platform.modLoaded("spark")) {
                Path config = Platform.configDir().resolve("spark").resolve("config.json");
                String text = Files.exists(config) ? Files.readString(config, StandardCharsets.UTF_8) : "";
                if (!text.replaceAll("\\s", "").contains("\"backgroundProfiler\":false")) {
                    lines.add("spark's background profiler keeps tens of MB of samples (about 60 MB in a 280-mod pack); "
                            + "set \"backgroundProfiler\": false in config/spark/config.json if you do not use it");
                }
            }
            String ringBuffer = System.getProperty("log4j2.asyncLoggerRingBufferSize");
            if (ringBuffer != null && ringBuffer.trim().matches("\\d+") && Long.parseLong(ringBuffer.trim()) > 65536) {
                lines.add(String.format(Locale.ROOT, "the asynchronous logger keeps %s log events in memory (about %d MB); "
                                + "a size like 32768 (ringBufferSize in config/asynclogger.toml, if Async Logger sets it) needs a few MB",
                        ringBuffer.trim(), Long.parseLong(ringBuffer.trim()) * 160 / MB));
            }
        } catch (IOException | RuntimeException e) {
            // No advice without the mod list or the config
        }
        return lines;
    }

    private static List<String> flagAdvice() {
        List<String> lines = new ArrayList<>();
        try {
            HotSpotDiagnosticMXBean bean = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
            if (Boolean.parseBoolean(bean.getVMOption("UseG1GC").getValue())
                    && !Boolean.parseBoolean(bean.getVMOption("UseStringDeduplication").getValue())) {
                lines.add("-XX:+UseStringDeduplication lets the collector share the text of equal strings (large modpacks have millions)");
            }
            if (Runtime.version().feature() >= 25 && !Boolean.parseBoolean(bean.getVMOption("UseCompactObjectHeaders").getValue())) {
                lines.add("-XX:+UseCompactObjectHeaders (Java 25) makes every object 4 bytes smaller, often 10-20% of the heap");
            }
        } catch (RuntimeException e) {
            // A flag this JVM does not have: no advice about it
        }
        return lines;
    }

    private static long physicalMemory() {
        try {
            if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
                return os.getTotalMemorySize();
            }
        } catch (Throwable ignored) {
            // Unknown
        }
        return -1;
    }

    private static long roundUp(long value, long step) {
        return (value + step - 1) / step * step;
    }

    private static long parse(Properties profile, String name) {
        try {
            return Long.parseLong(profile.getProperty(key() + "." + name, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static long savedLoadPeak() {
        return parse(profile(), "loadPeak");
    }

    private static String key() {
        String k = key;
        if (k == null) {
            StringBuilder mods = new StringBuilder();
            try (Stream<Path> files = Files.list(Platform.modsDir())) {
                files.filter(file -> file.getFileName().toString().endsWith(".jar")).sorted().forEach(file -> {
                    mods.append(file.getFileName()).append(':');
                    try {
                        mods.append(Files.size(file));
                    } catch (IOException e) {
                        mods.append('?');
                    }
                    mods.append(';');
                });
            } catch (IOException | RuntimeException e) {
                mods.append("unknown");
            }
            key = k = Integer.toHexString(mods.toString().hashCode());
        }
        return k;
    }

    private static synchronized Properties profile() {
        Properties p = saved;
        if (p == null) {
            p = new Properties();
            Path file = SiliciumConfig.cacheFile(FILE);
            if (Files.isRegularFile(file)) {
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    p.load(reader);
                } catch (IOException | IllegalArgumentException e) {
                    LOGGER.debug("[Silicium] Could not read {}", file, e);
                }
            }
            saved = p;
        }
        return p;
    }

    private static synchronized void save() {
        Properties p = profile();
        String k = key();
        p.setProperty(k + ".loadPeak", String.valueOf(Math.max(loadPeak, parse(p, "loadPeak"))));
        p.setProperty(k + ".afterLoad", String.valueOf(Math.max(afterLoad, parse(p, "afterLoad"))));
        p.setProperty(k + ".inWorld", String.valueOf(Math.max(inWorld, parse(p, "inWorld"))));
        Path file = SiliciumConfig.cacheFile(FILE);
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                p.store(writer, "Silicium: heap use per modpack (for the advice in the log); safe to delete");
            }
        } catch (IOException e) {
            LOGGER.debug("[Silicium] Could not write {}", file, e);
        }
    }
}
