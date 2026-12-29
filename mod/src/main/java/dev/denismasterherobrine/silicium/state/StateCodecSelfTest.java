package dev.denismasterherobrine.silicium.state;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class StateCodecSelfTest {
    private StateCodecSelfTest() {
    }

    public static List<String> run() {
        List<String> lines = new ArrayList<>();
        int states = 0;
        int failures = 0;
        long start = System.nanoTime();
        for (Block block : BuiltInRegistries.BLOCK) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                states++;
                String problem = roundTrip(NbtOps.INSTANCE, state);
                if (problem == null) {
                    problem = roundTrip(JsonOps.INSTANCE, state);
                }
                if (problem != null && ++failures <= 5) {
                    lines.add("FAILED " + state + ": " + problem);
                }
            }
        }
        lines.add(0, String.format(Locale.ROOT, "Block state codecs: %d states round-tripped in %d ms, %d failed",
                states, (System.nanoTime() - start) / 1_000_000L, failures));
        return lines;
    }

    private static <T> String roundTrip(DynamicOps<T> ops, BlockState state) {
        DataResult<T> encoded = BlockState.CODEC.encodeStart(ops, state);
        if (encoded.error().isPresent()) {
            return "encode: " + encoded.error().get().message();
        }
        DataResult<BlockState> decoded = BlockState.CODEC.parse(ops, encoded.result().orElseThrow());
        if (decoded.error().isPresent()) {
            return "decode: " + decoded.error().get().message();
        }
        return decoded.result().orElseThrow() == state ? null : "decoded to " + decoded.result().orElseThrow();
    }
}
