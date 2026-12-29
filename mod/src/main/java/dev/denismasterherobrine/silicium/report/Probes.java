package dev.denismasterherobrine.silicium.report;

import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.management.ObjectName;
import net.minecraft.core.SectionPos;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Probes {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final Pattern NMT_CATEGORY = Pattern.compile("^-\\s+(.+?) \\(reserved=(\\d+)KB, committed=(\\d+)KB\\)");
    private static final Pattern NMT_TOTAL = Pattern.compile("^Total: reserved=(\\d+)KB, committed=(\\d+)KB");

    private Probes() {
    }

    public interface Probe {
        void run() throws Exception;
    }

    public static void guard(Map<String, Object> result, String name, Probe probe) {
        try {
            probe.run();
        } catch (Throwable t) {
            result.put("probe." + name, "failed: " + t);
            LOGGER.debug("[Silicium] Benchmark probe {} failed", name, t);
        }
    }

    public static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    public static void addNativeMemoryFigures(Map<String, Object> result) {
        if (!Boolean.getBoolean("silicium.benchmark.nmt")) {
            return;
        }
        guard(result, "nmt", () -> {
            String text = String.valueOf(ManagementFactory.getPlatformMBeanServer().invoke(
                    new ObjectName("com.sun.management:type=DiagnosticCommand"), "vmNativeMemory",
                    new Object[] {new String[] {"summary"}}, new String[] {String[].class.getName()}));
            for (String line : text.split("\\R")) {
                String trimmed = line.trim();
                Matcher total = NMT_TOTAL.matcher(trimmed);
                if (total.find()) {
                    result.put("nmt.total", Long.parseLong(total.group(2)) * 1024);
                    continue;
                }
                Matcher category = NMT_CATEGORY.matcher(trimmed);
                if (category.find()) {
                    result.put("nmt." + category.group(1).replace(" ", ""), Long.parseLong(category.group(3)) * 1024);
                }
            }
        });
    }

    public static void addDataFixerFigures(Map<String, Object> result) {
        guard(result, "dfu", () -> {
            Object fixer = DataFixers.getDataFixer();
            Class<?> upper = Class.forName("com.mojang.datafixers.DataFixerUpper", false, fixer.getClass().getClassLoader());
            if (!upper.isInstance(fixer)) {
                return;
            }
            result.put("dfuRules", ((Map<?, ?>) field(upper, "rules").get(fixer)).size());
            Class<?> fix = Class.forName("com.mojang.datafixers.DataFix", false, upper.getClassLoader());
            Field rule = field(fix, "rule");
            int built = 0;
            List<?> fixes = (List<?>) field(upper, "globalList").get(fixer);
            for (Object each : fixes) {
                if (rule.get(each) != null) {
                    built++;
                }
            }
            result.put("dfuFixes", fixes.size());
            result.put("dfuFixRulesBuilt", built);
        });
    }

    public static void addLightFigures(Map<String, Object> result, String prefix, Level level, LevelLightEngine engine) {
        if (level == null || engine == null) {
            return;
        }
        guard(result, prefix + ".light", () -> {
            long[] counts = new long[4];
            int radius = 32;
            int chunks = 0;
            var center = level.players().isEmpty() ? null : level.players().get(0).chunkPosition();
            int cx = center != null ? chunkX(center) : 0;
            int cz = center != null ? chunkZ(center) : 0;
            for (int x = cx - radius; x <= cx + radius; x++) {
                for (int z = cz - radius; z <= cz + radius; z++) {
                    ChunkAccess chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
                    if (chunk == null) {
                        continue;
                    }
                    chunks++;
                    for (int y = engine.getMinLightSection(); y < engine.getMaxLightSection(); y++) {
                        SectionPos pos = SectionPos.of(x, y, z);
                        count(engine.getLayerListener(LightLayer.SKY), pos, counts);
                        count(engine.getLayerListener(LightLayer.BLOCK), pos, counts);
                    }
                }
            }
            result.put(prefix + ".lightChunks", chunks);
            result.put(prefix + ".lightLayers", counts[0]);
            result.put(prefix + ".lightLayersWithArray", counts[1]);
            result.put(prefix + ".lightLayersUniform", counts[2]);
            result.put(prefix + ".lightLayersUniformZero", counts[3]);
            result.put(prefix + ".lightArrayBytes", counts[1] * 2048);
        });
    }

    private static void count(LayerLightEventListener listener, SectionPos pos, long[] counts) {
        DataLayer layer = listener.getDataLayerData(pos);
        if (layer == null) {
            return;
        }
        counts[0]++;
        if (layer.isDefinitelyHomogenous()) {
            return;
        }
        counts[1]++;
        byte[] data = layer.getData();
        byte first = data[0];
        if ((first & 0xF) != ((first >> 4) & 0xF)) {
            return;
        }
        for (byte b : data) {
            if (b != first) {
                return;
            }
        }
        counts[2]++;
        if (first == 0) {
            counts[3]++;
        }
    }

    private static int chunkX(net.minecraft.world.level.ChunkPos pos) {
        //? if >=26.1 {
        /*return pos.x();
        *///?} else {
        return pos.x;
        //?}
    }

    private static int chunkZ(net.minecraft.world.level.ChunkPos pos) {
        //? if >=26.1 {
        /*return pos.z();
        *///?} else {
        return pos.z;
        //?}
    }
}
