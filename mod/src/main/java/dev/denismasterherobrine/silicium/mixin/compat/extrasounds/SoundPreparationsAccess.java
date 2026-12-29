package dev.denismasterherobrine.silicium.mixin.compat.extrasounds;

import java.util.Map;
import net.minecraft.client.resources.sounds.SoundEventRegistration;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(targets = "net.minecraft.client.sounds.SoundManager$Preparations")
public interface SoundPreparationsAccess {
    @Accessor("registry")
    Map<ResourceLocation, WeighedSoundEvents> silicium$registry();

    @Invoker("handleRegistration")
    void silicium$handleRegistration(ResourceLocation event, SoundEventRegistration registration);
}
