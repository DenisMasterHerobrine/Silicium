package dev.denismasterherobrine.silicium.report;

import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.util.Locale;

public record MemorySnapshot(long heapUsed, long heapCommitted, long heapMax, long metaspaceUsed, long nonHeapUsed,
                             long directBytes, long residentBytes) {

    public static MemorySnapshot take() {
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        long metaspace = 0;
        long nonHeap = 0;
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getType() == MemoryType.NON_HEAP) {
                long used = pool.getUsage().getUsed();
                nonHeap += used;
                if (pool.getName().equals("Metaspace")) {
                    metaspace = used;
                }
            }
        }
        long direct = 0;
        for (BufferPoolMXBean pool : ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class)) {
            direct += Math.max(0, pool.getMemoryUsed());
        }
        return new MemorySnapshot(heap.getUsed(), heap.getCommitted(), heap.getMax(), metaspace, nonHeap, direct, residentSetSize());
    }

    public static MemorySnapshot afterGc() {
        for (int i = 0; i < 3; i++) {
            System.gc();
            try {
                Thread.sleep(250L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return take();
    }

    private static long residentSetSize() {
        try {
            //? if >=26.4 {
            /*return ResidentMemory.bytes();
            *///?} else {
            oshi.software.os.OperatingSystem system = new oshi.SystemInfo().getOperatingSystem();
            return system.getProcess(system.getProcessId()).getResidentSetSize();
            //?}
        } catch (Throwable t) {
            return -1L;
        }
    }

    public static String mb(long bytes) {
        return bytes < 0 ? "n/a" : String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
