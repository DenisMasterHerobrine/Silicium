package dev.denismasterherobrine.silicium.compat.fancymenu;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class FancyMenuResourceIndex {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String INDEX = "de.keksuccino.fancymenu.util.resource.ClientResourceIndex";

    private record Fields(Object instance, Field entry, Object lock) {
    }

    private static volatile Fields fields;
    private static volatile boolean failed;
    private static volatile boolean logged;

    private FancyMenuResourceIndex() {
    }

    public static void release() {
        if (failed || !FeatureManager.isEnabled(Feature.FANCYMENU_COMPAT)) {
            return;
        }
        Fields f = fields;
        if (f == null && (f = resolve()) == null) {
            return;
        }
        try {
            boolean released;
            synchronized (f.lock()) {
                released = f.entry().get(f.instance()) != null;
                f.entry().set(f.instance(), null);
            }
            if (released && !logged) {
                logged = true;
                LOGGER.info("[Silicium] FancyMenu: dropped its list of every client resource (built again when its resource picker opens)");
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            failed = true;
        }
    }

    private static synchronized Fields resolve() {
        if (fields != null || failed) {
            return fields;
        }
        try {
            Class<?> index = UnsafeAccess.initializedClass(INDEX, FancyMenuResourceIndex.class.getClassLoader());
            if (index == null) {
                return null;
            }
            Field instance = index.getDeclaredField("INSTANCE");
            Field entry = index.getDeclaredField("currentEntry");
            Field lock = index.getDeclaredField("cacheLock");
            if (!Modifier.isStatic(instance.getModifiers()) || instance.getType() != index || Modifier.isStatic(entry.getModifiers())
                    || entry.getType().isPrimitive() || Modifier.isFinal(entry.getModifiers()) || Modifier.isStatic(lock.getModifiers())) {
                throw new NoSuchFieldException("ClientResourceIndex's fields changed");
            }
            instance.setAccessible(true);
            entry.setAccessible(true);
            lock.setAccessible(true);
            Object owner = instance.get(null);
            fields = new Fields(owner, entry, lock.get(owner));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            failed = true;
            FeatureManager.disableAtRuntime(Feature.FANCYMENU_COMPAT, "FancyMenu's ClientResourceIndex changed: " + e);
        }
        return fields;
    }
}
