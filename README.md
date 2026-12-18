## Silicium

_Oops, I stole the precious RAM to bring it back to you!_

A universal memory optimizer for NeoForge modpacks. Silicium keeps only what your modpack really needs and releases
the data, code and assets you will never see in normal gameplay. Anything released is loaded again on demand, so
nothing goes missing.

## Features

- Returns unused memory to the operating system after loading, so the game no longer holds gigabytes it does not use.
- Switches to a low-RAM mode by itself when memory gets tight, trading a little CPU time for a lower peak.
- Compresses texture pixels and the vertex data of baked models, and unpacks them only when something reads them.
- Trims the model pipeline by releasing parsed model and blockstate files after baking and parsing them again on demand.
- Shrinks texture atlases to the area their sprites really cover, saving GPU memory (and RAM on integrated graphics).
- Skips textures and models that no registered block or item uses, and loads them on demand if anything asks for them.
- Loads sounds, search indexes, recipe stacks, entity models and animations lazily, and drops them again when unused.
- Stores identical shapes, quads, block state data, strings and arrays only once.
- Fixes leaks where Minecraft, the mod loader, Mixin and DataFixerUpper keep data alive they no longer need.
- Analyzes every installed mod and enables only the optimizations that are safe for your modpack.
- Checks its own changes while the game runs and turns a feature off instead of letting it misbehave.
- Includes compat modules for 20+ mods, such as JEI, KubeJS, GeckoLib, AzureLib, TaCZ, ModernFix, Quark and owo-lib.
- Lets you set every optimization to `auto`, `on` or `off` in the config.
- Works alongside FerriteCore, ModernFix, Sodium and Iris.

## How it stays safe

Every optimization relies on a few Minecraft internals, so Silicium checks whether any mod uses them in a way the
optimization cannot handle:

- **Bytecode scan of every mod jar**: field and method accesses, reflection, and mixins into the classes Silicium
  changes. Runs in the background at start-up (about 1-2 s without the cache) and is cached per jar.
- **Runtime Mixin check**: the findings are checked again against the final bytecode, after every mod's mixins are applied.
- **Self-validation**: Silicium verifies its own transformations, checks that released or compressed data comes back
  identical, and switches a feature off instead of letting it misbehave.

For classes no mixin touches, Silicium ships a small class transformer (a NeoForge coremod nested in its jar). It
decides what to change before the game starts, so the result is the same on every launch with the same mods.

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

All of them are enabled by default (`auto`), and each can be turned off on its own.

### Memory returned to the OS (client and server)

- **`memory_return`**: The JVM keeps the heap at the size it grew to while loading, often gigabytes more than the game
  uses. After loading, Silicium lowers G1's free-heap targets, collects when a short pause goes unnoticed and trims the
  native allocators, so an idle game shrinks by itself. The heap still grows whenever the game needs it.
- **Low-RAM mode**: Turns on when 70% of the heap stays in use after collections or less than 10% of the RAM is free.
  It compresses quads while models bake (lower loading peak), releases model data during the loading screen, drops
  caches that are costly to rebuild at idle moments and keeps less free heap (15% instead of 30%).

### Textures and models (client)

- **`sprite_compression`** (native memory): Minecraft keeps the pixels of every atlas sprite in native memory after
  uploading them to the GPU. Silicium compresses static sprites in the background and frees that memory; any later read,
  also from other mods, restores the pixels transparently.
- **`quad_compression`**: The vertex data of every baked quad is its own 144-byte array, and large packs have millions
  of quads. Silicium packs each quad into about 44 bytes and unpacks it the first time it is read (when the block is
  rendered, for example). Each quad is decoded again and only compressed if the result is identical.
- **`model_bakery_trim`**: After baking, Minecraft keeps every parsed model file, unbaked model and blockstate file.
  Silicium releases them once the reload is done and parses them again on demand with vanilla's own code. Models
  another mod changed after loading are detected and kept.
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
- **`search_release`**: The creative inventory's search indexes can take over 100 MB and stay for the whole session.
  They are dropped once the inventory has been closed for five minutes or a world is left, and built again in the
  background the next time it opens.
- **`sound_release`** (native memory): Every sound played once stays decoded in OpenAL until the game closes. Sounds not
  played for five minutes are freed and decoded again the next time, just like the first time. Looping and preloaded
  sounds are kept.

### Asset pruning (client)

**`asset_pruning`** (GPU memory, native memory, loading time): Every image in the texture folders goes into the block
atlas, used or not: compat textures for mods you do not have, textures a resource pack replaced, and so on. Silicium
follows every **registered** block, item and fluid through its blockstates and models (plus resource names found in mod
code) and skips the textures and model files nothing reaches.

- **Nothing is gone for good**: if anything asks for a skipped texture or model, it is loaded on the spot into free atlas
  space, without moving existing sprites. Restored assets are remembered in `silicium-cache/asset-learned.txt`.
- **Follows your resource packs**: the result is worked out again at every resource reload and cached until the mods,
  resource packs or registries change.
- **Settings**: `assets.keep` always keeps textures (e.g. `mymod:block/*`), `assets.hidden` names blocks and items
  players cannot get in this pack (needs ModernFix's dynamic resources), `assets.explain` shows what uses a texture.
- **Logs**: `logs/silicium-assets.txt` lists what was skipped or kept and why, `logs/silicium-assets-restored.txt` what
  was loaded on demand and what asked for it.
- Only the block atlas is pruned; data packs are never touched. Mods can query the result through
  `dev.denismasterherobrine.silicium.api.SiliciumAssets`.

### Game data (client and server)

- **`shape_sharing`**: Walls, fences, panes and similar blocks compute the same collision shapes from scratch, hundreds
  per block. Silicium merges identical shapes while blocks are registered (906,000 of 926,000 in the test pack).
- **`lazy_mixin_fields`**: A mixin that adds `cache = new HashMap<>()` to a class puts an empty collection into every
  instance, including every `ItemStack`. Silicium creates such collections on first use instead, only for private mixin
  fields where nothing can tell the difference.
- **`scan_data_release`**: The mod loader keeps an index of every class and annotation of every mod after start-up.
  Silicium releases it after loading; if a mod asks later, that mod file is scanned again with the loader's own scanner.
- **`nested_jars`**: Java reads jars nested inside mod jars completely into the heap, often two or three times (392 MB
  in a 269-mod pack). Silicium writes each one once to a verified temporary file, deleted when the game exits, and
  reads it from there.
- **`lazy_state_codecs`**: Every block with properties builds a codec chain at start-up, though only blocks whose states
  get saved need it. Silicium builds the identical chain with vanilla's code on first use.
- **`mixin_data_release`**: ModLauncher and Mixin keep transformer lookups, parsed mixin classes and class-loading notes
  for the whole session (76 + 37 MB in a large pack). Silicium clears or deduplicates them after loading; anything
  needed again is read back, and stack traces look the same.
- **`cache_release`**: DataFixerUpper's type rewrite caches (about 90 MB after creating a world) and the structure
  template cache never shrink. Silicium drops them at idle moments and anything needed is computed or loaded again.
  Templates created in game, by a structure block for example, are never dropped.
- **`structure_cache`**: Structure files that mods ship for older game versions are upgraded again in every new world.
  Silicium stores the upgraded files in `silicium-cache/structures` (at most 256 MB), so the upgrade runs only once. The
  cache starts over when the game version or a mod that changes data upgrades changes.
- **`ingredient_release`**: Recipe ingredients keep their list of matching item stacks for good once a recipe viewer or
  the server asks for it (about 630,000 stacks in a large pack). Lists nobody asked for in five minutes are dropped and
  computed again on the next request.
- **`lazy_lambdas`** (native memory, client only): The JDK creates a class for every lambda, about 2.7 KB of metaspace
  each, and large packs create tens of thousands. Silicium backs lambdas that capture nothing with one shared class per
  interface: 44,000 fewer classes and 80 MB less native memory in a large pack, with no slower loading.
- **`leak_fixes`**: Fixes places where Minecraft keeps unused data alive: text components holding an outdated copy of
  every mod's translations (14 MB), and DataFixerUpper codec names grown to millions of characters (145 MB with
  Cold Sweat).
- **`value_sharing`**: Shares equal immutable values the game keeps many copies of: the shape cache of every block
  state, the namespace string of every resource location and the climate parameters of biome lookup trees.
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

- Requires Minecraft 1.21.1 and NeoForge.
- FerriteCore and ModernFix are complementary. With ModernFix's dynamic resources, Silicium detects it and adapts.
- Sodium and Iris read raw texture and quad data in their mixins; those reads are redirected automatically.
- Apart from the `compat` modules nothing is mod-specific: the same checks handle any mod that uses the same internals.
