package dev.denismasterherobrine.silicium.mixin.shape;

import dev.denismasterherobrine.silicium.shape.BitSetShapeAccess;
import java.util.BitSet;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(BitSetDiscreteVoxelShape.class)
public abstract class BitSetShapeMixin implements BitSetShapeAccess {
    @Shadow
    @Final
    private BitSet storage;

    @Override
    public BitSet silicium$full() {
        return this.storage;
    }
}
