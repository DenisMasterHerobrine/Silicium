package dev.denismasterherobrine.silicium.mixin.share;

import dev.denismasterherobrine.silicium.share.NamespaceSharing;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ResourceLocation.class)
public abstract class ResourceLocationMixin {
    @ModifyVariable(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/lang/Object;<init>()V", shift = At.Shift.AFTER),
            argsOnly = true, ordinal = 0)
    private String silicium$shareNamespace(String namespace) {
        return NamespaceSharing.namespace(namespace);
    }
}
