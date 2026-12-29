package dev.denismasterherobrine.silicium.mixin.sound;

import com.mojang.blaze3d.audio.SoundBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SoundBuffer.class)
public interface SoundBufferAccess {
    @Accessor("hasAlBuffer")
    boolean silicium$hasAlBuffer();

    @Accessor("hasAlBuffer")
    void silicium$setHasAlBuffer(boolean value);

    @Accessor("alBuffer")
    int silicium$alBuffer();
}
