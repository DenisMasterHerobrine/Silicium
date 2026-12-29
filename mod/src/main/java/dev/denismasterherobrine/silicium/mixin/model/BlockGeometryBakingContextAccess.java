package dev.denismasterherobrine.silicium.mixin.model;

import com.mojang.math.Transformation;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.model.geometry.BlockGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = BlockGeometryBakingContext.class, remap = false)
public interface BlockGeometryBakingContextAccess {
    @Accessor("customGeometry")
    IUnbakedGeometry<?> silicium$ownGeometry();

    @Accessor("rootTransform")
    Transformation silicium$ownRootTransform();

    @Accessor("renderTypeHint")
    ResourceLocation silicium$ownRenderTypeHint();

    @Accessor("gui3d")
    boolean silicium$ownGui3d();
}
