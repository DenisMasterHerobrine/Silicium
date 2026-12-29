package dev.denismasterherobrine.silicium.api;

import dev.denismasterherobrine.silicium.prune.AssetPruning;
import dev.denismasterherobrine.silicium.prune.PartialResourceMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** Public API for other mods, also by reflection; client only. Nothing here changes between releases. */
public final class SiliciumAssets {
    private SiliciumAssets() {
    }

    /** Null if asset pruning does not touch that atlas or is off. */
    public static Set<ResourceLocation> texturesLeftOut(ResourceLocation atlasTexture) {
        return AssetPruning.leftOut(atlasTexture);
    }

    /** Waits for the reference walk: not for the render thread. Null if asset pruning is off. */
    public static Set<ResourceLocation> texturesOfRemovedContent(ResourceManager resources) {
        return AssetPruning.removedTextures(resources);
    }

    /** Only the entries parsed so far; iterating the map itself parses the rest. */
    public static <V> Iterable<Map.Entry<ResourceLocation, V>> parsedEntries(Map<ResourceLocation, V> map) {
        return PartialResourceMap.parsedEntries(map);
    }
}
