package dev.denismasterherobrine.silicium.mixin.shape;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.denismasterherobrine.silicium.shape.ShapeSharing;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Shapes.class)
public abstract class ShapesMixin {
    @ModifyReturnValue(method = "create(DDDDDD)Lnet/minecraft/world/phys/shapes/VoxelShape;", at = @At("RETURN"))
    private static VoxelShape silicium$shareCreated(VoxelShape shape) {
        return ShapeSharing.share(shape);
    }

    @ModifyReturnValue(method = "join", at = @At("RETURN"))
    private static VoxelShape silicium$shareJoined(VoxelShape shape) {
        return ShapeSharing.share(shape);
    }
}
