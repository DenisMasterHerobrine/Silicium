package dev.denismasterherobrine.silicium.mixin.share;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.core.Holder;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEnchantments.class)
public abstract class ItemEnchantmentsMixin {
    @Shadow
    @Final
    Object2IntOpenHashMap<Holder<Enchantment>> enchantments;

    // Built with room for 24 enchantments, nearly always for one or two, and kept for every enchanted item JEI and the like show.
    @Inject(method = "<init>", at = @At("RETURN"))
    private void silicium$trim(CallbackInfo ci) {
        this.enchantments.trim();
    }
}
