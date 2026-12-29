package dev.denismasterherobrine.silicium.mixin.leak;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.denismasterherobrine.silicium.leak.LanguageReferences;
import java.lang.ref.WeakReference;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(TranslatableContents.class)
public abstract class TranslatableContentsMixin {
    @Unique
    private WeakReference<Language> silicium$decomposedWith;

    @WrapOperation(method = "decompose", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/network/chat/contents/TranslatableContents;decomposedWith:Lnet/minecraft/locale/Language;"))
    private Language silicium$readWeakly(TranslatableContents contents, Operation<Language> original) {
        Language strong = original.call(contents);
        if (strong != null) {
            return strong;
        }
        WeakReference<Language> ref = this.silicium$decomposedWith;
        return ref != null ? ref.get() : null;
    }

    @WrapOperation(method = "decompose", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/network/chat/contents/TranslatableContents;decomposedWith:Lnet/minecraft/locale/Language;"))
    private void silicium$writeWeakly(TranslatableContents contents, Language language, Operation<Void> original) {
        original.call(contents, (Language) null);
        this.silicium$decomposedWith = language != null ? LanguageReferences.of(language) : null;
    }
}
