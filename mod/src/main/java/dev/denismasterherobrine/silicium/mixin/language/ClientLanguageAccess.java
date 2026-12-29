package dev.denismasterherobrine.silicium.mixin.language;

import java.util.Map;
import net.minecraft.client.resources.language.ClientLanguage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ClientLanguage.class)
public interface ClientLanguageAccess {
    @Accessor("storage")
    Map<String, String> silicium$storage();

    @Mutable
    @Accessor("storage")
    void silicium$setStorage(Map<String, String> storage);
}
