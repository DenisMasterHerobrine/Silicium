package dev.denismasterherobrine.silicium.jvm;

//? if (neoforge && <1.21.9) || forge {
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TransformStoreCleanup {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final AtomicLong REMOVED = new AtomicLong();
    private static volatile boolean broken;

    private TransformStoreCleanup() {
    }

    public static synchronized int release() {
        if (broken || !FeatureManager.isEnabled(Feature.MIXIN_DATA_RELEASE)) {
            return 0;
        }
        try {
            Object classTransformer = field(TransformStoreCleanup.class.getClassLoader(), "classTransformer");
            Object store = field(classTransformer, "transformers");
            Object lists = field(store, "transformers");
            if (!(lists instanceof Map<?, ?> byType)) {
                throw new IllegalStateException("unexpected transformer store " + lists);
            }
            int removed = 0;
            for (Object list : byType.values()) {
                if (!(field(list, "transformers") instanceof Map<?, ?> entries)) {
                    throw new IllegalStateException("unexpected transformer list " + list);
                }
                for (Iterator<? extends Map.Entry<?, ?>> it = entries.entrySet().iterator(); it.hasNext(); ) {
                    if (it.next().getValue() instanceof List<?> transformers && transformers.isEmpty()) {
                        it.remove();
                        removed++;
                    }
                }
            }
            if (removed > 0) {
                REMOVED.addAndGet(removed);
                LOGGER.debug("[Silicium] Removed {} empty transformer lookup entries", removed);
            }
            return removed;
        } catch (Throwable t) {
            broken = true;
            LOGGER.info("[Silicium] ModLauncher's transformer table is not as expected, its lookup entries are kept: {}", t.toString());
            return 0;
        }
    }

    private static Object field(Object owner, String name) throws Throwable {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (field.getName().equals(name)) {
                    MethodHandles.Lookup lookup = UnsafeAccess.trustedLookup();
                    return lookup.unreflectGetter(field).invoke(owner);
                }
            }
        }
        throw new NoSuchFieldException(owner.getClass().getName() + "." + name);
    }

    public static long removed() {
        return REMOVED.get();
    }

    private static final Map<ActivityKey, Object> ACTIVITIES = new java.util.HashMap<>();
    private static final AtomicLong SHARED = new AtomicLong();
    private static volatile boolean auditBroken;

    private record ActivityKey(Object type, List<String> context) {
    }

    public static synchronized int shareAuditTrail() {
        if (auditBroken || !FeatureManager.isEnabled(Feature.MIXIN_DATA_RELEASE)) {
            return 0;
        }
        try {
            Object classTransformer = field(TransformStoreCleanup.class.getClassLoader(), "classTransformer");
            Object trail = field(classTransformer, "auditTrail");
            if (!(field(trail, "audit") instanceof Map<?, ?> audit)) {
                throw new IllegalStateException("unexpected audit trail " + trail);
            }
            int shared = 0;
            for (Object value : audit.values()) {
                if (!(value instanceof java.util.ArrayList<?> raw)) {
                    continue;
                }
                @SuppressWarnings("unchecked")
                java.util.ArrayList<Object> list = (java.util.ArrayList<Object>) raw;
                for (int i = 0; i < list.size(); i++) {
                    Object activity;
                    try {
                        activity = list.get(i);
                    } catch (IndexOutOfBoundsException e) {
                        break;
                    }
                    if (!(activity instanceof cpw.mods.modlauncher.api.ITransformerActivity a) || a.getContext() == null) {
                        continue;
                    }
                    Object canonical = ACTIVITIES.putIfAbsent(new ActivityKey(a.getType(), java.util.Arrays.asList(a.getContext())), activity);
                    if (canonical != null && canonical != activity) {
                        list.set(i, canonical);
                        shared++;
                    }
                }
            }
            SHARED.addAndGet(shared);
            if (shared > 0) {
                LOGGER.debug("[Silicium] Shared {} activities of ModLauncher's audit trail ({} distinct)", shared, ACTIVITIES.size());
            }
            return shared;
        } catch (Throwable t) {
            auditBroken = true;
            LOGGER.info("[Silicium] ModLauncher's audit trail is not as expected, it is left alone: {}", t.toString());
            return 0;
        }
    }

    public static long auditShared() {
        return SHARED.get();
    }

}
//?} else {
/*// Only ModLauncher keeps these tables.
public final class TransformStoreCleanup {
    private TransformStoreCleanup() {
    }

    public static int release() {
        return 0;
    }

    public static long removed() {
        return 0;
    }

    public static int shareAuditTrail() {
        return 0;
    }

    public static long auditShared() {
        return 0;
    }
}
*///?}
