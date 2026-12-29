## Silicium

_Oops, I stole the precious RAM to bring it back to you!_

A universal memory optimizer for modpacks on NeoForge, Forge and Fabric, in one jar for every supported version. Silicium keeps only what your modpack really needs and releases
the data, code and assets you will never see in normal gameplay. Anything released is loaded again on demand, so
nothing goes missing.

## Features

- Returns unused memory to the operating system after loading, so the game no longer holds gigabytes it does not use.
- Switches to a low-RAM mode by itself when memory gets tight, trading a little CPU time for a lower peak.
- Compresses texture pixels and the vertex data of baked models, and unpacks them only when something reads them.
- Trims the model pipeline by releasing parsed model and blockstate files after baking and parsing them again on demand.
- Shrinks texture atlases to the area their sprites really cover, saving GPU memory (and RAM on integrated graphics).
- Skips textures and models that no registered block or item uses, and loads them on demand if anything asks for them.
- Keeps search texts and translations packed instead of as millions of small objects.
- Loads sounds, recipe stacks, entity models and animations lazily, and drops them again when unused.
- Stores identical shapes, quads, block state data, strings and arrays only once.
- Fixes leaks where Minecraft, the mod loader, Mixin and DataFixerUpper keep data alive they no longer need.
- Analyzes every installed mod and enables only the optimizations that are safe for your modpack.
- Checks its own changes while the game runs and turns a feature off instead of letting it misbehave.
- Includes compat modules for 20+ mods, such as JEI, KubeJS, GeckoLib, AzureLib, TaCZ, ModernFix, Quark and owo-lib.
- Lets you set every optimization to `auto`, `on` or `off` in the config.
- Works alongside FerriteCore, ModernFix, Sodium, Embeddium and Iris.

## How it stays safe

Every optimization relies on a few Minecraft internals, so Silicium checks whether any mod uses them in a way the
optimization cannot handle:

- **Bytecode scan of every mod jar**: field and method accesses, reflection, and mixins into the classes Silicium changes. Runs in the background at start-up (about 1-2 s without the cache) and is cached per jar.
- **Runtime Mixin check**: the findings are checked again against the final bytecode, after every mod's mixins are applied.
- **Self-validation**: Silicium verifies its own transformations, checks that released or compressed data comes back
  identical, and switches a feature off instead of letting it misbehave.

For classes no mixin touches, Silicium ships a small class transformer (NeoForge 1.21.1 and 1.21.4 only). It decides what to change before the game starts, so the result is the same on every launch with the same mods.

Every decision and its reason is written to `logs/silicium-analysis.txt`.

## Configuration

Settings are in `config/silicium.properties`:

- `features.<name>`: `auto` (default, on unless the analysis finds a conflict), `on` (ignore conflicts; runtime
  self-checks still apply) or `off`.
- `memory.lowRamMode`: `auto` (default), `on` or `off`.
- `memory.maxFreeHeapPercent`: share of the heap kept free when memory is returned to the OS (default 30).
- `assets.keep`, `assets.hidden`, `assets.explain`: see [`asset_pruning`](#asset-pruning-client).

Any key can be overridden with a JVM flag, e.g. `-Dsilicium.features.sprite_compression=off`, and
`-Dsilicium.disableAll=true` turns everything off. Restart the game after changing features.

## Optimizations

All of them are enabled by default (`auto`), and each can be turned off on its own. Not every version has all of them:
see [Supported versions](#supported-versions).

### Memory returned to the OS (client and server)

- **`memory_return`**: The JVM keeps the heap at the size it grew to while loading, often gigabytes more than the game
  uses. After loading, Silicium lowers G1's free-heap targets, collects when a short pause goes unnoticed and trims the 
- native allocators, so an idle game shrinks by itself. The heap still grows whenever the game needs it. It never gets
  smaller than `-Xms`: with `-Xms4G` the game keeps 4 GB, whatever it uses. Leave `-Xms` out or set it to `512M`.
- **Low-RAM mode**: Turns on when 70% of the heap stays in use after collections or less than 10% of the RAM is free.
  It compresses quads while models bake (lower loading peak), releases model data during the loading screen, drops
  caches that are costly to rebuild at idle moments and keeps less free heap (15% instead of 30%).

### Textures and models (client)

- **`sprite_compression`** (native memory): Minecraft keeps the pixels of every atlas sprite in native memory after
  uploading them to the GPU. Silicium compresses them in the background and frees that memory; any later read, also from
  other mods, restores the pixels transparently. Before 1.21.11 animated sprites are left out: the game keeps reading them.
- **`quad_compression`**: The vertex data of every baked quad is its own 144-byte array, and large packs have millions
  of quads. Silicium packs each quad into about 44 bytes and unpacks it the first time it is read (when the block is rendered, for
- example). Each quad is decoded again and only compressed if the result is identical.
- **`model_bakery_trim`**: After baking, Minecraft keeps every parsed model file, unbaked model and blockstate file.
  Silicium releases them once the reload is done and parses them again on demand with vanilla's own code. Models
  another mod changed after loading are detected and kept. On Forge 1.20.1, NeoForge 1.21.4 and 1.21.11 the whole
  model bakery is released, unless a mod asks for it. Since 26.1 it stays in use on NeoForge, so there is little to gain.
- **`baked_quad_dedup`**: The same quad is often baked several times (block and item models, rotations). Models now
  share one instance of each identical quad: 2.4 of 3.8 million quads in the test pack. Display transforms and render
  type sets are shared the same way.
- **`compact_model_registry`**: The baked model map stores a key and a variant string (`facing=north,...`) for every
  block state, 55 MB in the test pack. Silicium keeps each block's models in an array and parses lookup keys instead,
  answering exactly like the original map.
- **`atlas_trim`** (GPU memory): The stitcher doubles an atlas whenever a sprite does not fit and often leaves most of
  the new half empty (atlases only 68.5% full in a large pack). Silicium cuts each atlas down to the area its sprites
  cover; no sprite moves and mipmaps stay correct. The block atlas stays a power of two for Sodium.
- **`texture_clear`** (native memory, NVIDIA): NVIDIA's driver keeps a copy in system memory of texture areas that were
  never written, 200+ MB for large atlases. Silicium clears large textures on the GPU right after they are created, so
  the copy is never made. Other drivers are left alone.
- **`atlas_upload`** (native memory): Since 1.21.11 Minecraft fills an atlas through a temporary texture per sprite and
  deletes them only when the atlas is finished. NVIDIA's driver keeps memory for all of them, 100 to 170 MB of RAM for the
  72,000 sprites of a 446-mod pack. Silicium lets the same code run on 1,024 sprites at a time. The atlas is identical.
- **`animation_sheets`** (native memory): Since 1.21.11 Minecraft creates a separate texture for every frame of every
  animated texture, 32,000 in a 446-mod pack, and the graphics driver needs RAM for each. Silicium keeps all frames of an
  animation in one texture. The animations look exactly the same.
- **`entity_model_sharing`**: Every entity and block entity renderer bakes its own copy of the models it uses. Equal faces
  of these models now share one instance: 298,000 of 334,000 in the same pack.
- **`compact_search`**: The creative inventory's search indexes can take over 100 MB and stay for the whole session.
  Silicium keeps only the packed texts and scans them for each search, with the same results in the same order.
- **`compact_translations`**: Every text of the selected language is two strings and a map entry. Once loading is over,
  Silicium packs them into one array and unpacks a text when it is asked for: 8 MB less heap for the 69,000 texts of a
  269-mod pack. If a mod keeps using the original map, it stays in place.
- **`recipe_sharing`**: In singleplayer the game holds every recipe twice, once for the server and once for the client.
  The client now uses the server's recipes, as Minecraft did before 1.20.5. Since 1.21.2 only mods get the recipes on the
  client, if they ask the mod loader for them, as JEI does. Recipes with contents of a world (armor trims, enchantments)
  keep their copy: server and client each have their own of those.
- **`sound_release`** (native memory): Every sound played once stays decoded in OpenAL until the game closes. Sounds not
  played for five minutes are freed and decoded again the next time, just like the first time. Looping and preloaded
  sounds are kept.

### Asset pruning (client)

**`asset_pruning`** (GPU memory, native memory, loading time): Every image in the texture folders goes into the block
or item atlas, used or not: compat textures for mods you do not have, textures a resource pack replaced, entity textures a
mod adds with a whole folder, and so on. Silicium follows every **registered** block, item and fluid through its
blockstates and models (plus resource names found in mod code) and skips the textures and model files nothing reaches.

- **Nothing is gone for good**: if anything asks for a skipped texture or model, it is loaded on the spot into free atlas
  space, without moving existing sprites. Restored assets are remembered in `silicium-cache/asset-learned.txt`.
- **Follows your resource packs**: the result is worked out again at every resource reload and cached until the mods,
  resource packs or registries change.
- **Settings**: `assets.keep` always keeps textures (e.g. `mymod:block/*`), `assets.hidden` names blocks and items
  players cannot get in this pack (needs ModernFix's dynamic resources), `assets.explain` shows what uses a texture.
- **Logs**: `logs/silicium-assets.txt` lists what was skipped or kept and why, `logs/silicium-assets-restored.txt` what
  was loaded on demand and what asked for it.
- **Looks the same**: the atlas keeps the mip level it would have with all textures.
- Only the block and item atlases are pruned; data packs are never touched. Mods can query the result through
  `dev.denismasterherobrine.silicium.api.SiliciumAssets`.

### Game data (client and server)

- **`shape_sharing`**: Walls, fences, panes and similar blocks compute the same collision shapes from scratch, hundreds per block. Silicium merges identical shapes while blocks are registered.
- **`lazy_mixin_fields`**: A mixin that adds `cache = new HashMap<>()` to a class puts an empty collection into every
  instance, including every `ItemStack`. Silicium creates such collections on first use instead, only for private mixin
  fields where nothing can tell the difference.
- **`scan_data_release`**: The mod loader keeps an index of every class and annotation of every mod after start-up.
  Silicium releases it after loading; if a mod asks later, that mod file is scanned again with the loader's own scanner.
- **`nested_jars`**: Java reads jars nested inside mod jars completely into the heap, often two or three times. Silicium writes each one once to a verified temporary file, deleted when the game exits, and reads it from there.
- **`lazy_state_codecs`**: Every block with properties builds a codec chain at start-up, though only blocks whose states
  get saved need it. Silicium builds the identical chain with vanilla's code on first use.
- **`mixin_data_release`**: ModLauncher and Mixin keep transformer lookups, parsed mixin classes and class-loading notes
  for the whole session (76 + 37 MB in a large pack). Silicium clears or deduplicates them after loading; anything
  needed again is read back, and stack traces look the same.
- **`cache_release`**: DataFixerUpper's type rewrite caches and the structure template cache never shrink. 
- Silicium drops them at idle moments and anything needed is computed or loaded again.
  Templates created in game, by a structure block for example, are never dropped.
- **`structure_cache`**: Structure files that mods ship for older game versions are upgraded again in every new world.
  Silicium stores the upgraded files in `silicium-cache/structures` (at most 256 MB), so the upgrade runs only once. The
  cache starts over when the game version or a mod that changes data upgrades changes.
- **`ingredient_release`**: Recipe ingredients keep their list of matching item stacks for good once a recipe viewer or
  the server asks for it (about 630,000 stacks in a large pack). Lists nobody asked for in five minutes are dropped and computed again on the next request.
- **`lazy_lambdas`** (native memory): The JDK creates a class for every lambda, 1.4 to 2.7 KB of native memory each, and
  large packs create tens of thousands. Silicium backs lambdas that capture nothing with one shared class per interface.
  On Fabric and NeoForge since 1.21.11 all mods' lambdas created while the game loads are covered: 69,500 fewer
  classes and 145 MB less native memory in a 446-mod pack, which also starts a little faster. Lambdas created in a world and
  the game's own keep their class, so they run as fast as before. On NeoForge 1.21.1 and 1.21.4 (client only) rewriting
  classes costs loading time, so only mod classes with at least four lambdas are changed.
- **`jar_checksums`**: Minecraft's own jar is signed. Java and the mod loader keep a checksum for each of its 30,000 files,
  up to three times, in every instance. Silicium forgets them once the game has loaded.
- **`leak_fixes`**: Fixes places where Minecraft keeps unused data alive: text components holding an outdated copy of
  every mod's translations (14 MB), and DataFixerUpper codec names grown to millions of characters.
- **`value_sharing`**: Shares equal immutable values the game keeps many copies of: the shape cache of every block
  state, the namespace string of every resource location, the blocks of structure templates and the climate parameters of
  biome lookup trees. Item enchantments no longer come with an empty table for 24 of them.
- **`compact_state_ids`**: NeoForge's block state to id hash table takes 67 MB for 3.4 million states. Silicium stores
  each state's id in a field of the state and replaces the table with one that reads those fields and answers exactly
  the same.

### Compat modules

Each module is only active when its mod is installed. It inspects that mod's bytecode first and stays off if the mod
looks different from what it expects.

- **`compat_fusion`** (Fusion, Rechiseled): Fusion's connected-texture data took 352 MB, a third of the heap. Silicium
  shares its equal bit sets, masks and keys (1.4 million objects become 15,000) and compresses its cached quads.
- **`compat_athena`** (Athena, Chipped): Athena keeps every blockstate file alive during baking (160-190 MB) but only
  needs the few that use its loader. It now gets just those, so the rest is freed before baking.
- **`compat_ferritecore`** (FerriteCore): Keeps FerriteCore's quad cache from holding the original arrays or unpacking
  quads when low-RAM mode compresses them during baking.
- **`compat_owo`** (owo-lib): Leaves owo's extra component wrapper off item stacks when no mod needs it (about 42 MB;
  4.4 million stacks in a 582-mod pack).
- **`compat_kubejs`** (KubeJS): Fixes the web server's busy loop that kept a CPU core busy and made about 30 MB of
  garbage per second, and drops KubeJS's derived tag maps (60 MB) after loading; KubeJS rebuilds them on demand.
- **`compat_kubejsstudio`** (KubeJS Studio): Keeps its copies of recipe and loot table JSON (129 MB) compressed and
  parses an entry only when the editor needs it.
- **`compat_extrasounds`** (ExtraSounds): ExtraSounds creates three sound events per item, mostly with the same content
  (89 MB of JSON plus 40 MB). Each distinct sound is now registered once and shared.
- **`compat_jei`** (JEI): Shares JEI's equal ingredient objects and the component maps of its anvil and grindstone
  stacks (620,000 ingredients and 230,000 stacks in a large pack).
- **`compat_continuity`** (Continuity): Drops the block state map Continuity builds on every reload (32 MB) and works
  out the state from the model location instead.
- **`compat_confluence`** (Confluence): Shares Confluence's copies of chunk-section biomes that hold a single biome
  (22 MB in a tall world).
- **`compat_ga2`** (GeneratorAccelerator2): Objects with the same tags share one tag bit set (41 MB).
- **`compat_tacz`** (TaCZ): Decodes gun sounds on first play instead of keeping all of them in memory (277 MB in a large
  pack), reuses one OpenAL buffer per sound instead of leaking one per shot, and stops gun displays being built twice.
- **`compat_geckolib_assets`, `compat_azurelib_assets`** (GeckoLib, AzureLib, AzureLib Armor): The libraries parse every
  entity model and animation of every mod, some of them twice. Silicium parses a file on first use and drops it after
  five minutes unused (in a large pack, 2 of 860 files were needed in game).
- **`compat_geckolib`, `compat_azurelib`** (GeckoLib, AzureLib): Animation keyframes share one object per constant value
  instead of millions of copies.
- **`compat_moreculling`, `compat_sable`** (MoreCulling, Sable): Block states with the same culling shapes (125 MB with
  MoreCulling) or physics properties (Sable) share one array.
- **`compat_zeta`** (Zeta, Quark): Clears Zeta's recipe maps right after the event that uses them (215 MB and 800,000
  item stacks in a large pack).
- **`compat_eclipticseasons`** (Ecliptic Seasons with ModernFix): Points Ecliptic Seasons at the real model map, so
  ModernFix's set of every model location (208 MB) can be freed.
- **`compat_modernfix`** (ModernFix): Replaces ModernFix's shared set of every model location with a compact one (about
  a fifth of the size) and empties the per-state model caches left over from loading (about 450 MB in a large pack).
- **`compat_hammerlib`** (HammerLib): Empties HammerLib's annotation index (110 MB) after loading, which also lets
  `scan_data_release` free the scan data.
- **`compat_fancymenu`** (FancyMenu): Drops FancyMenu's list of every client resource (61 MB) after loading; its editor
  builds it again when needed.

## Compatibility

- One jar for every version in the table below. Fabric API is not needed.
- FerriteCore and ModernFix are complementary. With ModernFix's dynamic resources, Silicium detects it and adapts.
- Sodium and Iris read raw texture and quad data in their mixins; those reads are redirected automatically.
- Apart from the `compat` modules nothing is mod-specific: the same checks handle any mod that uses the same internals.

## Supported versions

| Minecraft | Loaders |
| --- | --- |
| 1.20.1 | Forge, Fabric |
| 1.21.1, 1.21.4, 1.21.11 | NeoForge, Fabric |
| 26.1.2, 26.2, 26.3, 26.4.1 | NeoForge, Fabric |

Some optimizations need internals only certain versions have:

| Optimization                                                                  | Available on                                                               |
|-------------------------------------------------------------------------------|----------------------------------------------------------------------------|
| `asset_pruning`                                                               | NeoForge 1.21.1; NeoForge and Fabric since 1.21.4                          |
| `recipe_sharing`                                                              | 1.21.1; NeoForge since 1.21.4, Fabric since 1.21.11 (with a recipe viewer) |
| `compact_model_registry`                                                      | 1.21.1                                                                     |
| The compat modules other than those below                                     | NeoForge 1.21.1                                                            |
| `compat_jei`, `compat_kubejs`                                                 | 1.21.1 and later                                                           |
| `compat_fancymenu`                                                            | all versions                                                               |
| `model_bakery_trim`                                                           | Forge and NeoForge up to 1.21.11 (Little to no effect after 26.1)          |
| `baked_quad_dedup`, `quad_compression`, `texture_clear`, `compat_ferritecore` | up to 1.21.4                                                               |
| `ingredient_release`                                                          | up to 1.21.1                                                               |
| `atlas_upload`, `animation_sheets`, `entity_model_sharing`                    | 1.21.11 and later                                                          |
| `scan_data_release`                                                           | Forge and NeoForge only                                                    |
| `nested_jars`                                                                 | Forge 1.20.1, NeoForge up to 1.21.4                                        |
| `lazy_lambdas`                                                                | NeoForge, Fabric                                                           |