package dev.denismasterherobrine.silicium.compat.continuity;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.util.Optional;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;

public final class ContinuityStates {
    private ContinuityStates() {
    }

    public static boolean replacesMap() {
        return ContinuityCheck.redirected() && FeatureManager.isEnabled(Feature.CONTINUITY_COMPAT);
    }

    public static BlockState find(Object key) {
        if (!(key instanceof ModelResourceLocation location)) {
            return null;
        }
        ResourceLocation id = location.id();
        Optional<Block> found = BuiltInRegistries.BLOCK.getOptional(id);
        if (found.isEmpty()) {
            return null;
        }
        Block block = found.get();
        StateDefinition<Block, BlockState> definition = block.getStateDefinition();
        BlockState state = parse(block, definition, location.variant());
        if (state != null && BlockModelShaper.stateToModelLocation(id, state).equals(location)) {
            return state;
        }
        if (location.variant().indexOf('=') < 0) {
            return null;
        }
        for (BlockState candidate : definition.getPossibleStates()) {
            if (BlockModelShaper.stateToModelLocation(id, candidate).equals(location)) {
                return candidate;
            }
        }
        return null;
    }

    private static BlockState parse(Block block, StateDefinition<Block, BlockState> definition, String variant) {
        BlockState state = definition.any();
        if (variant.isEmpty()) {
            return definition.getProperties().isEmpty() ? state : null;
        }
        int start = 0;
        while (start < variant.length()) {
            int end = variant.indexOf(',', start);
            if (end < 0) {
                end = variant.length();
            }
            int equals = variant.indexOf('=', start);
            if (equals < 0 || equals > end) {
                return null;
            }
            Property<?> property = definition.getProperty(variant.substring(start, equals));
            if (property == null) {
                return null;
            }
            state = with(state, property, variant.substring(equals + 1, end));
            if (state == null) {
                return null;
            }
            start = end + 1;
        }
        return state;
    }

    private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String name) {
        return property.getValue(name).map(value -> state.setValue(property, value)).orElse(null);
    }
}
