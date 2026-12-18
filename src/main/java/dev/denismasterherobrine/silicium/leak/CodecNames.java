package dev.denismasterherobrine.silicium.leak;

import com.mojang.serialization.Codec;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.Encoder;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapDecoder;
import com.mojang.serialization.MapEncoder;
import dev.denismasterherobrine.silicium.analysis.CompatProbes;
import dev.denismasterherobrine.silicium.analysis.ModAnalysis;
import dev.denismasterherobrine.silicium.analysis.ScanHit;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.SiliciumBootstrap;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sun.misc.Unsafe;

public final class CodecNames {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int MAX_LENGTH = 4096;
    private static final int KEPT_LENGTH = 1000;
    private static final int MAX_VISITED = 2_000_000;

    private record Layout(long[] offsets, boolean[] strings) {
    }

    private static final ClassValue<Layout> LAYOUTS = new ClassValue<>() {
        @Override
        protected Layout computeValue(Class<?> type) {
            return layout(type);
        }
    };

    private static volatile boolean failed;
    private static volatile MethodHandle offsetOf;

    private CodecNames() {
    }

    public static void trim() {
        if (failed || !FeatureManager.isEnabled(Feature.LEAK_FIXES)) {
            return;
        }
        ModAnalysis analysis = SiliciumBootstrap.analysis();
        if (analysis == null) {
            return;
        }
        try {
            run(analysis.hits(CompatProbes.STATIC_CODECS));
        } catch (Throwable t) {
            failed = true;
            LOGGER.debug("[Silicium] Codec names could not be shortened", t);
        }
    }

    @SuppressWarnings("deprecation")
    private static void run(List<ScanHit> roots) throws Throwable {
        MethodHandles.Lookup lookup = UnsafeAccess.trustedLookup();
        ClassLoader loader = CodecNames.class.getClassLoader();
        Class<?> internalUnsafe = Class.forName("jdk.internal.misc.Unsafe");
        Object jdkUnsafe = lookup.findStatic(internalUnsafe, "getUnsafe", MethodType.methodType(internalUnsafe)).invoke();
        offsetOf = lookup.findVirtual(internalUnsafe, "objectFieldOffset", MethodType.methodType(long.class, Field.class)).bindTo(jdkUnsafe);
        Unsafe unsafe = UnsafeAccess.unsafe();

        Deque<Object> work = new ArrayDeque<>();
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (ScanHit hit : roots) {
            int colon = hit.detail().indexOf(':');
            if (colon < 0) {
                continue;
            }
            Class<?> owner = UnsafeAccess.initializedClass(hit.className().replace('/', '.'), loader);
            if (owner == null) {
                continue;
            }
            String name = hit.detail().substring(0, colon);
            Class<?> type = hit.detail().endsWith("/MapCodec;") ? MapCodec.class : Codec.class;
            Object value;
            try {
                value = lookup.findStaticGetter(owner, name, type).invoke();
            } catch (ReflectiveOperationException | LinkageError e) {
                continue;
            }
            if (value != null && seen.add(value)) {
                work.add(value);
            }
        }

        long shortened = 0;
        long saved = 0;
        while (!work.isEmpty() && seen.size() < MAX_VISITED) {
            Object object = work.poll();
            Layout layout = LAYOUTS.get(object.getClass());
            for (int i = 0; i < layout.offsets().length; i++) {
                Object value = unsafe.getObject(object, layout.offsets()[i]);
                if (value == null) {
                    continue;
                }
                if (layout.strings()[i]) {
                    if (value instanceof String text && text.length() > MAX_LENGTH) {
                        unsafe.putObjectVolatile(object, layout.offsets()[i], shortened(text));
                        shortened++;
                        saved += text.length() - KEPT_LENGTH;
                    }
                } else if (followed(value) && seen.add(value)) {
                    work.add(value);
                }
            }
        }
        if (shortened > 0) {
            LOGGER.info("[Silicium] Shortened {} oversized codec names ({} MB of text only used for debug output), {} codec objects checked",
                    shortened, saved / 1_048_576, seen.size());
        }
    }

    private static String shortened(String name) {
        return name.substring(0, KEPT_LENGTH) + "... (" + name.length() + " characters, shortened by Silicium)";
    }

    private static boolean followed(Object value) {
        Class<?> type = value.getClass();
        return dataFixer(type) || type.isHidden() || value instanceof Codec<?> || value instanceof MapCodec<?> || value instanceof Encoder<?>
                || value instanceof Decoder<?> || value instanceof MapEncoder<?> || value instanceof MapDecoder<?>;
    }

    private static boolean dataFixer(Class<?> type) {
        String name = type.getName();
        return name.startsWith("com.mojang.serialization.") || name.startsWith("com.mojang.datafixers.");
    }

    private static Layout layout(Class<?> type) {
        List<Long> offsets = new ArrayList<>();
        List<Boolean> strings = new ArrayList<>();
        try {
            MethodHandle offset = offsetOf;
            for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
                boolean ownStrings = dataFixer(c);
                for (Field field : c.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) {
                        continue;
                    }
                    if (field.getType() == String.class && !ownStrings) {
                        continue;
                    }
                    offsets.add((long) offset.invokeExact(field));
                    strings.add(field.getType() == String.class);
                }
            }
        } catch (Throwable t) {
            return new Layout(new long[0], new boolean[0]);
        }
        long[] o = new long[offsets.size()];
        boolean[] s = new boolean[strings.size()];
        for (int i = 0; i < o.length; i++) {
            o[i] = offsets.get(i);
            s[i] = strings.get(i);
        }
        return new Layout(o, s);
    }
}
