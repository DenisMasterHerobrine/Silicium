package dev.denismasterherobrine.silicium.model;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.io.Reader;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;
import dev.denismasterherobrine.silicium.compat.athena.AthenaCompat;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.prune.AssetPruning;
import dev.denismasterherobrine.silicium.report.CallerSampler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ModelLoadingData {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    static final AtomicLong RELOADED_MODELS = new AtomicLong();
    static final AtomicLong RELOADED_BLOCKSTATES = new AtomicLong();

    private static volatile WeakReference<ReleasableResourceMap<BlockModel>> modelFiles;
    private static volatile WeakReference<ReleasableResourceMap<List<BlockStateModelLoader.LoadedJson>>> blockStateFiles;
    // Which object each model file became, by identity, for the entries that were taken out of the map; until the trim.
    private static volatile Object2IntOpenHashMap<ResourceLocation> handedOut;

    private ModelLoadingData() {
    }

    private record ModelFiles(ResourceManager resources) implements ReleasableResourceMap.Source<BlockModel> {
        @Override
        public BlockModel read(ResourceLocation file) {
            return this.resources.getResource(file).map(resource -> parseModel(file, resource)).orElse(null);
        }

        @Override
        public boolean exists(ResourceLocation file) {
            return this.resources.getResource(file).isPresent();
        }

        @Override
        public Set<ResourceLocation> files() {
            return ModelBakery.MODEL_LISTER.listMatchingResources(this.resources).keySet();
        }

        @Override
        public void askedAgain() {
            RELOADED_MODELS.incrementAndGet();
            CallerSampler.record("model file");
        }
    }

    private record BlockStateFiles(ResourceManager resources) implements ReleasableResourceMap.Source<List<BlockStateModelLoader.LoadedJson>> {
        @Override
        public List<BlockStateModelLoader.LoadedJson> read(ResourceLocation file) {
            List<Resource> stack = this.resources.getResourceStack(file);
            return stack.isEmpty() ? null : parseBlockState(file, stack);
        }

        @Override
        public boolean exists(ResourceLocation file) {
            return !this.resources.getResourceStack(file).isEmpty();
        }

        @Override
        public Set<ResourceLocation> files() {
            return BlockStateModelLoader.BLOCKSTATE_LISTER.listMatchingResourceStacks(this.resources).keySet();
        }

        @Override
        public void askedAgain() {
            RELOADED_BLOCKSTATES.incrementAndGet();
            CallerSampler.record("blockstate file");
        }
    }

    public static Map<ResourceLocation, BlockModel> wrapModelFiles(Map<ResourceLocation, BlockModel> map, ResourceManager resources) {
        Object2IntOpenHashMap<ResourceLocation> identities = new Object2IntOpenHashMap<>();
        handedOut = identities;
        ReleasableResourceMap<BlockModel> wrapped = new ReleasableResourceMap<>(map, new ModelFiles(AssetPruning.unfiltered(resources)), (file, model) -> {
            synchronized (identities) {
                identities.put(file, System.identityHashCode(model));
            }
        });
        modelFiles = new WeakReference<>(wrapped);
        return wrapped;
    }

    public static Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>> wrapBlockStateFiles(
            Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>> map, ResourceManager resources) {
        ReleasableResourceMap<List<BlockStateModelLoader.LoadedJson>> wrapped = new ReleasableResourceMap<>(map,
                new BlockStateFiles(AssetPruning.unfiltered(resources)), null);
        blockStateFiles = new WeakReference<>(wrapped);
        return wrapped;
    }

    // own: the entries the files do not have.
    public static ReleasableResourceMap<BlockModel> modelFileMapForBakery(ResourceManager resources, Map<ResourceLocation, BlockModel> own) {
        return new ReleasableResourceMap<>(new ModelFiles(resources), own);
    }

    // For a map another mod put in place of the model files. Null: that cannot be told, the map must stay.
    public static Map<ResourceLocation, BlockModel> notFromFiles(Map<ResourceLocation, BlockModel> map) {
        Object2IntOpenHashMap<ResourceLocation> known = handedOut;
        if (known == null) {
            return null;
        }
        synchronized (known) {
            if (known.isEmpty()) {
                return null;
            }
            Map<ResourceLocation, BlockModel> own = new HashMap<>();
            for (Map.Entry<ResourceLocation, BlockModel> entry : map.entrySet()) {
                BlockModel model = entry.getValue();
                if (model != null && known.getInt(entry.getKey()) != System.identityHashCode(model)) {
                    own.put(entry.getKey(), model);
                }
            }
            return own;
        }
    }

    static void trimmed() {
        handedOut = null;
    }

    static ReleasableResourceMap<BlockModel> currentModelFiles() {
        WeakReference<ReleasableResourceMap<BlockModel>> ref = modelFiles;
        return ref != null ? ref.get() : null;
    }

    static ReleasableResourceMap<List<BlockStateModelLoader.LoadedJson>> currentBlockStateFiles() {
        WeakReference<ReleasableResourceMap<List<BlockStateModelLoader.LoadedJson>>> ref = blockStateFiles;
        return ref != null ? ref.get() : null;
    }

    public static void bakeryBuilt(Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>> blockStates) {
        if (!(blockStates instanceof ReleasableResourceMap<List<BlockStateModelLoader.LoadedJson>> releasable)
                || releasable.isReleased() || !FeatureManager.isEnabled(Feature.MODEL_BAKERY_TRIM)) {
            return;
        }
        boolean athenaInstalled = FeatureManager.status(Feature.ATHENA_COMPAT).source() != FeatureManager.Source.NOT_INSTALLED;
        if (athenaInstalled && !AthenaCompat.narrow(releasable)) {
            return;
        }
        int released = releasable.release();
        LOGGER.info("[Silicium] Released {} parsed blockstate files before baking", released);
    }

    public static BlockModel parseModel(ResourceLocation location, Resource resource) {
        if (VanillaLoaderReplay.MODEL_FILE != null) {
            try {
                return VanillaLoaderReplay.run(VanillaLoaderReplay.MODEL_FILE, Map.entry(location, resource));
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOGGER.error("[Silicium] Failed to reload model {}", location, e);
                return null;
            }
        }
        try (Reader reader = resource.openAsReader()) {
            return BlockModel.fromStream(reader);
        } catch (Exception e) {
            LOGGER.error("[Silicium] Failed to reload model {}", location, e);
            return null;
        }
    }

    public static List<BlockStateModelLoader.LoadedJson> loadBlockState(ResourceManager resources, ResourceLocation location) {
        List<Resource> stack = resources.getResourceStack(location);
        if (stack.isEmpty()) {
            return null;
        }
        RELOADED_BLOCKSTATES.incrementAndGet();
        CallerSampler.record("blockstate file");
        return parseBlockState(location, stack);
    }

    public static List<BlockStateModelLoader.LoadedJson> parseBlockState(ResourceLocation location, List<Resource> stack) {
        if (VanillaLoaderReplay.BLOCKSTATE_FILE != null) {
            try {
                return VanillaLoaderReplay.run(VanillaLoaderReplay.BLOCKSTATE_FILE, Map.entry(location, stack));
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOGGER.error("[Silicium] Failed to reload blockstate {}", location, e);
                return null;
            }
        }
        List<BlockStateModelLoader.LoadedJson> out = new ArrayList<>(stack.size());
        for (Resource resource : stack) {
            try (Reader reader = resource.openAsReader()) {
                out.add(new BlockStateModelLoader.LoadedJson(resource.sourcePackId(), GsonHelper.parse(reader)));
            } catch (Exception e) {
                LOGGER.error("[Silicium] Failed to reload blockstate {} from pack {}", location, resource.sourcePackId(), e);
            }
        }
        return out;
    }
}
