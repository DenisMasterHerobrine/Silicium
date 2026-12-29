package dev.denismasterherobrine.silicium.model;

import dev.denismasterherobrine.silicium.analysis.CompatProbes;
import dev.denismasterherobrine.silicium.analysis.MergedClasses;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Runs while classes are transformed: must not reference game classes.
public final class ModelBakeryAccessGuard {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");

    public static final Set<String> TRIMMABLE_FIELDS = Set.of("modelResources", "unbakedCache", "bakedCache", "topLevelModels");

    private static volatile Map<String, Set<String>> foreignAccess = Map.of();
    private static volatile List<BakeryMapUse.Accessor> accessors = List.of();
    private static Map<String, Set<String>> bakerAccess;

    private ModelBakeryAccessGuard() {
    }

    public static void recordForeignAccess(Map<String, Set<String>> access) {
        foreignAccess = Map.copyOf(access);
        access.forEach((field, mixins) -> LOGGER.info("[Silicium] ModelBakery.{} is used by mixins {}; it will be kept", field, mixins));
    }

    public static void record(BakeryMapUse.Result result) {
        foreignAccess = Map.copyOf(result.blocking());
        accessors = List.copyOf(result.accessors());
        result.blocking().forEach((field, mixins) -> LOGGER.info("[Silicium] ModelBakery.{} is used by mixins {}; it will be kept", field, mixins));
        result.lookupOnly().forEach((field, mixins) -> {
            if (!mixins.isEmpty()) {
                LOGGER.info("[Silicium] ModelBakery.{} is only looked up by mixins {}; it can still be released", field, mixins);
            }
        });
    }

    public static Map<String, Set<String>> foreignAccess() {
        return foreignAccess;
    }

    // The same for the mixins into ModelBakery's inner class that bakes: Silicium has no mixin there.
    public static synchronized Map<String, Set<String>> bakerAccess() {
        if (bakerAccess == null) {
            if (!MergedClasses.installed()) {
                Map<String, Set<String>> all = new HashMap<>();
                TRIMMABLE_FIELDS.forEach(field -> all.put(field, Set.of(MergedClasses.NOT_INSTALLED)));
                bakerAccess = all;
            } else {
                MergedClasses.Merged merged = MergedClasses.take(CompatProbes.MODEL_BAKER_IMPL);
                bakerAccess = merged == null ? Map.of()
                        : BakeryMapUse.classify(merged.node(), TRIMMABLE_FIELDS, Set.of(), merged.innerClassFields()).blocking();
            }
        }
        return bakerAccess;
    }

    public static List<BakeryMapUse.Accessor> accessors() {
        return accessors;
    }
}
