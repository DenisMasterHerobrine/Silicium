package dev.denismasterherobrine.silicium.mixin.stateid;

import dev.denismasterherobrine.silicium.stateid.StateIdHolder;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateIdMixin implements StateIdHolder {
    @Unique
    private int silicium$idPlusOne;

    @Override
    public int silicium$stateId() {
        return this.silicium$idPlusOne - 1;
    }

    @Override
    public void silicium$setStateId(int id) {
        this.silicium$idPlusOne = id + 1;
    }
}
