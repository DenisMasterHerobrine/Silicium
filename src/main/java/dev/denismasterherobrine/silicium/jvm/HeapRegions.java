package dev.denismasterherobrine.silicium.jvm;

import com.sun.management.HotSpotDiagnosticMXBean;
import com.sun.management.VMOption;
import java.lang.management.ManagementFactory;

public final class HeapRegions {
    private static final long REGION_BYTES = readRegionSize();
    private static final int ARRAY_OVERHEAD = 64;

    private HeapRegions() {
    }

    public static long regionBytes() {
        return REGION_BYTES;
    }

    public static int compactArrayBytes(int preferredBytes) {
        if (REGION_BYTES <= 0) {
            return preferredBytes;
        }
        return (int) Math.min(preferredBytes, REGION_BYTES / 2 - ARRAY_OVERHEAD);
    }

    private static long readRegionSize() {
        try {
            HotSpotDiagnosticMXBean bean = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
            VMOption g1 = bean.getVMOption("UseG1GC");
            if (!Boolean.parseBoolean(g1.getValue())) {
                return 0;
            }
            return Long.parseLong(bean.getVMOption("G1HeapRegionSize").getValue());
        } catch (Throwable t) {
            return 0;
        }
    }
}
