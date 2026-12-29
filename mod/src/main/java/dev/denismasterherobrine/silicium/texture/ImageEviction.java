package dev.denismasterherobrine.silicium.texture;

import dev.denismasterherobrine.silicium.platform.Names;
import com.mojang.blaze3d.platform.NativeImage;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
import java.lang.invoke.VarHandle;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryUtil;

// Readers do not lock: the order of state, fence and pointer accesses in pixels() and evict() matters.
public final class ImageEviction {
    public static final int NORMAL = 0;
    public static final int PENDING = 1;
    public static final int TOUCHED = 2;

    static final int MIN_IMAGE_BYTES = 256;
    private static final double MAX_STORED_RATIO = 0.75;
    private static final long FREE_GRACE_MILLIS = 30_000L;

    private static final Object[] LOCKS = new Object[128];

    static {
        for (int i = 0; i < LOCKS.length; i++) {
            LOCKS[i] = new Object();
        }
    }

    private static final ScheduledExecutorService FREE_EXECUTOR = createFreeExecutor();

    static final AtomicLong evictedImages = new AtomicLong();
    static final AtomicLong evictedRawBytes = new AtomicLong();
    static final AtomicLong storedBytes = new AtomicLong();
    static final AtomicLong pendingFreeBytes = new AtomicLong();
    static final AtomicLong restoredImages = new AtomicLong();
    static final AtomicLong restoredBytes = new AtomicLong();
    static final AtomicLong keptIncompressible = new AtomicLong();
    static final AtomicLong keptTouched = new AtomicLong();

    private static final Queue<WeakReference<NativeImage>> RESTORED = new ConcurrentLinkedQueue<>();
    static final AtomicLong reevicted = new AtomicLong();

    public static long reevicted() {
        return reevicted.get();
    }

    private ImageEviction() {
    }

    static List<NativeImage> pendingAgain() {
        List<NativeImage> images = new ArrayList<>();
        for (WeakReference<NativeImage> ref; (ref = RESTORED.poll()) != null; ) {
            NativeImage image = ref.get();
            if (image != null && markPending(image)) {
                images.add(image);
            }
        }
        return images;
    }

    static void evictAgain(List<NativeImage> images) {
        for (NativeImage image : images) {
            if (evict(image) >= 0) {
                reevicted.incrementAndGet();
            } else if (of(image).silicium$rawPixels() != 0L) {
                RESTORED.add(new WeakReference<>(image));
            }
        }
    }

    private static Object lock(Object image) {
        return LOCKS[(System.identityHashCode(image) * 0x9E3779B9 >>> 25) & (LOCKS.length - 1)];
    }

    private static SiliciumImage of(NativeImage image) {
        return (SiliciumImage) (Object) image;
    }

    private static final class RawPixels {
        static final VarHandle FIELD;

        static {
            try {
                FIELD = UnsafeAccess.trustedLookup().findVarHandle(NativeImage.class,
                        Names.field("com/mojang/blaze3d/platform/NativeImage", "pixels"), long.class);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }
    }

    public static long pixels(NativeImage image) {
        if (!((Object) image instanceof SiliciumImage img)) {
            return (long) RawPixels.FIELD.get(image);
        }
        if (img.silicium$state() != NORMAL) {
            img.silicium$setState(TOUCHED);
            VarHandle.fullFence();
        }
        long pixels = img.silicium$rawPixels();
        return pixels != 0L ? pixels : restore(image, img);
    }

    private static long restore(NativeImage image, SiliciumImage img) {
        synchronized (lock(image)) {
            long pixels = img.silicium$rawPixels();
            if (pixels != 0L) {
                return pixels;
            }
            CompressedPixels data = img.silicium$evicted();
            if (data == null) {
                return 0L; // closed (or never allocated): let NativeImage report it as usual
            }
            int size = (int) img.silicium$size();
            long address = MemoryUtil.nmemAlloc(size);
            if (address == 0L) {
                throw new OutOfMemoryError("Silicium could not allocate " + size + " bytes to restore a texture");
            }
            try {
                PixelCodec.decompress(data, address, size);
            } catch (RuntimeException e) {
                MemoryUtil.nmemFree(address);
                throw e;
            }
            img.silicium$setEvicted(null);
            img.silicium$setNmemOwned(true);
            img.silicium$setState(NORMAL);
            VarHandle.releaseFence();
            img.silicium$setRawPixels(address);
            RESTORED.add(new WeakReference<>(image));

            evictedImages.decrementAndGet();
            evictedRawBytes.addAndGet(-size);
            storedBytes.addAndGet(-data.data().length);
            restoredImages.incrementAndGet();
            restoredBytes.addAndGet(size);
            return address;
        }
    }

    public static void onClose(NativeImage image) {
        SiliciumImage img = of(image);
        synchronized (lock(image)) {
            CompressedPixels data = img.silicium$evicted();
            if (data != null) {
                img.silicium$setEvicted(null);
                evictedImages.decrementAndGet();
                evictedRawBytes.addAndGet(-data.rawSize());
                storedBytes.addAndGet(-data.data().length);
            }
            img.silicium$setState(NORMAL);
            if (img.silicium$nmemOwned()) {
                long pixels = img.silicium$rawPixels();
                if (pixels != 0L) {
                    MemoryUtil.nmemFree(pixels);
                    img.silicium$setRawPixels(0L);
                }
                img.silicium$setNmemOwned(false);
            }
        }
    }

    static boolean markPending(NativeImage image) {
        SiliciumImage img = of(image);
        synchronized (lock(image)) {
            if (img.silicium$rawPixels() == 0L || img.silicium$evicted() != null || img.silicium$state() != NORMAL
                    || img.silicium$size() < MIN_IMAGE_BYTES || img.silicium$size() > Integer.MAX_VALUE) {
                return false;
            }
            img.silicium$setState(PENDING);
            return true;
        }
    }

    static long evict(NativeImage image) {
        SiliciumImage img = of(image);
        synchronized (lock(image)) {
            if (img.silicium$state() != PENDING) {
                if (img.silicium$state() == TOUCHED) {
                    img.silicium$setState(NORMAL);
                    keptTouched.incrementAndGet();
                }
                return -1;
            }
            long pixels = img.silicium$rawPixels();
            if (pixels == 0L) {
                img.silicium$setState(NORMAL);
                return -1;
            }
            int size = (int) img.silicium$size();
            CompressedPixels data = PixelCodec.compress(pixels, size, (int) (size * MAX_STORED_RATIO));
            if (data == null) {
                img.silicium$setState(NORMAL);
                keptIncompressible.incrementAndGet();
                return -1;
            }

            img.silicium$setEvicted(data);
            VarHandle.storeStoreFence();
            img.silicium$setRawPixels(0L);
            VarHandle.fullFence();
            if (img.silicium$state() != PENDING) {
                // Something read the image while it was being compressed; it may still use the old pointer.
                img.silicium$setRawPixels(pixels);
                img.silicium$setEvicted(null);
                img.silicium$setState(NORMAL);
                keptTouched.incrementAndGet();
                return -1;
            }
            img.silicium$setState(NORMAL);
            boolean stbAllocated = img.silicium$useStbFree() && !img.silicium$nmemOwned();
            img.silicium$setNmemOwned(false);
            freeLater(pixels, stbAllocated, size);

            evictedImages.incrementAndGet();
            evictedRawBytes.addAndGet(size);
            storedBytes.addAndGet(data.data().length);
            return data.data().length;
        }
    }

    private static void freeLater(long pixels, boolean stbAllocated, long size) {
        pendingFreeBytes.addAndGet(size);
        FREE_EXECUTOR.schedule(() -> {
            if (stbAllocated) {
                STBImage.nstbi_image_free(pixels);
            } else {
                MemoryUtil.nmemFree(pixels);
            }
            MemoryReturn.nativeFreed(size, pendingFreeBytes.addAndGet(-size) == 0);
        }, FREE_GRACE_MILLIS, TimeUnit.MILLISECONDS);
    }

    private static ScheduledExecutorService createFreeExecutor() {
        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "Silicium Texture Release");
            thread.setDaemon(true);
            return thread;
        });
        executor.setRemoveOnCancelPolicy(true);
        return executor;
    }

    public record Stats(long evictedImages, long evictedRawBytes, long storedBytes, long pendingFreeBytes,
                        long restoredImages, long restoredBytes, long keptIncompressible, long keptTouched) {
        public long savedBytes() {
            return this.evictedRawBytes - this.storedBytes;
        }
    }

    public static Stats stats() {
        return new Stats(evictedImages.get(), evictedRawBytes.get(), storedBytes.get(), pendingFreeBytes.get(),
                restoredImages.get(), restoredBytes.get(), keptIncompressible.get(), keptTouched.get());
    }
}
