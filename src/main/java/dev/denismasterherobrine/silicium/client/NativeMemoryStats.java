package dev.denismasterherobrine.silicium.client;

import java.nio.ByteBuffer;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Pointer;
import org.lwjgl.system.jemalloc.JEmalloc;

final class NativeMemoryStats {
    private static final int MALLCTL_ARENAS_ALL = 4096;

    private NativeMemoryStats() {
    }

    static boolean usesJemalloc() {
        return MemoryUtil.getAllocator().getClass().getName().toLowerCase().contains("jemalloc");
    }

    static long lwjglAllocatedBytes() {
        try {
            if (!usesJemalloc()) {
                return -1L;
            }
            try (MemoryStack stack = MemoryStack.stackPush()) {
                ByteBuffer epoch = stack.malloc(8);
                epoch.putLong(0, 1L);
                JEmalloc.je_mallctl("epoch", null, null, epoch);
                ByteBuffer value = stack.calloc(Pointer.POINTER_SIZE);
                PointerBuffer length = stack.mallocPointer(1).put(0, Pointer.POINTER_SIZE);
                if (JEmalloc.je_mallctl("stats.allocated", value, length, null) != 0) {
                    return -1L;
                }
                return Pointer.POINTER_SIZE == 8 ? value.getLong(0) : value.getInt(0) & 0xFFFFFFFFL;
            }
        } catch (Throwable t) {
            return -1L;
        }
    }

    static String purge() {
        if (!usesJemalloc()) {
            return null;
        }
        int error = JEmalloc.je_mallctl("arena." + MALLCTL_ARENAS_ALL + ".purge", null, null, null);
        if (error != 0) {
            throw new IllegalStateException("jemalloc arena purge failed with error " + error);
        }
        return "purged unused pages";
    }
}
