package dev.denismasterherobrine.silicium.prune;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.denismasterherobrine.silicium.compat.annihilator.AnnihilatorCompat;
import dev.denismasterherobrine.silicium.mixin.prune.TextureAtlasSpriteInvoker;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.resources.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class PrunedAtlas {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final Map<TextureAtlasSprite, PrunedAtlas> BY_MISSING_SPRITE = Collections.synchronizedMap(new WeakHashMap<>());
    static final AtomicLong RESTORED = new AtomicLong();
    static final AtomicLong RESTORE_FAILED = new AtomicLong();

    public interface Host {
        void silicium$adopt(List<TextureAtlasSprite> sprites);

        PrunedAtlas silicium$pruned();
    }

    private final ResourceLocation atlasId;
    private final ResourceLocation atlasLocation;
    private final int width;
    private final int height;
    private final int mipLevel;
    private final CellMap cells;
    private final Map<ResourceLocation, Resource> pruned;
    private final Collection<MetadataSectionSerializer<?>> sections;
    private final String fingerprint;
    private final Map<ResourceLocation, TextureAtlasSprite> restored = new ConcurrentHashMap<>();
    private final Set<ResourceLocation> failed = ConcurrentHashMap.newKeySet();
    private final List<TextureAtlasSprite> pending = new ArrayList<>();
    private volatile Host live;
    private volatile boolean retired;

    PrunedAtlas(ResourceLocation atlasId, ResourceLocation atlasLocation, SpriteLoader.Preparations preparations,
                Map<ResourceLocation, Resource> pruned, Collection<MetadataSectionSerializer<?>> sections, String fingerprint) {
        this.atlasId = atlasId;
        this.atlasLocation = atlasLocation;
        this.width = preparations.width();
        this.height = preparations.height();
        this.mipLevel = preparations.mipLevel();
        this.cells = new CellMap(this.width, this.height, this.mipLevel, preparations.regions().values());
        this.pruned = pruned;
        this.sections = sections;
        this.fingerprint = fingerprint;
    }

    static void register(SpriteLoader.Preparations preparations, PrunedAtlas state) {
        if (preparations.missing() != null) {
            BY_MISSING_SPRITE.put(preparations.missing(), state);
        }
    }

    public static PrunedAtlas forPreparations(SpriteLoader.Preparations preparations) {
        TextureAtlasSprite missing = preparations.missing();
        return missing != null ? BY_MISSING_SPRITE.get(missing) : null;
    }

    public ResourceLocation atlasId() {
        return this.atlasId;
    }

    public Set<ResourceLocation> prunedTextures() {
        return this.pruned.keySet();
    }

    int freeCells() {
        return this.cells.freeCells();
    }

    int cells() {
        return this.cells.cells();
    }

    int cellSize() {
        return this.cells.cellSize();
    }

    public TextureAtlasSprite lateSprite(ResourceLocation id) {
        TextureAtlasSprite sprite = this.restored.get(id);
        if (sprite != null) {
            return sprite;
        }
        Resource resource = this.pruned.get(id);
        if (resource == null || this.failed.contains(id) || this.retired) {
            return null;
        }
        ResourceLocation unregistered = BakeContext.unregisteredItem();
        if (unregistered != null && AnnihilatorCompat.removedItems().contains(unregistered)) {
            return null;
        }
        synchronized (this) {
            sprite = this.restored.get(id);
            if (sprite != null || this.failed.contains(id) || this.retired) {
                return sprite;
            }
            sprite = this.restore(id, resource, unregistered == null);
            if (sprite == null) {
                this.failed.add(id);
                RESTORE_FAILED.incrementAndGet();
                return null;
            }
            this.restored.put(id, sprite);
            this.pending.add(sprite);
            RESTORED.incrementAndGet();
        }
        AssetPruning.restored(this.atlasId, id, unregistered == null);
        if (this.live != null) {
            if (RenderSystem.isOnRenderThread()) {
                this.flush();
            } else {
                // tell(), not execute(): never inside whatever the render thread is doing right now
                Minecraft.getInstance().tell(this::flush);
            }
        }
        return sprite;
    }

    private TextureAtlasSprite restore(ResourceLocation id, Resource resource, boolean remember) {
        SpriteContents contents = null;
        try {
            contents = SpriteResourceLoader.create(this.sections).loadSprite(id, resource);
            if (contents == null) {
                return null;
            }
            int[] position = this.cells.allocate(contents.width(), contents.height());
            if (position == null) {
                LOGGER.warn("[Silicium] Asset pruning: texture {} is used after all, but the {} atlas has no room left for its {}x{} texels. "
                                + "It shows as missing until resources are loaded again (F3+T or the next start), which includes it.",
                        id, this.atlasId, contents.width(), contents.height());
                contents.close();
                AssetPruning.restored(this.atlasId, id, remember);
                return null;
            }
            if (this.mipLevel > 0) {
                contents.increaseMipLevel(this.mipLevel);
            }
            return TextureAtlasSpriteInvoker.silicium$create(this.atlasLocation, contents, this.width, this.height, position[0], position[1]);
        } catch (Throwable t) {
            LOGGER.warn("[Silicium] Asset pruning: could not restore texture {} into the {} atlas", id, this.atlasId, t);
            if (contents != null) {
                try {
                    contents.close();
                } catch (RuntimeException e) {
                    // Already half closed
                }
            }
            return null;
        }
    }

    public void goLive(Host atlas) {
        this.live = atlas;
        this.flush();
        LearnedAssets.get().setLoaded(this.fingerprint);
    }

    private void flush() {
        Host atlas = this.live;
        if (atlas == null || this.retired) {
            return;
        }
        List<TextureAtlasSprite> batch;
        synchronized (this) {
            if (this.pending.isEmpty()) {
                return;
            }
            batch = new ArrayList<>(this.pending);
            this.pending.clear();
        }
        atlas.silicium$adopt(batch);
    }

    public void retire() {
        this.retired = true;
        this.live = null;
        List<TextureAtlasSprite> orphans;
        synchronized (this) {
            orphans = new ArrayList<>(this.pending);
            this.pending.clear();
        }
        for (TextureAtlasSprite sprite : orphans) {
            try {
                sprite.contents().close();
            } catch (RuntimeException e) {
                LOGGER.debug("[Silicium] Asset pruning: could not close a restored sprite", e);
            }
        }
    }
}
