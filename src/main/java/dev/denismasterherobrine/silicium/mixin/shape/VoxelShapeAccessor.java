package dev.denismasterherobrine.silicium.mixin.shape;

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

    @Override
    public DiscreteVoxelShape silicium$shape() {
        return this.shape;
    }
}
