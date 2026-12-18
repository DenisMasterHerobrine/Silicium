package dev.denismasterherobrine.silicium.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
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

    private static final Map<Feature, Status> STATUS = Collections.synchronizedMap(new EnumMap<>(Feature.class));
    private static final CompletableFuture<Void> DECIDED = new CompletableFuture<>();
    private static volatile long runtimeDisabled;

    private FeatureManager() {
    }

    static void set(Feature feature, boolean enabled, Source source, List<String> notes) {
        synchronized (STATUS) {
            Status disabled = STATUS.get(feature);
            if (enabled && isRuntimeDisabled(feature) && disabled != null) {
                List<String> merged = new ArrayList<>(disabled.notes());
                merged.addAll(notes);
                STATUS.put(feature, new Status(false, Source.RUNTIME, List.copyOf(merged)));
                return;
            }
            STATUS.put(feature, new Status(enabled, source, List.copyOf(notes)));
        }
    }

    static void markDecided() {
        DECIDED.complete(null);
    }

    public static boolean isDecided() {
        return DECIDED.isDone();
    }

    public static Status peek(Feature feature) {
        return STATUS.get(feature);
    }

    public static boolean isEnabled(Feature feature) {
        return status(feature).enabled();
    }

    public static Status status(Feature feature) {
        Status status = STATUS.get(feature);
        if (status == null && !DECIDED.isDone()) {
            try {
                DECIDED.get(DECISION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (Exception e) {
                disableAtRuntime(feature, "mod analysis did not finish in time");
            }
            status = STATUS.get(feature);
        }
        return status != null ? status : new Status(false, Source.ANALYSIS, List.of("no decision was made"));
    }

    public static boolean isRuntimeDisabled(Feature feature) {
        return (runtimeDisabled & (1L << feature.ordinal())) != 0;
    }

    public static void disableAtRuntime(Feature feature, String reason) {
        synchronized (STATUS) {
            runtimeDisabled |= 1L << feature.ordinal();
            Status status = STATUS.get(feature);
            if (status != null && !status.enabled()) {
                return;
            }
            List<String> notes = new ArrayList<>();
            notes.add(reason);
            STATUS.put(feature, new Status(false, Source.RUNTIME, notes));
        }
        LOGGER.warn("[Silicium] Disabled {}: {}", feature.id(), reason);
    }
}
