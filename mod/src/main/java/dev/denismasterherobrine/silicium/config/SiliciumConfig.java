package dev.denismasterherobrine.silicium.config;

import dev.denismasterherobrine.silicium.core.Feature;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import dev.denismasterherobrine.silicium.platform.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SiliciumConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String FILE_NAME = "silicium.properties";
    private static final int DEFAULT_MAX_FREE_HEAP_PERCENT = 30;

    public enum Mode {
        AUTO,
        ON,
        OFF;

        static Mode parse(String value, Mode fallback) {
            if (value == null) {
                return fallback;
            }
            return switch (value.trim().toLowerCase(Locale.ROOT)) {
                case "auto" -> AUTO;
                case "on", "true", "force", "yes" -> ON;
                case "off", "false", "no" -> OFF;
                default -> fallback;
            };
        }
    }

    public enum LowRamMode {
        AUTO,
        ON,
        OFF;

        static LowRamMode parse(String value) {
            if (value == null) {
                return AUTO;
            }
            return switch (value.trim().toLowerCase(Locale.ROOT)) {
                case "on", "true", "yes", "always" -> ON;
                case "off", "false", "no", "never" -> OFF;
                default -> AUTO;
            };
        }
    }

    private static volatile SiliciumConfig instance;

    private final Map<Feature, Mode> featureModes = new EnumMap<>(Feature.class);
    private final boolean disableAll;
    private final boolean analysisCache;
    private final boolean verbose;
    private final int maxFreeHeapPercent;
    private final LowRamMode lowRamMode;
    private final java.util.List<String> assetKeep;
    private final java.util.List<String> assetHidden;
    private final java.util.List<String> assetExplain;

    private SiliciumConfig(Properties props) {
        this.disableAll = Boolean.parseBoolean(System.getProperty("silicium.disableAll", "false"));
        for (Feature feature : Feature.values()) {
            String key = "features." + feature.id();
            this.featureModes.put(feature, Mode.parse(override(key, props.getProperty(key)), Mode.AUTO));
        }
        this.analysisCache = Boolean.parseBoolean(override("analysis.cache", props.getProperty("analysis.cache", "true")));
        this.verbose = Boolean.parseBoolean(override("debug.verbose", props.getProperty("debug.verbose", "false")));
        this.maxFreeHeapPercent = parseInt(override("memory.maxFreeHeapPercent", props.getProperty("memory.maxFreeHeapPercent")),
                DEFAULT_MAX_FREE_HEAP_PERCENT, 10, 70);
        this.lowRamMode = this.disableAll ? LowRamMode.OFF
                : LowRamMode.parse(override("memory.lowRamMode", props.getProperty("memory.lowRamMode")));
        this.assetKeep = list(override("assets.keep", props.getProperty("assets.keep", "")));
        this.assetHidden = list(override("assets.hidden", props.getProperty("assets.hidden", "")));
        this.assetExplain = list(override("assets.explain", props.getProperty("assets.explain", "")));
    }

    private static java.util.List<String> list(String value) {
        return value == null ? java.util.List.of() : java.util.Arrays.stream(value.split(","))
                .map(String::trim).filter(entry -> !entry.isEmpty()).toList();
    }

    private static int parseInt(String value, int fallback, int min, int max) {
        if (value == null) {
            return fallback;
        }
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(value.trim())));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String override(String key, String value) {
        String sys = System.getProperty("silicium." + key);
        return sys != null ? sys : value;
    }

    public static SiliciumConfig get() {
        SiliciumConfig config = instance;
        if (config == null) {
            synchronized (SiliciumConfig.class) {
                config = instance;
                if (config == null) {
                    instance = config = load();
                }
            }
        }
        return config;
    }

    public Mode mode(Feature feature) {
        return this.disableAll ? Mode.OFF : this.featureModes.get(feature);
    }

    public boolean disableAll() {
        return this.disableAll;
    }

    public boolean analysisCache() {
        return this.analysisCache;
    }

    public boolean verbose() {
        return this.verbose;
    }

    public int maxFreeHeapPercent() {
        return this.maxFreeHeapPercent;
    }

    public LowRamMode lowRamMode() {
        return this.lowRamMode;
    }

    public java.util.List<String> assetKeep() {
        return this.assetKeep;
    }

    public java.util.List<String> assetHidden() {
        return this.assetHidden;
    }

    public java.util.List<String> assetExplain() {
        return this.assetExplain;
    }

    public static Path siliciumDir() {
        return Platform.configDir().resolve("silicium");
    }

    public static Path cacheDir() {
        return Platform.gameDir().resolve("silicium-cache");
    }

    public static Path cacheFile(String name) {
        try {
            Files.deleteIfExists(siliciumDir().resolve(name));
        } catch (IOException e) {
            LOGGER.debug("[Silicium] Could not delete the old {}", name, e);
        }
        return cacheDir().resolve(name);
    }

    private static SiliciumConfig load() {
        Path file = Platform.configDir().resolve(FILE_NAME);
        Properties props = new Properties();
        if (Files.isRegularFile(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                props.load(reader);
            } catch (IOException | IllegalArgumentException e) {
                LOGGER.warn("Could not read {}, using defaults", file, e);
            }
        }
        SiliciumConfig config = new SiliciumConfig(props);
        try {
            config.write(file, props);
        } catch (IOException e) {
            LOGGER.warn("Could not write {}", file, e);
        }
        return config;
    }

    private void write(Path file, Properties props) throws IOException {
        StringBuilder out = new StringBuilder();
        out.append("# Silicium configuration\n");
        out.append("#\n");
        out.append("# Feature modes:\n");
        out.append("#   auto - enabled unless Silicium's analysis of the installed mods finds a conflict (default)\n");
        out.append("#   on   - enabled even when the analysis reports a conflict (runtime self-checks still apply)\n");
        out.append("#   off  - disabled\n");
        out.append("# The analysis results and the reason for every decision are written to logs/silicium-analysis.txt\n\n");
        for (Feature feature : Feature.values()) {
            String key = "features." + feature.id();
            out.append("# ").append(feature.description()).append('\n');
            out.append(key).append('=').append(props.getProperty(key, "auto")).append("\n\n");
        }
        out.append("# memory_return: share of the heap kept free when unused memory is given back to the operating system\n");
        out.append("# (10-70, the JVM's own default is 70). Lower values return more; the heap still grows when the game needs it.\n");
        out.append("memory.maxFreeHeapPercent=").append(props.getProperty("memory.maxFreeHeapPercent",
                String.valueOf(DEFAULT_MAX_FREE_HEAP_PERCENT))).append("\n\n");
        out.append("# Low-RAM mode frees more memory at a small cost in CPU time or an occasional hitch:\n");
        out.append("#   auto - whenever the heap or the computer's RAM is actually running low (default)\n");
        out.append("#   on   - always\n");
        out.append("#   off  - never\n");
        out.append("memory.lowRamMode=").append(props.getProperty("memory.lowRamMode", "auto")).append("\n\n");
        out.append("# asset_pruning: textures that are never left out of an atlas, separated by commas. Each is namespace:path as the\n");
        out.append("# game names the texture (no textures/ folder, no .png), with * for any text, e.g. mymod:block/*, *:item/tool_*\n");
        out.append("assets.keep=").append(props.getProperty("assets.keep", "")).append("\n\n");
        out.append("# asset_pruning: blocks and items that are registered but that players cannot get in this pack, written the same way\n");
        out.append("# (e.g. create_connected:fan_*). Their textures are only loaded when one is shown after all. Needs ModernFix's dynamic\n");
        out.append("# resources; content that should be gone for good is better removed (Dominion Annihilator).\n");
        out.append("assets.hidden=").append(props.getProperty("assets.hidden", "")).append("\n\n");
        out.append("# asset_pruning: textures to find out about, written the same way. logs/silicium-assets.txt then names the models, blocks,\n");
        out.append("# items or code that use them. Leave empty otherwise: the pack is walked at every start while this is set.\n");
        out.append("assets.explain=").append(props.getProperty("assets.explain", "")).append("\n\n");
        out.append("# Cache the bytecode analysis of mod jars between launches (only changed jars are re-scanned)\n");
        out.append("analysis.cache=").append(props.getProperty("analysis.cache", "true")).append("\n\n");
        out.append("# Log every analysis finding instead of a summary\n");
        out.append("debug.verbose=").append(props.getProperty("debug.verbose", "false")).append('\n');

        String text = out.toString();
        if (Files.isRegularFile(file) && Files.readString(file, StandardCharsets.UTF_8).equals(text)) {
            return;
        }
        Files.createDirectories(file.getParent());
        try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            writer.write(text);
        }
    }
}
