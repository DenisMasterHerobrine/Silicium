package dev.denismasterherobrine.silicium.client;

import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
import dev.denismasterherobrine.silicium.modules.ClientCompatModules;
import dev.denismasterherobrine.silicium.report.Benchmark;
import dev.denismasterherobrine.silicium.report.MemorySnapshot;
import dev.denismasterherobrine.silicium.stateid.CompactModelGroups;
import dev.denismasterherobrine.silicium.stateid.StateIds;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
//? if bakery {
import dev.denismasterherobrine.silicium.model.ModelTrimmer;
//?}
//? if prune {
import dev.denismasterherobrine.silicium.prune.AssetPruning;
//?}
//? if bakeryref {
/*import dev.denismasterherobrine.silicium.bakery.BakeryRelease;
*///?}
//? if models {
import dev.denismasterherobrine.silicium.registry.ModelRegistrySelfTest;
import net.minecraft.client.resources.model.ModelResourceLocation;
//?}
//? if quads {
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.jvm.MemoryGovernor;
import dev.denismasterherobrine.silicium.quad.QuadDeduplicator;
import dev.denismasterherobrine.silicium.vertex.QuadCompression;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
//?}

// The features for the model loading of one range of Minecraft versions.
final class ModelFeatures {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final Direction[] SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    private ModelFeatures() {
    }

    static void init() {
        //? if bakery {
        MemoryReturn.onIdle(ModelTrimmer::releaseRebuilt);
        //?}
        //? if quads {
        MemoryReturn.onIdle(QuadCompression::repackRestored);
        MemoryReturn.afterLoading(() -> Background.schedule(QuadCompression::repackRestored, 2, TimeUnit.SECONDS));
        //?}
        StateIds.onClient(task -> Minecraft.getInstance().execute(task), CompactModelGroups::afterLoading);
        MemoryReturn.afterLoading(() -> Minecraft.getInstance().execute(CompactModelGroups::afterLoading));
    }

    static void tick(Minecraft minecraft) {
        //? if bakery {
        ModelTrimmer.tick(minecraft);
        //?}
        //? if bakeryref {
        /*BakeryRelease.tick(minecraft);
        *///?}
        //? if quads {
        if (minecraft.getOverlay() == null || MemoryGovernor.lowRamMode()) {
            QuadCompression.compressPending();
            ClientCompatModules.quadsReady();
        }
        //?}
    }

    static Object lastTrim() {
        //? if bakery {
        return ModelTrimmer.lastResult();
        //?} elif bakeryref {
        /*return BakeryRelease.last();
        *///?} else {
        /*return null;
        *///?}
    }

    private static long lazyReloads() {
        //? if bakery {
        return ModelTrimmer.lazyReloads();
        //?} else {
        /*return 0;
        *///?}
    }

    static List<String> bakerySelfTest() {
        //? if bakeryref {
        /*return BakeryRelease.selfTest();
        *///?} else {
        return List.of();
        //?}
    }

    static List<String> quadSelfTest() {
        //? if quads {
        return QuadCompression.selfTest();
        //?} else {
        /*return List.of();
        *///?}
    }

    static List<String> registrySelfTest() {
        //? if models {
        return ModelRegistrySelfTest.run();
        //?} else {
        /*return List.of();
        *///?}
    }

    static List<String> assetSelfTest() {
        //? if prune {
        return AssetPruning.selfTest();
        //?} else {
        /*return List.of();
        *///?}
    }

    static void addFigures(Map<String, Object> result) {
        //? if prune {
        AssetPruning.addBenchmarkFigures(result);
        //?}
        //? if bakery {
        ModelTrimmer.Result models = ModelTrimmer.lastResult();
        result.put("modelsReleasedFiles", models != null ? models.modelResources() : 0);
        result.put("modelsReleasedUnbaked", models != null ? models.unbakedModels() : 0);
        result.put("modelsReleasedBakeCache", models != null ? models.bakedCacheEntries() : 0);
        result.put("modelsReleasedTopLevel", models != null ? models.topLevelModels() : 0);
        result.put("modelsReleasedBlockStateFiles", models != null ? models.blockStateFiles() : 0);
        result.put("modelsLazyReloads", ModelTrimmer.lazyReloads());
        result.put("modelsRebuiltReleased", ModelTrimmer.rebuiltReleased());
        //?}
        //? if quads {
        result.put("quadsAdded", QuadDeduplicator.lastLookups());
        result.put("quadsUnique", QuadDeduplicator.lastUnique());
        result.put("quadsShared", QuadDeduplicator.lastShared());
        QuadCompression.addFigures(result);
        //?}
    }

    static void summary(StringBuilder out) {
        //? if bakery {
        ModelTrimmer.Result models = ModelTrimmer.lastResult();
        if (models != null) {
            out.append(String.format(Locale.ROOT, "Models: released %d parsed model files, %d parsed blockstate files, %d unbaked models, %d top-level unbaked models, %d bake cache entries; %d files reloaded on demand since%n",
                    models.modelResources(), models.blockStateFiles(), models.unbakedModels(), models.topLevelModels(),
                    models.bakedCacheEntries(), ModelTrimmer.lazyReloads()));
        }
        //?}
        //? if quads {
        if (QuadDeduplicator.lastLookups() > 0) {
            out.append(String.format(Locale.ROOT, "Quads: %d added to models, %d unique, %d replaced by a shared identical quad%n",
                    QuadDeduplicator.lastLookups(), QuadDeduplicator.lastUnique(), QuadDeduplicator.lastShared()));
        }
        QuadCompression.Stats vertices = QuadCompression.lastStats();
        if (vertices != null) {
            out.append(String.format(Locale.ROOT, "Quad vertex data: %d quads compressed into %s (saves %s), %d unpacked on access since%n",
                    vertices.quads(), MemorySnapshot.mb(vertices.slabBytes()), MemorySnapshot.mb(vertices.savedBytes()),
                    QuadCompression.restored()));
        }
        //?}
        String compat = ClientCompatModules.summary();
        if (compat != null) {
            out.append(compat).append('\n');
        }
    }

    //? if models {
    private static Map<ModelResourceLocation, BakedModel> bakedModels() {
        //? if neoforge {
        return Minecraft.getInstance().getModelManager().getModelBakery().getBakedTopLevelModels();
        //?} else {
        /*return ((dev.denismasterherobrine.silicium.mixin.registry.ModelManagerAccess) Minecraft.getInstance().getModelManager()).silicium$bakedRegistry();
        *///?}
    }

    static void report(StringBuilder out) {
        //? if fabric {
        /*// Without its mixins, naming ModelManagerAccess is an error.
        if (!dev.denismasterherobrine.silicium.core.SiliciumBootstrap.mixinsApplied(dev.denismasterherobrine.silicium.core.Feature.COMPACT_MODEL_REGISTRY)) {
            return;
        }
        *///?}
        Map<ModelResourceLocation, BakedModel> models;
        try {
            models = bakedModels();
        } catch (RuntimeException e) {
            return;
        }
        Set<BakedModel> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<String, long[]> byNamespace = new TreeMap<>();
        RandomSource random = RandomSource.create(42L);
        for (Map.Entry<ModelResourceLocation, BakedModel> entry : models.entrySet()) {
            ResourceLocation id = entry.getKey().id();
            long[] row = byNamespace.computeIfAbsent(id.getNamespace(), k -> new long[4]);
            row[0]++;
            BakedModel model = entry.getValue();
            if (model == null || !seen.add(model)) {
                continue;
            }
            row[1]++;
            for (Direction side : SIDES) {
                try {
                    random.setSeed(42L);
                    List<BakedQuad> quads = model.getQuads(null, side, random);
                    row[2] += quads.size();
                    for (BakedQuad quad : quads) {
                        row[3] += 40L + 16L + 4L * quad.getVertices().length;
                    }
                } catch (Throwable ignored) {
                    // Some models need real block data; their quads are not counted.
                }
            }
        }
        List<Map.Entry<String, long[]>> rows = new ArrayList<>(byNamespace.entrySet());
        rows.sort(Comparator.comparingLong((Map.Entry<String, long[]> e) -> e.getValue()[3]).reversed());
        out.append("== Baked models by mod (static quads, estimated heap) ==\n");
        out.append(String.format(Locale.ROOT, "%-28s %10s %10s %10s %12s%n", "namespace", "locations", "unique", "quads", "est. size"));
        for (Map.Entry<String, long[]> row : rows) {
            long[] v = row.getValue();
            out.append(String.format(Locale.ROOT, "%-28s %10d %10d %10d %12s%n", row.getKey(), v[0], v[1], v[2], MemorySnapshot.mb(v[3])));
        }
        out.append('\n');
    }
    //?} else {
    /*static void report(StringBuilder out) {
    }
    *///?}

    //? if models {
    static String exercise(Minecraft minecraft) {
        RandomSource random = RandomSource.create(1);
        int items = 0;
        int states = 0;
        long quads = 0;
        int failures = 0;
        int tooltips = 0;
        int tooltipFailures = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            try {
                new ItemStack(item).getTooltipLines(Item.TooltipContext.of(minecraft.level), minecraft.player, TooltipFlag.Default.NORMAL);
                tooltips++;
            } catch (Throwable t) {
                if (++tooltipFailures <= 3) {
                    LOGGER.warn("[Silicium] Benchmark: tooltip of item {} failed", BuiltInRegistries.ITEM.getKey(item), t);
                }
            }
            try {
                BakedModel model = minecraft.getItemRenderer().getModel(new ItemStack(item), minecraft.level, minecraft.player, 0);
                for (Direction side : SIDES) {
                    random.setSeed(1);
                    quads += model.getQuads(null, side, random).size();
                }
                items++;
            } catch (Throwable t) {
                if (++failures <= 5) {
                    LOGGER.warn("[Silicium] Benchmark: model of item {} failed", BuiltInRegistries.ITEM.getKey(item), t);
                }
            }
        }
        for (Block block : BuiltInRegistries.BLOCK) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                try {
                    BakedModel model = minecraft.getBlockRenderer().getBlockModel(state);
                    for (Direction side : SIDES) {
                        random.setSeed(1);
                        List<BakedQuad> list = model.getQuads(state, side, random);
                        quads += list.size();
                    }
                    states++;
                } catch (Throwable t) {
                    if (++failures <= 5) {
                        LOGGER.warn("[Silicium] Benchmark: model of {} failed", state, t);
                    }
                }
            }
        }
        return String.format(Locale.ROOT, "resolved %d item models and %d block state models (%d quads), %d failures, %d files reloaded on demand so far; "
                        + "built %d item tooltips, %d failures",
                items, states, quads, failures, lazyReloads(), tooltips, tooltipFailures);
    }
    //?} else {
    /*static String exercise(Minecraft minecraft) {
        return "no model exercise on this version";
    }
    *///?}
}
