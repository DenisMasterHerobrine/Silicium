package dev.denismasterherobrine.silicium.mixin.compat.extrasounds;

import com.google.gson.Gson;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SoundManager.class)
public interface SoundManagerAccess {
    @Accessor("GSON")
    static Gson silicium$gson() {
        throw new AssertionError();
    }
}
