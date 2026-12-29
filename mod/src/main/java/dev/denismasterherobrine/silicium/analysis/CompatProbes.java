package dev.denismasterherobrine.silicium.analysis;

import dev.denismasterherobrine.silicium.platform.Names;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class CompatProbes {
    public static final String NATIVE_IMAGE = Names.type("com/mojang/blaze3d/platform/NativeImage");
    public static final String SPRITE_CONTENTS = Names.type("net/minecraft/client/renderer/texture/SpriteContents");
    public static final String TEXTURE_ATLAS = Names.type("net/minecraft/client/renderer/texture/TextureAtlas");
    public static final String MODEL_BAKERY = Names.type("net/minecraft/client/resources/model/ModelBakery");
    public static final String MODEL_BAKER_IMPL = Names.type("net/minecraft/client/resources/model/ModelBakery$ModelBakerImpl");
    public static final String MODEL_BAKER = Names.type("net/minecraft/client/resources/model/ModelBaker");
    public static final String MODEL_BAKER_EXTENSION = "net/neoforged/neoforge/client/extensions/IModelBakerExtension";
    public static final String MODEL_MANAGER = Names.type("net/minecraft/client/resources/model/ModelManager");
    public static final String BAKED_QUAD = Names.type("net/minecraft/client/renderer/block/model/BakedQuad");
    public static final String MODEL_POLYGON = Names.type("net/minecraft/client/model/geom/ModelPart$Polygon");
    public static final String MODEL_VERTEX = Names.type("net/minecraft/client/model/geom/ModelPart$Vertex");
    public static final String SIMPLE_MODEL_BUILDER = Names.type("net/minecraft/client/resources/model/SimpleBakedModel$Builder");

    public static final Probe NATIVE_IMAGE_PIXELS = field("NativeImage.pixels", "pixels", NATIVE_IMAGE);
    public static final Probe BAKED_QUAD_VERTICES = field("BakedQuad.vertices", "vertices", BAKED_QUAD);

    public static final Probe POLYGON_VERTICES = method("ModelPart.Polygon.vertices", "vertices", MODEL_POLYGON);

    public static final Probe BAKERY_UNBAKED_CACHE = field("ModelBakery.unbakedCache", "unbakedCache", MODEL_BAKERY);
    public static final Probe BAKERY_TOP_LEVEL_MODELS = field("ModelBakery.topLevelModels", "topLevelModels", MODEL_BAKERY);
    public static final Probe BAKERY_MODEL_RESOURCES = field("ModelBakery.modelResources", "modelResources", MODEL_BAKERY);
    public static final Probe BAKERY_BAKED_CACHE = field("ModelBakery.bakedCache", "bakedCache", MODEL_BAKERY);
    public static final Set<Probe> BAKERY_MAPS = Set.of(BAKERY_UNBAKED_CACHE, BAKERY_TOP_LEVEL_MODELS, BAKERY_MODEL_RESOURCES, BAKERY_BAKED_CACHE);
    public static final Probe BAKERY_GET_MODEL = method("ModelBakery.getModel", "getModel", MODEL_BAKERY);
    public static final Probe BAKERY_BAKED_TOP_LEVEL = field("ModelBakery.bakedTopLevelModels", "bakedTopLevelModels", MODEL_BAKERY);
    public static final Probe MANAGER_BAKED_REGISTRY = field("ModelManager.bakedRegistry", "bakedRegistry", MODEL_MANAGER);
    public static final Probe BAKER_GET_TOP_LEVEL_MODEL = method(
            "ModelBaker.getTopLevelModel", "getTopLevelModel", MODEL_BAKER, MODEL_BAKER_EXTENSION, MODEL_BAKER_IMPL);
    public static final Probe MANAGER_GET_MODEL_BAKERY = method("ModelManager.getModelBakery", "getModelBakery", MODEL_MANAGER);

    public static final Probe MANAGER_BAKERY_FIELD = field("ModelManager.modelBakery", "modelBakery", MODEL_MANAGER);

    public static final String MOD_LIST = "net/neoforged/fml/ModList";
    public static final String MOD_FILE_SCAN_DATA = "net/neoforged/neoforgespi/language/ModFileScanData";
    public static final Probe ALL_SCAN_DATA = method("ModList.getAllScanData", "getAllScanData", MOD_LIST);
    public static final Probe SCAN_RESULT = method("IModFile.getScanResult", "getScanResult",
            "net/neoforged/neoforgespi/locating/IModFile", "net/neoforged/fml/loading/moddiscovery/ModFile");

    public static final Probe SET_VM_OPTION = method("HotSpotDiagnosticMXBean.setVMOption", "setVMOption",
            "com/sun/management/HotSpotDiagnosticMXBean");

    public static final Probe OWO_DERIVE_COMPONENTS = name("OwoItem.deriveStackComponents", "deriveStackComponents");
    public static final Probe OWO_STACK_HANDLER = name("owo ItemStackMixin.injectDerivedComponentMap", "injectDerivedComponentMap");
    public static final Probe OWO_DERIVED_MAP_FIELD = name("owo ItemStack.owo$derivedMap", "owo$derivedMap");
    public static final List<Probe> OWO = List.of(OWO_DERIVE_COMPONENTS, OWO_STACK_HANDLER, OWO_DERIVED_MAP_FIELD);
    public static final String OWO_DERIVED_MAP = "io/wispforest/owo/ext/DerivedComponentMap";
    public static final Probe OWO_WRAPPER_MIXIN = new Probe("owo DerivedComponentMap mixin", Set.of(OWO_DERIVED_MAP), "", Probe.Kind.NAME);

    public static final String INGREDIENT = Names.type("net/minecraft/world/item/crafting/Ingredient");
    public static final String ID_MAPPER = Names.type("net/minecraft/core/IdMapper");
    public static final String BLOCK_STATE_ID_MAP = "net/neoforged/neoforge/registries/NeoForgeRegistryCallbacks$BlockCallbacks$ClearableObjectIntIdentityMap";
    public static final Probe ID_MAPPER_TABLE = field("IdMapper.tToId", "tToId", ID_MAPPER, BLOCK_STATE_ID_MAP);
    public static final Probe INGREDIENT_ITEM_STACKS = field("Ingredient.itemStacks", "itemStacks", INGREDIENT);
    public static final Probe INGREDIENT_STACKING_IDS = field("Ingredient.stackingIds", "stackingIds", INGREDIENT);
    public static final List<Probe> INGREDIENT_CACHES = List.of(INGREDIENT_ITEM_STACKS, INGREDIENT_STACKING_IDS);

    public static final String STRUCTURE_TEMPLATE_MANAGER = Names.type("net/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplateManager");
    public static final Set<String> DATA_FIXING = Set.of(STRUCTURE_TEMPLATE_MANAGER, Names.type("net/minecraft/util/datafix/DataFixers"),
            Names.type("net/minecraft/util/datafix/DataFixTypes"), "com/mojang/datafixers/DataFixerUpper", "com/mojang/datafixers/DataFixerBuilder",
            "com/mojang/datafixers/schemas/Schema");

    public static final String GECKO_KEYFRAME = "software/bernie/geckolib/animation/keyframe/Keyframe";
    public static final String GECKO_CONSTANT = "software/bernie/geckolib/loading/math/value/Constant";
    public static final Set<String> AZURE_MODS = Set.of("azurelib", "azurelibarmor");
    public static final List<String> AZURE_KEYFRAMES = List.of("mod/azure/azurelib/core/keyframe/Keyframe",
            "mod/azure/azurelib/rewrite/animation/controller/keyframe/AzKeyframe",
            "mod/azure/azurelib/common/animation/controller/keyframe/AzKeyframe",
            "mod/azure/azurelibarmor/common/animation/controller/keyframe/AzKeyframe");
    public static final List<String> AZURE_CONSTANTS = List.of("mod/azure/azurelib/core/math/Constant", "mod/azure/azurelibarmor/core/math/Constant");
    public static final List<String> AZURE_MOLANG_VALUES = List.of("mod/azure/azurelib/core/molang/expressions/MolangValue",
            "mod/azure/azurelibarmor/core/molang/expressions/MolangValue");
    public static final List<String> AZURE_ASSET_CACHES = List.of("mod/azure/azurelib/common/internal/common/cache/AzureLibCache",
            "mod/azure/azurelib/rewrite/AzResourceCache", "mod/azure/azurelib/rewrite/animation/cache/AzBakedAnimationCache",
            "mod/azure/azurelib/rewrite/model/cache/AzBakedModelCache", "mod/azure/azurelib/common/cache/AzResourceCache",
            "mod/azure/azurelib/common/animation/cache/AzBakedAnimationCache", "mod/azure/azurelib/common/model/cache/AzBakedModelCache",
            "mod/azure/azurelibarmor/common/cache/AzResourceCache", "mod/azure/azurelibarmor/common/animation/cache/AzBakedAnimationCache",
            "mod/azure/azurelibarmor/common/model/cache/AzBakedModelCache");
    public static final Probe MORECULLING_SHAPES = name("MoreCulling BlockStateBase.moreculling$cullingShapesByFace", "moreculling$cullingShapesByFace");
    public static final Probe SABLE_PROPERTIES = name("Sable BlockState.sable$properties", "sable$properties");
    public static final String ZETA_DIGEST = "org/violetmoon/zeta/event/play/ZRecipeCrawl$Digest";
    public static final List<Probe> ZETA_DIGEST_USES = List.of(method("Zeta ZRecipeCrawl.Digest.get", "get", ZETA_DIGEST),
            method("Zeta ZRecipeCrawl.Digest.has", "has", ZETA_DIGEST),
            method("Zeta ZRecipeCrawl.Digest.recursivelyFindCraftedItems", "recursivelyFindCraftedItems", ZETA_DIGEST),
            method("Zeta ZRecipeCrawl.Digest.recursivelyFindCraftedItemsFromStrings", "recursivelyFindCraftedItemsFromStrings", ZETA_DIGEST));
    public static final String ECLIPTIC_MODEL_MANAGER = "com/teamtea/eclipticseasons/client/core/ExtraModelManager";
    public static final Probe ECLIPTIC_MODELS = field("Ecliptic Seasons ExtraModelManager.models", "models", ECLIPTIC_MODEL_MANAGER);
    public static final Map<Probe, Set<String>> STATIC_MAPS = Map.of(ECLIPTIC_MODELS, Set.of("clearForRebaked"));
    public static final String HAMMERLIB_REGISTRY = "org/zeith/hammerlib/annotations/ap/AnnotationProcessorRegistry";
    public static final List<Probe> HAMMERLIB_INDEX_USES = List.of(method("HammerLib AnnotationProcessorRegistry.scan", "scan", HAMMERLIB_REGISTRY),
            method("HammerLib AnnotationProcessorRegistry.scanReg", "scanReg", HAMMERLIB_REGISTRY),
            method("HammerLib AnnotationProcessorRegistry.allAnnotationsFor", "allAnnotationsFor", HAMMERLIB_REGISTRY));
    public static final Probe STATIC_CODECS = new Probe("DataFixerUpper codec in a static field", Set.of(), "", Probe.Kind.NAME);
    public static final Probe AZURE_CONSTANT_SET = method("AzureLib Constant.set", "set", AZURE_CONSTANTS.toArray(String[]::new));

    public static final List<Probe> ALL = List.of(
            NATIVE_IMAGE_PIXELS,
            BAKED_QUAD_VERTICES,
            POLYGON_VERTICES,
            BAKERY_UNBAKED_CACHE,
            BAKERY_TOP_LEVEL_MODELS,
            BAKERY_MODEL_RESOURCES,
            BAKERY_BAKED_CACHE,
            BAKERY_GET_MODEL,
            BAKERY_BAKED_TOP_LEVEL,
            MANAGER_BAKED_REGISTRY,
            BAKER_GET_TOP_LEVEL_MODEL,
            MANAGER_GET_MODEL_BAKERY,
            MANAGER_BAKERY_FIELD,
            ALL_SCAN_DATA,
            SCAN_RESULT,
            SET_VM_OPTION,
            OWO_DERIVE_COMPONENTS,
            OWO_STACK_HANDLER,
            OWO_DERIVED_MAP_FIELD,
            INGREDIENT_ITEM_STACKS,
            INGREDIENT_STACKING_IDS,
            AZURE_CONSTANT_SET,
            MORECULLING_SHAPES,
            SABLE_PROPERTIES,
            ZETA_DIGEST_USES.get(0),
            ZETA_DIGEST_USES.get(1),
            ZETA_DIGEST_USES.get(2),
            ZETA_DIGEST_USES.get(3),
            ECLIPTIC_MODELS,
            HAMMERLIB_INDEX_USES.get(0),
            HAMMERLIB_INDEX_USES.get(1),
            HAMMERLIB_INDEX_USES.get(2),
            ID_MAPPER_TABLE);

    public static final Set<String> WATCHED_CLASSES = Set.of(
            NATIVE_IMAGE, SPRITE_CONTENTS, TEXTURE_ATLAS, MODEL_BAKERY, MODEL_BAKER_IMPL, MODEL_MANAGER, BAKED_QUAD,
            SIMPLE_MODEL_BUILDER, Names.type("net/minecraft/client/resources/model/BlockStateModelLoader"), INGREDIENT,
            STRUCTURE_TEMPLATE_MANAGER, ID_MAPPER, BLOCK_STATE_ID_MAP);

    // Bump when probes or scanning logic change: discards cached scan results.
    public static final int VERSION = 13;

    private static final Map<String, List<Probe>> BY_OWNER = new HashMap<>();
    private static final List<Probe> NAME_PROBES = new ArrayList<>();
    private static final byte[][] QUICK_TOKENS;

    static {
        Set<String> simpleNames = new LinkedHashSet<>();
        for (Probe probe : ALL) {
            for (String owner : probe.owners()) {
                BY_OWNER.computeIfAbsent(owner, k -> new ArrayList<>()).add(probe);
                simpleNames.add(simpleName(owner));
            }
            if (probe.kind() == Probe.Kind.NAME) {
                NAME_PROBES.add(probe);
                simpleNames.add(probe.member());
            }
        }
        List<String> tokens = new ArrayList<>();
        for (String name : simpleNames) {
            boolean redundant = false;
            for (String other : simpleNames) {
                if (!other.equals(name) && name.contains(other)) {
                    redundant = true;
                    break;
                }
            }
            if (!redundant) {
                tokens.add(name);
            }
        }
        QUICK_TOKENS = new byte[tokens.size()][];
        for (int i = 0; i < tokens.size(); i++) {
            QUICK_TOKENS[i] = tokens.get(i).getBytes(StandardCharsets.UTF_8);
        }
    }

    private CompatProbes() {
    }

    private static Probe field(String id, String name, String... owners) {
        return new Probe(id, Set.of(owners), Names.runtimeField(name, owners), Probe.Kind.FIELD);
    }

    private static Probe method(String id, String name, String... owners) {
        return new Probe(id, Set.of(owners), Names.runtimeMethod(name, owners), Probe.Kind.METHOD);
    }

    private static Probe name(String id, String name) {
        return new Probe(id, Set.of(), name, Probe.Kind.NAME);
    }

    static List<Probe> nameProbes() {
        return NAME_PROBES;
    }

    static String simpleName(String internalName) {
        String name = internalName.substring(internalName.lastIndexOf('/') + 1);
        int inner = name.lastIndexOf('$');
        return inner >= 0 ? name.substring(inner + 1) : name;
    }

    static List<Probe> probesFor(String owner) {
        return BY_OWNER.getOrDefault(owner, List.of());
    }

    static Set<String> owners() {
        return BY_OWNER.keySet();
    }

    static byte[][] quickTokens() {
        return QUICK_TOKENS;
    }
}
