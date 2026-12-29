package dev.denismasterherobrine.silicium.analysis;

import dev.denismasterherobrine.silicium.platform.LoadedMod;
import dev.denismasterherobrine.silicium.platform.Platform;
import dev.denismasterherobrine.silicium.core.JarStamp;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class ModJarScanner {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");

    private static final List<String> SKIPPED_MOD_IDS = List.of("minecraft", "neoforge", "forge", "java", "fabricloader", "silicium");

    record Result(List<ModFileReport> reports, int scannedFiles, int cachedFiles, long millis) {
    }

    private record Target(String key, LoadedMod mod) {
    }

    private ModJarScanner() {
    }

    static Result scanAll(Path cacheFile, boolean useCache) {
        long start = System.nanoTime();
        List<Target> targets = collectTargets();
        Map<String, ModFileReport> cache = useCache ? ScanCache.read(cacheFile) : Map.of();

        List<ModFileReport> reports = new ArrayList<>(targets.size());
        List<Target> toScan = new ArrayList<>();
        for (Target target : targets) {
            ModFileReport cached = target.key() != null ? cache.get(target.key()) : null;
            if (cached != null) {
                reports.add(cached);
            } else {
                toScan.add(target);
            }
        }
        int cachedFiles = reports.size();

        if (!toScan.isEmpty()) {
            int threads = Math.max(1, Math.min(Runtime.getRuntime().availableProcessors() - 1, 6));
            AtomicInteger threadId = new AtomicInteger();
            ExecutorService pool = Executors.newFixedThreadPool(threads, r -> {
                Thread thread = new Thread(r, "Silicium Analysis #" + threadId.incrementAndGet());
                thread.setDaemon(true);
                thread.setPriority(Thread.MIN_PRIORITY + 1);
                return thread;
            });
            try {
                List<Future<ModFileReport>> futures = new ArrayList<>();
                for (Target target : toScan) {
                    futures.add(pool.submit(() -> scan(target)));
                }
                for (int i = 0; i < futures.size(); i++) {
                    ModFileReport report = null;
                    try {
                        report = futures.get(i).get();
                    } catch (Exception e) {
                        LOGGER.warn("[Silicium] Scanning {} failed, trying again", toScan.get(i).mod().fileName(), e);
                    }
                    if (report == null || report.error() != null) {
                        // An Error is not caught: without a report the features would be decided as if the mod were not there.
                        report = scan(toScan.get(i));
                    }
                    if (report.error() != null) {
                        LOGGER.warn("[Silicium] {} could not be analyzed completely: {}", report.fileName(), report.error());
                    }
                    reports.add(report);
                }
            } finally {
                pool.shutdownNow();
            }
            if (useCache) {
                try {
                    ScanCache.write(cacheFile, reports);
                } catch (IOException e) {
                    LOGGER.warn("[Silicium] Could not write analysis cache {}", cacheFile, e);
                }
            }
        }
        long millis = (System.nanoTime() - start) / 1_000_000L;
        return new Result(reports, toScan.size(), cachedFiles, millis);
    }

    private static List<Target> collectTargets() {
        List<Target> targets = new ArrayList<>();
        for (LoadedMod mod : Platform.mods()) {
            if (mod.ids().stream().noneMatch(SKIPPED_MOD_IDS::contains)) {
                targets.add(new Target(cacheKey(mod.file()), mod));
            }
        }
        return targets;
    }

    private static String cacheKey(Path path) {
        try {
            if (path == null || !Files.isRegularFile(path)) {
                return null;
            }
            if (path.getFileSystem() != FileSystems.getDefault()) {
                Path name = path.getFileName();
                String stamp = JarStamp.nested(path);
                return name == null || stamp == null ? null : "jij:" + name + "|" + stamp;
            }
            return path.toAbsolutePath() + "|" + JarStamp.of(path);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static ModFileReport scan(Target target) {
        LoadedMod mod = target.mod();
        String modId = mod.ids().isEmpty() ? "?" : mod.ids().get(0);
        Map<String, ScanHit> hits = new ConcurrentHashMap<>();
        List<MixinDecl> mixins = new ArrayList<>();
        int[] classes = new int[1];
        String[] unreadable = new String[1];
        try {
            ClassSink sink = (name, bytes) -> {
                classes[0]++;
                ClassFileScanner.Result result;
                try {
                    result = ClassFileScanner.scan(bytes, modId);
                } catch (RuntimeException e) {
                    // The other classes of the mod still count
                    unreadable[0] = name + ": " + e;
                    return;
                }
                if (result != null) {
                    for (ScanHit hit : result.hits()) {
                        hits.putIfAbsent(hit.probeId() + '|' + hit.className() + '|' + hit.kind(), hit);
                    }
                    if (result.mixin() != null) {
                        mixins.add(result.mixin());
                    }
                }
            };
            mod.visit((name, content) -> {
                if (isScannedClass(name)) {
                    sink.accept(name, content.read());
                }
            });
            return new ModFileReport(target.key(), mod.fileName(), mod.ids(), classes[0],
                    new ArrayList<>(hits.values()), mixins, unreadable[0]);
        } catch (IOException | RuntimeException e) {
            return new ModFileReport(null, mod.fileName(), mod.ids(), classes[0],
                    new ArrayList<>(hits.values()), mixins, e.toString());
        }
    }

    @FunctionalInterface
    private interface ClassSink {
        void accept(String name, byte[] bytes);
    }

    private static boolean isScannedClass(String name) {
        return name.endsWith(".class") && !name.startsWith("META-INF/") && !name.endsWith("module-info.class");
    }
}
