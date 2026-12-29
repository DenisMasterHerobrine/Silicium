package dev.denismasterherobrine.silicium.mixin.quad;

import dev.denismasterherobrine.silicium.quad.QuadState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(BakedQuad.class)
public abstract class BakedQuadStateMixin implements QuadState {
    @Override
    public boolean silicium$sameState(BakedQuad other) {
        return true;
    }

    @Override
    public int silicium$stateHash() {
        return 0;
    }
}
