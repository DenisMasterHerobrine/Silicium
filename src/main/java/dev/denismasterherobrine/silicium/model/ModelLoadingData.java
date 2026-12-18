package dev.denismasterherobrine.silicium.model;

import java.io.Reader;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;
import dev.denismasterherobrine.silicium.compat.athena.AthenaCompat;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.report.CallerSampler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ModelLoadingData {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    static final AtomicLong RELOADED_MODELS = new AtomicLong();
    static final AtomicLong RELOADED_BLOCKSTATES = new AtomicLong();

    private static volatile WeakReference<ReleasableResourceMap<BlockModel>> modelFiles;
    private static volatile WeakReference<ReleasableResourceMap<List<BlockStateModelLoader.LoadedJson>>> blockStateFiles;

    private ModelLoadingData() {
    }

    public static Map<ResourceLocation, BlockModel> wrapModelFiles(Map<ResourceLocation, BlockModel> map, ResourceManager resources) {
        ReleasableResourceMap<BlockModel> wrapped = modelFileMap(map, resources);
        modelFiles = new WeakReference<>(wrapped);
        return wrapped;
    }

    public static Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>> wrapBlockStateFiles(
            Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>> map, ResourceManager resources) {
        ReleasableResourceMap<List<BlockStateModelLoader.LoadedJson>> wrapped = new ReleasableResourceMap<>(map,
                location -> loadBlockState(resources, location), location -> !resources.getResourceStack(location).isEmpty());
        blockStateFiles = new WeakReference<>(wrapped);
        return wrapped;
    }

    static ReleasableResourceMap<BlockModel> modelFileMap(Map<ResourceLocation, BlockModel> map, ResourceManager resources) {
        return new ReleasableResourceMap<>(map, location -> loadModel(resources, location), location -> resources.getResource(location).isPresent());
    }

    public static ReleasableResourceMap<BlockModel> modelFileMapForBakery(ResourceManager resources) {
        ReleasableResourceMap<BlockModel> map = modelFileMap(Map.of(), resources);
        map.release();
        return map;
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

    private static BlockModel loadModel(ResourceManager resources, ResourceLocation location) {
        Resource resource = resources.getResource(location).orElse(null);
        if (resource == null) {
            return null;
        }
        RELOADED_MODELS.incrementAndGet();
        CallerSampler.record("model file");
        return parseModel(location, resource);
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
