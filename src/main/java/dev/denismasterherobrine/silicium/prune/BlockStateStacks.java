package dev.denismasterherobrine.silicium.prune;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;

final class BlockStateStacks {
    private BlockStateStacks() {
    }

    static List<Resource> reached(List<Resource> stack, StateDefinition<Block, BlockState> definition) {
        if (stack.size() < 2 || definition == null) {
            return stack;
        }
        List<BlockState> states = definition.getPossibleStates();
        BitSet decided = new BitSet(states.size());
        List<Resource> reached = new ArrayList<>(stack.size());
        try {
            for (int i = stack.size() - 1; i >= 0 && decided.cardinality() < states.size(); i--) {
                int before = decided.cardinality();
                decide(stack.get(i), definition, states, decided);
                if (decided.cardinality() != before) {
                    reached.add(0, stack.get(i));
                }
            }
        } catch (IOException | RuntimeException e) {
            return stack;
        }
        return reached;
    }

    private static void decide(Resource resource, StateDefinition<Block, BlockState> definition, List<BlockState> states, BitSet decided)
            throws IOException {
        JsonObject json;
        try (JsonReader reader = new JsonReader(resource.openAsReader())) {
            reader.setLenient(true);
            json = JsonParser.parseReader(reader).getAsJsonObject();
        }
        if (json.has("multipart")) {
            decided.set(0, states.size());
            return;
        }
        JsonElement variants = json.get("variants");
        if (variants == null || !variants.isJsonObject()) {
            throw new IllegalStateException("neither variants nor multipart: another mod reads this file");
        }
        for (String key : variants.getAsJsonObject().keySet()) {
            for (int i = decided.nextClearBit(0); i < states.size(); i = decided.nextClearBit(i + 1)) {
                if (matches(key, definition, states.get(i))) {
                    decided.set(i);
                }
            }
        }
    }

    private static boolean matches(String key, StateDefinition<Block, BlockState> definition, BlockState state) {
        for (String condition : key.split(",")) {
            if (condition.isEmpty()) {
                continue;
            }
            int equals = condition.indexOf('=');
            Property<?> property = equals < 0 ? null : definition.getProperty(condition.substring(0, equals));
            if (property == null || !hasValue(state, property, condition.substring(equals + 1))) {
                return false;
            }
        }
        return true;
    }

    private static <T extends Comparable<T>> boolean hasValue(BlockState state, Property<T> property, String value) {
        Optional<T> parsed = property.getValue(value);
        return parsed.isPresent() && state.getValue(property).equals(parsed.get());
    }
}
