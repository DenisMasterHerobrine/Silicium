package dev.denismasterherobrine.silicium.mixin.compat.azurelib;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

// Empty on purpose: makes Mixin process the class for AzureKeyframeExtension.
@Pseudo
@Mixin(targets = {"mod.azure.azurelib.rewrite.animation.controller.keyframe.AzKeyframe",
        "mod.azure.azurelib.common.animation.controller.keyframe.AzKeyframe",
        "mod.azure.azurelibarmor.common.animation.controller.keyframe.AzKeyframe"})
public abstract class AzKeyframeMixin {
}
