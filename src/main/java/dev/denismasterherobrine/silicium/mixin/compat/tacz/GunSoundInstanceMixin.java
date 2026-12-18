package dev.denismasterherobrine.silicium.mixin.compat.tacz;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

// Empty on purpose: makes Mixin process the class for TaczSoundExtension.
@Pseudo
@Mixin(targets = "com.tacz.guns.client.sound.GunSoundInstance")
public abstract class GunSoundInstanceMixin {
}
