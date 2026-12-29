package dev.denismasterherobrine.silicium.shape;

import net.minecraft.core.Direction;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;

public interface VoxelShapeAccess {
    DiscreteVoxelShape silicium$shape();

    DoubleList silicium$coords(Direction.Axis axis);
}
