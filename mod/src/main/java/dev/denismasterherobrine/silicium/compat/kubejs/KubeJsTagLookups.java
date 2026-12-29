package dev.denismasterherobrine.silicium.compat.kubejs;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class KubeJsTagLookups {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String CONTAINER = "dev.latvian.mods.kubejs.util.RegistryAccessContainer";
    private static final String LOOKUP = "dev.latvian.mods.kubejs.recipe.CachedTagLookup";
    private static final String[] DERIVED = {"tagMap", "keyToValue", "valueToKey"};
    private static final String[] TYPED = {"cachedItemTags", "cachedBlockTags", "cachedFluidTags"};
    private static volatile boolean failed;
    private static volatile boolean logged;

    private KubeJsTagLookups() {
    }

    public static void release() {
        if (failed || !FeatureManager.isEnabled(Feature.KUBEJS_COMPAT)) {
            return;
        }
        try {
            Class<?> container = UnsafeAccess.initializedClass(CONTAINER, KubeJsTagLookups.class.getClassLoader());
            Class<?> lookupType = UnsafeAccess.initializedClass(LOOKUP, KubeJsTagLookups.class.getClassLoader());
            if (container == null || lookupType == null) {
                return;
            }
            Set<Object> lookups = Collections.newSetFromMap(new IdentityHashMap<>());
            for (String name : new String[]{"current", "BUILTIN"}) {
                Field field = container.getDeclaredField(name);
                if (!Modifier.isStatic(field.getModifiers()) || field.getType() != container) {
                    throw new NoSuchFieldException(name);
                }
                field.setAccessible(true);
                Object instance = field.get(null);
                if (instance != null) {
                    collect(container, instance, lookupType, lookups);
                }
            }
            Field[] derived = new Field[DERIVED.length];
            for (int i = 0; i < DERIVED.length; i++) {
                derived[i] = lookupType.getDeclaredField(DERIVED[i]);
                if (Modifier.isStatic(derived[i].getModifiers()) || Modifier.isFinal(derived[i].getModifiers()) || derived[i].getType() != Map.class) {
                    throw new NoSuchFieldException(DERIVED[i] + " is not a lazily set Map");
                }
                derived[i].setAccessible(true);
            }
            int released = 0;
            for (Object lookup : lookups) {
                for (Field field : derived) {
                    if (field.get(lookup) != null) {
                        field.set(lookup, null);
                        released++;
                    }
                }
            }
            if (released > 0 && !logged) {
                logged = true;
                LOGGER.info("[Silicium] KubeJS: dropped {} derived tag maps of {} registries (built again from its kept tag data when asked for)",
                        released, lookups.size());
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            failed = true;
            LOGGER.debug("[Silicium] KubeJS's tag lookups were left as they are", e);
        }
    }

    private static void collect(Class<?> container, Object instance, Class<?> lookupType, Set<Object> out) throws ReflectiveOperationException {
        for (String name : TYPED) {
            Field field = container.getDeclaredField(name);
            field.setAccessible(true);
            Object lookup = field.get(instance);
            if (lookupType.isInstance(lookup)) {
                out.add(lookup);
            }
        }
        Field tags = container.getDeclaredField("cachedRegistryTags");
        tags.setAccessible(true);
        if (tags.get(instance) instanceof Map<?, ?> entries) {
            for (Object entry : entries.values()) {
                if (entry instanceof Record record) {
                    for (var component : record.getClass().getRecordComponents()) {
                        if (component.getName().equals("lookup")) {
                            Object lookup = component.getAccessor().invoke(record);
                            if (lookupType.isInstance(lookup)) {
                                out.add(lookup);
                            }
                        }
                    }
                }
            }
        }
    }
}
