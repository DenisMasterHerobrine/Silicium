package dev.denismasterherobrine.silicium.mixin.model;

import java.util.List;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.ItemOverride;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BlockModel.class)
public interface BlockModelAccess {
    @Accessor("elements")
    List<BlockElement> silicium$ownElements();

    @Accessor("guiLight")
    BlockModel.GuiLight silicium$ownGuiLight();

    @Accessor("transforms")
    ItemTransforms silicium$ownTransforms();

    @Accessor("overrides")
    List<ItemOverride> silicium$ownOverrides();
}
