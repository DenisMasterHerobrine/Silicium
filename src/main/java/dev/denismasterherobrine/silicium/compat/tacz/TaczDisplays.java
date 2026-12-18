package dev.denismasterherobrine.silicium.compat.tacz;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.util.IdentityHashMap;
import java.util.Map;

public final class TaczDisplays {
    private static final Object TAKEN = new Object();
    private static final Map<Object, Object> BUILT = new IdentityHashMap<>();
    private static boolean reloading;

    private TaczDisplays() {
    }

    public static void reload(boolean start) {
        reloading = start && FeatureManager.isEnabled(Feature.TACZ_COMPAT);
        BUILT.clear();
    }

    public static Object reuse(Object description) {
        if (!reloading || description == null) {
            return null;
        }
        Object built = BUILT.get(description);
        if (built == null || built == TAKEN) {
            return null;
        }
        BUILT.put(description, TAKEN);
        return built;
    }

    public static void built(Object description, Object display) {
        if (reloading && description != null && display != null) {
            BUILT.putIfAbsent(description, display);
        }
    }
}
