package dev.denismasterherobrine.silicium.compat.sable;

import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.share.StateArrays;
import java.util.concurrent.TimeUnit;

public final class SableProperties {
    private static final StateArrays PROPERTIES = new StateArrays(Feature.SABLE_COMPAT,
            "net.minecraft.world.level.block.state.BlockState", "sable$properties", Object[].class);

    static {
        Background.scheduleRepeating(PROPERTIES::releaseIfIdle, 30, TimeUnit.SECONDS);
    }

    private SableProperties() {
    }

    public static void beforeLoad(Object state) {
        PROPERTIES.beforeFill(state);
    }

    public static void afterLoad(Object state) {
        PROPERTIES.afterFill(state);
    }

    public static long shared() {
        return PROPERTIES.shared();
    }
}
