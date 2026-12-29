package dev.denismasterherobrine.silicium.report;

//? if >=26.4 {
/*import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

// The game no longer brings OSHI since Minecraft 26.4.
final class ResidentMemory {
    // PROCESS_MEMORY_COUNTERS: two 32-bit fields, then pointer-sized ones; the second of those is WorkingSetSize.
    private static final int COUNTERS_SIZE = 72;
    private static final int WORKING_SET = 16;

    private ResidentMemory() {
    }

    static long bytes() throws Throwable {
        Path status = Path.of("/proc/self/status");
        if (Files.isReadable(status)) {
            for (String line : Files.readAllLines(status)) {
                if (line.startsWith("VmRSS:")) {
                    return Long.parseLong(line.replaceAll("[^0-9]", "")) * 1024;
                }
            }
        }
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
            return -1;
        }
        Linker linker = Linker.nativeLinker();
        try (Arena arena = Arena.ofConfined()) {
            SymbolLookup kernel = SymbolLookup.libraryLookup("kernel32", arena);
            MethodHandle process = linker.downcallHandle(kernel.find("GetCurrentProcess").orElseThrow(), FunctionDescriptor.of(ValueLayout.ADDRESS));
            MethodHandle info = linker.downcallHandle(kernel.find("K32GetProcessMemoryInfo").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
            MemorySegment counters = arena.allocate(COUNTERS_SIZE, 8);
            counters.set(ValueLayout.JAVA_INT, 0, COUNTERS_SIZE);
            int ok = (int) info.invoke((MemorySegment) process.invoke(), counters, COUNTERS_SIZE);
            return ok != 0 ? counters.get(ValueLayout.JAVA_LONG, WORKING_SET) : -1;
        }
    }
}
*///?} else {
final class ResidentMemory {
    private ResidentMemory() {
    }
}
//?}
