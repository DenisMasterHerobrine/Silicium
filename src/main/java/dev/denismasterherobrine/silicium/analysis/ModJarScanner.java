package dev.denismasterherobrine.silicium.analysis;

import dev.denismasterherobrine.silicium.core.JarStamp;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.moddiscovery.ModFile;
import net.neoforged.fml.loading.moddiscovery.ModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class ModJarScanner {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");

    private static final List<String> SKIPPED_MOD_IDS = List.of("minecraft", "neoforge", "silicium");

    record Result(List<ModFileReport> reports, int scannedFiles, int cachedFiles, long millis) {
    }

    private record Target(String key, String fileName, List<String> modIds, Path filePath, Path rootPath) {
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
                for (Future<ModFileReport> future : futures) {
                    try {
                        reports.add(future.get());
                    } catch (Exception e) {
                        LOGGER.warn("[Silicium] Mod analysis task failed", e);
                    }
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
        for (ModFileInfo info : FMLLoader.getLoadingModList().getModFiles()) {
            List<String> modIds = info.getMods().stream().map(IModInfo::getModId).toList();
            if (modIds.stream().anyMatch(SKIPPED_MOD_IDS::contains)) {
                continue;
            }
            ModFile file = info.getFile();
            Path filePath = file.getFilePath();
            Path rootPath;
            try {
                rootPath = file.getSecureJar().getRootPath();
            } catch (RuntimeException e) {
                rootPath = null;
            }
            targets.add(new Target(cacheKey(filePath), file.getFileName(), modIds, filePath, rootPath));
        }
        return targets;
    }

    private static String cacheKey(Path path) {
        try {
            if (!Files.isRegularFile(path)) {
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
        String modId = target.modIds().isEmpty() ? "?" : target.modIds().getFirst();
        Map<String, ScanHit> hits = new ConcurrentHashMap<>();
        List<MixinDecl> mixins = new ArrayList<>();
        int[] classes = new int[1];
        try {
            ClassSink sink = bytes -> {
                classes[0]++;
                ClassFileScanner.Result result = ClassFileScanner.scan(bytes, modId);
                if (result != null) {
                    for (ScanHit hit : result.hits()) {
                        hits.putIfAbsent(hit.probeId() + '|' + hit.className() + '|' + hit.kind(), hit);
                    }
                    if (result.mixin() != null) {
                        mixins.add(result.mixin());
                    }
                }
            };
            if (target.key() != null && target.filePath().getFileSystem() == FileSystems.getDefault()) {
                scanZip(target.filePath(), sink);
            } else if (target.rootPath() != null) {
                scanTree(target.rootPath(), sink);
            }
            return new ModFileReport(target.key(), target.fileName(), target.modIds(), classes[0],
                    new ArrayList<>(hits.values()), mixins, null);
        } catch (IOException | RuntimeException e) {
            return new ModFileReport(null, target.fileName(), target.modIds(), classes[0],
                    new ArrayList<>(hits.values()), mixins, e.toString());
        }
    }

    @FunctionalInterface
    private interface ClassSink {
        void accept(byte[] bytes);
    }

    private static boolean isScannedClass(String name) {
        return name.endsWith(".class") && !name.startsWith("META-INF/") && !name.endsWith("module-info.class");
    }

    private static void scanZip(Path jar, ClassSink sink) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory() || !isScannedClass(entry.getName())) {
                    continue;
                }
                try (InputStream in = zip.getInputStream(entry)) {
                    sink.accept(in.readAllBytes());
                }
            }
        }
    }

    private static void scanTree(Path root, ClassSink sink) throws IOException {
        try (Stream<Path> stream = Files.walk(root)) {
            for (Path path : (Iterable<Path>) stream::iterator) {
                String name = root.relativize(path).toString().replace('\\', '/');
                if (isScannedClass(name) && Files.isRegularFile(path)) {
                    sink.accept(Files.readAllBytes(path));
                }
            }
        }
    }
}
