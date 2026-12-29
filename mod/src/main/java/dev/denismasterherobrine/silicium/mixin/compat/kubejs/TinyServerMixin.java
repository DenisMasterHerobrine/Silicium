package dev.denismasterherobrine.silicium.mixin.compat.kubejs;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

// Empty on purpose: makes Mixin process the class for KubeJsServerExtension.
@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.web.KJSHTTPServer")
public abstract class TinyServerMixin {
}
