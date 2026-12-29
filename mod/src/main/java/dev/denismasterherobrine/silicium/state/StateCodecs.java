package dev.denismasterherobrine.silicium.state;

import com.mojang.serialization.MapCodec;
import dev.denismasterherobrine.silicium.mixin.state.StateDefinitionAccess;
import java.util.function.Supplier;
import net.minecraft.world.level.block.state.properties.Property;

public final class StateCodecs {
    public static final DeferredStateCodec.Linker VANILLA_LINKER = new DeferredStateCodec.Linker() {
        @Override
        @SuppressWarnings({"unchecked", "rawtypes"})
        public <S> MapCodec<S> link(MapCodec<S> codec, Supplier<S> defaultState, String name, Property<?> property) {
            return (MapCodec) StateDefinitionAccess.silicium$appendPropertyCodec((MapCodec) codec, (Supplier) defaultState, name, (Property) property);
        }
    };

    private StateCodecs() {
    }
}
