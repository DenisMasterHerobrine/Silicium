package dev.denismasterherobrine.silicium.jvm;

import com.sun.management.HotSpotDiagnosticMXBean;
import com.sun.management.VMOption;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

final class HeapTuning {
    enum Collector {
        G1, PARALLEL, SERIAL,
        RETURNS_BY_ITSELF,
        UNKNOWN
    }

    private static final String MIN_FREE = "MinHeapFreeRatio";
    private static final String MAX_FREE = "MaxHeapFreeRatio";
    private static final String PERIODIC = "G1PeriodicGCInterval";
    private static final String PERIODIC_MILLIS = "300000";

    private final HotSpotDiagnosticMXBean bean;
    final Collector collector;
    final String collectorName;
    final boolean explicitGcDisabled;
    final boolean explicitGcConcurrent;
    final long minHeapBytes;
    final long maxHeapBytes;
    private final boolean manageRatios;
    private final boolean managePeriodic;
    private final String originalMin;
    private final String originalMax;
    private final List<String> notes = new CopyOnWriteArrayList<>();
    private volatile boolean tightened;
    private volatile String ourMax;
    private volatile boolean externallyManaged;

    private HeapTuning(HotSpotDiagnosticMXBean bean) {
        this.bean = bean;
        String names = String.join(", ", ManagementFactory.getGarbageCollectorMXBeans().stream()
                .map(GarbageCollectorMXBean::getName).toList());
        this.collectorName = names;
        this.collector = detect(names);
        this.explicitGcDisabled = bool("DisableExplicitGC");
        this.explicitGcConcurrent = bool("ExplicitGCInvokesConcurrent");
        this.minHeapBytes = longValue("MinHeapSize", 0L);
        this.maxHeapBytes = Runtime.getRuntime().maxMemory();

        VMOption min = option(MIN_FREE);
        VMOption max = option(MAX_FREE);
        boolean writable = min != null && max != null && min.isWriteable() && max.isWriteable();
        boolean userSet = min != null && max != null && (userSet(min) || userSet(max));
        this.originalMin = min != null ? min.getValue() : null;
        this.originalMax = max != null ? max.getValue() : null;
        boolean ratiosMatter = this.collector == Collector.G1 || this.collector == Collector.SERIAL
                || this.collector == Collector.PARALLEL;
        this.manageRatios = ratiosMatter && writable && !userSet;
        if (ratiosMatter && userSet) {
            this.notes.add("free-heap ratios set on the command line are kept (-XX:MinHeapFreeRatio=" + this.originalMin
                    + " -XX:MaxHeapFreeRatio=" + this.originalMax + ")");
        } else if (ratiosMatter && !writable) {
            this.notes.add("this JVM does not allow changing the free-heap ratios at runtime");
        }

        VMOption periodic = this.collector == Collector.G1 ? option(PERIODIC) : null;
        this.managePeriodic = periodic != null && periodic.isWriteable() && !userSet(periodic) && "0".equals(periodic.getValue());

        if (this.collector == Collector.RETURNS_BY_ITSELF) {
            this.notes.add(names + " returns unused heap by itself; only the native allocators are trimmed");
        }
        if (this.explicitGcDisabled) {
            this.notes.add("explicit collections are disabled (-XX:+DisableExplicitGC): memory is only returned by the collector's own cycles");
        }
        if (this.minHeapBytes > 0 && this.minHeapBytes >= this.maxHeapBytes * 9 / 10) {
            this.notes.add(String.format(Locale.ROOT, "the heap cannot shrink below its minimum size (-Xms %d MB, -Xmx %d MB)",
                    this.minHeapBytes >> 20, this.maxHeapBytes >> 20));
        } else if (this.minHeapBytes > 512L << 20) {
            this.notes.add(String.format(Locale.ROOT, "the heap cannot shrink below -Xms (%d MB)", this.minHeapBytes >> 20));
        }
    }

    static HeapTuning inspect() {
        HotSpotDiagnosticMXBean bean = null;
        try {
            bean = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
        } catch (Throwable ignored) {
            // Not a HotSpot JVM
        }
        return new HeapTuning(bean);
    }

    private static Collector detect(String names) {
        if (names.contains("G1")) {
            return Collector.G1;
        }
        if (names.contains("ZGC") || names.contains("Shenandoah")) {
            return Collector.RETURNS_BY_ITSELF;
        }
        if (names.contains("PS ") || names.contains("Parallel")) {
            return Collector.PARALLEL;
        }
        if (names.contains("Copy") || names.contains("MarkSweepCompact")) {
            return Collector.SERIAL;
        }
        return Collector.UNKNOWN;
    }

    boolean canShrinkHeap() {
        return this.manageRatios && !this.externallyManaged;
    }

    boolean canCollect() {
        return !this.explicitGcDisabled && this.collector != Collector.UNKNOWN;
    }

    List<String> notes() {
        return this.notes;
    }

    boolean tightened() {
        return this.tightened;
    }

    String originalRatios() {
        return this.originalMin + "-" + this.originalMax + "%";
    }

    synchronized void tighten(int maxFreePercent) {
        if (!canShrinkHeap() || changedByOthers()) {
            return;
        }
        int minFree = Math.max(5, maxFreePercent / 3);
        // Minimum first: the JVM requires min <= max at all times.
        set(MIN_FREE, String.valueOf(minFree));
        set(MAX_FREE, String.valueOf(maxFreePercent));
        this.ourMax = String.valueOf(maxFreePercent);
        this.tightened = true;
        if (this.managePeriodic) {
            set(PERIODIC, PERIODIC_MILLIS);
        }
    }

    synchronized void relax() {
        if (!this.tightened || changedByOthers()) {
            return;
        }
        // Maximum first: the JVM requires min <= max at all times.
        set(MAX_FREE, this.originalMax);
        set(MIN_FREE, this.originalMin);
        this.ourMax = this.originalMax;
        this.tightened = false;
    }

    private boolean changedByOthers() {
        if (this.externallyManaged) {
            return true;
        }
        String expected = this.ourMax;
        if (expected != null) {
            VMOption max = option(MAX_FREE);
            if (max != null && !expected.equals(max.getValue())) {
                this.externallyManaged = true;
                this.notes.add("the free-heap ratios were changed by something else at runtime; Silicium no longer adjusts them");
                return true;
            }
        }
        return false;
    }

    private void set(String name, String value) {
        try {
            this.bean.setVMOption(name, value);
        } catch (RuntimeException e) {
            this.externallyManaged = true;
            this.notes.add("could not set " + name + "=" + value + ": " + e.getMessage());
        }
    }

    private VMOption option(String name) {
        if (this.bean == null) {
            return null;
        }
        try {
            return this.bean.getVMOption(name);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private boolean bool(String name) {
        VMOption option = option(name);
        return option != null && Boolean.parseBoolean(option.getValue());
    }

    private long longValue(String name, long fallback) {
        VMOption option = option(name);
        if (option == null) {
            return fallback;
        }
        try {
            return Long.parseLong(option.getValue());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static boolean userSet(VMOption option) {
        return option.getOrigin() != VMOption.Origin.DEFAULT && option.getOrigin() != VMOption.Origin.ERGONOMIC;
    }
}
