package dev.denismasterherobrine.silicium.cache;

import com.mojang.datafixers.DataFixer;
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CacheRelease {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int QUIET_CHECKS = 3;
    private static final long CHECK_MINUTES = 1;

    private record Cache(String name, ConcurrentMap<?, ?> map) {
    }

    private static volatile List<Cache> caches;
    private static final AtomicLong RELEASED_ENTRIES = new AtomicLong();
    private static volatile int releases;
    private static long lastSize = -1;
    private static int quietChecks;
    private static volatile boolean started;

    private CacheRelease() {
    }

    public static synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        Background.scheduleRepeating(CacheRelease::check, CHECK_MINUTES, TimeUnit.MINUTES);
    }

    private static List<Cache> caches() {
        List<Cache> found = caches;
        if (found == null) {
            found = new ArrayList<>();
            ClassLoader loader = DataFixer.class.getClassLoader();
            add(found, loader, "com.mojang.datafixers.functions.Fold", "HMAP_CACHE");
            add(found, loader, "com.mojang.datafixers.functions.Fold", "HMAP_APPLY_CACHE");
            add(found, loader, "com.mojang.datafixers.types.Type", "REWRITE_CACHE");
            add(found, loader, "com.mojang.datafixers.DSL$Instances", "TAGGED_CHOICE_TYPE_CACHE");
            caches = found = List.copyOf(found);
            if (found.isEmpty()) {
                FeatureManager.disableAtRuntime(Feature.CACHE_RELEASE, "the DataFixerUpper caches were not found (different library version)");
            }
        }
        return found;
    }

    private static void add(List<Cache> out, ClassLoader loader, String owner, String field) {
        ConcurrentMap<?, ?> map = UnsafeAccess.readStatic(owner, field, ConcurrentMap.class, loader);
        if (map != null) {
            out.add(new Cache(owner.substring(owner.lastIndexOf('.') + 1) + "." + field, map));
        }
    }

    private static long size() {
        long size = 0;
        for (Cache cache : caches()) {
            size += cache.map().size();
        }
        return size;
    }

    public static long release(String reason) {
        if (!FeatureManager.isEnabled(Feature.CACHE_RELEASE)) {
            return 0;
        }
        long entries = 0;
        for (Cache cache : caches()) {
            Map<?, ?> map = cache.map();
            entries += map.size();
            map.clear();
        }
        synchronized (CacheRelease.class) {
            lastSize = 0;
            quietChecks = 0;
        }
        if (entries > 0) {
            releases++;
            RELEASED_ENTRIES.addAndGet(entries);
            LOGGER.info("[Silicium] Released {} DataFixerUpper cache entries ({})", entries, reason);
        }
        return entries;
    }

    public static String releaseRules() {
        if (!FeatureManager.isEnabled(Feature.CACHE_RELEASE)) {
            return null;
        }
        try {
            Object fixer = net.minecraft.util.datafix.DataFixers.getDataFixer();
            Class<?> upper = Class.forName("com.mojang.datafixers.DataFixerUpper", false, fixer.getClass().getClassLoader());
            if (!upper.isInstance(fixer)) {
                return null;
            }
            java.lang.reflect.Field rulesField = upper.getDeclaredField("rules");
            rulesField.setAccessible(true);
            Map<?, ?> rules = (Map<?, ?>) rulesField.get(fixer);
            if (!rules.getClass().getName().contains("Synchronized")) {
                return null;
            }
            int pairs = rules.size();
            rules.clear();
            return pairs > 0 ? pairs + " version rules" : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LOGGER.debug("[Silicium] Could not release the DataFixerUpper rules", e);
            return null;
        }
    }

    private static void check() {
        if (!FeatureManager.isEnabled(Feature.CACHE_RELEASE)) {
            return;
        }
        long size = size();
        boolean release;
        synchronized (CacheRelease.class) {
            quietChecks = size > 0 && size == lastSize ? quietChecks + 1 : 0;
            lastSize = size;
            release = quietChecks >= QUIET_CHECKS;
        }
        if (release) {
            release("not used for " + QUIET_CHECKS * CHECK_MINUTES + " minutes");
        }
    }

    public static List<String> statusLines() {
        List<String> lines = new ArrayList<>();
        if (caches != null) {
            lines.add("DataFixerUpper caches: " + size() + " entries now, " + RELEASED_ENTRIES.get() + " released in " + releases + " releases");
        }
        return lines;
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("structureTemplatesReleased", StructureRelease.released());
        result.put("cacheEntriesReleased", RELEASED_ENTRIES.get());
        result.put("cacheEntriesNow", caches != null ? size() : -1);
    }
}
