package dev.denismasterherobrine.silicium.cache;

import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class StructureRelease {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final long UNUSED_NANOS = TimeUnit.MINUTES.toNanos(10);

    public interface Manager {
        Map<ResourceLocation, Optional<StructureTemplate>> silicium$templates();

        Tracking silicium$tracking();

        void silicium$setTracking(Tracking tracking);
    }

    public static final class Tracking {
        private final Map<ResourceLocation, Long> lastUsed = new ConcurrentHashMap<>();
        private final Set<ResourceLocation> created = ConcurrentHashMap.newKeySet();

        public void used(ResourceLocation id) {
            this.lastUsed.put(id, System.nanoTime());
        }

        public void created(ResourceLocation id) {
            this.created.add(id);
        }

        public void clear() {
            this.lastUsed.clear();
            this.created.clear();
        }
    }

    private static final List<WeakReference<Manager>> MANAGERS = new CopyOnWriteArrayList<>();
    private static final AtomicLong RELEASED = new AtomicLong();
    private static volatile boolean scheduled;
    private static boolean reported;

    private StructureRelease() {
    }

    public static synchronized Tracking track(Manager manager, boolean constructed) {
        Tracking tracking = manager.silicium$tracking();
        if (tracking != null) {
            return tracking;
        }
        if (!constructed && !reported) {
            reported = true;
            LOGGER.info("[Silicium] A structure template manager ({}) was used without having run its constructor; its templates are tracked from now on",
                    manager.getClass().getName());
        }
        tracking = new Tracking();
        manager.silicium$setTracking(tracking);
        MANAGERS.add(new WeakReference<>(manager));
        if (!scheduled) {
            scheduled = true;
            Background.scheduleRepeating(() -> {
                if (!MemoryReturn.isLoading()) {
                    release(System.nanoTime() - UNUSED_NANOS);
                }
            }, 2, TimeUnit.MINUTES);
        }
        return tracking;
    }

    static int release(long cutoff) {
        if (!FeatureManager.isDecided() || !FeatureManager.isEnabled(Feature.CACHE_RELEASE)) {
            return 0;
        }
        int released = 0;
        for (WeakReference<Manager> ref : MANAGERS) {
            Manager manager = ref.get();
            if (manager == null) {
                MANAGERS.remove(ref);
                continue;
            }
            Tracking tracking = manager.silicium$tracking();
            for (Iterator<Map.Entry<ResourceLocation, Optional<StructureTemplate>>> it = manager.silicium$templates().entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<ResourceLocation, Optional<StructureTemplate>> entry = it.next();
                ResourceLocation id = entry.getKey();
                Long last = tracking.lastUsed.get(id);
                if (entry.getValue().isPresent() && !tracking.created.contains(id) && last != null && last - cutoff < 0) {
                    it.remove();
                    tracking.lastUsed.remove(id);
                    released++;
                }
            }
        }
        if (released > 0) {
            RELEASED.addAndGet(released);
        }
        return released;
    }

    public static long released() {
        return RELEASED.get();
    }

    public static String selfTest(StructureTemplateManager templates) {
        if (!((Object) templates instanceof Manager manager)) {
            return "structure templates: release not installed";
        }
        Tracking tracking = track(manager, false);
        int checked = 0;
        int differ = 0;
        for (ResourceLocation id : List.copyOf(manager.silicium$templates().keySet())) {
            Optional<StructureTemplate> before = manager.silicium$templates().get(id);
            if (checked >= 20 || before == null || before.isEmpty() || tracking.created.contains(id)) {
                continue;
            }
            CompoundTag expected = before.get().save(new CompoundTag());
            manager.silicium$templates().remove(id);
            Optional<StructureTemplate> after = templates.get(id);
            checked++;
            if (after.isEmpty() || !after.get().save(new CompoundTag()).equals(expected)) {
                differ++;
            }
        }
        return "structure templates: " + checked + " dropped and loaded again, " + differ + " differ" + (differ == 0 ? "" : " (MISMATCH)");
    }
}
