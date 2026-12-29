package dev.denismasterherobrine.silicium.mixin.state;

import java.util.Map;
import com.llamalad7.mixinextras.sugar.Local;
import com.google.common.collect.ImmutableSortedMap;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.serialization.MapCodec;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.state.DeferredStateCodec;
import dev.denismasterherobrine.silicium.state.StateCodecs;
import java.util.function.Supplier;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(StateDefinition.class)
public abstract class StateDefinitionMixin {
    @Shadow
    @Final
    private ImmutableSortedMap<String, Property<?>> propertiesByName;

    //? if >=26.1 {
    /*@WrapOperation(method = "createCodec", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/StateDefinition;appendPropertyCodec(Lcom/mojang/serialization/MapCodec;Ljava/util/function/Supplier;Ljava/lang/String;Lnet/minecraft/world/level/block/state/properties/Property;)Lcom/mojang/serialization/MapCodec;"))
    private static MapCodec<?> silicium$deferPropertyCodec(MapCodec<?> codec, Supplier<?> defaultState, String name, Property<?> property,
                                                           Operation<MapCodec<?>> original, @Local(argsOnly = true) Map<String, Property<?>> properties) {
        if (codec instanceof DeferredStateCodec<?>) {
            return codec;
        }
        if (!FeatureManager.isEnabled(Feature.LAZY_STATE_CODECS)) {
            return original.call(codec, defaultState, name, property);
        }
        return silicium$defer(codec, defaultState, properties);
    }
    *///?} else {
    @WrapOperation(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/StateDefinition;appendPropertyCodec(Lcom/mojang/serialization/MapCodec;Ljava/util/function/Supplier;Ljava/lang/String;Lnet/minecraft/world/level/block/state/properties/Property;)Lcom/mojang/serialization/MapCodec;"))
    private MapCodec<?> silicium$deferPropertyCodec(MapCodec<?> codec, Supplier<?> defaultState, String name, Property<?> property,
                                                    Operation<MapCodec<?>> original) {
        if (codec instanceof DeferredStateCodec<?>) {
            return codec;
        }
        if (!FeatureManager.isEnabled(Feature.LAZY_STATE_CODECS)) {
            return original.call(codec, defaultState, name, property);
        }
        return silicium$defer(codec, defaultState, this.propertiesByName);
    }
    //?}

    @Unique
    @SuppressWarnings("unchecked")
    private static <S> DeferredStateCodec<S> silicium$defer(MapCodec<?> codec, Supplier<?> defaultState,
                                                         Map<String, Property<?>> properties) {
        return new DeferredStateCodec<>((MapCodec<S>) codec, (Supplier<S>) defaultState, properties, StateCodecs.VANILLA_LINKER);
    }
}
