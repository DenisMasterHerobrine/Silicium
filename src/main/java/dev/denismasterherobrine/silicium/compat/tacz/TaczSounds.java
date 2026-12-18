package dev.denismasterherobrine.silicium.compat.tacz;

import com.mojang.blaze3d.audio.SoundBuffer;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.openal.ALC10;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TaczSounds {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String SOUND_DATA = "com.tacz.guns.client.resource.manager.SoundAssetsManager$SoundData";

    private record LazySound(Resource resource) {
    }

    private record Key(ResourceLocation id, boolean mono) {
    }

    private static final class PreparedSounds extends HashMap<Object, Object> {
        final Map<ResourceLocation, LazySound> sounds = new HashMap<>();
    }

    private record Access(MethodHandle converter, MethodHandle soundData, MethodHandle registryName, MethodHandle mono) {
    }

    private static volatile Access access;
    private static volatile boolean accessFailed;
    private static volatile Map<ResourceLocation, LazySound> sounds;
    private static final Map<Key, SoundBuffer> BUFFERS = new ConcurrentHashMap<>();
    private static volatile long bufferContext;
    private static final AtomicLong DECODED = new AtomicLong();
    private static volatile boolean decodeFailureLogged;

    private TaczSounds() {
    }

    public static boolean handlesPrepare(Object manager, Object resourceManager) {
        return FeatureManager.isEnabled(Feature.TACZ_COMPAT) && !FeatureManager.isRuntimeDisabled(Feature.TACZ_COMPAT)
                && access(manager.getClass().getClassLoader()) != null;
    }

    public static Map<?, ?> prepare(Object manager, Object resourceManager) throws Throwable {
        Access a = access;
        FileToIdConverter converter = (FileToIdConverter) a.converter().invoke(manager);
        PreparedSounds out = new PreparedSounds();
        long start = System.nanoTime();
        for (Map.Entry<ResourceLocation, Resource> entry : converter.listMatchingResources((ResourceManager) resourceManager).entrySet()) {
            out.sounds.put(converter.fileToId(entry.getKey()), new LazySound(entry.getValue()));
        }
        LOGGER.info("[Silicium] TaCZ: {} gun sounds are decoded when they first play instead of while loading ({} ms to list them)",
                out.sounds.size(), (System.nanoTime() - start) / 1_000_000L);
        return out;
    }

    public static void applied(Object manager, Object prepared) {
        if (prepared instanceof PreparedSounds p) {
            sounds = Map.copyOf(p.sounds);
            BUFFERS.clear();
        } else {
            sounds = null;
        }
    }

    public static boolean handlesData(Object manager, Object id) {
        Map<ResourceLocation, LazySound> current = sounds;
        return current != null && current.containsKey(id);
    }

    public static Object data(Object manager, Object id) throws Throwable {
        Decoded decoded = decode((ResourceLocation) id);
        return decoded != null ? access.soundData().invoke(decoded.data(), decoded.format()) : null;
    }

    public static boolean handlesBuffer(Object instance) throws Throwable {
        Map<ResourceLocation, LazySound> current = sounds;
        return current != null && current.containsKey((ResourceLocation) access.registryName().invoke(instance));
    }

    public static SoundBuffer soundBuffer(Object instance) throws Throwable {
        Access a = access;
        ResourceLocation id = (ResourceLocation) a.registryName().invoke(instance);
        boolean mono = (boolean) a.mono().invoke(instance);
        long context = ALC10.alcGetCurrentContext();
        if (context != bufferContext) {
            BUFFERS.clear();
            bufferContext = context;
        }
        Key key = new Key(id, mono);
        SoundBuffer buffer = BUFFERS.get(key);
        if (buffer != null) {
            return buffer;
        }
        Decoded decoded = decode(id);
        if (decoded == null) {
            return null;
        }
        AudioFormat format = decoded.format();
        if (mono && format.getChannels() > 1) {
            format = new AudioFormat(format.getEncoding(), format.getSampleRate(), format.getSampleSizeInBits(), 1, format.getFrameSize(),
                    format.getFrameRate(), format.isBigEndian(), format.properties());
        }
        buffer = new SoundBuffer(decoded.data(), format);
        SoundBuffer existing = BUFFERS.putIfAbsent(key, buffer);
        return existing != null ? existing : buffer;
    }

    public static void engineCleared() {
        if (BUFFERS.isEmpty()) {
            return;
        }
        for (SoundBuffer buffer : BUFFERS.values()) {
            buffer.discardAlBuffer();
        }
        BUFFERS.clear();
    }

    private record Decoded(ByteBuffer data, AudioFormat format) {
    }

    private static Decoded decode(ResourceLocation id) {
        Map<ResourceLocation, LazySound> current = sounds;
        LazySound sound = current != null ? current.get(id) : null;
        if (sound == null) {
            return null;
        }
        try (InputStream in = sound.resource().open(); JOrbisAudioStream audio = new JOrbisAudioStream(in)) {
            ByteBuffer data = audio.readAll();
            DECODED.incrementAndGet();
            return new Decoded(data, audio.getFormat());
        } catch (Exception e) {
            if (!decodeFailureLogged) {
                decodeFailureLogged = true;
                LOGGER.warn("[Silicium] TaCZ: could not decode sound {}", id, e);
            }
            return null;
        }
    }

    private static Access access(ClassLoader loader) {
        Access a = access;
        if (a != null || accessFailed) {
            return a;
        }
        synchronized (TaczSounds.class) {
            if (access != null || accessFailed) {
                return access;
            }
            try {
                MethodHandles.Lookup lookup = UnsafeAccess.trustedLookup();
                Class<?> manager = Class.forName(TaczSoundExtension.MANAGER.replace('/', '.'), false, loader);
                Class<?> instance = Class.forName(TaczSoundExtension.INSTANCE.replace('/', '.'), false, loader);
                Class<?> soundData = Class.forName(SOUND_DATA, false, loader);
                Field converterField = null;
                for (Field field : manager.getDeclaredFields()) {
                    if (field.getType() == FileToIdConverter.class && !Modifier.isStatic(field.getModifiers())) {
                        if (converterField != null) {
                            throw new NoSuchFieldException("several FileToIdConverter fields");
                        }
                        converterField = field;
                    }
                }
                if (converterField == null || !soundData.isRecord() || soundData.getRecordComponents().length != 2) {
                    throw new NoSuchFieldException("SoundAssetsManager or its SoundData changed");
                }
                MethodHandle converter = lookup.unreflectGetter(converterField).asType(MethodType.methodType(Object.class, Object.class));
                MethodHandle data = lookup.findConstructor(soundData, MethodType.methodType(void.class, ByteBuffer.class, AudioFormat.class))
                        .asType(MethodType.methodType(Object.class, ByteBuffer.class, AudioFormat.class));
                MethodHandle registryName = lookup.findGetter(instance, "registryName", ResourceLocation.class)
                        .asType(MethodType.methodType(Object.class, Object.class));
                MethodHandle mono = lookup.findGetter(instance, "mono", boolean.class).asType(MethodType.methodType(boolean.class, Object.class));
                access = new Access(converter, data, registryName, mono);
            } catch (Throwable t) {
                accessFailed = true;
                FeatureManager.disableAtRuntime(Feature.TACZ_COMPAT, "TaCZ's sound classes are not as expected: " + t);
            }
            return access;
        }
    }

    private static volatile long sampleDecodedBefore;
    private static volatile int sampleSounds;

    public static String playSample(Object entity) {
        Map<ResourceLocation, LazySound> current = sounds;
        if (current == null) {
            return "TaCZ: sound loading not changed";
        }
        if (net.minecraft.client.Minecraft.getInstance().options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER) <= 0.0F) {
            sampleSounds = 0;
            return "TaCZ: master volume is 0, nothing plays; skipped";
        }
        try {
            Class<?> manager = Class.forName("com.tacz.guns.client.sound.SoundPlayManager", false, entity.getClass().getClassLoader());
            MethodHandle play = UnsafeAccess.trustedLookup().findStatic(manager, "playClientSound", MethodType.methodType(
                    Class.forName(TaczSoundExtension.INSTANCE.replace('/', '.'), false, manager.getClassLoader()),
                    net.minecraft.world.entity.Entity.class, ResourceLocation.class, float.class, float.class, int.class));
            java.util.List<ResourceLocation> ids = current.keySet().stream().sorted().limit(3).toList();
            sampleDecodedBefore = DECODED.get();
            sampleSounds = ids.size();
            for (int round = 0; round < 2; round++) {
                for (ResourceLocation id : ids) {
                    Object ignored = play.invoke(entity, id, 0.05F, 1.0F, 64);
                }
            }
            return "TaCZ: playing " + ids.size() + " gun sounds twice each";
        } catch (Throwable t) {
            sampleSounds = 0;
            return "TaCZ: self-test could not play sounds: " + t;
        }
    }

    public static String sampleReport() {
        if (sampleSounds == 0) {
            return "TaCZ: no sounds played";
        }
        long decoded = DECODED.get() - sampleDecodedBefore;
        return String.format(java.util.Locale.ROOT, "TaCZ: %d sounds played twice, decoded %d times (expected at most %d), %d shared buffers, %s",
                sampleSounds, decoded, sampleSounds, BUFFERS.size(), decoded <= sampleSounds && !BUFFERS.isEmpty() ? "ok" : "MISMATCH");
    }

    public static long decodedSounds() {
        return DECODED.get();
    }

    public static int buffers() {
        return BUFFERS.size();
    }

    public static boolean active() {
        return sounds != null;
    }
}
