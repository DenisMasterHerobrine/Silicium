package dev.denismasterherobrine.silicium.mixin.reload;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.denismasterherobrine.silicium.quad.QuadDeduplicator;
//? if <1.21.4 {
import java.util.List;
//?} else {
/*import com.google.common.collect.ImmutableList;
*///?}
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.SimpleBakedModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SimpleBakedModel.Builder.class)
public abstract class SimpleBakedModelBuilderMixin {
    // Runs after other mods' handlers in these methods (Embeddium sets a flag on the quad): they must not change a shared quad.
    //? if <1.21.4 {
    @WrapOperation(method = {"addCulledFace", "addUnculledFace"}, at = @At(value = "INVOKE", target = "Ljava/util/List;add(Ljava/lang/Object;)Z", remap = false))
    private boolean silicium$share(List<Object> faces, Object quad, Operation<Boolean> original) {
        return original.call(faces, quad instanceof BakedQuad baked ? QuadDeduplicator.canonical(baked) : quad);
    }
    //?} else {
    /*@WrapOperation(method = {"addCulledFace", "addUnculledFace"}, at = @At(value = "INVOKE",
            target = "Lcom/google/common/collect/ImmutableList$Builder;add(Ljava/lang/Object;)Lcom/google/common/collect/ImmutableList$Builder;", remap = false))
    private ImmutableList.Builder<Object> silicium$share(ImmutableList.Builder<Object> faces, Object quad, Operation<ImmutableList.Builder<Object>> original) {
        return original.call(faces, quad instanceof BakedQuad baked ? QuadDeduplicator.canonical(baked) : quad);
    }
    *///?}
}
