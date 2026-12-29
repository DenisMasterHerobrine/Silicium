package dev.denismasterherobrine.silicium.share;

import java.util.stream.Collectors;
import java.util.stream.Stream;
import dev.denismasterherobrine.silicium.platform.Names;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class BlockCacheSharing {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String CACHE_CLASS = "net/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase$Cache";
    private static final Set<String> VANILLA_FIELDS = Stream.of(
            //? if <1.21.2 {
            "solidRender", "propagatesSkylightDown", "lightBlock", "occlusionShapes",
            //?}
            "collisionShape", "largeCollisionShape", "faceSturdy", "isCollisionShapeFullBlock")
            .map(name -> Names.field(CACHE_CLASS, name)).collect(Collectors.toUnmodifiableSet());
    private static final int MAX_CACHES = 1 << 20;

    private record Layout(VarHandle stateCache, VarHandle[] fields) {
    }

    private static volatile Layout layout;
    private static volatile boolean inspected;
    private static final Map<Key, Object> CANONICAL = new ConcurrentHashMap<>();
    private static final LongAdder SHARED = new LongAdder();
    private static volatile long lastUse;

    private static final class Key {
        private final Object[] values;
        private final int hash;

        Key(Object[] values) {
            this.values = values;
            int h = 1;
            for (Object value : values) {
                h = 31 * h + valueHash(value);
            }
            this.hash = h;
        }

        private static int valueHash(Object value) {
            if (value instanceof boolean[] flags) {
                return Arrays.hashCode(flags);
            }
            if (value instanceof Object[] array) {
                int h = 1;
                for (Object element : array) {
                    h = 31 * h + System.identityHashCode(element);
                }
                return h;
            }
            return value instanceof Boolean || value instanceof Integer ? value.hashCode() : System.identityHashCode(value);
        }

        private static boolean same(Object a, Object b) {
            if (a instanceof boolean[] x && b instanceof boolean[] y) {
                return Arrays.equals(x, y);
            }
            if (a instanceof Object[] x && b instanceof Object[] y) {
                if (x.length != y.length) {
                    return false;
                }
                for (int i = 0; i < x.length; i++) {
                    if (x[i] != y[i]) {
                        return false;
                    }
                }
                return true;
            }
            return a instanceof Boolean || a instanceof Integer ? a.equals(b) : a == b;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Key key) || key.hash != this.hash) {
                return false;
            }
            for (int i = 0; i < this.values.length; i++) {
                if (!same(this.values[i], key.values[i])) {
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

    private BlockCacheSharing() {
    }

    private static Layout layout() {
        if (inspected) {
            return layout;
        }
        synchronized (BlockCacheSharing.class) {
            if (!inspected) {
                layout = inspect();
                inspected = true;
            }
            return layout;
        }
    }

    private static Layout inspect() {
        try {
            Class<?> cacheClass = Class.forName(Names.type(CACHE_CLASS).replace('/', '.'), false, BlockBehaviour.class.getClassLoader());
            List<VarHandle> handles = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            MethodHandles.Lookup lookup = UnsafeAccess.trustedLookup();
            for (Field field : cacheClass.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                if (!VANILLA_FIELDS.contains(field.getName())) {
                    LOGGER.info("[Silicium] Block state caches are not shared: their class has a field {} another mod added", field.getName());
                    return null;
                }
                seen.add(field.getName());
                handles.add(lookup.findVarHandle(cacheClass, field.getName(), field.getType()));
            }
            if (!seen.equals(VANILLA_FIELDS)) {
                LOGGER.info("[Silicium] Block state caches are not shared: their fields are not the expected ones ({})", seen);
                return null;
            }
            VarHandle stateCache = lookup.findVarHandle(BlockBehaviour.BlockStateBase.class,
                    Names.field("net/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase", "cache"), cacheClass);
            return new Layout(stateCache, handles.toArray(new VarHandle[0]));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LOGGER.info("[Silicium] Block state caches are not shared: {}", e.toString());
            return null;
        }
    }

    public static void share(BlockBehaviour.BlockStateBase state) {
        Layout current = layout();
        if (current == null) {
            return;
        }
        lastUse = System.nanoTime();
        Object cache = current.stateCache().get(state);
        if (cache == null) {
            return; // blocks with dynamic shapes have none
        }
        Object[] values = new Object[current.fields().length];
        for (int i = 0; i < values.length; i++) {
            values[i] = current.fields()[i].get(cache);
        }
        Key key = new Key(values);
        Object canonical = CANONICAL.get(key);
        if (canonical == null) {
            if (CANONICAL.size() >= MAX_CACHES) {
                return;
            }
            canonical = CANONICAL.putIfAbsent(key, cache);
            if (canonical == null) {
                return;
            }
        }
        if (canonical != cache) {
            current.stateCache().set(state, canonical);
            SHARED.increment();
        }
    }

    public static void forgetIfIdle() {
        if (!CANONICAL.isEmpty() && System.nanoTime() - lastUse > 60_000_000_000L) {
            CANONICAL.clear();
        }
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("sharedBlockCaches", SHARED.sum());
        result.put("sharedBlockCachesDistinct", CANONICAL.size());
    }
}
