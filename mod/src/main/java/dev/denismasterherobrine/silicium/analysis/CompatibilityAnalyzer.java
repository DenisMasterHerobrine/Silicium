package dev.denismasterherobrine.silicium.analysis;

import dev.denismasterherobrine.silicium.platform.Names;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class CompatibilityAnalyzer {

    public record Verdict(boolean safe, List<String> blockers, List<String> notes) {
    }

    public record ModelTrimPolicy(boolean modelResources, boolean unbakedCache, boolean bakedCache, boolean topLevelModels,
                                  List<String> kept) {
        public boolean anything() {
            return this.modelResources || this.unbakedCache || this.bakedCache || this.topLevelModels;
        }
    }

    private CompatibilityAnalyzer() {
    }

    public static Verdict spriteCompression(ModAnalysis analysis, boolean mixinCodeRewritten, Set<String> transformedReaders) {
        List<ScanHit> blocking = new ArrayList<>(analysis.hits(CompatProbes.NATIVE_IMAGE_PIXELS, ScanHit.Kind.REFLECTION));
        List<ScanHit> redirected = new ArrayList<>(analysis.hits(CompatProbes.NATIVE_IMAGE_PIXELS, ScanHit.Kind.MIXIN));
        List<ScanHit> transformed = new ArrayList<>();
        List<ScanHit> ownImages = new ArrayList<>();
        List<ScanHit> allocationChecks = new ArrayList<>();
        for (ScanHit hit : analysis.hits(CompatProbes.NATIVE_IMAGE_PIXELS, ScanHit.Kind.DIRECT)) {
            if (hit.inMixin()) {
                (mixinCodeRewritten ? redirected : blocking).add(hit);
            } else if (transformedReaders.contains(hit.className())) {
                transformed.add(hit);
            } else if (PixelReadProvenance.OWN_IMAGE.equals(hit.detail())) {
                ownImages.add(hit);
            } else if (PixelReadProvenance.ALLOCATION_CHECK.equals(hit.detail())) {
                allocationChecks.add(hit);
            } else {
                blocking.add(hit);
            }
        }

        List<String> notes = new ArrayList<>();
        if (!blocking.isEmpty()) {
            notes.add("raw NativeImage pixel pointers are read where Silicium cannot redirect them, so released memory could be observed");
        }
        if (!redirected.isEmpty()) {
            notes.add("pixel reads in mixin code are redirected automatically: " + modsOf(redirected));
        }
        if (!transformed.isEmpty()) {
            notes.add("pixel reads in mod code are redirected by Silicium's class transformer: " + modsOf(transformed));
        }
        if (!ownImages.isEmpty()) {
            notes.add("raw pixel reads only on images created in the same method (not atlas sprites): " + modsOf(ownImages));
        }
        if (!allocationChecks.isEmpty()) {
            notes.add("raw pixel reads that only check whether an image is allocated: " + modsOf(allocationChecks));
        }
        return new Verdict(blocking.isEmpty(), describe(blocking), notes);
    }

    public static ModelTrimPolicy modelTrim(ModAnalysis analysis) {
        List<String> kept = new ArrayList<>();
        boolean modelResources = allowed(analysis, CompatProbes.BAKERY_MODEL_RESOURCES, kept, "modelResources",
                Set.of(MapLookups.READS_ONLY));
        boolean unbakedCache = allowed(analysis, CompatProbes.BAKERY_UNBAKED_CACHE, kept, "unbakedCache", Set.of());
        boolean bakedCache = allowed(analysis, CompatProbes.BAKERY_BAKED_CACHE, kept, "bakedCache", Set.of());
        boolean topLevelModels = allowed(analysis, CompatProbes.BAKERY_TOP_LEVEL_MODELS, kept, "topLevelModels",
                Set.of(MapLookups.READS_ONLY, MapLookups.LOOKUPS_ONLY));
        List<ScanHit> lookups = new ArrayList<>();
        for (Probe probe : CompatProbes.BAKERY_MAPS) {
            for (ScanHit hit : analysis.hits(probe, ScanHit.Kind.DIRECT)) {
                if (MapLookups.READS_ONLY.equals(hit.detail()) || MapLookups.LOOKUPS_ONLY.equals(hit.detail())) {
                    lookups.add(hit);
                }
            }
        }
        if (!lookups.isEmpty()) {
            kept.add("only look entries up in the bakery's maps: " + modsOf(lookups));
        }
        return new ModelTrimPolicy(modelResources, unbakedCache, bakedCache, topLevelModels, kept);
    }

    public static Verdict modelBakeryTrim(ModAnalysis analysis, ModelTrimPolicy policy) {
        List<String> notes = new ArrayList<>();
        List<String> released = new ArrayList<>();
        if (policy.modelResources()) released.add("modelResources");
        if (policy.unbakedCache()) released.add("unbakedCache");
        if (policy.bakedCache()) released.add("bakedCache");
        if (policy.topLevelModels()) released.add("topLevelModels");
        notes.add(released.isEmpty() ? "nothing can be released" : "may release: " + String.join(", ", released));
        notes.addAll(policy.kept());

        List<ScanHit> getModel = analysis.hits(CompatProbes.BAKERY_GET_MODEL, ScanHit.Kind.DIRECT, ScanHit.Kind.REFLECTION);
        if (!getModel.isEmpty()) {
            notes.add("models requested after baking are reloaded on demand for: " + modsOf(getModel));
        }
        List<ScanHit> topLevel = analysis.hits(CompatProbes.BAKER_GET_TOP_LEVEL_MODEL, ScanHit.Kind.DIRECT, ScanHit.Kind.REFLECTION);
        if (!topLevel.isEmpty()) {
            notes.add("top-level models requested after baking are rebuilt on demand for: " + modsOf(topLevel));
        }
        List<ScanHit> bakeryUsers = analysis.hits(CompatProbes.MANAGER_GET_MODEL_BAKERY, ScanHit.Kind.DIRECT, ScanHit.Kind.REFLECTION);
        if (!bakeryUsers.isEmpty()) {
            notes.add("mods holding the model bakery after loading (handled): " + modsOf(bakeryUsers));
        }
        List<ScanHit> mixins = new ArrayList<>();
        for (Probe probe : List.of(CompatProbes.BAKERY_MODEL_RESOURCES, CompatProbes.BAKERY_UNBAKED_CACHE,
                CompatProbes.BAKERY_BAKED_CACHE, CompatProbes.BAKERY_TOP_LEVEL_MODELS)) {
            mixins.addAll(analysis.hits(probe, ScanHit.Kind.MIXIN));
        }
        if (!mixins.isEmpty()) {
            notes.add("re-checked at runtime against the mixins actually applied: " + modsOf(mixins));
        }
        return new Verdict(policy.anything(), policy.anything() ? List.of() : List.of("every structure is in use by other mods"), notes);
    }

    // Releasing the whole bakery: only if no mod asks the model manager for it.
    public static Verdict bakeryRelease(ModAnalysis analysis) {
        List<ScanHit> users = new ArrayList<>(analysis.hits(CompatProbes.MANAGER_GET_MODEL_BAKERY));
        users.addAll(analysis.hits(CompatProbes.MANAGER_BAKERY_FIELD));
        return users.isEmpty() ? new Verdict(true, List.of(), List.of())
                : new Verdict(false, List.of("the model bakery is used after loading by: " + modsOf(users)), List.of());
    }

    public static Verdict bakedQuadDedup(ModAnalysis analysis) {
        List<String> notes = new ArrayList<>();
        List<MixinDecl> mixins = analysis.mixinsTargeting(CompatProbes.BAKED_QUAD);
        if (!mixins.isEmpty()) {
            Map<String, Integer> mods = new LinkedHashMap<>();
            mixins.forEach(mixin -> mods.merge(mixin.modId(), 1, Integer::sum));
            notes.add("mixins into BakedQuad (fields they add are verified at runtime): " + String.join(", ", mods.keySet()));
        }
        return new Verdict(true, List.of(), notes);
    }

    public static Verdict quadCompression(ModAnalysis analysis, Set<String> transformedReaders) {
        List<ScanHit> blocking = new ArrayList<>(analysis.hits(CompatProbes.BAKED_QUAD_VERTICES, ScanHit.Kind.REFLECTION));
        List<ScanHit> redirected = new ArrayList<>(analysis.hits(CompatProbes.BAKED_QUAD_VERTICES, ScanHit.Kind.MIXIN));
        List<ScanHit> transformed = new ArrayList<>();
        for (ScanHit hit : analysis.hits(CompatProbes.BAKED_QUAD_VERTICES, ScanHit.Kind.DIRECT)) {
            if (hit.inMixin()) {
                redirected.add(hit);
            } else {
                (transformedReaders.contains(hit.className()) ? transformed : blocking).add(hit);
            }
        }
        List<String> notes = new ArrayList<>();
        if (!blocking.isEmpty()) {
            notes.add("vertex arrays are read directly where Silicium cannot redirect the reads");
        }
        if (!redirected.isEmpty()) {
            notes.add("vertex reads in mixin code are redirected automatically: " + modsOf(redirected));
        }
        if (!transformed.isEmpty()) {
            notes.add("vertex reads in mod code are redirected by Silicium's class transformer: " + modsOf(transformed));
        }
        return new Verdict(blocking.isEmpty(), describe(blocking), notes);
    }

    public static Verdict compactModelRegistry(ModAnalysis analysis) {
        List<String> notes = new ArrayList<>();
        List<ScanHit> direct = new ArrayList<>(analysis.hits(CompatProbes.BAKERY_BAKED_TOP_LEVEL, ScanHit.Kind.DIRECT, ScanHit.Kind.REFLECTION, ScanHit.Kind.MIXIN));
        direct.addAll(analysis.hits(CompatProbes.MANAGER_BAKED_REGISTRY, ScanHit.Kind.DIRECT, ScanHit.Kind.REFLECTION, ScanHit.Kind.MIXIN));
        if (!direct.isEmpty()) {
            notes.add("mods accessing the baked model map directly (they get the compact map): " + modsOf(direct));
        }
        return new Verdict(true, List.of(), notes);
    }

    public static Verdict scanDataRelease(ModAnalysis analysis) {
        List<String> notes = new ArrayList<>();
        List<ScanHit> readers = new ArrayList<>(analysis.hits(CompatProbes.ALL_SCAN_DATA, ScanHit.Kind.DIRECT, ScanHit.Kind.REFLECTION));
        readers.addAll(analysis.hits(CompatProbes.SCAN_RESULT, ScanHit.Kind.DIRECT, ScanHit.Kind.REFLECTION));
        if (!readers.isEmpty()) {
            notes.add("mods reading mod scan data (normally while loading; later reads re-scan the file): " + modsOf(readers));
        }
        return new Verdict(true, List.of(), notes);
    }

    public static Verdict lazyStateCodecs(ModAnalysis analysis) {
        List<String> notes = new ArrayList<>();
        List<MixinDecl> mixins = analysis.mixinsTargeting(Names.type("net/minecraft/world/level/block/state/StateDefinition"));
        if (!mixins.isEmpty()) {
            Map<String, Integer> mods = new LinkedHashMap<>();
            mixins.forEach(mixin -> mods.merge(mixin.modId(), 1, Integer::sum));
            notes.add("other mixins into StateDefinition: " + String.join(", ", mods.keySet()));
        }
        return new Verdict(true, List.of(), notes);
    }

    // Faces are records, but what is in their array of vertices can be replaced, and mixins can give them more than the record holds.
    public static Verdict entityModelSharing(ModAnalysis analysis) {
        List<String> blockers = new ArrayList<>();
        for (MixinDecl mixin : analysis.mixinsTargeting(CompatProbes.MODEL_POLYGON)) {
            if (!mixin.modId().equals("silicium")) {
                blockers.add(mixin.modId() + " (" + mixin.mixinClass().replace('/', '.') + ") changes what a face of an entity model is");
            }
        }
        List<ScanHit> writers = new ArrayList<>(analysis.hits(CompatProbes.POLYGON_VERTICES, ScanHit.Kind.DIRECT));
        writers.removeIf(hit -> !hit.detail().equals(VertexWrites.IN_PLACE) || hit.modId().equals("minecraft") || hit.modId().equals("neoforge"));
        blockers.addAll(describe(writers));
        return new Verdict(blockers.isEmpty(), blockers, List.of());
    }

    public static Verdict compactStateIds(ModAnalysis analysis) {
        List<ScanHit> users = new ArrayList<>(analysis.hits(CompatProbes.ID_MAPPER_TABLE, ScanHit.Kind.DIRECT, ScanHit.Kind.REFLECTION, ScanHit.Kind.MIXIN));
        users.removeIf(hit -> hit.modId().equals("minecraft") || hit.modId().equals("neoforge") || hit.modId().equals("silicium"));
        List<String> notes = new ArrayList<>();
        if (!users.isEmpty()) {
            notes.add("mods reading the block state id table (answered from the states): " + modsOf(users));
        }
        Map<String, Integer> mixins = new LinkedHashMap<>();
        for (String target : List.of(CompatProbes.ID_MAPPER, CompatProbes.BLOCK_STATE_ID_MAP)) {
            analysis.mixinsTargeting(target).forEach(mixin -> mixins.merge(mixin.modId(), 1, Integer::sum));
        }
        mixins.remove("silicium");
        if (!mixins.isEmpty()) {
            notes.add("other mixins into IdMapper: " + String.join(", ", mixins.keySet()));
        }
        return new Verdict(true, List.of(), notes);
    }

    public static Verdict memoryReturn(ModAnalysis analysis, List<String> jvmNotes) {
        List<String> notes = new ArrayList<>(jvmNotes);
        List<ScanHit> setters = analysis.hits(CompatProbes.SET_VM_OPTION, ScanHit.Kind.DIRECT, ScanHit.Kind.REFLECTION);
        if (!setters.isEmpty()) {
            notes.add("mods changing JVM options at runtime: " + modsOf(setters));
        }
        return new Verdict(true, List.of(), notes);
    }

    public static Verdict targetMod(ModAnalysis analysis, String modId) {
        List<String> notes = new ArrayList<>();
        for (ModFileReport file : analysis.files()) {
            if (file.modIds().contains(modId)) {
                notes.add("applies to " + file.fileName() + "; its code is checked before anything is changed");
            }
        }
        return new Verdict(true, List.of(), notes);
    }

    private static final Set<String> OWO_OWN = Set.of("io/wispforest/owo/ext/OwoItem", CompatProbes.OWO_DERIVED_MAP,
            "io/wispforest/owo/mixin/ext/ItemStackMixin");

    public static Verdict owo(ModAnalysis analysis) {
        List<String> notes = new ArrayList<>(targetMod(analysis, "owo").notes());
        List<ScanHit> users = new ArrayList<>();
        for (Probe probe : CompatProbes.OWO) {
            users.addAll(analysis.hits(probe));
        }
        users.removeIf(hit -> hit.modId().equals("owo") && OWO_OWN.contains(hit.className()));
        List<String> blockers = new ArrayList<>(describe(users));
        Set<String> forwarding = new HashSet<>();
        for (ScanHit hit : analysis.hits(CompatProbes.OWO_WRAPPER_MIXIN)) {
            if (OwoWrapperMixins.FORWARDS_ONLY.equals(hit.detail())) {
                forwarding.add(hit.className());
            }
        }
        for (String owoClass : OWO_OWN) {
            for (MixinDecl mixin : analysis.mixinsTargeting(owoClass)) {
                String what = mixin.modId() + " (" + mixin.mixinClass().replace('/', '.') + ") mixes into " + owoClass.replace('/', '.');
                if (mixin.targets().equals(List.of(CompatProbes.OWO_DERIVED_MAP)) && forwarding.contains(mixin.mixinClass())) {
                    notes.add(what + ", only forwarding lookups: stacks without the wrapper answer the same");
                } else {
                    blockers.add(what);
                }
            }
        }
        if (analysis.hasMod("memorypatcher")) {
            blockers.add("memorypatcher changes owo's component maps itself");
        }
        return new Verdict(blockers.isEmpty(), blockers, notes);
    }

    public static Verdict ingredientRelease(ModAnalysis analysis) {
        List<ScanHit> blocking = new ArrayList<>();
        List<ScanHit> mixins = new ArrayList<>();
        for (Probe probe : CompatProbes.INGREDIENT_CACHES) {
            blocking.addAll(analysis.hits(probe, ScanHit.Kind.DIRECT, ScanHit.Kind.REFLECTION));
            mixins.addAll(analysis.hits(probe, ScanHit.Kind.MIXIN));
        }
        List<String> notes = new ArrayList<>();
        if (!blocking.isEmpty()) {
            notes.add("the computed item lists are read directly where a released list could be seen");
        }
        if (!mixins.isEmpty()) {
            notes.add("mixins into Ingredient using its item lists (re-checked at runtime: only their getItems/getStackingIds may read them): "
                    + modsOf(mixins));
        }
        return new Verdict(blocking.isEmpty(), describe(blocking), notes);
    }

    public static Verdict structureCache(ModAnalysis analysis) {
        List<String> notes = new ArrayList<>();
        List<String> mods = dataFixingMods(analysis);
        if (!mods.isEmpty()) {
            notes.add("mods changing how data is upgraded (their versions are part of the cache key): " + String.join(", ", mods));
        }
        return new Verdict(true, List.of(), notes);
    }

    public static List<String> dataFixingMods(ModAnalysis analysis) {
        Set<String> mods = new java.util.TreeSet<>();
        for (String target : CompatProbes.DATA_FIXING) {
            for (MixinDecl mixin : analysis.mixinsTargeting(target)) {
                if (!mixin.mixinClass().startsWith("dev/denismasterherobrine/silicium/")) {
                    mods.add(mixin.modId());
                }
            }
        }
        return List.copyOf(mods);
    }

    public static Verdict tacz(ModAnalysis analysis) {
        List<String> notes = new ArrayList<>(targetMod(analysis, "tacz").notes());
        List<String> blockers = foreignMixins(analysis, Set.of("tacz"), List.of("com/tacz/guns/client/resource/manager/SoundAssetsManager",
                "com/tacz/guns/client/sound/GunSoundInstance", "com/tacz/guns/client/resource/manager/SoundAssetsManager$SoundData"));
        return new Verdict(blockers.isEmpty(), blockers, notes);
    }

    public static Verdict geckolib(ModAnalysis analysis) {
        List<String> notes = new ArrayList<>(targetMod(analysis, "geckolib").notes());
        List<String> blockers = foreignMixins(analysis, Set.of("geckolib"), List.of(CompatProbes.GECKO_KEYFRAME, CompatProbes.GECKO_CONSTANT));
        if (analysis.hasMod("memorypatcher")) {
            blockers.add("memorypatcher shares GeckoLib's keyframe data itself");
        }
        return new Verdict(blockers.isEmpty(), blockers, notes);
    }

    public static Verdict azurelib(ModAnalysis analysis) {
        List<String> notes = azureNotes(analysis);
        List<String> classes = new ArrayList<>(CompatProbes.AZURE_KEYFRAMES);
        classes.addAll(CompatProbes.AZURE_CONSTANTS);
        classes.addAll(CompatProbes.AZURE_MOLANG_VALUES);
        List<String> blockers = foreignMixins(analysis, CompatProbes.AZURE_MODS, classes);
        if (analysis.hasMod("memorypatcher")) {
            blockers.add("memorypatcher shares AzureLib's keyframe data itself");
        }
        List<ScanHit> setters = new ArrayList<>(analysis.hits(CompatProbes.AZURE_CONSTANT_SET));
        setters.removeIf(hit -> CompatProbes.AZURE_CONSTANTS.contains(hit.className()));
        if (setters.isEmpty()) {
            notes.add("constants are never changed after they are created (no class calls Constant.set)");
        } else {
            for (String line : describe(setters)) {
                blockers.add("constants are changed: " + line);
            }
        }
        return new Verdict(blockers.isEmpty(), blockers, notes);
    }

    public static Verdict stateArrays(ModAnalysis analysis, String owner, Probe field) {
        List<String> notes = new ArrayList<>(targetMod(analysis, owner).notes());
        List<ScanHit> others = new ArrayList<>(analysis.hits(field));
        others.removeIf(hit -> hit.modId().equals(owner));
        return new Verdict(others.isEmpty(), describe(others), notes);
    }

    public static Verdict zeta(ModAnalysis analysis) {
        List<String> notes = new ArrayList<>(targetMod(analysis, "zeta").notes());
        List<ScanHit> users = new ArrayList<>();
        for (Probe probe : CompatProbes.ZETA_DIGEST_USES) {
            users.addAll(analysis.hits(probe));
        }
        users.removeIf(hit -> hit.modId().equals("zeta") || hit.modId().equals("quark"));
        return new Verdict(users.isEmpty(), describe(users), notes);
    }

    public static Verdict hammerlib(ModAnalysis analysis) {
        List<String> notes = new ArrayList<>(targetMod(analysis, "hammerlib").notes());
        List<ScanHit> users = new ArrayList<>();
        for (Probe probe : CompatProbes.HAMMERLIB_INDEX_USES) {
            users.addAll(analysis.hits(probe));
        }
        users.removeIf(hit -> hit.modId().equals("hammerlib"));
        return new Verdict(users.isEmpty(), describe(users), notes);
    }

    public static Verdict modernfix(ModAnalysis analysis) {
        List<String> notes = new ArrayList<>(targetMod(analysis, "modernfix").notes());
        List<String> blockers = foreignMixins(analysis, Set.of("modernfix"), List.of(
                "org/embeddedt/modernfix/neoforge/dynresources/ModelBakeEventHelper",
                "org/embeddedt/modernfix/neoforge/dynresources/ModelBakeEventHelper$EmulatedModelRegistry",
                "org/embeddedt/modernfix/forge/dynresources/ModelBakeEventHelper_NeoForge",
                "org/embeddedt/modernfix/forge/dynresources/ModelBakeEventHelper_NeoForge$EmulatedModelRegistry"));
        if (blockers.removeIf(blocker -> blocker.contains("argentum.mixin.client.compat.ModernFixBakeHelperMixin"))) {
            notes.add("Argentum fills the set of model locations, which changes nothing about it");
        }
        return new Verdict(blockers.isEmpty(), blockers, notes);
    }

    public static Verdict eclipticSeasons(ModAnalysis analysis) {
        List<String> notes = new ArrayList<>(targetMod(analysis, "eclipticseasons").notes());
        List<ScanHit> others = new ArrayList<>(analysis.hits(CompatProbes.ECLIPTIC_MODELS));
        others.removeIf(hit -> hit.kind() == ScanHit.Kind.DIRECT && MapLookups.READS_ONLY.equals(hit.detail()));
        if (others.isEmpty()) {
            notes.add("its model map is only looked up in");
        }
        return new Verdict(others.isEmpty(), describe(others), notes);
    }

    public static Verdict geckolibAssets(ModAnalysis analysis) {
        List<String> notes = new ArrayList<>(targetMod(analysis, "geckolib").notes());
        List<String> blockers = foreignMixins(analysis, Set.of("geckolib"), List.of("software/bernie/geckolib/cache/GeckoLibCache"));
        notes.add("entity models and animations are parsed when first used and dropped after five minutes unused");
        return new Verdict(blockers.isEmpty(), blockers, notes);
    }

    public static Verdict azurelibAssets(ModAnalysis analysis) {
        List<String> notes = azureNotes(analysis);
        List<String> blockers = foreignMixins(analysis, CompatProbes.AZURE_MODS, CompatProbes.AZURE_ASSET_CACHES);
        notes.add("entity models and animations of both animation systems are parsed when first used and dropped after five minutes unused");
        return new Verdict(blockers.isEmpty(), blockers, notes);
    }

    private static List<String> azureNotes(ModAnalysis analysis) {
        List<String> notes = new ArrayList<>(targetMod(analysis, "azurelib").notes());
        notes.addAll(targetMod(analysis, "azurelibarmor").notes());
        return notes;
    }

    private static List<String> foreignMixins(ModAnalysis analysis, Set<String> owners, List<String> classes) {
        List<String> out = new ArrayList<>();
        for (String target : classes) {
            for (MixinDecl mixin : analysis.mixinsTargeting(target)) {
                if (!owners.contains(mixin.modId()) && !mixin.mixinClass().startsWith("dev/denismasterherobrine/silicium/")) {
                    out.add(mixin.modId() + " (" + mixin.mixinClass().replace('/', '.') + ") mixes into " + target.replace('/', '.'));
                }
            }
        }
        return out;
    }

    private static boolean allowed(ModAnalysis analysis, Probe probe, List<String> kept, String structure, Set<String> harmless) {
        List<ScanHit> hits = new ArrayList<>(analysis.hits(probe, ScanHit.Kind.DIRECT, ScanHit.Kind.REFLECTION));
        hits.removeIf(hit -> hit.kind() == ScanHit.Kind.DIRECT && harmless.contains(hit.detail()));
        if (hits.isEmpty()) {
            return true;
        }
        for (String line : describe(hits)) {
            kept.add("keeping " + structure + ": " + line);
        }
        return false;
    }

    static List<String> describe(List<ScanHit> hits) {
        List<String> out = new ArrayList<>();
        for (ScanHit hit : hits) {
            out.add(hit.describe());
        }
        return out;
    }

    static String modsOf(List<ScanHit> hits) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ScanHit hit : hits) {
            counts.merge(hit.modId(), 1, Integer::sum);
        }
        List<String> parts = new ArrayList<>();
        counts.forEach((mod, count) -> parts.add(count > 1 ? mod + " (" + count + " classes)" : mod));
        return String.join(", ", parts);
    }
}
