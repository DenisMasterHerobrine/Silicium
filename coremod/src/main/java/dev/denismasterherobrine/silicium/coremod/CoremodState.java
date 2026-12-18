package dev.denismasterherobrine.silicium.coremod;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

// Read by reflection from Silicium's CoremodBridge: expose JDK types only.
public final class CoremodState {
    private static volatile Set<String> pixelReaders = Set.of();
    private static volatile Set<String> vertexReaders = Set.of();
    private static final Set<String> TRANSFORMED = ConcurrentHashMap.newKeySet();
    private static final AtomicLong LAMBDAS_REWRITTEN = new AtomicLong();
    private static volatile int lambdaSites;
    private static volatile String summary = "not started";

    private CoremodState() {
    }

    static void publish(Set<String> pixels, Set<String> vertices, int lambdas, String text) {
        pixelReaders = Set.copyOf(pixels);
        vertexReaders = Set.copyOf(vertices);
        lambdaSites = lambdas;
        summary = text;
    }

    static void lambdasRewritten(int count) {
        LAMBDAS_REWRITTEN.addAndGet(count);
    }

    public static int lambdaSites() {
        return lambdaSites;
    }

    public static long lambdasRewritten() {
        return LAMBDAS_REWRITTEN.get();
    }

    static void transformed(String internalName) {
        TRANSFORMED.add(internalName);
    }

    public static Set<String> pixelReaders() {
        return pixelReaders;
    }

    public static Set<String> vertexReaders() {
        return vertexReaders;
    }

    public static Set<String> transformed() {
        return Set.copyOf(TRANSFORMED);
    }

    public static String summary() {
        return summary;
    }

    public static Map<String, Object> figures() {
        return Map.of("coremodPixelReaders", pixelReaders.size(), "coremodVertexReaders", vertexReaders.size(),
                "coremodTransformed", TRANSFORMED.size(), "coremodLambdaSites", lambdaSites, "coremodLambdasRewritten", LAMBDAS_REWRITTEN.get());
    }
}
