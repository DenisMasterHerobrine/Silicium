package dev.denismasterherobrine.silicium.launch;

import java.util.regex.Pattern;
import java.util.regex.Matcher;
import java.nio.charset.StandardCharsets;
import java.io.InputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.ILaunchContext;
import net.neoforged.neoforgespi.locating.IDiscoveryPipeline;
import net.neoforged.neoforgespi.locating.IModFileCandidateLocator;
import net.neoforged.neoforgespi.locating.IncompatibleFileReporting;
import net.neoforged.neoforgespi.locating.ModFileDiscoveryAttributes;
import org.slf4j.LoggerFactory;

// Loaded by FML 4 to 6 (ModLauncher) and FML 10 and later: anything only one of them has goes through reflection.
public final class NeoForgeLocator implements IModFileCandidateLocator {
    @Override
    public void findCandidates(ILaunchContext context, IDiscoveryPipeline pipeline) {
        String minecraft;
        try {
            minecraft = minecraftVersion();
        } catch (ReflectiveOperationException | RuntimeException e) {
            LoggerFactory.getLogger("Silicium").error("[Silicium] Could not tell the Minecraft version; Silicium does nothing", e);
            return;
        }
        Path jar = NestedMod.extract(minecraft, "neoforge", FMLPaths.GAMEDIR.get());
        if (jar != null) {
            pipeline.addPath(jar, ModFileDiscoveryAttributes.DEFAULT.withLocator(this), IncompatibleFileReporting.WARN_ALWAYS);
        }
    }

    private static String minecraftVersion() throws ReflectiveOperationException {
        Object versions;
        try {
            versions = FMLLoader.class.getMethod("versionInfo").invoke(null);
        } catch (NoSuchMethodException e) {
            Object loader = FMLLoader.class.getMethod("getCurrent").invoke(null);
            versions = FMLLoader.class.getMethod("getVersionInfo").invoke(loader);
        }
        Method mcVersion = versions.getClass().getMethod("mcVersion");
        String version = (String) mcVersion.invoke(versions);
        return version != null ? version : fromGame();
    }

    // FML 11 and later only know the version this early when the launcher passes it; development runs do not.
    private static String fromGame() {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        try (InputStream in = loader != null ? loader.getResourceAsStream("version.json") : null) {
            Matcher id = in == null ? null : Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"").matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            if (id != null && id.find()) {
                return id.group(1);
            }
        } catch (IOException e) {
            throw new IllegalStateException("could not read the game's version.json", e);
        }
        throw new IllegalStateException("the loader does not know the version and there is no version.json");
    }

    @Override
    public String toString() {
        return "silicium mod for this game version";
    }
}
