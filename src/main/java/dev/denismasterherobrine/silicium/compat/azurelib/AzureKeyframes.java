package dev.denismasterherobrine.silicium.compat.azurelib;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import dev.denismasterherobrine.silicium.intern.ValueInterner;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AzureKeyframes {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String CONSTANT = ".core.math.Constant";
    private static final String MOLANG_VALUE = ".core.molang.expressions.MolangValue";
    private static final String VALUE = ".core.math.IValue";

    private record Access(Class<?> constant, Class<?> molangValue, MethodHandle number, MethodHandle holder, MethodHandle returns,
                          ValueInterner constants, ValueInterner molangValues, ValueInterner molangReturns) {
    }

    private static final Map<String, Access> COPIES = new ConcurrentHashMap<>();
    private static final ClassValue<Access> BY_CLASS = new ClassValue<>() {
        @Override
        protected Access computeValue(Class<?> type) {
            String name = type.getName();
            String root = root(name.replace('.', '/'));
            if (root == null || !name.endsWith(CONSTANT) && !name.endsWith(MOLANG_VALUE)) {
                return null;
            }
            return access(root.replace('/', '.'), type.getClassLoader());
        }
    };
    private static volatile boolean failed;

    private AzureKeyframes() {
    }

    static String root(String internalName) {
        if (!internalName.startsWith("mod/azure/")) {
            return null;
        }
        int end = internalName.indexOf('/', "mod/azure/".length());
        String root = end < 0 ? null : internalName.substring(0, end);
        return root != null && root.startsWith("mod/azure/azurelib") ? root : null;
    }

    public static Object value(Object value) {
        if (value == null || failed) {
            return value;
        }
        Class<?> type = value.getClass();
        Access a = BY_CLASS.get(type);
        if (a == null || !enabled()) {
            return value;
        }
        try {
            if (type == a.constant()) {
                return a.constants().intern(Double.doubleToRawLongBits((double) a.number().invokeExact(value)), value);
            }
            Object held = (Object) a.holder().invokeExact(value);
            if (held == null || held.getClass() != a.constant()) {
                return value;
            }
            long bits = Double.doubleToRawLongBits((double) a.number().invokeExact(held));
            return ((boolean) a.returns().invokeExact(value) ? a.molangReturns() : a.molangValues()).intern(bits, value);
        } catch (Throwable t) {
            failed = true;
            return value;
        }
    }

    private static boolean enabled() {
        FeatureManager.Status status = FeatureManager.peek(Feature.AZURELIB_COMPAT);
        return status != null && status.enabled() && !FeatureManager.isRuntimeDisabled(Feature.AZURELIB_COMPAT);
    }

    private static Access access(String root, ClassLoader loader) {
        Access known = COPIES.get(root);
        if (known != null) {
            return known;
        }
        synchronized (COPIES) {
            known = COPIES.get(root);
            if (known == null && !failed) {
                known = init(root, loader);
                if (known != null) {
                    COPIES.put(root, known);
                }
            }
            return known;
        }
    }

    private static Access init(String root, ClassLoader loader) {
        try {
            Class<?> constant = Class.forName(root + CONSTANT, false, loader);
            Class<?> molangValue = Class.forName(root + MOLANG_VALUE, false, loader);
            Class<?> valueType = Class.forName(root + VALUE, false, loader);
            if (!instanceFields(constant, "double") || !instanceFields(molangValue, "final " + valueType.getName(), "final boolean")) {
                throw new NoSuchFieldException("their fields changed");
            }
            MethodHandles.Lookup lookup = UnsafeAccess.trustedLookup();
            MethodHandle number = lookup.findVirtual(constant, "get", MethodType.methodType(double.class))
                    .asType(MethodType.methodType(double.class, Object.class));
            MethodHandle holder = lookup.findVirtual(molangValue, "getValueHolder", MethodType.methodType(valueType))
                    .asType(MethodType.methodType(Object.class, Object.class));
            MethodHandle returns = lookup.findVirtual(molangValue, "isReturnValue", MethodType.methodType(boolean.class))
                    .asType(MethodType.methodType(boolean.class, Object.class));
            return new Access(constant, molangValue, number, holder, returns, new ValueInterner(), new ValueInterner(), new ValueInterner());
        } catch (Throwable t) {
            failed = true;
            FeatureManager.disableAtRuntime(Feature.AZURELIB_COMPAT, "Constant or MolangValue of " + root + " changed: " + t);
            return null;
        }
    }

    private static boolean instanceFields(Class<?> type, String... expected) {
        List<String> actual = new ArrayList<>();
        for (Field field : type.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                actual.add((Modifier.isFinal(field.getModifiers()) ? "final " : "") + field.getType().getName());
            }
        }
        return actual.stream().sorted().toList().equals(Arrays.stream(expected).sorted().toList());
    }

    public static void loadingFinished() {
        int distinct = 0;
        long seen = 0;
        for (Access a : COPIES.values()) {
            seen += a.constants().seen() + a.molangValues().seen() + a.molangReturns().seen();
            distinct += a.constants().clear() + a.molangValues().clear() + a.molangReturns().clear();
        }
        if (distinct > 0) {
            LOGGER.info("[Silicium] AzureLib: keyframes share {} distinct values ({} of {} values loaded so far were duplicates, {} copies of AzureLib)",
                    distinct, shared(), seen, COPIES.size());
        }
    }

    public static long shared() {
        long shared = 0;
        for (Access a : COPIES.values()) {
            shared += a.constants().shared() + a.molangValues().shared() + a.molangReturns().shared();
        }
        return shared;
    }
}
