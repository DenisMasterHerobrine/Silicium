package dev.denismasterherobrine.silicium.share;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

public final class NamespaceSharing {
    private static final int MAX_NAMESPACES = 8192;
    private static final Map<String, String> NAMESPACES = new ConcurrentHashMap<>();
    private static final LongAdder SHARED = new LongAdder();

    private NamespaceSharing() {
    }

    public static String namespace(String namespace) {
        if (namespace == null) {
            return null;
        }
        String canonical = NAMESPACES.get(namespace);
        if (canonical == null) {
            if (NAMESPACES.size() >= MAX_NAMESPACES) {
                return namespace;
            }
            canonical = NAMESPACES.computeIfAbsent(namespace, String::intern);
        }
        if (canonical != namespace) {
            SHARED.increment();
        }
        return canonical;
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("sharedNamespaces", SHARED.sum());
        result.put("sharedNamespacesDistinct", NAMESPACES.size());
    }
}
