package dev.denismasterherobrine.silicium.core;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReferenceArray;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class FeatureManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final long DECISION_TIMEOUT_SECONDS = 120;

    public enum Source {
        CONFIG_OFF("disabled in config"),
        ANALYSIS("disabled by compatibility analysis"),
        RUNTIME("disabled by runtime self-check"),
        SIDE("not used on this side"),
        VERSION("not needed or not available on this Minecraft version and loader"),
        NOT_INSTALLED("not used: the mod it is for is not installed"),
        AUTO("enabled"),
        FORCED("forced on in config");

        private final String text;

        Source(String text) {
            this.text = text;
        }

        public String text() {
            return this.text;
        }
    }

    public record Status(boolean enabled, Source source, List<String> notes) {
    }

    // Read without a lock (some features ask for every shape or block state), written under its own.
    private static final AtomicReferenceArray<Status> STATUS = new AtomicReferenceArray<>(Feature.values().length);
    private static final CompletableFuture<Void> DECIDED = new CompletableFuture<>();
    private static volatile long runtimeDisabled;

    private FeatureManager() {
    }

    static void set(Feature feature, boolean enabled, Source source, List<String> notes) {
        synchronized (STATUS) {
            Status disabled = peek(feature);
            if (enabled && isRuntimeDisabled(feature) && disabled != null) {
                List<String> merged = new ArrayList<>(disabled.notes());
                merged.addAll(notes);
                STATUS.set(feature.ordinal(), new Status(false, Source.RUNTIME, List.copyOf(merged)));
                return;
            }
            STATUS.set(feature.ordinal(), new Status(enabled, source, List.copyOf(notes)));
        }
    }

    static void markDecided() {
        DECIDED.complete(null);
    }

    public static boolean isDecided() {
        return DECIDED.isDone();
    }

    public static Status peek(Feature feature) {
        return STATUS.get(feature.ordinal());
    }

    public static boolean isEnabled(Feature feature) {
        return status(feature).enabled();
    }

    public static Status status(Feature feature) {
        Status status = peek(feature);
        if (status == null && !DECIDED.isDone()) {
            try {
                DECIDED.get(DECISION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (Exception e) {
                disableAtRuntime(feature, "mod analysis did not finish in time");
            }
            status = peek(feature);
        }
        return status != null ? status : new Status(false, Source.ANALYSIS, List.of("no decision was made"));
    }

    public static boolean isRuntimeDisabled(Feature feature) {
        return (runtimeDisabled & (1L << feature.ordinal())) != 0;
    }

    public static void disableAtRuntime(Feature feature, String reason) {
        synchronized (STATUS) {
            runtimeDisabled |= 1L << feature.ordinal();
            Status status = peek(feature);
            if (status != null && !status.enabled()) {
                return;
            }
            List<String> notes = new ArrayList<>();
            notes.add(reason);
            STATUS.set(feature.ordinal(), new Status(false, Source.RUNTIME, notes));
        }
        LOGGER.warn("[Silicium] Disabled {}: {}", feature.id(), reason);
    }
}
