package dev.denismasterherobrine.silicium.model;

import dev.denismasterherobrine.silicium.analysis.CompatibilityAnalyzer;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.SiliciumBootstrap;
import dev.denismasterherobrine.silicium.jvm.MemoryGovernor;
import dev.denismasterherobrine.silicium.prune.PartialResourceMap;
import dev.denismasterherobrine.silicium.quad.QuadDeduplicator;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ModelTrimmer {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");

    public record Result(int modelResources, int unbakedModels, int bakedCacheEntries, int topLevelModels, int blockStateFiles,
                         int keptModels, List<String> kept) {
        public int total() {
            return this.modelResources + this.unbakedModels + this.bakedCacheEntries + this.topLevelModels + this.blockStateFiles;
        }
    }

    private static volatile WeakReference<ModelBakery> pending;
    private static volatile WeakReference<ModelBakery> trimmed;
    private static final AtomicLong REBUILT_RELEASED = new AtomicLong();
    private static final Map<String, Integer> KEPT_BY_NAMESPACE = new TreeMap<>();
    private static final Map<BakeryMapUse.Accessor, Optional<String>> ACCESSOR_CHECKS = new ConcurrentHashMap<>();
    private static volatile Result lastResult;

    private ModelTrimmer() {
    }

    public static void recordKept(Collection<ResourceLocation> locations) {
        synchronized (KEPT_BY_NAMESPACE) {
            for (ResourceLocation location : locations) {
                KEPT_BY_NAMESPACE.merge(location.getNamespace(), 1, Integer::sum);
            }
        }
    }

    public static void schedule(ModelBakery bakery) {
        pending = bakery != null ? new WeakReference<>(bakery) : null;
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.getOverlay() == null) {
            QuadDeduplicator.verifyEnded();
        }
        if (pending != null && (minecraft.getOverlay() == null || MemoryGovernor.lowRamMode())) {
            trimPending();
        }
    }

    public static void trimPending() {
        WeakReference<ModelBakery> ref = pending;
        if (ref == null) {
            return;
        }
        pending = null;
        ModelBakery bakery = ref.get();
        if (bakery == null || !FeatureManager.isEnabled(Feature.MODEL_BAKERY_TRIM)) {
            return;
        }
        try {
            trim(bakery);
        } catch (Throwable t) {
            FeatureManager.disableAtRuntime(Feature.MODEL_BAKERY_TRIM, "trimming the model bakery failed: " + t);
            LOGGER.error("[Silicium] Model bakery trim failed", t);
        }
    }

    private static void trim(ModelBakery bakery) {
        CompatibilityAnalyzer.ModelTrimPolicy policy = SiliciumBootstrap.modelTrimPolicy();
        Map<String, Set<String>> foreign = new HashMap<>();
        ModelBakeryAccessGuard.foreignAccess().forEach((field, mixins) -> foreign.computeIfAbsent(field, k -> new TreeSet<>()).addAll(mixins));
        ModelBakeryAccessGuard.bakerAccess()
                .forEach((field, mixins) -> foreign.computeIfAbsent(field, k -> new TreeSet<>()).addAll(mixins));
        for (BakeryMapUse.Accessor accessor : ModelBakeryAccessGuard.accessors()) {
            String problem = ACCESSOR_CHECKS.computeIfAbsent(accessor, a -> Optional.ofNullable(BakeryMapUse.checkAccessorCallers(a))).orElse(null);
            if (problem != null) {
                foreign.computeIfAbsent(accessor.field(), k -> new TreeSet<>()).add(accessor.mixin().replace('/', '.') + " (" + problem + ")");
            }
        }

        List<String> kept = new ArrayList<>();
        boolean modelResources = allowed("modelResources", policy.modelResources(), foreign, kept);
        boolean unbakedCache = allowed("unbakedCache", policy.unbakedCache(), foreign, kept);
        boolean bakedCache = allowed("bakedCache", policy.bakedCache(), foreign, kept);
        boolean topLevelModels = allowed("topLevelModels", policy.topLevelModels(), foreign, kept);

        SiliciumModelBakery silicium = (SiliciumModelBakery) bakery;
        synchronized (KEPT_BY_NAMESPACE) {
            KEPT_BY_NAMESPACE.clear();
        }
        Map<ModelResourceLocation, String> topLevelSample =
                ModelSelfTest.ENABLED && topLevelModels ? ModelSelfTest.sample(silicium.silicium$topLevelModels()) : null;
        Map<ResourceLocation, String> unbakedSample =
                ModelSelfTest.ENABLED && unbakedCache ? ModelSelfTest.sample(silicium.silicium$unbakedCache()) : null;

        long start = System.nanoTime();
        Result raw = silicium.silicium$trim(modelResources, unbakedCache, bakedCache, topLevelModels);
        ModelLoadingData.trimmed();
        if (raw == null) {
            FeatureManager.disableAtRuntime(Feature.MODEL_BAKERY_TRIM, "the ModelBakery.getModel hook is not active");
            return;
        }
        ReleasableResourceMap<?> blockStates = ModelLoadingData.currentBlockStateFiles();
        int blockStateFiles = blockStates != null ? Math.max(0, blockStates.release()) : 0;
        ReleasableResourceMap<BlockModel> models = ModelLoadingData.currentModelFiles();
        if (!modelResources && models != null && models.loadedMap() instanceof PartialResourceMap<BlockModel> partial) {
            int files = partial.forgetResources(() -> ModelBakery.MODEL_LISTER.listMatchingResources(Minecraft.getInstance().getResourceManager()).keySet(),
                    BlockModel.fromString(ModelBakery.MISSING_MODEL_MESH));
            if (files > 0) {
                LOGGER.info("[Silicium] Released the resources of {} model files that are read on demand", files);
            }
        }

        Result result = new Result(raw.modelResources(), raw.unbakedModels(), raw.bakedCacheEntries(), raw.topLevelModels(),
                blockStateFiles, raw.keptModels(), kept);
        lastResult = result;
        trimmed = new WeakReference<>(bakery);
        LOGGER.info("[Silicium] Released model loading data in {} ms (fingerprints while loading: {} ms): {} parsed model files, {} parsed blockstate files, "
                        + "{} unbaked models, {} top-level unbaked models, {} bake cache entries{}",
                (System.nanoTime() - start) / 1_000_000L, ModelFingerprint.RECORDING_NANOS.getAndSet(0) / 1_000_000L,
                result.modelResources(), result.blockStateFiles(), result.unbakedModels(),
                result.topLevelModels(), result.bakedCacheEntries(), kept.isEmpty() ? "" : " (kept: " + String.join("; ", kept) + ")");
        if (result.keptModels() > 0) {
            synchronized (KEPT_BY_NAMESPACE) {
                LOGGER.info("[Silicium] Kept {} models that other mods changed after loading (they cannot be reloaded identically): {}",
                        result.keptModels(), KEPT_BY_NAMESPACE);
            }
        }

        if (unbakedSample != null) {
            ModelSelfTest.verify("unbaked models", unbakedSample, silicium::silicium$getModel);
        }
        if (topLevelSample != null) {
            ModelSelfTest.verify("top-level models", topLevelSample, location -> silicium.silicium$topLevelModels().get(location));
        }
        if (unbakedSample != null || topLevelSample != null) {
            LOGGER.info("[Silicium] Self-test: released {} entries rebuilt for the check", silicium.silicium$releaseRebuilt());
        }
    }

    public static void foreignModelMap(Map<ResourceLocation, BlockModel> own) {
        if (own == null) {
            LOGGER.info("[Silicium] The map of model files stays: another mod put its own in place, and what it added cannot be told apart");
        } else if (!own.isEmpty()) {
            LOGGER.info("[Silicium] Kept {} models other mods added to the model files (no file has them)", own.size());
        }
    }

    public static void releaseRebuilt() {
        WeakReference<ModelBakery> ref = trimmed;
        ModelBakery bakery = ref != null ? ref.get() : null;
        if (bakery == null || FeatureManager.isRuntimeDisabled(Feature.MODEL_BAKERY_TRIM)) {
            return;
        }
        int entries = ((SiliciumModelBakery) bakery).silicium$releaseRebuilt();
        int files = 0;
        ReleasableResourceMap<?> models = ModelLoadingData.currentModelFiles();
        if (models != null) {
            files += models.clearRecent();
        }
        ReleasableResourceMap<?> blockStates = ModelLoadingData.currentBlockStateFiles();
        if (blockStates != null) {
            files += blockStates.clearRecent();
        }
        if (entries + files > 0) {
            REBUILT_RELEASED.addAndGet(entries);
            LOGGER.info("[Silicium] Released {} model entries and {} files loaded again on demand since the last release", entries, files);
        }
    }

    public static long rebuiltReleased() {
        return REBUILT_RELEASED.get();
    }

    private static boolean allowed(String field, boolean policy, Map<String, Set<String>> foreign, List<String> kept) {
        if (!policy) {
            kept.add(field + " (used by other mods, see logs/silicium-analysis.txt)");
            return false;
        }
        Set<String> mixins = foreign.get(field);
        if (mixins != null && !mixins.isEmpty()) {
            kept.add(field + " (used by mixins " + String.join(", ", mixins) + ")");
            return false;
        }
        return true;
    }

    public static Result lastResult() {
        return lastResult;
    }

    public static long lazyReloads() {
        return ModelLoadingData.RELOADED_MODELS.get() + ModelLoadingData.RELOADED_BLOCKSTATES.get();
    }
}
