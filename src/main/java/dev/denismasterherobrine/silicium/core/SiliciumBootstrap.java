package dev.denismasterherobrine.silicium.core;

import dev.denismasterherobrine.silicium.analysis.AnalysisReport;
import dev.denismasterherobrine.silicium.analysis.CompatProbes;
import dev.denismasterherobrine.silicium.analysis.CompatibilityAnalyzer;
import dev.denismasterherobrine.silicium.analysis.ModAnalysis;
import dev.denismasterherobrine.silicium.analysis.ModAnalyzer;
import dev.denismasterherobrine.silicium.compat.azurelib.AzureKeyframeExtension;
import dev.denismasterherobrine.silicium.compat.geckolib.GeckoKeyframeExtension;
import dev.denismasterherobrine.silicium.compat.kubejs.KubeJsServerExtension;
import dev.denismasterherobrine.silicium.compat.owo.OwoStackExtension;
import dev.denismasterherobrine.silicium.compat.tacz.TaczSoundExtension;
import dev.denismasterherobrine.silicium.config.SiliciumConfig;
import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
import dev.denismasterherobrine.silicium.lazy.LazyFieldExtension;
import dev.denismasterherobrine.silicium.model.BakeryAccessExtension;
import dev.denismasterherobrine.silicium.nested.NestedJars;
import dev.denismasterherobrine.silicium.quad.QuadStateCheckExtension;
import dev.denismasterherobrine.silicium.texture.PixelAccessExtension;
import dev.denismasterherobrine.silicium.vertex.VertexAccessExtension;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Runs before any Minecraft class is loaded: must not touch game classes.
public final class SiliciumBootstrap {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static volatile boolean started;
    private static volatile ModAnalysis analysis;
    private static volatile CompatibilityAnalyzer.ModelTrimPolicy modelTrimPolicy =
            new CompatibilityAnalyzer.ModelTrimPolicy(false, false, false, false, List.of());
    private static final CompletableFuture<ModAnalysis> ANALYSIS = new CompletableFuture<>();
    private static volatile boolean mixinPixelReadsRewritten;
    private static volatile boolean bakeryAccessClassified;
    private static volatile Set<Feature> mixinsSkipped = Set.of();
    private static volatile int[] transformTimeClasses = {0, 0};

    private SiliciumBootstrap() {
    }

    public static synchronized void start(boolean fromMixinPlugin) {
        if (started) {
            return;
        }
        started = true;
        // First, before Silicium starts any thread: class loading could deadlock with Mixin otherwise.
        transformTimeClasses = TransformTimeClasses.preload(SiliciumMixinPlugin.class, PixelAccessExtension.class,
                QuadStateCheckExtension.class, LazyFieldExtension.class, BakeryAccessExtension.class,
                VertexAccessExtension.class, OwoStackExtension.class, KubeJsServerExtension.class, TaczSoundExtension.class,
                GeckoKeyframeExtension.class, AzureKeyframeExtension.class);
        if (Boolean.getBoolean("silicium.benchmark")) {
            behaveLikeProduction();
        }
        MemoryReturn.init();
        SiliciumConfig config = SiliciumConfig.get();
        boolean client = FMLLoader.getDist().isClient();

        List<Feature> pending = new ArrayList<>();
        for (Feature feature : Feature.values()) {
            if (feature.clientOnly() && !client) {
                FeatureManager.set(feature, false, FeatureManager.Source.SIDE, List.of());
            } else if (config.mode(feature) == SiliciumConfig.Mode.OFF) {
                FeatureManager.set(feature, false, FeatureManager.Source.CONFIG_OFF,
                        config.disableAll() ? List.of("silicium.disableAll is set") : List.of());
            } else {
                pending.add(feature);
            }
        }

        if (fromMixinPlugin && pending.contains(Feature.SPRITE_COMPRESSION)) {
            mixinPixelReadsRewritten = MixinExtensions.register(new PixelAccessExtension());
        }
        if (pending.contains(Feature.BAKED_QUAD_DEDUP) && !(fromMixinPlugin && MixinExtensions.register(new QuadStateCheckExtension()))) {
            pending.remove(Feature.BAKED_QUAD_DEDUP);
            FeatureManager.set(Feature.BAKED_QUAD_DEDUP, false, FeatureManager.Source.RUNTIME,
                    List.of("the BakedQuad field check could not be installed"));
        }
        if (pending.contains(Feature.LAZY_MIXIN_FIELDS) && !(fromMixinPlugin && MixinExtensions.register(new LazyFieldExtension()))) {
            pending.remove(Feature.LAZY_MIXIN_FIELDS);
            FeatureManager.set(Feature.LAZY_MIXIN_FIELDS, false, FeatureManager.Source.RUNTIME,
                    List.of("the Mixin extension could not be installed"));
        }
        if (pending.contains(Feature.MODEL_BAKERY_TRIM) && fromMixinPlugin) {
            bakeryAccessClassified = MixinExtensions.register(new BakeryAccessExtension());
        }
        if (pending.contains(Feature.QUAD_COMPRESSION) && !(fromMixinPlugin && MixinExtensions.register(new VertexAccessExtension()))) {
            pending.remove(Feature.QUAD_COMPRESSION);
            FeatureManager.set(Feature.QUAD_COMPRESSION, false, FeatureManager.Source.RUNTIME,
                    List.of("the vertex read redirection could not be installed"));
        }
        if (pending.contains(Feature.OWO_COMPAT) && !(fromMixinPlugin && MixinExtensions.register(new OwoStackExtension()))) {
            pending.remove(Feature.OWO_COMPAT);
            FeatureManager.set(Feature.OWO_COMPAT, false, FeatureManager.Source.RUNTIME,
                    List.of("the Mixin extension could not be installed"));
        }
        if (pending.contains(Feature.KUBEJS_COMPAT) && !(fromMixinPlugin && MixinExtensions.register(new KubeJsServerExtension()))) {
            pending.remove(Feature.KUBEJS_COMPAT);
            FeatureManager.set(Feature.KUBEJS_COMPAT, false, FeatureManager.Source.RUNTIME,
                    List.of("the Mixin extension could not be installed"));
        }
        if (pending.contains(Feature.TACZ_COMPAT) && !(fromMixinPlugin && MixinExtensions.register(new TaczSoundExtension()))) {
            pending.remove(Feature.TACZ_COMPAT);
            FeatureManager.set(Feature.TACZ_COMPAT, false, FeatureManager.Source.RUNTIME,
                    List.of("the Mixin extension could not be installed"));
        }
        if (pending.contains(Feature.GECKOLIB_COMPAT) && !(fromMixinPlugin && MixinExtensions.register(new GeckoKeyframeExtension()))) {
            pending.remove(Feature.GECKOLIB_COMPAT);
            FeatureManager.set(Feature.GECKOLIB_COMPAT, false, FeatureManager.Source.RUNTIME,
                    List.of("the Mixin extension could not be installed"));
        }
        if (pending.contains(Feature.AZURELIB_COMPAT) && !(fromMixinPlugin && MixinExtensions.register(new AzureKeyframeExtension()))) {
            pending.remove(Feature.AZURELIB_COMPAT);
            FeatureManager.set(Feature.AZURELIB_COMPAT, false, FeatureManager.Source.RUNTIME,
                    List.of("the Mixin extension could not be installed"));
        }
        Set<Feature> skipped = EnumSet.noneOf(Feature.class);
        for (Feature feature : Feature.values()) {
            FeatureManager.Status status = FeatureManager.peek(feature);
            if (status != null && !status.enabled()) {
                skipped.add(feature);
            }
        }
        mixinsSkipped = Set.copyOf(skipped);
        if (pending.remove(Feature.NESTED_JARS)) {
            FeatureManager.set(Feature.NESTED_JARS, true, config.mode(Feature.NESTED_JARS) == SiliciumConfig.Mode.ON
                    ? FeatureManager.Source.FORCED : FeatureManager.Source.AUTO, List.of());
            NestedJars.start();
        }

        Thread thread = new Thread(() -> runAnalysis(config, pending), "Silicium Analysis");
        thread.setDaemon(true);
        thread.start();
    }

    private static void behaveLikeProduction() {
        try {
            java.lang.reflect.Field production = FMLLoader.class.getDeclaredField("production");
            UnsafeAccess.trustedLookup().unreflectSetter(production).invoke(true);
        } catch (Throwable t) {
            LOGGER.warn("[Silicium] Benchmark: could not make FML report a normal installation: {}", t.toString());
        }
    }

    private static void runAnalysis(SiliciumConfig config, List<Feature> pending) {
        ModAnalysis result = null;
        Throwable failure = null;
        try {
            result = ModAnalyzer.run(SiliciumConfig.cacheFile("analysis-cache.txt"), config.analysisCache());
            analysis = result;
        } catch (Throwable t) {
            failure = t;
            LOGGER.error("[Silicium] Mod analysis failed; optimizations that rely on it stay disabled", t);
        }

        for (Feature feature : pending) {
            boolean forced = config.mode(feature) == SiliciumConfig.Mode.ON;
            if (feature.targetMod() != null && (result == null || !result.hasMod(feature.targetMod()))) {
                FeatureManager.set(feature, false, FeatureManager.Source.NOT_INSTALLED, List.of());
                continue;
            }
            if (result == null) {
                FeatureManager.set(feature, forced, forced ? FeatureManager.Source.FORCED : FeatureManager.Source.ANALYSIS,
                        List.of("mod analysis failed: " + failure));
                continue;
            }
            CompatibilityAnalyzer.Verdict verdict = switch (feature) {
                case SPRITE_COMPRESSION -> CompatibilityAnalyzer.spriteCompression(result, mixinPixelReadsRewritten, CoremodBridge.pixelReaders());
                case BAKED_QUAD_DEDUP -> CompatibilityAnalyzer.bakedQuadDedup(result);
                case QUAD_COMPRESSION -> CompatibilityAnalyzer.quadCompression(result, CoremodBridge.vertexReaders());
                case COMPACT_MODEL_REGISTRY -> CompatibilityAnalyzer.compactModelRegistry(result);
                case SCAN_DATA_RELEASE -> CompatibilityAnalyzer.scanDataRelease(result);
                case LAZY_STATE_CODECS -> CompatibilityAnalyzer.lazyStateCodecs(result);
                case COMPACT_STATE_IDS -> CompatibilityAnalyzer.compactStateIds(result);
                case MEMORY_RETURN -> CompatibilityAnalyzer.memoryReturn(result, MemoryReturn.jvmNotes());
                case LAZY_LAMBDAS -> CoremodBridge.installed()
                        ? new CompatibilityAnalyzer.Verdict(true, List.of(), List.of(CoremodBridge.summary()))
                        : new CompatibilityAnalyzer.Verdict(false, List.of("Silicium's class transformer (silicium-coremod) is not loaded"), List.of());
                case CACHE_RELEASE, SHAPE_SHARING, LAZY_MIXIN_FIELDS, MIXIN_DATA_RELEASE, NESTED_JARS, VALUE_SHARING, SEARCH_RELEASE, SOUND_RELEASE, ATLAS_TRIM, TEXTURE_CLEAR, LEAK_FIXES, ASSET_PRUNING -> new CompatibilityAnalyzer.Verdict(true, List.of(), List.of());
                case FUSION_COMPAT, ATHENA_COMPAT, FERRITECORE_COMPAT, KUBEJS_COMPAT, KUBEJSSTUDIO_COMPAT, EXTRASOUNDS_COMPAT, JEI_COMPAT,
                        CONTINUITY_COMPAT, CONFLUENCE_COMPAT, GA2_COMPAT -> CompatibilityAnalyzer.targetMod(result, feature.targetMod());
                case OWO_COMPAT -> CompatibilityAnalyzer.owo(result);
                case INGREDIENT_RELEASE -> CompatibilityAnalyzer.ingredientRelease(result);
                case STRUCTURE_CACHE -> CompatibilityAnalyzer.structureCache(result);
                case TACZ_COMPAT -> CompatibilityAnalyzer.tacz(result);
                case GECKOLIB_COMPAT -> CompatibilityAnalyzer.geckolib(result);
                case AZURELIB_COMPAT -> CompatibilityAnalyzer.azurelib(result);
                case GECKOLIB_ASSETS -> CompatibilityAnalyzer.geckolibAssets(result);
                case AZURELIB_ASSETS -> CompatibilityAnalyzer.azurelibAssets(result);
                case MORECULLING_COMPAT -> CompatibilityAnalyzer.stateArrays(result, "moreculling", CompatProbes.MORECULLING_SHAPES);
                case SABLE_COMPAT -> CompatibilityAnalyzer.stateArrays(result, "sable", CompatProbes.SABLE_PROPERTIES);
                case ZETA_COMPAT -> CompatibilityAnalyzer.zeta(result);
                case ECLIPTIC_COMPAT -> CompatibilityAnalyzer.eclipticSeasons(result);
                case HAMMERLIB_COMPAT -> CompatibilityAnalyzer.hammerlib(result);
                case FANCYMENU_COMPAT -> CompatibilityAnalyzer.targetMod(result, feature.targetMod());
                case MODERNFIX_COMPAT -> CompatibilityAnalyzer.modernfix(result);
                case MODEL_BAKERY_TRIM -> {
                    CompatibilityAnalyzer.ModelTrimPolicy policy = CompatibilityAnalyzer.modelTrim(result);
                    if (forced) {
                        policy = new CompatibilityAnalyzer.ModelTrimPolicy(true, true, true, true, List.of());
                    }
                    modelTrimPolicy = policy;
                    yield CompatibilityAnalyzer.modelBakeryTrim(result, policy);
                }
            };
            List<String> notes = new ArrayList<>(verdict.blockers());
            notes.addAll(verdict.notes());
            if (verdict.safe()) {
                FeatureManager.set(feature, true, forced ? FeatureManager.Source.FORCED : FeatureManager.Source.AUTO, notes);
            } else {
                FeatureManager.set(feature, forced, forced ? FeatureManager.Source.FORCED : FeatureManager.Source.ANALYSIS, notes);
            }
        }
        FeatureManager.markDecided();

        if (result != null) {
            AnalysisReport.write(result, FMLPaths.GAMEDIR.get().resolve("logs").resolve("silicium-analysis.txt"));
            LOGGER.info("[Silicium] Analyzed {} mod files ({} classes, {} mixins) in {} ms ({} from cache)",
                    result.files().size(), result.totalClasses(), result.totalMixins(), result.millis(), result.cachedFiles());
            LOGGER.info("[Silicium] Class transformer: {}", CoremodBridge.summary());
            for (Feature feature : Feature.values()) {
                FeatureManager.Status status = FeatureManager.status(feature);
                LOGGER.info("[Silicium] {}: {}", feature.id(), status.source().text());
                if (config.verbose() || !status.enabled()) {
                    for (String note : status.notes()) {
                        LOGGER.info("[Silicium]   - {}", note);
                    }
                }
            }
        }
        ANALYSIS.complete(result);
    }

    public static ModAnalysis analysis() {
        return analysis;
    }

    public static CompletableFuture<ModAnalysis> analysisFuture() {
        return ANALYSIS;
    }

    public static boolean mixinsApplied(Feature feature) {
        return !mixinsSkipped.contains(feature);
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("transformTimeClassesLoaded", transformTimeClasses[0]);
        result.put("transformTimeClassesLeftOut", transformTimeClasses[1]);
    }

    public static boolean bakeryAccessClassified() {
        return bakeryAccessClassified;
    }

    public static CompatibilityAnalyzer.ModelTrimPolicy modelTrimPolicy() {
        FeatureManager.status(Feature.MODEL_BAKERY_TRIM);
        return modelTrimPolicy;
    }
}
