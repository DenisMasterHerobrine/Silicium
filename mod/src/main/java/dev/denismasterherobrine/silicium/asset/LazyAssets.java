package dev.denismasterherobrine.silicium.asset;

import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LazyAssets {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final long UNUSED_NANOS = TimeUnit.MINUTES.toNanos(5);
    private static final Map<String, LazyAssetMap<?>> MAPS = new ConcurrentHashMap<>();
    private static final AtomicLong LOADS = new AtomicLong();
    private static final AtomicLong LOAD_NANOS = new AtomicLong();
    private static final AtomicLong RELEASED = new AtomicLong();
    private static volatile boolean scheduled;

    private LazyAssets() {
    }

    public static <T> CompletableFuture<Void> list(String name, Executor executor, ResourceManager resources, String directory,
                                                   Set<String> excludedNamespaces, Function<ResourceLocation, T> loader) {
        return listMap(name, executor, resources, directory, excludedNamespaces, loader).thenAccept(map -> {
        });
    }

    // The map itself, for a library that keeps the one it is handed.
    public static <T> CompletableFuture<Map<ResourceLocation, T>> listMap(String name, Executor executor, ResourceManager resources, String directory,
                                                                          Set<String> excludedNamespaces, Function<ResourceLocation, T> loader) {
        schedule();
        return CompletableFuture.supplyAsync(() -> resources.listResources(directory, file -> file.toString().endsWith(".json")), executor)
                .thenApplyAsync(found -> {
                    List<ResourceLocation> files = new ArrayList<>();
                    for (ResourceLocation location : found.keySet()) {
                        if (excludedNamespaces == null || !excludedNamespaces.contains(location.getNamespace().toLowerCase(Locale.ROOT))) {
                            files.add(location);
                        }
                    }
                    LazyAssetMap<T> map = new LazyAssetMap<>(name, Set.copyOf(files), loader);
                    MAPS.put(name, map);
                    return map;
                }, executor);
    }

    @SuppressWarnings("unchecked")
    public static <V> LazyAssetMap<V> map(String name) {
        return (LazyAssetMap<V>) MAPS.get(name);
    }

    static void loaded(long nanos) {
        LOADS.incrementAndGet();
        LOAD_NANOS.addAndGet(nanos);
    }

    private static void schedule() {
        if (scheduled) {
            return;
        }
        scheduled = true;
        MemoryReturn.onIdle(LazyAssets::releaseUnused);
        Background.scheduleRepeating(() -> {
            if (!MemoryReturn.isLoading()) {
                releaseUnused();
            }
        }, 60, TimeUnit.SECONDS);
    }

    public static void releaseUnused() {
        long cutoff = System.nanoTime() - UNUSED_NANOS;
        int released = 0;
        for (LazyAssetMap<?> map : MAPS.values()) {
            released += map.releaseUnused(cutoff);
        }
        if (released > 0) {
            RELEASED.addAndGet(released);
            LOGGER.debug("[Silicium] Released {} entity models and animations nobody used for five minutes", released);
        }
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        Map<String, Object> maps = new HashMap<>();
        int files = 0;
        int parsed = 0;
        for (LazyAssetMap<?> map : MAPS.values()) {
            files += map.files();
            parsed += map.parsed();
            maps.put(map.name(), map.parsed() + "/" + map.files());
        }
        result.put("lazyAssetFiles", files);
        result.put("lazyAssetsParsed", parsed);
        result.put("lazyAssetMaps", maps.toString());
        result.put("lazyAssetLoads", LOADS.get());
        result.put("lazyAssetLoadMillis", LOAD_NANOS.get() / 1_000_000L);
        result.put("lazyAssetsReleased", RELEASED.get());
    }

    public static List<String> selfTest() {
        List<String> lines = new ArrayList<>();
        for (LazyAssetMap<?> map : MAPS.values()) {
            int ok = 0;
            int missing = 0;
            long start = System.nanoTime();
            int count = 0;
            for (ResourceLocation location : map.sample(20)) {
                count++;
                try {
                    if (map.get(location) != null) {
                        ok++;
                    } else {
                        missing++;
                    }
                } catch (RuntimeException e) {
                    missing++;
                }
            }
            long millis = (System.nanoTime() - start) / 1_000_000L;
            lines.add(String.format(Locale.ROOT, "%s: %d of %d sampled files parsed on demand (%d failed, %.1f ms each), %d of %d files parsed in all",
                    map.name(), ok, count, missing, count == 0 ? 0.0 : (double) millis / count, map.parsed(), map.files())
                    + (missing == 0 ? "" : " MISMATCH"));
        }
        return lines;
    }
}
