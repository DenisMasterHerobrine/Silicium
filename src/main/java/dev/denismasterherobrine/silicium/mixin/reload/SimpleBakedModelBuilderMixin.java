package dev.denismasterherobrine.silicium.mixin.reload;

import dev.denismasterherobrine.silicium.quad.QuadDeduplicator;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.SimpleBakedModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(SimpleBakedModel.Builder.class)
public abstract class SimpleBakedModelBuilderMixin {
    @ModifyVariable(method = "addCulledFace", at = @At("HEAD"), argsOnly = true)
    private BakedQuad silicium$shareCulled(BakedQuad quad) {
        return QuadDeduplicator.canonical(quad);
    }

    @ModifyVariable(method = "addUnculledFace", at = @At("HEAD"), argsOnly = true)
    private BakedQuad silicium$shareUnculled(BakedQuad quad) {
        return QuadDeduplicator.canonical(quad);
    }
}
