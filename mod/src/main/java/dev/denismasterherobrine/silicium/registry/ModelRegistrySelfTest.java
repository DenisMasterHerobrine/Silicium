package dev.denismasterherobrine.silicium.registry;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.SiliciumBootstrap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class ModelRegistrySelfTest {
    private ModelRegistrySelfTest() {
    }

    public static List<String> run() {
        // Without its mixins, naming ModelManagerAccess is an error.
        if (!SiliciumBootstrap.mixinsApplied(Feature.COMPACT_MODEL_REGISTRY)) {
            return List.of("model registry: feature off");
        }
        ModelManager manager = Minecraft.getInstance().getModelManager();
        Map<ModelResourceLocation, BakedModel> map = ((dev.denismasterherobrine.silicium.mixin.registry.ModelManagerAccess) manager).silicium$bakedRegistry();
        if (!(map instanceof CompactModelRegistry<?> compact)) {
            return List.of("model registry: compact map not in use");
        }
        int entries = 0;
        int lookupMismatches = 0;
        Set<ModelResourceLocation> keys = new HashSet<>();
        for (Map.Entry<ModelResourceLocation, BakedModel> entry : map.entrySet()) {
            entries++;
            if (!keys.add(entry.getKey()) || map.get(entry.getKey()) != entry.getValue() || !map.containsKey(entry.getKey())) {
                lookupMismatches++;
            }
        }
        BlockModelShaper shaper = manager.getBlockModelShaper();
        BakedModel missing = manager.getMissingModel();
        int states = 0;
        int stateMismatches = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                states++;
                BakedModel expected = shaper.getBlockModel(state);
                BakedModel actual = map.getOrDefault(BlockModelShaper.stateToModelLocation(state), missing);
                if (expected != actual) {
                    stateMismatches++;
                }
            }
        }
        return List.of(String.format(Locale.ROOT,
                "model registry: %d entries (%d in block slots), size %d, %d lookup mismatches; %d block states, %d differ from the block renderer",
                entries, compact.slottedEntries(), map.size(), lookupMismatches + (entries != map.size() ? 1 : 0), states, stateMismatches));
    }
}
