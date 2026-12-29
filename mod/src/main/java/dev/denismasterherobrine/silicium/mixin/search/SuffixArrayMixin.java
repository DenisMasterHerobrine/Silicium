package dev.denismasterherobrine.silicium.mixin.search;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.search.TextIndex;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.searchtree.SuffixArray;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SuffixArray.class)
public abstract class SuffixArrayMixin<T> {
    @Shadow
    @Final
    protected List<T> list;

    @Unique
    private TextIndex silicium$texts;

    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void silicium$add(T value, String text, CallbackInfo ci) {
        if (this.silicium$texts == null) {
            // Decided by the first text: an index is either Silicium's or vanilla's.
            if (!this.list.isEmpty() || TextIndex.vanilla() || !FeatureManager.isEnabled(Feature.COMPACT_SEARCH)) {
                return;
            }
            this.silicium$texts = new TextIndex();
        }
        this.list.add(value);
        this.silicium$texts.add(text);
        ci.cancel();
    }

    @Inject(method = "generate", at = @At("HEAD"), cancellable = true)
    private void silicium$generate(CallbackInfo ci) {
        if (this.silicium$texts != null) {
            this.silicium$texts.finish();
            if (this.list instanceof ArrayList<T> values) {
                values.trimToSize();
            }
            ci.cancel();
        }
    }

    @Inject(method = "search", at = @At("HEAD"), cancellable = true)
    private void silicium$search(String query, CallbackInfoReturnable<List<T>> cir) {
        if (this.silicium$texts != null) {
            Set<T> found = new LinkedHashSet<>();
            for (int index : this.silicium$texts.search(query)) {
                found.add(this.list.get(index));
            }
            cir.setReturnValue(new ArrayList<>(found));
        }
    }
}
