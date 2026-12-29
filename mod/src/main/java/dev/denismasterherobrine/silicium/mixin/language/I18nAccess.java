package dev.denismasterherobrine.silicium.mixin.language;

import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(I18n.class)
public interface I18nAccess {
    @Invoker("setLanguage")
    static void silicium$setLanguage(Language language) {
        throw new AssertionError();
    }
}
