package dev.denismasterherobrine.silicium.mixin.sound;

import dev.denismasterherobrine.silicium.sound.SoundRelease;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import com.mojang.blaze3d.audio.SoundBuffer;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundBufferLibrary.class)
public abstract class SoundBufferLibraryMixin implements SoundRelease.Library {
    @Shadow
    @Final
    private Map<ResourceLocation, CompletableFuture<SoundBuffer>> cache;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void silicium$register(CallbackInfo ci) {
        SoundRelease.register(this);
    }

    @Inject(method = "getCompleteBuffer", at = @At("HEAD"))
    private void silicium$used(ResourceLocation location, CallbackInfoReturnable<CompletableFuture<SoundBuffer>> cir) {
        SoundRelease.used(location);
    }

    @Inject(method = "preload", at = @At("HEAD"))
    private void silicium$preloaded(Collection<Sound> sounds, CallbackInfoReturnable<CompletableFuture<?>> cir) {
        SoundRelease.preloaded(sounds);
    }

    @Inject(method = "clear", at = @At("HEAD"))
    private void silicium$cleared(CallbackInfo ci) {
        SoundRelease.cleared();
    }

    @Override
    public Map<ResourceLocation, CompletableFuture<SoundBuffer>> silicium$cache() {
        return this.cache;
    }
}
