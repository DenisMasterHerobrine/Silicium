package dev.denismasterherobrine.silicium.coremod;

import cpw.mods.modlauncher.api.ITransformer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforgespi.coremod.ICoreMod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SiliciumCoreMod implements ICoreMod {
    static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int GAME_LAMBDA_MIN = 10;
    private static final int MOD_LAMBDA_MIN = 4;

    @Override
    public Iterable<? extends ITransformer<?>> getTransformers() {
        try {
            return create();
        } catch (Throwable t) {
            LOGGER.error("[Silicium] The class transformer could not be set up; nothing is transformed", t);
            CoremodState.publish(Set.of(), Set.of(), 0, "failed: " + t);
            return List.of();
        }
    }

    private static List<ITransformer<?>> create() {
        CoremodConfig config = CoremodConfig.load();
        if (config.disableAll()) {
            CoremodState.publish(Set.of(), Set.of(), 0, "off (silicium.disableAll)");
            return List.of();
        }
        if ("DEDICATED_SERVER".equals(dist())) {
            // Client only: recomputing frames on a dedicated server could load client classes.
            String summary = "off on dedicated servers (class frames would be recomputed against client-only classes)";
            CoremodState.publish(Set.of(), Set.of(), 0, summary);
            LOGGER.info("[Silicium] Class transformer: {}", summary);
            return List.of();
        }
        if (LoadingModList.get().getModFileById("silicium") == null) {
            // NeoForge drops all mods if one cannot be loaded, but not this jar: changed classes would miss Silicium's.
            String summary = "off: Silicium itself is not loaded, the mod loader found errors";
            CoremodState.publish(Set.of(), Set.of(), 0, summary);
            LOGGER.info("[Silicium] Class transformer: {}", summary);
            return List.of();
        }
        boolean pixels = config.allowed("sprite_compression");
        boolean vertices = config.allowed("quad_compression");
        boolean lambdas = config.allowed("lazy_lambdas");
        int gameMin = Integer.getInteger("silicium.coremod.gameLambdaMin", GAME_LAMBDA_MIN);
        int modMin = Integer.getInteger("silicium.coremod.modLambdaMin", MOD_LAMBDA_MIN);
        ClassIndex.Result index = ClassIndex.build();

        Map<String, Integer> actions = new HashMap<>();
        Set<String> pixelReaders = new TreeSet<>();
        Set<String> vertexReaders = new TreeSet<>();
        int[] lambdaClasses = new int[3];
        index.classes().forEach((name, info) -> {
            int flags = info.flags();
            if ((flags & ClassIndex.MIXIN) != 0) {
                return; // merged into other classes; Silicium's Mixin extensions handle those
            }
            if (!index.resolvable(info)) {
                if ((flags & ClassIndex.LAMBDAS) != 0) {
                    lambdaClasses[2]++;
                }
                return;
            }
            int changes = 0;
            if (pixels && (flags & ClassIndex.PIXELS_GET) != 0 && (flags & ClassIndex.PIXELS_PUT) == 0) {
                changes |= ClassIndex.PIXELS_GET;
                pixelReaders.add(name);
            }
            if (vertices && (flags & ClassIndex.VERTICES_GET) != 0 && (flags & ClassIndex.VERTICES_PUT) == 0) {
                changes |= ClassIndex.VERTICES_GET;
                vertexReaders.add(name);
            }
            if (lambdas && (flags & ClassIndex.LAMBDAS) != 0 && info.lambdas() >= ((flags & ClassIndex.GAME) != 0 ? gameMin : modMin)) {
                changes |= ClassIndex.LAMBDAS;
                lambdaClasses[0]++;
                lambdaClasses[1] += info.lambdas();
            }
            if (changes != 0) {
                actions.put(name, changes);
            }
        });

        List<ITransformer<?>> transformers = new ArrayList<>();
        if (!actions.isEmpty()) {
            transformers.add(new SiliciumTransformer(actions));
        }
        String summary = String.format("%d mod files (%d scanned) in %d ms: raw reads redirected in %d classes (pixels %d, vertices %d); "
                        + "%d lambdas in %d classes made without a class of their own (%d classes left alone: they refer to missing classes)",
                index.files(), index.scannedFiles(), index.millis(), pixelReaders.size() + vertexReaders.size(), pixelReaders.size(),
                vertexReaders.size(), lambdaClasses[1], lambdaClasses[0], lambdaClasses[2]);
        CoremodState.publish(pixelReaders, vertexReaders, lambdaClasses[1], summary);
        LOGGER.info("[Silicium] Class transformer: {}", summary);
        if (lambdaClasses[2] > 0) {
            LOGGER.info("[Silicium] Class transformer: packages referred to but not provided by any mod or library: {}",
                    String.join(", ", index.unknownPackages(15)));
        }
        return transformers;
    }

    private static String dist() {
        try {
            return ((Enum<?>) net.neoforged.fml.loading.FMLLoader.class.getMethod("getDist").invoke(null)).name();
        } catch (Throwable t) {
            return null;
        }
    }
}
