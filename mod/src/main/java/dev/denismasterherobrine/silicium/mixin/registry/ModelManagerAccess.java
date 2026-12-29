package dev.denismasterherobrine.silicium.mixin.registry;

import java.util.Map;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ModelManager.class)
public interface ModelManagerAccess {
    @Accessor("bakedRegistry")
    Map<ModelResourceLocation, BakedModel> silicium$bakedRegistry();
}
