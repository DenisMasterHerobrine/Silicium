package dev.denismasterherobrine.silicium.compat.modernfix;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.resources.model.ModelResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sun.misc.Unsafe;

public final class ModernFixModelSets {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final List<WeakReference<Object>> HELPERS = new CopyOnWriteArrayList<>();
    private static final List<WeakReference<Object>> REGISTRIES = new CopyOnWriteArrayList<>();

    private ModernFixModelSets() {
    }

    public static void helperCreated(Object helper) {
        if (FeatureManager.isEnabled(Feature.MODERNFIX_COMPAT)) {
            HELPERS.add(new WeakReference<>(helper));
        }
    }

    public static void registryCreated(Object registry) {
        if (FeatureManager.isEnabled(Feature.MODERNFIX_COMPAT)) {
            REGISTRIES.add(new WeakReference<>(registry));
        }
    }

    @SuppressWarnings({"unchecked", "deprecation"})
    public static void afterLoading() {
        if (!FeatureManager.isEnabled(Feature.MODERNFIX_COMPAT) || HELPERS.isEmpty()) {
            return;
        }
        try {
            Unsafe unsafe = UnsafeAccess.unsafe();
            Map<Object, Set<ModelResourceLocation>> replaced = new IdentityHashMap<>();
            int entries = 0;
            for (WeakReference<Object> ref : HELPERS) {
                Object helper = ref.get();
                HELPERS.remove(ref);
                if (helper == null) {
                    continue;
                }
                long offset = UnsafeAccess.fieldOffset(helper.getClass(), "topLevelModelLocations", Set.class);
                Object set = unsafe.getObjectVolatile(helper, offset);
                if (!(set instanceof Set<?> locations) || set instanceof CompactModelLocations) {
                    continue;
                }
                Set<ModelResourceLocation> compact = new CompactModelLocations((Set<ModelResourceLocation>) locations);
                replaced.put(set, compact);
                unsafe.putObjectVolatile(helper, offset, compact);
                entries += compact.size();
            }
            if (replaced.isEmpty()) {
                return;
            }
            int registries = 0;
            for (WeakReference<Object> ref : REGISTRIES) {
                Object registry = ref.get();
                if (registry == null) {
                    REGISTRIES.remove(ref);
                    continue;
                }
                long offset = UnsafeAccess.fieldOffset(registry.getClass(), "ourModelLocations", Set.class);
                Object set = unsafe.getObjectVolatile(registry, offset);
                Set<ModelResourceLocation> compact = replaced.get(set);
                if (compact != null) {
                    unsafe.putObjectVolatile(registry, offset, compact);
                    registries++;
                } else if (set != null && replaceFiltered(unsafe, set, replaced)) {
                    registries++;
                }
            }
            LOGGER.info("[Silicium] ModernFix: the model location set of the last bake event ({} entries, used by {} model map stand-ins) is now compact",
                    entries, registries);
        } catch (ReflectiveOperationException | RuntimeException e) {
            FeatureManager.disableAtRuntime(Feature.MODERNFIX_COMPAT, "ModernFix's model bake helper changed: " + e);
        }
    }

    @SuppressWarnings("deprecation")
    private static boolean replaceFiltered(Unsafe unsafe, Object view, Map<Object, Set<ModelResourceLocation>> replaced) {
        for (Class<?> c = view.getClass(); c != null; c = c.getSuperclass()) {
            if (!c.getName().startsWith("com.google.common.collect.")) {
                continue;
            }
            try {
                Field field = c.getDeclaredField("unfiltered");
                long offset = unsafe.objectFieldOffset(field);
                Set<ModelResourceLocation> compact = replaced.get(unsafe.getObjectVolatile(view, offset));
                if (compact != null) {
                    unsafe.putObjectVolatile(view, offset, compact);
                    return true;
                }
            } catch (NoSuchFieldException e) {
                // Not declared here; a superclass may
            }
        }
        return false;
    }
}
