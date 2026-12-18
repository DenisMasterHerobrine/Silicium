package dev.denismasterherobrine.silicium.mixin.quad;

import dev.denismasterherobrine.silicium.quad.ModelPartInterner;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SimpleBakedModel.class)
public abstract class SimpleBakedModelMixin {
    @Shadow
    @Final
    @Mutable
    protected ItemTransforms transforms;

    @Shadow
    @Final
    @Mutable
    protected ChunkRenderTypeSet blockRenderTypes;

    @Shadow
    @Final
    @Mutable
    protected List<RenderType> itemRenderTypes;

    @Shadow
    @Final
    @Mutable
    protected List<RenderType> fabulousItemRenderTypes;

    @Shadow
    @Final
    protected List<BakedQuad> unculledFaces;

    @Shadow
    @Final
    protected Map<Direction, List<BakedQuad>> culledFaces;

    @Inject(method = "<init>(Ljava/util/List;Ljava/util/Map;ZZZLnet/minecraft/client/renderer/texture/TextureAtlasSprite;"
            + "Lnet/minecraft/client/renderer/block/model/ItemTransforms;Lnet/minecraft/client/renderer/block/model/ItemOverrides;"
            + "Lnet/neoforged/neoforge/client/RenderTypeGroup;)V", at = @At("RETURN"))
    private void silicium$shareParts(CallbackInfo ci) {
        if (ModelPartInterner.active()) {
            this.transforms = ModelPartInterner.transforms(this.transforms);
            this.blockRenderTypes = ModelPartInterner.renderTypes(this.blockRenderTypes);
            this.itemRenderTypes = ModelPartInterner.renderTypeList(this.itemRenderTypes);
            this.fabulousItemRenderTypes = ModelPartInterner.renderTypeList(this.fabulousItemRenderTypes);
            silicium$trim(this.unculledFaces);
            if (this.culledFaces != null) {
                this.culledFaces.values().forEach(SimpleBakedModelMixin::silicium$trim);
            }
        }
    }

    @Unique
    private static void silicium$trim(List<BakedQuad> faces) {
        if (faces instanceof ArrayList<BakedQuad> list) {
            list.trimToSize();
        }
    }
}
