package dev.denismasterherobrine.silicium.prune;

import dev.denismasterherobrine.silicium.config.SiliciumConfig;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class HiddenContent {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String[] FEATURE_TOGGLES = {
            "com.hlysine.create_connected.config.FeatureToggle", "com.copycatsplus.copycats.config.FeatureToggle"};
    private static final String DYNAMIC_BAKERY = "org.embeddedt.modernfix.duck.IExtendedModelBakery";

    private HiddenContent() {
    }

    static Set<ResourceLocation> collect() {
        if (!bakesOnDemand()) {
            return Set.of();
        }
        Set<ResourceLocation> hidden = new HashSet<>();
        for (String toggle : FEATURE_TOGGLES) {
            collectFeatureConditions(toggle, hidden);
        }
        for (String glob : SiliciumConfig.get().assetHidden()) {
            Pattern pattern = AssetPruning.globToPattern(glob);
            for (ResourceLocation id : BuiltInRegistries.BLOCK.keySet()) {
                if (pattern.matcher(id.toString()).matches()) {
                    hidden.add(id);
                }
            }
            for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
                if (pattern.matcher(id.toString()).matches()) {
                    hidden.add(id);
                }
            }
        }
        return hidden;
    }

    private static boolean bakesOnDemand() {
        try {
            return Class.forName(DYNAMIC_BAKERY, false, HiddenContent.class.getClassLoader()).isAssignableFrom(ModelBakery.class);
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    private static void collectFeatureConditions(String toggle, Set<ResourceLocation> hidden) {
        try {
            Class<?> type = Class.forName(toggle, true, HiddenContent.class.getClassLoader());
            if (type.getField("FEATURE_CONDITIONS").get(null) instanceof Map<?, ?> conditions) {
                conditions.forEach((id, condition) -> {
                    if (id instanceof ResourceLocation location && condition instanceof Supplier<?> supplier
                            && Boolean.FALSE.equals(supplier.get())) {
                        hidden.add(location);
                    }
                });
            }
        } catch (ClassNotFoundException | NoSuchFieldException e) {
            // The mod is not installed, or an older version of it
        } catch (Exception | LinkageError e) {
            LOGGER.debug("[Silicium] Asset pruning: could not read the features of {}", toggle, e);
        }
    }
}
