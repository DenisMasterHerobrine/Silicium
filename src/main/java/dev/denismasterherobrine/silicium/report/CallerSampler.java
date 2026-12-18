package dev.denismasterherobrine.silicium.report;

import dev.denismasterherobrine.silicium.config.SiliciumConfig;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CallerSampler {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final StackWalker WALKER = StackWalker.getInstance();
    private static final Map<String, Map<String, AtomicInteger>> CALLERS = new ConcurrentHashMap<>();
    private static final int LOGGED_PER_KIND = 3;

    private CallerSampler() {
    }

    public static void record(String kind) {
        String caller = WALKER.walk(frames -> frames
                .map(frame -> frame.getClassName() + "." + frame.getMethodName())
                .filter(name -> name.contains("SelfTest") && name.startsWith("dev.denismasterherobrine.silicium.")
                        || !name.startsWith("dev.denismasterherobrine.silicium.")
                        && !name.startsWith("java.") && !name.startsWith("jdk.") && !name.startsWith("com.google.")
                        && !name.startsWith("net.minecraft.client.resources.model.")
                        && !name.startsWith("net.minecraft.client.renderer.block.model.")
                        && !name.startsWith("com.mojang.datafixers.")
                        && !name.startsWith("net.neoforged.bus.") && !name.startsWith("net.minecraft.server.packs.resources."))
                .findFirst()
                .map(name -> name.startsWith("dev.denismasterherobrine.silicium.") ? "Silicium self-test" : name)
                .orElse("?"));
        AtomicInteger count = CALLERS.computeIfAbsent(kind, k -> new ConcurrentHashMap<>())
                .computeIfAbsent(caller, k -> new AtomicInteger());
        if (count.incrementAndGet() == 1 && CALLERS.get(kind).size() <= LOGGED_PER_KIND) {
            if (SiliciumConfig.get().verbose()) {
                LOGGER.info("[Silicium] Released {} requested again by {}", kind, caller, new Throwable("call stack"));
            } else {
                LOGGER.info("[Silicium] Released {} requested again by {} (served by loading it again)", kind, caller);
            }
        }
    }

    public static String summary() {
        Map<String, String> out = new TreeMap<>();
        CALLERS.forEach((kind, callers) -> out.put(kind, callers.entrySet().stream()
                .sorted((a, b) -> b.getValue().get() - a.getValue().get())
                .limit(5)
                .map(e -> e.getKey() + "=" + e.getValue().get())
                .collect(Collectors.joining(", "))));
        return out.toString();
    }
}
