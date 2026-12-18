package dev.denismasterherobrine.silicium.mixin.compat.jei;

import it.unimi.dsi.fastutil.objects.Reference2ObjectMap;
import java.util.Optional;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(DataComponentPatch.class)
public interface DataComponentPatchAccess {
    @Accessor("map")
    Reference2ObjectMap<DataComponentType<?>, Optional<?>> silicium$map();
}
