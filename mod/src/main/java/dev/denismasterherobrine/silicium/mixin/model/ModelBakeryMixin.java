package dev.denismasterherobrine.silicium.mixin.model;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.denismasterherobrine.silicium.model.BakeryLock;
import dev.denismasterherobrine.silicium.model.LazyTopLevelModels;
import dev.denismasterherobrine.silicium.model.ModelFingerprint;
import dev.denismasterherobrine.silicium.model.ModelLoadingData;
import dev.denismasterherobrine.silicium.model.ModelTrimmer;
import dev.denismasterherobrine.silicium.model.ReleasableResourceMap;
import dev.denismasterherobrine.silicium.model.SiliciumModelBakery;
import dev.denismasterherobrine.silicium.registry.CompactModelRegistry;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ModelBakery.class)
public abstract class ModelBakeryMixin implements SiliciumModelBakery {
    @Shadow
    @Final
    @Mutable
    private Map<ResourceLocation, BlockModel> modelResources;

    @Shadow
    @Final
    @Mutable
    private Map<ResourceLocation, UnbakedModel> unbakedCache;

    @Shadow
    @Final
    @Mutable
    Map<Object, BakedModel> bakedCache;

    @Shadow
    @Final
    @Mutable
    private Map<ModelResourceLocation, UnbakedModel> topLevelModels;

    @Shadow
    @Final
    private UnbakedModel missingModel;

    @Shadow
    abstract UnbakedModel getModel(ResourceLocation location);

    @Unique
    private volatile boolean silicium$trimmed;

    @Unique
    private volatile ReentrantLock silicium$lock;

    @Unique
    private int silicium$wrapperCalls;

    // No field initializers: the hooks run inside the constructor, and Mixin may not copy them.

    @Unique
    private Object2LongOpenHashMap<ResourceLocation> silicium$loadPrints;

    @Unique
    private Object2LongOpenHashMap<ModelResourceLocation> silicium$registerPrints;

    @Unique
    private Set<ResourceLocation> silicium$keptUnbaked;

    @Unique
    private boolean silicium$bakedCacheReleased;

    @Unique
    private ReentrantLock silicium$lock() {
        ReentrantLock lock = this.silicium$lock;
        if (lock == null) {
            synchronized (this) {
                lock = this.silicium$lock;
                if (lock == null) {
                    lock = BakeryLock.of((ModelBakery) (Object) this);
                    this.silicium$lock = lock;
                }
            }
        }
        return lock;
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void silicium$constructed(BlockColors colors, ProfilerFiller profiler, Map<ResourceLocation, BlockModel> modelFiles,
                                      Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>> blockStates, CallbackInfo ci) {
        ModelLoadingData.bakeryBuilt(blockStates);
    }

    @Inject(method = "loadBlockModel", at = @At("RETURN"))
    private void silicium$fingerprintLoaded(ResourceLocation location, CallbackInfoReturnable<BlockModel> cir) {
        if (!this.silicium$trimmed && ModelFingerprint.tracking()) {
            ReentrantLock lock = this.silicium$lock();
            lock.lock();
            try {
                if (this.silicium$loadPrints == null) {
                    this.silicium$loadPrints = new Object2LongOpenHashMap<>(1 << 16);
                }
                long start = System.nanoTime();
                this.silicium$loadPrints.put(location, ModelFingerprint.of(cir.getReturnValue()));
                ModelFingerprint.RECORDING_NANOS.addAndGet(System.nanoTime() - start);
            } finally {
                lock.unlock();
            }
        }
    }

    @Inject(method = "registerModel", at = @At("HEAD"))
    private void silicium$fingerprintRegistered(ModelResourceLocation location, UnbakedModel model, CallbackInfo ci) {
        if (!this.silicium$trimmed && ModelFingerprint.tracking()) {
            ReentrantLock lock = this.silicium$lock();
            lock.lock();
            try {
                long start = System.nanoTime();
                long print = ModelFingerprint.of(model);
                if (this.topLevelModels instanceof CompactModelRegistry<UnbakedModel> compact) {
                    compact.putPrint(location, print);
                } else {
                    if (this.silicium$registerPrints == null) {
                        this.silicium$registerPrints = new Object2LongOpenHashMap<>(Block.BLOCK_STATE_REGISTRY.size()
                                + BuiltInRegistries.ITEM.size());
                    }
                    this.silicium$registerPrints.put(location, print);
                }
                ModelFingerprint.RECORDING_NANOS.addAndGet(System.nanoTime() - start);
            } finally {
                lock.unlock();
            }
        }
    }

    @Override
    public ModelTrimmer.Result silicium$trim(boolean modelResources, boolean unbakedCache, boolean bakedCache, boolean topLevelModels) {
        ReentrantLock lock = this.silicium$lock();
        lock.lock();
        try {
            int before = this.silicium$wrapperCalls;
            this.getModel(ModelBakery.MISSING_MODEL_LOCATION);
            if (this.silicium$wrapperCalls == before) {
                return null;
            }
            int resources = 0;
            int unbaked = 0;
            int baked = 0;
            int topLevel = 0;
            if (modelResources) {
                if (this.modelResources instanceof ReleasableResourceMap<BlockModel> releasable) {
                    resources = Math.max(0, releasable.release());
                } else {
                    Map<ResourceLocation, BlockModel> own = ModelLoadingData.notFromFiles(this.modelResources);
                    if (own != null) {
                        resources = this.modelResources.size() - own.size();
                        ResourceManager manager = Minecraft.getInstance().getResourceManager();
                        this.modelResources = ModelLoadingData.modelFileMapForBakery(manager, own);
                    }
                    ModelTrimmer.foreignModelMap(own);
                }
            }
            int kept = 0;
            Object2LongOpenHashMap<ResourceLocation> loadPrints = this.silicium$loadPrints;
            if (unbakedCache && loadPrints != null) {
                UnbakedModel missing = this.missingModel;
                Map<ResourceLocation, UnbakedModel> keep = new ArrayList<>(this.unbakedCache.entrySet()).parallelStream()
                        .filter(entry -> entry.getValue() != missing && loadPrints.getLong(entry.getKey()) != ModelFingerprint.of(entry.getValue()))
                        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
                unbaked = this.unbakedCache.size() - keep.size();
                kept += keep.size();
                ModelTrimmer.recordKept(keep.keySet());
                this.unbakedCache = new HashMap<>(keep);
                this.silicium$keptUnbaked = new HashSet<>(keep.keySet());
            }
            if (bakedCache) {
                baked = this.bakedCache.size();
                this.bakedCache = Collections.synchronizedMap(new HashMap<>());
                this.silicium$bakedCacheReleased = true;
            }
            Object2LongOpenHashMap<ModelResourceLocation> registerPrints = this.silicium$registerPrints;
            if (topLevelModels && !(this.topLevelModels instanceof LazyTopLevelModels)) {
                Map<ModelResourceLocation, UnbakedModel> keep = null;
                if (this.topLevelModels instanceof CompactModelRegistry<UnbakedModel> compact) {
                    keep = compact.changedEntries((model, known, print) -> !known || print != ModelFingerprint.of(model));
                    compact.clearPrints();
                } else if (registerPrints != null) {
                    keep = new ArrayList<>(this.topLevelModels.entrySet()).parallelStream()
                            .filter(entry -> registerPrints.getLong(entry.getKey()) != ModelFingerprint.of(entry.getValue()))
                            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
                }
                if (keep != null) {
                    topLevel = this.topLevelModels.size() - keep.size();
                    kept += keep.size();
                    ModelTrimmer.recordKept(keep.keySet().stream().map(ModelResourceLocation::id).toList());
                    this.topLevelModels = new LazyTopLevelModels(this::silicium$rebuildTopLevel, new HashMap<>(keep), lock);
                }
            }
            this.silicium$loadPrints = null;
            this.silicium$registerPrints = null;
            this.silicium$trimmed = true;
            return new ModelTrimmer.Result(resources, unbaked, baked, topLevel, 0, kept, List.of());
        } finally {
            lock.unlock();
        }
    }

    @Override
    public boolean silicium$isTrimmed() {
        return this.silicium$trimmed;
    }

    @Override
    public Map<ModelResourceLocation, UnbakedModel> silicium$topLevelModels() {
        return this.topLevelModels;
    }

    @Override
    public Map<ResourceLocation, UnbakedModel> silicium$unbakedCache() {
        return this.unbakedCache;
    }

    @Override
    public UnbakedModel silicium$getModel(ResourceLocation location) {
        return this.getModel(location);
    }

    @Override
    public int silicium$releaseRebuilt() {
        int released = 0;
        Map<ModelResourceLocation, UnbakedModel> topLevel;
        ReentrantLock lock = this.silicium$lock();
        lock.lock();
        try {
            if (!this.silicium$trimmed) {
                return 0;
            }
            Set<ResourceLocation> kept = this.silicium$keptUnbaked;
            if (kept != null && this.unbakedCache.size() > kept.size()) {
                int before = this.unbakedCache.size();
                this.unbakedCache.keySet().retainAll(kept);
                released += before - this.unbakedCache.size();
            }
            if (this.silicium$bakedCacheReleased && !this.bakedCache.isEmpty()) {
                released += this.bakedCache.size();
                this.bakedCache = Collections.synchronizedMap(new HashMap<>());
            }
            topLevel = this.topLevelModels;
        } finally {
            lock.unlock();
        }
        if (topLevel instanceof LazyTopLevelModels lazy) {
            released += lazy.releaseRebuilt();
        }
        return released;
    }

    @WrapMethod(method = "getModel")
    private UnbakedModel silicium$getModel(ResourceLocation location, Operation<UnbakedModel> original) {
        this.silicium$wrapperCalls++;
        if (!this.silicium$trimmed) {
            return original.call(location);
        }
        ReentrantLock lock = this.silicium$lock();
        lock.lock();
        try {
            boolean fresh = !this.unbakedCache.containsKey(location);
            UnbakedModel model = original.call(location);
            if (fresh && model != null) {
                model.resolveParents(this::getModel);
            }
            return model;
        } finally {
            lock.unlock();
        }
    }

    @Unique
    private Map<ModelResourceLocation, UnbakedModel> silicium$rebuildTopLevel(ModelResourceLocation location) {
        ReentrantLock lock = this.silicium$lock();
        lock.lock();
        try {
            ResourceLocation id = location.id();
            Map<ModelResourceLocation, UnbakedModel> out = new HashMap<>();
            if (ModelResourceLocation.INVENTORY_VARIANT.equals(location.variant())) {
                out.put(location, this.getModel(id.withPrefix("item/")));
                return out;
            }
            StateDefinition<Block, BlockState> definition = BlockStateModelLoaderAccess.silicium$staticDefinitions().get(id);
            if (definition == null && !ModelResourceLocation.STANDALONE_VARIANT.equals(location.variant())) {
                definition = BuiltInRegistries.BLOCK.getOptional(id).map(Block::getStateDefinition).orElse(null);
            }
            if (definition == null) {
                out.put(location, this.getModel(id));
                return out;
            }
            Minecraft minecraft = Minecraft.getInstance();
            ResourceLocation file = BlockStateModelLoader.BLOCKSTATE_LISTER.idToFile(id);
            List<BlockStateModelLoader.LoadedJson> json = ModelLoadingData.loadBlockState(minecraft.getResourceManager(), file);
            BlockStateModelLoader loader = new BlockStateModelLoader(Map.of(file, json != null ? json : List.of()),
                    InactiveProfiler.INSTANCE, this.missingModel, minecraft.getBlockColors(), out::put);
            ((BlockStateModelLoaderAccess) loader).silicium$loadBlockStateDefinitions(id, definition);
            for (UnbakedModel model : out.values()) {
                model.resolveParents(this::getModel);
            }
            return out;
        } finally {
            lock.unlock();
        }
    }
}
