package dev.denismasterherobrine.silicium.share;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class StateArrays {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final long IDLE_NANOS = TimeUnit.SECONDS.toNanos(30);

    private record Key(Object[] array, int hash) {
        static Key of(Object[] array) {
            int hash = array.getClass().hashCode();
            for (Object element : array) {
                hash = 31 * hash + System.identityHashCode(element);
            }
            return new Key(array, hash);
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Key key) || key.hash != this.hash || key.array.length != this.array.length
                    || key.array.getClass() != this.array.getClass()) {
                return false;
            }
            for (int i = 0; i < this.array.length; i++) {
                if (key.array[i] != this.array[i]) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public int hashCode() {
            return this.hash;
        }
    }

    private final Feature feature;
    private final String owner;
    private final String fieldName;
    private final Class<?> fieldType;
    private volatile VarHandle field;
    private volatile boolean failed;
    private final Map<Key, Object[]> canonical = new HashMap<>();
    private final Map<Object[], Boolean> handedOut = new WeakHashMap<>();
    private long lastIntern;
    private long interned;
    private long shared;

    public StateArrays(Feature feature, String owner, String fieldName, Class<?> fieldType) {
        this.feature = feature;
        this.owner = owner;
        this.fieldName = fieldName;
        this.fieldType = fieldType;
    }

    public void beforeFill(Object state) {
        VarHandle handle = this.handle(state);
        if (handle == null) {
            return;
        }
        Object[] array = (Object[]) handle.get(state);
        if (array == null) {
            return;
        }
        boolean shared;
        synchronized (this) {
            shared = this.handedOut.containsKey(array);
        }
        if (shared) {
            handle.set(state, array.clone());
        }
    }

    public void afterFill(Object state) {
        VarHandle handle = this.handle(state);
        if (handle == null) {
            return;
        }
        Object[] array = (Object[]) handle.get(state);
        if (array == null || array.length == 0) {
            return;
        }
        Object[] known;
        synchronized (this) {
            Key key = Key.of(array);
            known = this.canonical.putIfAbsent(key, array);
            this.lastIntern = System.nanoTime();
            this.interned++;
            if (known == null) {
                this.handedOut.put(array, Boolean.TRUE);
                return;
            }
            if (known != array) {
                this.shared++;
            }
        }
        if (known != array) {
            handle.set(state, known);
        }
    }

    public void releaseIfIdle() {
        synchronized (this) {
            if (!this.canonical.isEmpty() && System.nanoTime() - this.lastIntern > IDLE_NANOS) {
                LOGGER.info("[Silicium] {}: block states share {} distinct {} arrays ({} of {} filled were duplicates)", this.feature.id(),
                        this.canonical.size(), this.fieldName, this.shared, this.interned);
                this.canonical.clear();
            }
        }
    }

    public synchronized long shared() {
        return this.shared;
    }

    private VarHandle handle(Object state) {
        VarHandle handle = this.field;
        if (handle != null) {
            return FeatureManager.isEnabled(this.feature) ? handle : null;
        }
        if (this.failed) {
            return null;
        }
        synchronized (this) {
            if (this.field == null && !this.failed) {
                this.field = this.find(state.getClass());
                this.failed = this.field == null;
            }
        }
        return this.field != null && FeatureManager.isEnabled(this.feature) ? this.field : null;
    }

    private VarHandle find(Class<?> type) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            if (!c.getName().equals(this.owner)) {
                continue;
            }
            try {
                Field f = c.getDeclaredField(this.fieldName);
                if (Modifier.isStatic(f.getModifiers()) || f.getType() != this.fieldType) {
                    break;
                }
                return UnsafeAccess.trustedLookup().unreflectVarHandle(f);
            } catch (ReflectiveOperationException | RuntimeException e) {
                break;
            }
        }
        FeatureManager.disableAtRuntime(this.feature, this.owner + "." + this.fieldName + " is not the " + this.fieldType.getSimpleName()
                + " field this module expects");
        return null;
    }
}
