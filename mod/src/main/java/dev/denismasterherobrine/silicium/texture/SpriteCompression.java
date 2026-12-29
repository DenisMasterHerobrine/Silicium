package dev.denismasterherobrine.silicium.texture;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import java.util.Random;
import java.lang.ref.WeakReference;
import dev.denismasterherobrine.silicium.mixin.texture.SpriteContentsAccess;
import com.mojang.blaze3d.platform.NativeImage;
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SpriteCompression {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int JOB_BATCH = 256;

    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(
            Math.max(1, Math.min(2, Runtime.getRuntime().availableProcessors() / 4)), new ThreadFactory() {
                private final AtomicInteger id = new AtomicInteger();

                @Override
                public Thread newThread(Runnable runnable) {
                    Thread thread = new Thread(runnable, "Silicium Texture Compression #" + this.id.incrementAndGet());
                    thread.setDaemon(true);
                    thread.setPriority(Thread.MIN_PRIORITY + 1);
                    return thread;
                }
            });

    private static final Map<ResourceLocation, AtlasStats> ATLASES = new ConcurrentHashMap<>();

    public static final class NamespaceStats {
        final AtomicInteger sprites = new AtomicInteger();
        final AtomicLong rawBytes = new AtomicLong();
        final AtomicLong evictedRawBytes = new AtomicLong();
        final AtomicLong storedBytes = new AtomicLong();

        public int sprites() {
            return this.sprites.get();
        }

        public long rawBytes() {
            return this.rawBytes.get();
        }

        public long evictedRawBytes() {
            return this.evictedRawBytes.get();
        }

        public long storedBytes() {
            return this.storedBytes.get();
        }
    }

    public record AtlasStats(ResourceLocation atlas, int width, int height, Map<String, NamespaceStats> namespaces, WeakReference<List<?>> sprites) {
        public long rawBytes() {
            return this.namespaces.values().stream().mapToLong(NamespaceStats::rawBytes).sum();
        }
    }

    private static final AtomicLong STORED_MIPMAP_BYTES = new AtomicLong();

    private record Job(NativeImage image, NamespaceStats stats, boolean mipmap) {
    }

    private static final long OBSERVE_SECONDS = 30;
    private static final long PASS_SECONDS = 120;
    private static volatile boolean passesScheduled;

    private SpriteCompression() {
    }

    private static void scheduleReevictionPasses() {
        if (passesScheduled) {
            return;
        }
        passesScheduled = true;
        Background.scheduleRepeating(() -> {
            if (MemoryReturn.isLoading() || FeatureManager.isRuntimeDisabled(Feature.SPRITE_COMPRESSION)) {
                return;
            }
            List<NativeImage> images = ImageEviction.pendingAgain();
            if (!images.isEmpty()) {
                Background.schedule(() -> EXECUTOR.execute(() -> {
                    try {
                        ImageEviction.evictAgain(images);
                    } catch (Throwable t) {
                        FeatureManager.disableAtRuntime(Feature.SPRITE_COMPRESSION, "compressing a sprite again failed: " + t);
                        LOGGER.error("[Silicium] Sprite compression failed", t);
                    }
                }), OBSERVE_SECONDS, TimeUnit.SECONDS);
            }
        }, PASS_SECONDS, TimeUnit.SECONDS);
    }

    // sprites is the atlas's own list: SpriteContents, or TextureAtlasSprite since 1.21.11.
    public static void onAtlasUploaded(ResourceLocation atlas, int width, int height, List<?> sprites) {
        Map<String, NamespaceStats> namespaces = new ConcurrentHashMap<>();
        List<SpriteContents> candidates = new ArrayList<>();
        for (Object sprite : sprites) {
            SpriteContents contents = contents(sprite);
            NamespaceStats stats = namespaces.computeIfAbsent(contents.name().getNamespace(), k -> new NamespaceStats());
            stats.sprites.incrementAndGet();
            for (NativeImage image : distinctImages(contents)) {
                stats.rawBytes.addAndGet((long) image.getWidth() * image.getHeight() * image.format().components());
            }
            if (!framesReadLater(contents)) {
                candidates.add(contents);
            }
        }
        ATLASES.put(atlas, new AtlasStats(atlas, width, height, namespaces, new WeakReference<>(sprites)));

        if (!FeatureManager.isEnabled(Feature.SPRITE_COMPRESSION)) {
            return;
        }
        scheduleReevictionPasses();
        List<Job> jobs = new ArrayList<>();
        for (SpriteContents contents : candidates) {
            NamespaceStats stats = namespaces.get(contents.name().getNamespace());
            NativeImage[] levels = ((SpriteContentsAccess) contents).silicium$byMipLevel();
            for (NativeImage image : distinctImages(contents)) {
                if (ImageEviction.markPending(image)) {
                    jobs.add(new Job(image, stats, image != levels[0]));
                }
            }
        }
        for (int start = 0; start < jobs.size(); start += JOB_BATCH) {
            List<Job> batch = jobs.subList(start, Math.min(jobs.size(), start + JOB_BATCH));
            EXECUTOR.execute(() -> run(batch));
        }
    }

    private static void run(List<Job> jobs) {
        for (Job job : jobs) {
            try {
                long stored = ImageEviction.evict(job.image());
                if (stored >= 0) {
                    job.stats().evictedRawBytes.addAndGet(job.image().getWidth() * (long) job.image().getHeight()
                            * job.image().format().components());
                    job.stats().storedBytes.addAndGet(stored);
                    if (job.mipmap()) {
                        STORED_MIPMAP_BYTES.addAndGet(stored);
                    }
                }
            } catch (Throwable t) {
                FeatureManager.disableAtRuntime(Feature.SPRITE_COMPRESSION, "compressing a sprite failed: " + t);
                LOGGER.error("[Silicium] Sprite compression failed", t);
                return;
            }
        }
    }

    private static Set<NativeImage> distinctImages(SpriteContents contents) {
        Set<NativeImage> images = Collections.newSetFromMap(new IdentityHashMap<>());
        NativeImage[] levels = ((SpriteContentsAccess) contents).silicium$byMipLevel();
        if (levels != null) {
            for (NativeImage image : levels) {
                if (image != null) {
                    images.add(image);
                }
            }
        }
        return images;
    }

    private static SpriteContents contents(Object sprite) {
        return sprite instanceof TextureAtlasSprite placed ? placed.contents() : (SpriteContents) sprite;
    }

    public static List<SpriteContents> sampleSprites(int limit) {
        List<SpriteContents> all = new ArrayList<>();
        for (AtlasStats stats : ATLASES.values()) {
            List<?> sprites = stats.sprites().get();
            if (sprites != null) {
                sprites.forEach(sprite -> all.add(contents(sprite)));
            }
        }
        Collections.shuffle(all, new Random(1));
        return all.subList(0, Math.min(limit, all.size()));
    }

    // Since 1.21.11 all frames are on the graphics card after the upload, but a mod's own kind of sprite may keep drawing into its pixels.
    private static boolean framesReadLater(SpriteContents contents) {
        //? if >=1.21.11 {
        /*return contents.getClass() != SpriteContents.class && contents.isAnimated();
        *///?} else {
        return contents.getUniqueFrames().limit(2).count() > 1;
        //?}
    }

    // Of all sprites compressed so far, reloads included.
    public static long storedMipmapBytes() {
        return STORED_MIPMAP_BYTES.get();
    }

    public static Map<ResourceLocation, AtlasStats> atlases() {
        return new TreeMap<>(ATLASES);
    }
}
