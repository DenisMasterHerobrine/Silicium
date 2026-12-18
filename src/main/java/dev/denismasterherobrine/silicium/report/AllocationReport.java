package dev.denismasterherobrine.silicium.report;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import jdk.jfr.Recording;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordingFile;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.language.IModFileInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AllocationReport {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int TOP_MODS = 25;
    private static final int TOP_SITES = 40;
    private static final int TOP_THREADS = 15;
    private static final int JDK_FRAMES = 6;

    private AllocationReport() {
    }

    public static Recording start() {
        Recording recording = new Recording();
        recording.enable("jdk.ObjectAllocationSample").with("throttle", "10000/s").withStackTrace();
        recording.setToDisk(true);
        recording.setName("Silicium allocation profile");
        recording.start();
        return recording;
    }

    public record Summary(Path file, double megabytesPerSecond, List<String> topLines) {
    }

    public static Summary stop(Recording recording, String name) throws IOException {
        recording.stop();
        Path dir = FMLPaths.GAMEDIR.get();
        boolean keep = Boolean.getBoolean("silicium.benchmark.keepJfr");
        Path jfr = keep ? dir.resolve("silicium-alloc-" + name + ".jfr") : Files.createTempFile("silicium-alloc", ".jfr");
        try {
            if (keep) {
                Files.deleteIfExists(jfr);
            }
            recording.dump(jfr);
            Instant start = recording.getStartTime();
            Instant end = recording.getStopTime();
            double seconds = Math.max(0.001, Duration.between(start, end).toMillis() / 1000.0);
            return analyze(jfr, seconds, name, dir.resolve("silicium-alloc-" + name + ".txt"));
        } finally {
            recording.close();
            if (!keep) {
                Files.deleteIfExists(jfr);
            }
        }
    }

    private static Summary analyze(Path jfr, double seconds, String name, Path out) throws IOException {
        Map<Long, Long> earliest = new HashMap<>();
        forEachSample(jfr, event -> earliest.merge(threadId(event), nanos(event), Math::min));
        Tally tally = new Tally(new ModIndex(), earliest);
        forEachSample(jfr, tally::add);

        double perSecond = tally.total / 1048576.0 / seconds;
        long total = Math.max(1, tally.total);
        List<String> lines = new ArrayList<>();
        lines.add(String.format(Locale.ROOT, "Allocation profile %s: %.0f s, %.1f MB allocated (%.1f MB/s), %d samples",
                name, seconds, tally.total / 1048576.0, perSecond, tally.samples));
        lines.add(String.format(Locale.ROOT, "(left out: the first sample of each of %d threads, %.1f MB, which stands for allocations before the recording)",
                tally.leftOutThreads, tally.leftOut / 1048576.0));
        lines.add("");
        lines.add("By mod (whose code caused the allocation):");
        tally.byMod.entrySet().stream().sorted(Map.Entry.comparingByValue(Comparator.comparingLong((long[] a) -> -a[0]))).limit(TOP_MODS)
                .forEach(e -> lines.add(String.format(Locale.ROOT, "  %-32s %8.2f MB/s  %5.1f%%", e.getKey(),
                        e.getValue()[0] / 1048576.0 / seconds, e.getValue()[0] * 100.0 / total)));
        lines.add("");
        lines.add("By thread (digits replaced by #):");
        tally.byThread.entrySet().stream().sorted(Map.Entry.comparingByValue(Comparator.comparingLong((long[] a) -> -a[0]))).limit(TOP_THREADS)
                .forEach(e -> lines.add(String.format(Locale.ROOT, "  %-40s %8.2f MB/s  %5.1f%%", e.getKey(),
                        e.getValue()[0] / 1048576.0 / seconds, e.getValue()[0] * 100.0 / total)));
        lines.add("");
        lines.add("By allocation site [object class] (top causes):");
        tally.bySite.values().stream().sorted(Comparator.comparingLong((Site s) -> -s.bytes)).limit(TOP_SITES)
                .forEach(s -> lines.add(String.format(Locale.ROOT, "  %8.2f MB/s  %s  (%s; %d samples)", s.bytes / 1048576.0 / seconds, s.name,
                        s.topCauses(), s.samples)));
        Files.write(out, lines, StandardCharsets.UTF_8);
        LOGGER.info("[Silicium] Allocation profile written to {} ({} MB/s)", out, String.format(Locale.ROOT, "%.1f", perSecond));
        return new Summary(out, perSecond, lines.subList(0, Math.min(lines.size(), 8)));
    }

    private static void forEachSample(Path jfr, Consumer<RecordedEvent> action) throws IOException {
        try (RecordingFile file = new RecordingFile(jfr)) {
            while (file.hasMoreEvents()) {
                RecordedEvent event = file.readEvent();
                if ("jdk.ObjectAllocationSample".equals(event.getEventType().getName())) {
                    action.accept(event);
                }
            }
        }
    }

    private static long threadId(RecordedEvent event) {
        return event.getThread() != null ? event.getThread().getId() : -1L;
    }

    private static long nanos(RecordedEvent event) {
        Instant time = event.getStartTime();
        return time.getEpochSecond() * 1_000_000_000L + time.getNano();
    }

    private static final class Tally {
        final ModIndex mods;
        final Map<String, long[]> byMod = new HashMap<>();
        final Map<String, Site> bySite = new HashMap<>();
        final Map<String, long[]> byThread = new HashMap<>();
        final Map<Long, Long> earliest;
        long leftOut;
        int leftOutThreads;
        long total;
        long samples;

        Tally(ModIndex mods, Map<Long, Long> earliest) {
            this.mods = mods;
            this.earliest = earliest;
        }

        void add(RecordedEvent event) {
            long weight = event.getLong("weight");
            Long first = earliest.get(threadId(event));
            if (first != null && first == nanos(event)) {
                earliest.remove(threadId(event));
                leftOut += weight;
                leftOutThreads++;
                return;
            }
            total += weight;
            samples++;
            String objectClass = event.getClass("objectClass") != null ? event.getClass("objectClass").getName() : "?";
            List<RecordedFrame> frames = event.getStackTrace() != null ? event.getStackTrace().getFrames() : List.of();
            String site = null;
            String allocator = "jdk";
            String cause = null;
            String via = null;
            String causeFrame = null;
            for (RecordedFrame frame : frames) {
                if (frame.getMethod() == null) {
                    continue;
                }
                String type = frame.getMethod().getType().getName();
                if (isJdk(type)) {
                    continue;
                }
                String owner = mods.owner(type);
                boolean allocating = site == null;
                if (allocating) {
                    site = type + "." + frame.getMethod().getName() + ":" + frame.getLineNumber();
                    allocator = owner;
                } else if (via == null && !owner.equals(allocator)) {
                    via = type.substring(type.lastIndexOf('.') + 1) + "." + frame.getMethod().getName();
                }
                if (!owner.equals("minecraft") && !owner.equals("neoforge") && !owner.startsWith("library:")) {
                    cause = owner;
                    causeFrame = allocating ? null : frameName(frame);
                    break;
                }
            }
            String thread = event.getThread() != null && event.getThread().getJavaName() != null
                    ? event.getThread().getJavaName().replaceAll("\\d+", "#") : "?";
            String detail = cause != null ? (causeFrame != null ? cause + " at " + causeFrame : cause) : via != null ? allocator + " via " + via
                    : site != null ? allocator : "thread " + thread;
            if (cause == null) {
                cause = allocator;
            }
            if (site == null) {
                site = jdkOnly(event, frames);
            }
            byMod.computeIfAbsent(cause, k -> new long[1])[0] += weight;
            byThread.computeIfAbsent(thread, k -> new long[1])[0] += weight;
            bySite.computeIfAbsent(site + " [" + objectClass + "]", Site::new).add(weight, detail);
        }

        private static String jdkOnly(RecordedEvent event, List<RecordedFrame> frames) {
            StringBuilder out = new StringBuilder("(JDK only)");
            int shown = 0;
            for (RecordedFrame frame : frames) {
                if (frame.getMethod() != null && shown++ < JDK_FRAMES) {
                    out.append(shown == 1 ? " " : " < ").append(frameName(frame));
                }
            }
            if (frames.size() > JDK_FRAMES && frames.get(frames.size() - 1).getMethod() != null) {
                out.append(" ... ").append(frameName(frames.get(frames.size() - 1)));
            }
            if (event.getStackTrace() != null && event.getStackTrace().isTruncated()) {
                out.append(" (stack truncated)");
            }
            return out.toString();
        }

        private static String frameName(RecordedFrame frame) {
            String type = frame.getMethod().getType().getName();
            return type.substring(type.lastIndexOf('.') + 1) + "." + frame.getMethod().getName() + ":" + frame.getLineNumber();
        }
    }

    private static boolean isJdk(String type) {
        return type.startsWith("java.") || type.startsWith("jdk.") || type.startsWith("sun.") || type.startsWith("com.sun.");
    }

    private static final class Site {
        final String name;
        long bytes;
        long samples;
        final Map<String, Long> causes = new HashMap<>();

        Site(String name) {
            this.name = name;
        }

        void add(long weight, String cause) {
            bytes += weight;
            samples++;
            causes.merge(cause, weight, Long::sum);
        }

        String topCauses() {
            StringBuilder out = new StringBuilder();
            causes.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(3).forEach(e -> {
                if (!out.isEmpty()) {
                    out.append(", ");
                }
                out.append(e.getKey()).append(' ').append(Math.round(e.getValue() * 100.0 / Math.max(1, bytes))).append('%');
            });
            return out.toString();
        }
    }

    private static final class ModIndex {
        private final Map<String, String> byPackage = new HashMap<>();
        private final Map<String, String> byClass = new HashMap<>();

        ModIndex() {
            try {
                for (IModFileInfo file : ModList.get().getModFiles()) {
                    if (file.getMods().isEmpty()) {
                        continue;
                    }
                    String id = file.getMods().get(0).getModId();
                    for (String pkg : file.getFile().getSecureJar().moduleDataProvider().descriptor().packages()) {
                        byPackage.putIfAbsent(pkg, id);
                    }
                }
            } catch (Throwable t) {
                LOGGER.debug("[Silicium] Allocation profile: mod index incomplete", t);
            }
        }

        String owner(String className) {
            return byClass.computeIfAbsent(className, this::lookup);
        }

        private String lookup(String className) {
            int dot = className.lastIndexOf('.');
            String pkg = dot > 0 ? className.substring(0, dot) : "";
            String mod = byPackage.get(pkg);
            if (mod != null) {
                return mod;
            }
            if (className.startsWith("net.minecraft.") || className.startsWith("com.mojang.blaze3d.")) {
                return "minecraft";
            }
            if (className.startsWith("net.neoforged.")) {
                return "neoforge";
            }
            String[] parts = pkg.split("\\.");
            return "library:" + (parts.length >= 2 ? parts[0] + "." + parts[1] : pkg);
        }
    }
}
