package dev.denismasterherobrine.silicium.jvm;

import dev.denismasterherobrine.silicium.config.SiliciumConfig;
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Releasable;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MemoryGovernor {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final long LIVE_WINDOW_NANOS = TimeUnit.SECONDS.toNanos(30);
    private static final int CHECK_SECONDS = 10;

    public enum State {
        NORMAL, TIGHT, CRITICAL
    }

    private record Pressure(double heapShare, long liveBytes, long maxHeap, double freeShare, long freeBytes) {
    }

    private static final class OperatingSystem {
        static final java.lang.management.OperatingSystemMXBean BEAN = ManagementFactory.getOperatingSystemMXBean();
    }

    private static final List<Releasable> RELEASABLES = new CopyOnWriteArrayList<>();
    private static final AtomicInteger TRANSITIONS = new AtomicInteger();
    private static volatile State state = State.NORMAL;
    private static volatile String lastReason = "";
    private static volatile boolean installed;
    private static volatile boolean criticalLogged;
    private static volatile boolean loadingHint;

    private MemoryGovernor() {
    }

    public static synchronized void install() {
        if (installed) {
            return;
        }
        installed = true;
        measure();
        GcWatcher.onCollection(MemoryGovernor::onCollection);
        Background.scheduleRepeating(MemoryGovernor::evaluate, CHECK_SECONDS, TimeUnit.SECONDS);
        SiliciumConfig.LowRamMode mode = SiliciumConfig.get().lowRamMode();
        if (mode == SiliciumConfig.LowRamMode.ON) {
            transition(State.TIGHT, "memory.lowRamMode=on");
        } else if (mode == SiliciumConfig.LowRamMode.AUTO) {
            long savedPeak = HeapAdvisor.savedLoadPeak();
            long max = Runtime.getRuntime().maxMemory();
            if (savedPeak > max * 7 / 10) {
                loadingHint = true;
                transition(State.TIGHT, String.format(Locale.ROOT, "the last start of this modpack needed about %d MB of the %d MB heap while loading",
                        savedPeak >> 20, max >> 20));
            }
        }
    }

    public static void register(Releasable releasable) {
        RELEASABLES.add(releasable);
    }

    public static State state() {
        return state;
    }

    public static boolean lowRamMode() {
        return state != State.NORMAL;
    }

    private static void onCollection() {
        State target = target(measure());
        if (target != state) {
            Background.execute(MemoryGovernor::evaluate);
        }
    }

    private static synchronized void evaluate() {
        Pressure pressure = measure();
        State target = target(pressure);
        if (target != state) {
            transition(target, describe(pressure));
        }
    }

    private static Pressure measure() {
        long max = Runtime.getRuntime().maxMemory();
        long live = GcWatcher.liveEstimate(LIVE_WINDOW_NANOS);
        double heapShare = live > 0 && max > 0 ? (double) live / max : 0;
        double freeShare = 1;
        long freeBytes = -1;
        try {
            if (OperatingSystem.BEAN instanceof com.sun.management.OperatingSystemMXBean os) {
                long total = os.getTotalMemorySize();
                freeBytes = os.getFreeMemorySize();
                if (total > 0) {
                    freeShare = (double) freeBytes / total;
                }
                long commitTotal = os.getTotalSwapSpaceSize();
                if (commitTotal > 0) {
                    freeShare = Math.min(freeShare, (double) os.getFreeSwapSpaceSize() / commitTotal);
                }
            }
        } catch (Throwable ignored) {
            // Without OS figures only the heap counts
        }
        return new Pressure(heapShare, live, max, freeShare, freeBytes);
    }

    private static State target(Pressure p) {
        SiliciumConfig.LowRamMode mode = SiliciumConfig.get().lowRamMode();
        if (mode == SiliciumConfig.LowRamMode.OFF) {
            return State.NORMAL;
        }
        State current = state;
        boolean critical = p.heapShare >= 0.85 || p.freeShare < 0.05
                || current == State.CRITICAL && (p.heapShare >= 0.78 || p.freeShare < 0.08);
        boolean tight = p.heapShare >= 0.70 || p.freeShare < 0.10
                || current != State.NORMAL && (p.heapShare >= 0.60 || p.freeShare < 0.15);
        State target = critical ? State.CRITICAL : tight ? State.TIGHT : State.NORMAL;
        if (target == State.NORMAL && loadingHint) {
            if (MemoryReturn.isLoading()) {
                return State.TIGHT;
            }
            loadingHint = false;
        }
        return mode == SiliciumConfig.LowRamMode.ON && target == State.NORMAL ? State.TIGHT : target;
    }

    private static String describe(Pressure p) {
        String heap = p.liveBytes >= 0
                ? String.format(Locale.ROOT, "%d%% of the %d MB heap in use after collections", Math.round(p.heapShare * 100), p.maxHeap >> 20)
                : String.format(Locale.ROOT, "no collection of the %d MB heap in the last %d s", p.maxHeap >> 20,
                        TimeUnit.NANOSECONDS.toSeconds(LIVE_WINDOW_NANOS));
        return heap + ", " + (p.freeBytes >= 0 ? (p.freeBytes >> 20) + " MB" : "unknown amount") + " of RAM available";
    }

    private static void transition(State target, String reason) {
        State previous = state;
        state = target;
        lastReason = reason;
        TRANSITIONS.incrementAndGet();
        switch (target) {
            case NORMAL -> LOGGER.info("[Silicium] Low-RAM mode off: {}", reason);
            case TIGHT -> LOGGER.info("[Silicium] Low-RAM mode on: {}", reason);
            case CRITICAL -> {
                if (!criticalLogged) {
                    criticalLogged = true;
                    LOGGER.warn("[Silicium] Memory is nearly exhausted ({}). Silicium frees everything it can; if the game still runs "
                            + "out of memory, it needs a larger -Xmx or fewer mods. See /silicium status.", reason);
                } else {
                    LOGGER.info("[Silicium] Low-RAM mode critical: {}", reason);
                }
            }
        }
        if (target.ordinal() > previous.ordinal()) {
            Background.execute(() -> release(target == State.CRITICAL ? Releasable.Cost.HITCH : Releasable.Cost.CHEAP, "memory is tight"));
        }
    }

    static void idle() {
        if (lowRamMode()) {
            release(Releasable.Cost.HITCH, "idle in low-RAM mode");
        }
    }

    private static void release(Releasable.Cost upTo, String why) {
        List<String> released = new ArrayList<>();
        for (Releasable releasable : RELEASABLES) {
            if (releasable.cost().ordinal() > upTo.ordinal()) {
                continue;
            }
            try {
                String what = releasable.release();
                if (what != null) {
                    released.add(releasable.name() + ": " + what);
                }
            } catch (Throwable t) {
                LOGGER.warn("[Silicium] Releasing {} failed", releasable.name(), t);
            }
        }
        if (!released.isEmpty()) {
            LOGGER.info("[Silicium] Released ({}): {}", why, String.join("; ", released));
        }
    }

    static int maxFreeHeapPercent() {
        int configured = SiliciumConfig.get().maxFreeHeapPercent();
        return lowRamMode() ? Math.max(10, Math.min(configured, 15)) : configured;
    }

    public static List<String> statusLines() {
        Pressure p = measure();
        return List.of(String.format(Locale.ROOT, "Low-RAM mode: %s (%s)", switch (state) {
            case NORMAL -> "off";
            case TIGHT -> "on";
            case CRITICAL -> "on, memory nearly exhausted";
        }, describe(p)));
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("lowRamMode", state.name());
        result.put("lowRamModeTransitions", TRANSITIONS.get());
        result.put("lowRamModeReason", lastReason);
    }
}
