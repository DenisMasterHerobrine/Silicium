package dev.denismasterherobrine.silicium.jvm;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.management.MBeanOperationInfo;
import javax.management.ObjectName;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class NativeTrim {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String DIAGNOSTIC_COMMAND = "com.sun.management:type=DiagnosticCommand";
    private static final String TRIM_GLIBC = "systemTrimNativeHeap";

    public interface Trimmer {
        String trim() throws Exception;
    }

    private static final Map<String, Trimmer> TRIMMERS = new ConcurrentHashMap<>();
    private static volatile Boolean glibcAvailable;

    private NativeTrim() {
    }

    public static void register(String name, Trimmer trimmer) {
        TRIMMERS.put(name, trimmer);
    }

    static List<String> trimAll() {
        List<String> results = new ArrayList<>();
        if (glibc()) {
            try {
                Object text = ManagementFactory.getPlatformMBeanServer().invoke(new ObjectName(DIAGNOSTIC_COMMAND), TRIM_GLIBC,
                        new Object[] {new String[0]}, new String[] {String[].class.getName()});
                results.add("glibc: " + summarize(String.valueOf(text)));
            } catch (Exception e) {
                glibcAvailable = false;
                LOGGER.debug("[Silicium] glibc trim failed", e);
            }
        }
        results.addAll(trimRegistered());
        return results;
    }

    // Unlike glibc's trim these do not hold up threads that allocate.
    static List<String> trimRegistered() {
        List<String> results = new ArrayList<>();
        TRIMMERS.forEach((name, trimmer) -> {
            try {
                String result = trimmer.trim();
                if (result != null) {
                    results.add(name + ": " + result);
                }
            } catch (Throwable t) {
                TRIMMERS.remove(name);
                LOGGER.debug("[Silicium] {} trim failed, not trying again", name, t);
            }
        });
        return results;
    }

    private static boolean glibc() {
        Boolean available = glibcAvailable;
        if (available == null) {
            available = false;
            if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux")) {
                try {
                    for (MBeanOperationInfo op : ManagementFactory.getPlatformMBeanServer()
                            .getMBeanInfo(new ObjectName(DIAGNOSTIC_COMMAND)).getOperations()) {
                        if (op.getName().equals(TRIM_GLIBC)) {
                            available = true;
                            break;
                        }
                    }
                } catch (Exception ignored) {
                    // No diagnostic commands on this JVM
                }
            }
            glibcAvailable = available;
        }
        return available;
    }

    private static String summarize(String output) {
        int rss = output.indexOf("RSS");
        String line = rss >= 0 ? output.substring(rss) : output;
        return line.replaceAll("\\s+", " ").trim();
    }
}
