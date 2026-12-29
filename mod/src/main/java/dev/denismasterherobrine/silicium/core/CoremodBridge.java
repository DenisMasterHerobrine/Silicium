package dev.denismasterherobrine.silicium.core;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.Set;

public final class CoremodBridge {
    private static final String STATE = "dev.denismasterherobrine.silicium.coremod.CoremodState";
    private static final MethodHandle PIXEL_READERS = find("pixelReaders", Set.class);
    private static final MethodHandle VERTEX_READERS = find("vertexReaders", Set.class);
    private static final MethodHandle TRANSFORMED = find("transformed", Set.class);
    private static final MethodHandle SUMMARY = find("summary", String.class);
    private static final MethodHandle FIGURES = find("figures", Map.class);

    private CoremodBridge() {
    }

    private static MethodHandle find(String name, Class<?> type) {
        try {
            Class<?> state = Class.forName(STATE, true, CoremodBridge.class.getClassLoader());
            return MethodHandles.publicLookup().findStatic(state, name, MethodType.methodType(type));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    public static boolean installed() {
        return SUMMARY != null;
    }

    public static Set<String> pixelReaders() {
        return set(PIXEL_READERS);
    }

    public static Set<String> vertexReaders() {
        return set(VERTEX_READERS);
    }

    public static Set<String> transformed() {
        return set(TRANSFORMED);
    }

    public static String summary() {
        try {
            return SUMMARY != null ? (String) SUMMARY.invoke() : "not installed";
        } catch (Throwable t) {
            return "unavailable: " + t;
        }
    }

    @SuppressWarnings("unchecked")
    public static void addBenchmarkFigures(Map<String, Object> result) {
        try {
            if (FIGURES != null) {
                result.putAll((Map<String, Object>) FIGURES.invoke());
            }
        } catch (Throwable ignored) {
        }
        result.put("coremod", summary());
    }

    @SuppressWarnings("unchecked")
    private static Set<String> set(MethodHandle getter) {
        try {
            return getter != null ? (Set<String>) getter.invoke() : Set.of();
        } catch (Throwable t) {
            return Set.of();
        }
    }
}
