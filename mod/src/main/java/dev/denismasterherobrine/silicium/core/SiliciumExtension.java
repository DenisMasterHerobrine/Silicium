package dev.denismasterherobrine.silicium.core;

import org.spongepowered.asm.mixin.transformer.ext.IExtension;

// Every Mixin extension of Silicium. Must not reference game classes.
public interface SiliciumExtension extends IExtension {
    // Argentum calls this by name: a class for which it is true may come from its cache on disk, and the extension does not see it then.
    boolean argentumClassOnly(String internalName);
}
