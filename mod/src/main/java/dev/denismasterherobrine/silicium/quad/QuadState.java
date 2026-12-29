package dev.denismasterherobrine.silicium.quad;

import net.minecraft.client.renderer.block.model.BakedQuad;

// The fields other mods add to BakedQuad and set from outside. QuadStateCheckExtension fills in both methods.
public interface QuadState {
    boolean silicium$sameState(BakedQuad other);

    int silicium$stateHash();
}
