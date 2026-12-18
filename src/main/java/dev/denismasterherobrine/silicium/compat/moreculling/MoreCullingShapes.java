package dev.denismasterherobrine.silicium.compat.moreculling;

import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.share.StateArrays;
import java.util.concurrent.TimeUnit;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class MoreCullingShapes {
    private static final StateArrays SHAPES = new StateArrays(Feature.MORECULLING_COMPAT,
            "net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase", "moreculling$cullingShapesByFace", VoxelShape[].class);

    static {
        Background.scheduleRepeating(SHAPES::releaseIfIdle, 30, TimeUnit.SECONDS);
    }

    private MoreCullingShapes() {
    }

    public static void beforeInit(Object state) {
        SHAPES.beforeFill(state);
    }

    public static void afterInit(Object state) {
        SHAPES.afterFill(state);
    }

    public static long shared() {
        return SHAPES.shared();
    }
}
