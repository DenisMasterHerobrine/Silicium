package dev.denismasterherobrine.silicium.core;

public enum Feature {
    SPRITE_COMPRESSION(
            "sprite_compression",
            "texture.",
            true,
            "Compress the pixel data of texture-atlas sprites that Minecraft keeps in native memory after uploading "
                    + "them to the GPU. Any later read restores the data transparently."),
    MODEL_BAKERY_TRIM(
            "model_bakery_trim",
            "model.",
            true,
            "Release the load-time model data that stays referenced after model baking: all parsed model and "
                    + "blockstate files, unbaked models and the bake cache. Anything requested later is loaded again on demand."),
    BAKED_QUAD_DEDUP(
            "baked_quad_dedup",
            "quad.",
            true,
            "Share identical baked quads between models instead of keeping a separate copy per model (block and item "
                    + "models of the same block, rotations producing the same faces, ...), and the identical display "
                    + "transforms and render type sets every model gets its own copy of."),
    COMPACT_MODEL_REGISTRY(
            "compact_model_registry",
            "registry.",
            true,
            "Store the baked model of every block state in a per-block array instead of a map entry with its own key "
                    + "object and variant string. Lookups by model location work exactly as before."),
    ATLAS_TRIM(
            "atlas_trim",
            "atlas.",
            true,
            "Cut texture atlases down to the area their sprites cover. Minecraft doubles an atlas whenever the next sprite "
                    + "does not fit and keeps the doubled size, so a third of a large pack's atlas can be empty texels in "
                    + "GPU memory (taken from the RAM on integrated graphics). No sprite moves."),
    TEXTURE_CLEAR(
            "texture_clear",
            "gltexture.",
            true,
            "Clear large textures on the graphics card when they are created. NVIDIA's driver otherwise keeps a copy of "
                    + "every atlas in system memory (256 MB in a large pack), because sprites never cover all of it."),
    ATLAS_UPLOAD(
            "atlas_upload",
            "upload.",
            true,
            "Fill texture atlases a thousand sprites at a time. Since 1.21.11 the game creates a temporary texture for every "
                    + "sprite and deletes them only when the atlas is finished; NVIDIA's driver keeps memory for all of them "
                    + "(100 to 170 MB of RAM for the 72,000 sprites of a large pack). The atlas is the same."),
    ENTITY_MODEL_SHARING(
            "entity_model_sharing",
            "entitymodel.",
            true,
            "Share the equal faces of entity models. Every renderer bakes its own copy of every model it uses, and most mods' "
                    + "creatures, armor and block entities are made of the same few boxes: a large pack has 330,000 faces, of which "
                    + "about 25,000 are different."),
    ANIMATION_SHEETS(
            "animation_sheets",
            "animation.",
            true,
            "Keep all frames of an animated texture in one texture on the graphics card. Since 1.21.11 the game makes a "
                    + "separate texture for every frame, tens of thousands in a large pack, and the graphics driver keeps several "
                    + "kilobytes of RAM for each. The animations look the same."),
    QUAD_COMPRESSION(
            "quad_compression",
            "vertex.",
            true,
            "Store the vertex data of baked quads compactly after loading (about a third of the size). A quad's data "
                    + "is unpacked the first time anything reads it, e.g. when the block is rendered."),
    SCAN_DATA_RELEASE(
            "scan_data_release",
            "scandata.",
            false,
            "Release the index of every class and annotation of every mod that the mod loader keeps after start-up. "
                    + "If a mod asks for it later, that mod file is scanned again."),
    SHAPE_SHARING(
            "shape_sharing",
            "shape.",
            false,
            "Share identical collision and outline shapes that blocks compute while the game loads (walls, fences, panes "
                    + "and similar blocks each build hundreds of the same shapes)."),
    LAZY_MIXIN_FIELDS(
            "lazy_mixin_fields",
            "lazyfield.",
            false,
            "Create the empty collections that other mods' mixins add to every instance of a class (e.g. a map in "
                    + "every item stack) only when they are first used. Only fields that nothing else can observe are changed."),
    LAZY_STATE_CODECS(
            "lazy_state_codecs",
            "state.",
            false,
            "Build the codec that reads and writes a block's states only when it is first used, instead of for every "
                    + "block at start-up. Most blocks are never saved in a chunk or a structure."),
    MEMORY_RETURN(
            "memory_return",
            "jvm.",
            false,
            "Give memory the JVM no longer uses back to the operating system: after loading, after leaving a world, "
                    + "while the game window is inactive and while a server is empty. The heap is allowed to grow "
                    + "freely again whenever the game needs it."),
    JAR_CHECKSUMS(
            "jar_checksums",
            "jarchecksums.",
            false,
            "Forget the checksums of signed jars once the game has loaded. Minecraft's own jar is signed, and Java and the mod loader "
                    + "each keep a checksum for every one of its 30,000 files, up to three times. A jar that is read "
                    + "again gets them back from its file."),
    MIXIN_DATA_RELEASE(
            "mixin_data_release",
            "mixindata.",
            false,
            "Release Mixin's parsed copy of every mixin class once all of the classes it changes are loaded (the copy "
                    + "is read again from the mod file if Mixin ever needs it), and the empty entries ModLauncher's "
                    + "transformer table gains for every field and method of every class a coremod changes; equal records of "
                    + "ModLauncher's audit trail (what processed each class, shown in stack traces) share one instance."),
    CACHE_RELEASE(
            "cache_release",
            "cache.",
            false,
            "Release global caches that only speed up work done in bursts: DataFixerUpper's type rewrite caches, "
                    + "filled while structure files and old chunks are upgraded; structure templates nobody used for ten "
                    + "minutes. Anything released is computed or loaded again if it is needed."),
    NESTED_JARS(
            "nested_jars",
            "nested.",
            false,
            "Keep the jars that mods ship inside their own jar (libraries, bundled mods) in temporary files instead of "
                    + "the heap. Java reads each of them completely into memory, two or three times. The files hold "
                    + "exactly the same bytes and are deleted when the game exits."),
    INGREDIENT_RELEASE(
            "ingredient_release",
            "ingredient.",
            false,
            "Release the item lists recipe ingredients compute once and keep forever (a new item stack for every item "
                    + "of a tag, for every ingredient of every recipe), when the ingredient has not been used for a while. "
                    + "The list is computed again the next time it is needed."),
    STRUCTURE_CACHE(
            "structure_cache",
            "structure.",
            false,
            "Keep the structure files that mods ship for older game versions on disk once DataFixerUpper has upgraded "
                    + "them, so later worlds load the upgraded copy instead of building DataFixerUpper's rewrite caches "
                    + "(often more than a hundred megabytes) and repeating the upgrade."),
    VALUE_SHARING(
            "value_sharing",
            "share.",
            false,
            "Share equal immutable values the game keeps many separate copies of: the shape and flag cache of every block "
                    + "state (most states have the same one), the namespace string of every resource location (a few "
                    + "hundred mod ids, a new string for nearly every location read from a file), the blocks of structure "
                    + "templates (mostly air and stone at the same few thousand positions) and the climate parameters "
                    + "of the biome lookup trees that biome mods build by the hundred. Also cuts the table every set of item "
                    + "enchantments comes with, room for 24 of them, down to what is in it."),
    COMPACT_SEARCH(
            "compact_search",
            "search.",
            true,
            "Keep the texts of the creative inventory's search (over 100 MB in a large pack) as packed text that is scanned for "
                    + "each search. Vanilla sorts every ending of every text into an index of about twelve bytes per letter. The "
                    + "results are the same, in the same order. Other mods' searches that use the same class gain too."),
    COMPACT_TRANSLATIONS(
            "compact_translations",
            "language.",
            true,
            "Keep the texts of the selected language (over 160,000 in a large pack) packed in one array instead of two string "
                    + "objects and a map entry each, which takes less than half the memory. A text is unpacked when it is asked for."),
    RECIPE_SHARING(
            "recipe_sharing",
            "recipe.",
            true,
            "In singleplayer the game holds every recipe twice: the integrated server sends its recipes to the client, which "
                    + "builds a copy of each. The client now uses the server's own recipe objects, as Minecraft did before 1.20.5. Since "
                    + "1.21.2 this happens when a mod such as a recipe viewer asks for the recipes."),
    SOUND_RELEASE(
            "sound_release",
            "sound.",
            true,
            "Delete sounds from the sound system that have not been played for a few minutes. Every sound played once "
                    + "otherwise stays in the sound system's memory until the game is closed; a released sound is decoded "
                    + "again the next time it plays, like the first time."),
    LEAK_FIXES(
            "leak_fixes",
            "leak.",
            false,
            "Fix places where Minecraft keeps data alive that it no longer uses: a translated text component remembers the "
                    + "language it was last translated with, so a component translated once during loading keeps an old "
                    + "copy of every mod's translations for the whole session. Also lets go of closed worlds and unloaded "
                    + "Sable sub-levels that SDM Ore Stages, the Grappling Hook, Fundamentum and Neruina keep referencing."),
    COMPACT_STATE_IDS(
            "compact_state_ids",
            "stateid.",
            false,
            "Keep the numeric id of every block state in the state itself instead of the hash table NeoForge keeps beside "
                    + "the block state registry (8 million slots, 67 MB, for the 3.4 million states of a large pack). Once loading "
                    + "is over the table is replaced by one that answers the same from the states' own ids."),
    LAZY_LAMBDAS(
            "lazy_lambdas",
            "lambda.",
            //? if lambdas {
            /*false,
            *///?} else {
            true,
            //?}
            "Create the lambdas that capture nothing (most of them run once, while mods register their content) without a "
                    + "class of their own: the JDK defines a class with 1.4 to 2.7 KB of native metadata for every one, tens of "
                    + "thousands in a large pack. Lambdas of the same interface share one class instead."),
    ASSET_PRUNING(
            "asset_pruning",
            "prune.",
            true,
            "Keep assets nothing uses out of the game's loading. The block atlas takes every image in the texture folders, "
                    + "used or not: textures of blocks that only exist when another mod is installed, textures a resource pack "
                    + "replaced under a new name, leftovers. Starting from the blocks and items that are really registered, "
                    + "Silicium follows every blockstate and model file to the textures they name; what is never reached is not "
                    + "read, decoded or stitched, and model files nothing reaches are not parsed. A texture that is used after "
                    + "all (drawn by code under a name built at runtime) is put into the atlas the moment it is asked for and "
                    + "remembered. Worked out again at every resource reload, so switching resource packs brings back what is "
                    + "used again. The list is written to logs/silicium-assets.txt."),
    FUSION_COMPAT(
            "compat_fusion",
            "compat.fusion.",
            true,
            "fusion",
            "Fusion (connected textures, used by Rechiseled): share the identical tile sets, connection masks and keys "
                    + "every connected-texture quad keeps its own copy of, and compress the vanilla quads Fusion caches. "
                    + "Fusion's classes are checked first; steps that do not match are skipped."),
    ATHENA_COMPAT(
            "compat_athena",
            "compat.athena.",
            true,
            "athena",
            "Athena (connected textures, used by Chipped and others) keeps every parsed blockstate file while models "
                    + "are baked, but only uses the files that declare an Athena model: give it just those, so the rest "
                    + "can be released before baking. Athena's loader is checked first and left alone if it changed."),
    FERRITECORE_COMPAT(
            "compat_ferritecore",
            "compat.ferritecore.",
            true,
            "ferritecore",
            "FerriteCore shares the vertex arrays of baked quads while models load: when Silicium compresses quads "
                    + "during the bake (low-RAM mode), keep FerriteCore from holding on to their arrays and from unpacking "
                    + "them again."),
    OWO_COMPAT(
            "compat_owo",
            "compat.owo.",
            false,
            "owo",
            "owo-lib wraps the components of every item stack in a map for components items derive from the stack (two "
                    + "extra objects per stack). When no mod derives any, which the analysis checks, stacks are created "
                    + "without the wrapper. owo's code is checked first and left alone if it changed."),
    KUBEJS_COMPAT(
            "compat_kubejs",
            "compat.kubejs.",
            false,
            "kubejs",
            "KubeJS's local web server checks for new connections in a loop that never waits: hundreds of thousands of "
                    + "checks per second keep a CPU core busy and create garbage (about 30 MB per second in a large pack). "
                    + "While no client is waiting it now pauses for a few milliseconds between checks."),
    TACZ_COMPAT(
            "compat_tacz",
            "compat.tacz.",
            true,
            "tacz",
            "TaCZ (Timeless and Classics Zero) decodes every gun sound of every gun pack into raw audio while resources "
                    + "load and keeps it in memory (hundreds of megabytes), then gives the sound system a new copy for "
                    + "every shot. Sounds are now decoded the first time they play, like vanilla sounds, and each one is "
                    + "handed to the sound system once. TaCZ's code is checked first and left alone if it changed. Every gun's "
                    + "display (model and animations) is built once instead of twice."),
    KUBEJSSTUDIO_COMPAT(
            "compat_kubejsstudio",
            "compat.kubejsstudio.",
            false,
            "kubejsstudio",
            "KubeJS Studio keeps a copy of the JSON of every recipe and loot table, before and after scripts, for its editor "
                    + "(130 MB in a large pack). The copies are kept as compressed text and parsed when the editor asks for one."),
    EXTRASOUNDS_COMPAT(
            "compat_extrasounds",
            "compat.extrasounds.",
            true,
            "extrasounds",
            "ExtraSounds gives every item three sound events of its own (118,000 in a large pack), which stand for a few "
                    + "dozen different sounds, and keeps the JSON describing all of them. Events with the same content now "
                    + "share one description and one sound; every event still exists under its own name."),
    JEI_COMPAT(
            "compat_jei",
            "compat.jei.",
            true,
            "jei",
            "JEI keeps an object with its own component map for every ingredient of recipes with linked slots, and item "
                    + "stacks for every enchantment of every item in the anvil and the grindstone. Equal ingredients and equal "
                    + "component maps are shared; a stack copies a shared map before changing it."),
    CONTINUITY_COMPAT(
            "compat_continuity",
            "compat.continuity.",
            true,
            "continuity",
            "Continuity builds a map of every block state by its model location on every resource reload, to look up the "
                    + "state of a model being wrapped. The state is worked out from the location instead."),
    CONFLUENCE_COMPAT(
            "compat_confluence",
            "compat.confluence.",
            false,
            "confluence_magic_lib",
            "Confluence keeps a second copy of every chunk section's biomes. Copies that hold a single biome, nearly all of "
                    + "them, are shared."),
    GA2_COMPAT(
            "compat_ga2",
            "compat.ga2.",
            false,
            "generatoraccelerator2",
            "GeneratorAccelerator2 gives every registered object a bit set of its tags. Objects with the same tags share it, "
                    + "and the set of tags."),
    GECKOLIB_COMPAT(
            "compat_geckolib",
            "compat.geckolib.",
            true,
            "geckolib",
            "GeckoLib keeps a separate object for the constant number every animation keyframe starts and ends at "
                    + "(hundreds of thousands in a large pack). Keyframes now share equal constants, which are immutable. "
                    + "GeckoLib's classes are checked first and left alone if they changed."),
    AZURELIB_COMPAT(
            "compat_azurelib",
            "compat.azurelib.",
            true,
            "azurelib",
            "AzureLib loads every animation twice (for its old and its new animation system), with a separate object for "
                    + "every constant a keyframe starts and ends at. Keyframes now share equal constants, if the analysis "
                    + "proves that no mod ever changes a constant. AzureLib's classes are checked first."),
    GECKOLIB_ASSETS(
            "compat_geckolib_assets",
            "compat.geckolibassets.",
            true,
            "geckolib",
            "GeckoLib parses every entity model and animation file of every mod when resources load and keeps them all, "
                    + "although a session shows only a few of those entities. Every file stays known, but it is parsed the "
                    + "first time it is used, with GeckoLib's own loader, and dropped again after five minutes unused."),
    AZURELIB_ASSETS(
            "compat_azurelib_assets",
            "compat.azurelibassets.",
            true,
            "azurelib",
            "AzureLib parses every entity model and animation file of every mod twice when resources load (once for each "
                    + "of its animation systems) and keeps them all. Every file stays known, but it is parsed the first time "
                    + "it is used, with AzureLib's own loader, and dropped again after five minutes unused."),
    MORECULLING_COMPAT(
            "compat_moreculling",
            "compat.moreculling.",
            true,
            "moreculling",
            "MoreCulling gives every block state its own array of six face culling shapes (over three million arrays in a "
                    + "pack with many multi-state blocks), although most hold the same shapes. States with the same faces now "
                    + "share one; MoreCulling only reads them, and a state rebuilding its array gets its own first."),
    SABLE_COMPAT(
            "compat_sable",
            "compat.sable.",
            false,
            "sable",
            "Sable gives every block state its own array of physics properties, although all states of a block get the "
                    + "same values. States with the same values now share one array; before Sable fills a state's array "
                    + "again (data reload), a shared one becomes that state's own copy."),
    ZETA_COMPAT(
            "compat_zeta",
            "compat.zeta.",
            false,
            "zeta",
            "Zeta (Quark's library) keeps its digest of every recipe (hundreds of megabytes in a large pack) until the next "
                    + "data reload, although its listeners use it only while it is handed out. It is released right after "
                    + "that, if the analysis finds no other mod reading it."),
    ECLIPTIC_COMPAT(
            "compat_eclipticseasons",
            "compat.eclipticseasons.",
            true,
            "eclipticseasons",
            "Ecliptic Seasons keeps the model map of the last model bake. With ModernFix's dynamic resources that is a "
                    + "stand-in carrying every model location of the game (millions in a large pack); after loading, Ecliptic "
                    + "Seasons is given the real model map, which answers its lookups the same."),
    HAMMERLIB_COMPAT(
            "compat_hammerlib",
            "compat.hammerlib.",
            false,
            "hammerlib",
            "HammerLib indexes the annotations of every mod (over 100 MB in a large pack) and keeps the index for the whole "
                    + "session, although it reads it only while registering content during loading. It is emptied once loading "
                    + "is over, if the analysis finds no other mod reading it."),
    FANCYMENU_COMPAT(
            "compat_fancymenu",
            "compat.fancymenu.",
            true,
            "fancymenu",
            "FancyMenu lists every client resource whenever resources load and keeps the list (tens of megabytes in a "
                    + "large pack) for the resource picker of its layout editor, which builds the list itself when it is "
                    + "missing. The list is dropped after loading and when the game is idle."),
    MODERNFIX_COMPAT(
            "compat_modernfix",
            "compat.modernfix.",
            true,
            "modernfix",
            "With dynamic resources, ModernFix gives mods a stand-in for the model map of the bake event that carries the "
                    + "set of every model location of the game (millions in a large pack). Mods keeping that map keep the set: "
                    + "after loading it is replaced by a compact one with the same entries in the same order. The baked models "
                    + "ModernFix caches on block states (one for every state once a mod looked at all of them) are emptied "
                    + "after loading, as ModernFix does on a reload; a state is given its model again when it is drawn.");

    private final String id;
    private final String mixinPackage;
    private final boolean clientOnly;
    private final String description;
    private final String targetMod;

    Feature(String id, String mixinPackage, boolean clientOnly, String description) {
        this(id, mixinPackage, clientOnly, null, description);
    }

    Feature(String id, String mixinPackage, boolean clientOnly, String targetMod, String description) {
        this.id = id;
        this.mixinPackage = mixinPackage;
        this.clientOnly = clientOnly;
        this.targetMod = targetMod;
        this.description = description;
    }

    public String id() {
        return this.id;
    }

    public String mixinPackage() {
        return this.mixinPackage;
    }

    public boolean clientOnly() {
        return this.clientOnly;
    }

    public String description() {
        return this.description;
    }

    public boolean available() {
        //? if !compat {
        /*if (this.targetMod != null && this != FERRITECORE_COMPAT && this != JEI_COMPAT && this != KUBEJS_COMPAT
                && this != FANCYMENU_COMPAT) {
            return false;
        }
        *///?}
        //? if <1.21.1 {
        /*if (this == JEI_COMPAT || this == KUBEJS_COMPAT) {
            return false;
        }
        *///?}
        //? if !prune {
        /*if (this == ASSET_PRUNING) {
            return false;
        }
        *///?}
        //? if !bakery && !bakeryref {
        /*if (this == MODEL_BAKERY_TRIM) {
            return false;
        }
        *///?}
        //? if !models {
        /*if (this == COMPACT_MODEL_REGISTRY) {
            return false;
        }
        *///?}
        //? if !quads {
        /*if (this == BAKED_QUAD_DEDUP || this == QUAD_COMPRESSION || this == FERRITECORE_COMPAT) {
            return false;
        }
        *///?}
        //? if !recipesync {
        /*if (this == RECIPE_SHARING) {
            return false;
        }
        *///?}
        //? if >=1.21.4 {
        /*if (this == INGREDIENT_RELEASE) {
            return false;
        }
        *///?}
        //? if fabric {
        /*if (this == SCAN_DATA_RELEASE || this == NESTED_JARS) {
            return false;
        }
        *///?}
        //? if !lambdas && !coremod {
        /*if (this == LAZY_LAMBDAS) {
            return false;
        }
        *///?}
        //? if >=1.21.5 {
        /*if (this == TEXTURE_CLEAR) {
            return false;
        }
        *///?}
        //? if <1.21.11 {
        if (this == ATLAS_UPLOAD || this == ANIMATION_SHEETS || this == ENTITY_MODEL_SHARING) {
            return false;
        }
        //?}
        //? if >=1.21.9 {
        /*if (this == NESTED_JARS) {
            return false;
        }
        *///?}
        return true;
    }

    public String targetMod() {
        return this.targetMod;
    }

    public static Feature forMixin(String relativeMixinName) {
        for (Feature feature : values()) {
            if (relativeMixinName.startsWith(feature.mixinPackage)) {
                return feature;
            }
        }
        return null;
    }
}
