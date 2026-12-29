package dev.denismasterherobrine.silicium.mixin.cache;

import dev.denismasterherobrine.silicium.cache.StructureRelease;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Tracking is created on first use: a field initializer may not have run yet.
@Mixin(StructureTemplateManager.class)
public abstract class StructureTemplateManagerReleaseMixin implements StructureRelease.Manager {
    @Shadow
    @Final
    private Map<ResourceLocation, Optional<StructureTemplate>> structureRepository;

    @Unique
    private volatile StructureRelease.Tracking silicium$tracking;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void silicium$register(CallbackInfo ci) {
        this.silicium$track(true);
    }

    @Inject(method = "get", at = @At("HEAD"))
    private void silicium$used(ResourceLocation id, CallbackInfoReturnable<Optional<StructureTemplate>> cir) {
        this.silicium$track(false).used(id);
    }

    //? if >=26.4 {
    /*@Inject(method = "store", at = @At("HEAD"))
    private void silicium$created(ResourceLocation id, StructureTemplate template, CallbackInfo ci) {
        this.silicium$track(false).created(id);
    }
    *///?} else {
    @Inject(method = "getOrCreate", at = @At(value = "INVOKE", target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private void silicium$created(ResourceLocation id, CallbackInfoReturnable<StructureTemplate> cir) {
        this.silicium$track(false).created(id);
    }
    //?}

    @Inject(method = "onResourceManagerReload", at = @At("RETURN"))
    private void silicium$reloaded(CallbackInfo ci) {
        this.silicium$track(false).clear();
    }

    @Unique
    private StructureRelease.Tracking silicium$track(boolean constructed) {
        StructureRelease.Tracking tracking = this.silicium$tracking;
        if (tracking == null) {
            tracking = StructureRelease.track(this, constructed);
        }
        return tracking;
    }

    @Override
    public Map<ResourceLocation, Optional<StructureTemplate>> silicium$templates() {
        return this.structureRepository;
    }

    @Override
    public StructureRelease.Tracking silicium$tracking() {
        return this.silicium$tracking;
    }

    @Override
    public void silicium$setTracking(StructureRelease.Tracking tracking) {
        this.silicium$tracking = tracking;
    }
}
