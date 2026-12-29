package dev.denismasterherobrine.silicium.mixin.compat.sable;

import dev.denismasterherobrine.silicium.compat.sable.SableProperties;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BlockState.class, priority = 2000)
public abstract class BlockStatePropertiesMixin {
    private static final String LOAD = "sable$loadProperties(Lnet/minecraft/world/level/block/state/StateDefinition;"
            + "Ldev/ryanhcode/sable/physics/config/block_properties/PhysicsBlockPropertiesDefinition;)V";

    @Inject(method = LOAD, at = @At("HEAD"), require = 0)
    private void silicium$unshare(CallbackInfo ci) {
        SableProperties.beforeLoad(this);
    }

    @Inject(method = LOAD, at = @At("TAIL"), require = 0)
    private void silicium$share(CallbackInfo ci) {
        SableProperties.afterLoad(this);
    }
}
