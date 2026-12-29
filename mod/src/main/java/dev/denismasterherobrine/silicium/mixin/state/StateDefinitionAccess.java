package dev.denismasterherobrine.silicium.mixin.state;

import com.mojang.serialization.MapCodec;
import java.util.function.Supplier;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(StateDefinition.class)
public interface StateDefinitionAccess {
    @Invoker("appendPropertyCodec")
    static <S extends StateHolder<?, S>, T extends Comparable<T>> MapCodec<S> silicium$appendPropertyCodec(
            MapCodec<S> codec, Supplier<S> defaultState, String name, Property<T> property) {
        throw new AssertionError();
    }
}
