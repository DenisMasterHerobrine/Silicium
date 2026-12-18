package dev.denismasterherobrine.silicium.mixin.compat.geckolib;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

// Empty on purpose: makes Mixin process the class for GeckoKeyframeExtension.
@Pseudo
@Mixin(targets = "software.bernie.geckolib.animation.keyframe.Keyframe")
public abstract class GeckoKeyframeMixin {
}
