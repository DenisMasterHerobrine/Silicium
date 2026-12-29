package dev.denismasterherobrine.silicium.state;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.world.level.block.state.properties.Property;

public final class DeferredStateCodec<S> extends MapCodec<S> {
    public interface Linker {
        <S> MapCodec<S> link(MapCodec<S> codec, Supplier<S> defaultState, String name, Property<?> property);
    }

    private final MapCodec<S> base;
    private final Supplier<S> defaultState;
    private final Map<String, Property<?>> properties;
    private final Linker linker;
    private volatile MapCodec<S> chain;

    public DeferredStateCodec(MapCodec<S> base, Supplier<S> defaultState, Map<String, Property<?>> properties, Linker linker) {
        this.base = base;
        this.defaultState = defaultState;
        this.properties = properties;
        this.linker = linker;
    }

    private MapCodec<S> chain() {
        MapCodec<S> built = this.chain;
        if (built == null) {
            synchronized (this) {
                built = this.chain;
                if (built == null) {
                    built = this.base;
                    for (Map.Entry<String, Property<?>> entry : this.properties.entrySet()) {
                        built = this.linker.link(built, this.defaultState, entry.getKey(), entry.getValue());
                    }
                    this.chain = built;
                }
            }
        }
        return built;
    }

    @Override
    public <T> Stream<T> keys(DynamicOps<T> ops) {
        return this.chain().keys(ops);
    }

    @Override
    public <T> DataResult<S> decode(DynamicOps<T> ops, MapLike<T> input) {
        return this.chain().decode(ops, input);
    }

    @Override
    public <T> RecordBuilder<T> encode(S input, DynamicOps<T> ops, RecordBuilder<T> prefix) {
        return this.chain().encode(input, ops, prefix);
    }

    @Override
    public String toString() {
        MapCodec<S> built = this.chain;
        return built != null ? built.toString() : "DeferredStateCodec" + this.properties.keySet();
    }
}
