package dev.denismasterherobrine.silicium.mixin.compat.azurelib;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

// Empty on purpose: makes Mixin process the class for AzureKeyframeExtension.
@Pseudo
@Mixin(targets = "mod.azure.azurelib.core.keyframe.Keyframe")
public abstract class AzureKeyframeMixin {
}
