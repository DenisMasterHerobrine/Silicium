package dev.denismasterherobrine.silicium.compat.owo;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Called from the ItemStack constructor: must not reference game classes.
public final class OwoCompat {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int UNDECIDED = 0;
    private static final int SKIP = 1;
    private static final int KEEP = 2;

    private static volatile int decision;

    private OwoCompat() {
    }

    public static boolean skipDerivedComponents() {
        int d = decision;
        return (d != UNDECIDED ? d : decide()) == SKIP;
    }

    private static synchronized int decide() {
        if (decision == UNDECIDED) {
            FeatureManager.Status status = FeatureManager.peek(Feature.OWO_COMPAT);
            boolean skip = status != null && status.enabled() && !FeatureManager.isRuntimeDisabled(Feature.OWO_COMPAT);
            decision = skip ? SKIP : KEEP;
            if (skip) {
                LOGGER.info("[Silicium] owo-lib: item stacks are created without derived component maps (no mod derives stack components)");
            } else if (status == null) {
                LOGGER.info("[Silicium] owo-lib: the first item stack was created before the mod analysis finished; "
                        + "owo's derived component maps stay for this session");
            }
        }
        return decision;
    }

    public static boolean skipping() {
        return decision == SKIP;
    }
}
