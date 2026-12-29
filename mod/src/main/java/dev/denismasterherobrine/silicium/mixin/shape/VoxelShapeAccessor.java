package dev.denismasterherobrine.silicium.mixin.shape;

import net.minecraft.core.Direction;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import dev.denismasterherobrine.silicium.shape.VoxelShapeAccess;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(VoxelShape.class)
public abstract class VoxelShapeAccessor implements VoxelShapeAccess {
    @Shadow
    @Final
    protected DiscreteVoxelShape shape;

    @Shadow
    public abstract DoubleList getCoords(Direction.Axis axis);

    @Override
    public DoubleList silicium$coords(Direction.Axis axis) {
        return this.getCoords(axis);
    }

    @Override
    public DiscreteVoxelShape silicium$shape() {
        return this.shape;
    }
}
