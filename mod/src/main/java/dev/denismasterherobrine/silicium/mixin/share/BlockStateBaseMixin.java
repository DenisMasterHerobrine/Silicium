package dev.denismasterherobrine.silicium.mixin.share;

import dev.denismasterherobrine.silicium.share.BlockCacheSharing;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateBaseMixin {
    @Inject(method = "initCache", at = @At("RETURN"))
    private void silicium$shareCache(CallbackInfo ci) {
        BlockCacheSharing.share((BlockBehaviour.BlockStateBase) (Object) this);
    }
}
