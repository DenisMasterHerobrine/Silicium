package dev.denismasterherobrine.silicium.coremod;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;
import net.neoforged.fml.loading.FMLPaths;

// Reads config/silicium.properties like Silicium's SiliciumConfig: keep the two in sync.
final class CoremodConfig {
    private final Properties properties = new Properties();
    private final boolean disableAll;

    private CoremodConfig() {
        this.disableAll = Boolean.parseBoolean(System.getProperty("silicium.disableAll", "false"));
        Path file = FMLPaths.CONFIGDIR.get().resolve("silicium.properties");
        if (Files.isRegularFile(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                this.properties.load(reader);
            } catch (IOException | IllegalArgumentException e) {
                // Silicium reports an unreadable file itself and uses the defaults, like here
            }
        }
    }

    static CoremodConfig load() {
        return new CoremodConfig();
    }

    boolean disableAll() {
        return this.disableAll;
    }

    boolean allowed(String featureId) {
        if (this.disableAll) {
            return false;
        }
        String key = "features." + featureId;
        String value = System.getProperty("silicium." + key, this.properties.getProperty(key, "auto"));
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "off", "false", "no" -> false;
            default -> true;
        };
    }

    boolean flag(String key, boolean fallback) {
        String value = System.getProperty("silicium." + key, this.properties.getProperty(key));
        return value == null ? fallback : Boolean.parseBoolean(value.trim());
    }
}
