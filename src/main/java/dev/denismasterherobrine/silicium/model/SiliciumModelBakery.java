package dev.denismasterherobrine.silicium.model;

import java.util.Map;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.resources.ResourceLocation;

public interface SiliciumModelBakery {
    ModelTrimmer.Result silicium$trim(boolean modelResources, boolean unbakedCache, boolean bakedCache, boolean topLevelModels);

    boolean silicium$isTrimmed();

    Map<ModelResourceLocation, UnbakedModel> silicium$topLevelModels();

    Map<ResourceLocation, UnbakedModel> silicium$unbakedCache();

    UnbakedModel silicium$getModel(ResourceLocation location);

    int silicium$releaseRebuilt();
}
