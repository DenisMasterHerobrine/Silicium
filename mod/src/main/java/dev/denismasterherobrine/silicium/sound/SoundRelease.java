package dev.denismasterherobrine.silicium.sound;

import dev.denismasterherobrine.silicium.client.Game;
import com.mojang.blaze3d.audio.SoundBuffer;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.mixin.sound.SoundBufferAccess;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SoundRelease {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final long UNUSED_NANOS = TimeUnit.MINUTES.toNanos(5);
    private static final int CHECK_TICKS = 20 * 30;

    public interface Library {
        Map<ResourceLocation, CompletableFuture<SoundBuffer>> silicium$cache();
    }

    private static final Map<ResourceLocation, Long> LAST_USED = new ConcurrentHashMap<>();
    private static final Set<ResourceLocation> PRELOADED = ConcurrentHashMap.newKeySet();
    private static final AtomicLong RELEASED_SOUNDS = new AtomicLong();
    private static final AtomicLong RELEASED_BYTES = new AtomicLong();
    private static final AtomicLong KEPT_IN_USE = new AtomicLong();
    private static volatile WeakReference<Library> library = new WeakReference<>(null);
    private static int ticks;

    private SoundRelease() {
    }

    public static void register(Library instance) {
        library = new WeakReference<>(instance);
    }

    public static void used(ResourceLocation location) {
        LAST_USED.put(location, System.nanoTime());
    }

    public static void preloaded(Collection<Sound> sounds) {
        for (Sound sound : sounds) {
            PRELOADED.add(sound.getPath());
        }
    }

    public static void tick(Minecraft minecraft) {
        if (++ticks < CHECK_TICKS) {
            return;
        }
        ticks = 0;
        if (Game.overlay(minecraft) instanceof LoadingOverlay || !FeatureManager.isDecided()
                || !FeatureManager.isEnabled(Feature.SOUND_RELEASE)) {
            return;
        }
        release(System.nanoTime() - UNUSED_NANOS);
    }

    static int release(long cutoff) {
        Library lib = library.get();
        if (lib == null || ALC10.alcGetCurrentContext() == 0L) {
            return 0;
        }
        Map<ResourceLocation, CompletableFuture<SoundBuffer>> cache = lib.silicium$cache();
        List<ResourceLocation> candidates = new ArrayList<>();
        for (Map.Entry<ResourceLocation, CompletableFuture<SoundBuffer>> entry : cache.entrySet()) {
            ResourceLocation location = entry.getKey();
            Long used = LAST_USED.get(location);
            CompletableFuture<SoundBuffer> future = entry.getValue();
            if (used != null && used - cutoff < 0 && !PRELOADED.contains(location) && future.isDone()
                    && !future.isCompletedExceptionally()) {
                candidates.add(location);
            }
        }
        int released = 0;
        long bytes = 0;
        for (ResourceLocation location : candidates) {
            SoundBuffer buffer = cache.get(location).getNow(null);
            if (!((Object) buffer instanceof SoundBufferAccess access)) {
                continue;
            }
            if (access.silicium$hasAlBuffer()) {
                int id = access.silicium$alBuffer();
                AL10.alGetError();
                int size = AL10.alGetBufferi(id, AL10.AL_SIZE);
                AL10.alGetError();
                AL10.alDeleteBuffers(id);
                if (AL10.alGetError() != AL10.AL_NO_ERROR) {
                    KEPT_IN_USE.incrementAndGet();
                    continue;
                }
                access.silicium$setHasAlBuffer(false);
                bytes += Math.max(size, 0);
            }
            cache.remove(location);
            LAST_USED.remove(location);
            released++;
        }
        if (released > 0) {
            RELEASED_SOUNDS.addAndGet(released);
            RELEASED_BYTES.addAndGet(bytes);
            LOGGER.debug("[Silicium] Released {} sounds not played for a while ({} KB of audio)", released, bytes / 1024);
        }
        return released;
    }

    public static void cleared() {
        LAST_USED.clear();
        PRELOADED.clear();
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("soundsReleased", RELEASED_SOUNDS.get());
        result.put("soundsReleasedBytes", RELEASED_BYTES.get());
        result.put("soundsKeptInUse", KEPT_IN_USE.get());
        Library lib = library.get();
        result.put("soundsCached", lib != null ? lib.silicium$cache().size() : -1);
    }

    private static ResourceLocation testSound;

    public static void testPlay(Minecraft minecraft) {
        //? if >=26.4 {
        /*minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F, 0.05F));
        *///?} else {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F, 0.05F));
        //?}
    }

    public static String testRelease() {
        Library lib = library.get();
        if (lib == null) {
            return "sounds: no sound library";
        }
        if (Minecraft.getInstance().options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER) <= 0.0F) {
            testSound = null;
            return "sounds: master volume is 0, nothing plays; skipped";
        }
        List<ResourceLocation> before = new ArrayList<>(lib.silicium$cache().keySet());
        int released = release(System.nanoTime());
        testSound = null;
        for (ResourceLocation location : before) {
            if (!lib.silicium$cache().containsKey(location)) {
                testSound = location;
                break;
            }
        }
        return "sounds: released " + released + " of " + before.size() + " cached sounds" + (testSound != null ? ", e.g. " + testSound : "");
    }

    public static String testReport() {
        Library lib = library.get();
        if (lib == null || testSound == null) {
            return "sounds: nothing was released, skipped";
        }
        try {
            SoundBuffer buffer = ((SoundBufferLibrary) (Object) lib).getCompleteBuffer(testSound).get(10, TimeUnit.SECONDS);
            boolean ok = buffer != null && lib.silicium$cache().containsKey(testSound);
            return "sounds: " + testSound + " requested again after the release: " + (ok ? "decoded again, ok" : "MISMATCH");
        } catch (Exception e) {
            return "sounds: " + testSound + " could not be loaded again: " + e + " (MISMATCH)";
        }
    }

}
