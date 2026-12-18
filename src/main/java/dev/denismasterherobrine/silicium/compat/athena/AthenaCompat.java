package dev.denismasterherobrine.silicium.compat.athena;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.denismasterherobrine.silicium.analysis.MixinIntrospector;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.resources.ResourceLocation;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AthenaCompat {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String LOADER = "earth.terrarium.athena.impl.loading.AthenaResourceLoader";
    private static final String KEY = "athena:loader";

    private static volatile Layout layout;
    private static volatile boolean checked;

    private record Layout(Field getter, Object holder) {
    }

    private AthenaCompat() {
    }

    public static boolean narrow(Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>> blockStates) {
        if (!FeatureManager.isEnabled(Feature.ATHENA_COMPAT)) {
            return false;
        }
        try {
            Layout found = layout();
            if (found == null) {
                return false;
            }
            Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>> athenaFiles = new HashMap<>();
            for (Map.Entry<ResourceLocation, List<BlockStateModelLoader.LoadedJson>> entry
                    : dev.denismasterherobrine.silicium.prune.PartialResourceMap.parsedEntries(blockStates)) {
                List<BlockStateModelLoader.LoadedJson> used = null;
                for (BlockStateModelLoader.LoadedJson json : entry.getValue()) {
                    if (declaresLoader(json.data())) {
                        if (used == null) {
                            used = new ArrayList<>(1);
                        }
                        used.add(json);
                    }
                }
                if (used != null) {
                    athenaFiles.put(entry.getKey(), List.copyOf(used));
                }
            }
            Function<ResourceLocation, List<BlockStateModelLoader.LoadedJson>> narrowed = athenaFiles::get;
            found.getter().set(found.holder(), narrowed);
            LOGGER.info("[Silicium] Athena: {} of {} blockstate files declare an Athena model; the others are no longer kept for it",
                    athenaFiles.size(), blockStates.size());
            return true;
        } catch (Throwable t) {
            FeatureManager.disableAtRuntime(Feature.ATHENA_COMPAT, "could not narrow Athena's blockstate lookup: " + t);
            return false;
        }
    }

    private static boolean declaresLoader(JsonElement data) {
        return data instanceof JsonObject object && object.has(KEY);
    }

    private static Layout layout() throws ReflectiveOperationException {
        if (checked) {
            return layout;
        }
        synchronized (AthenaCompat.class) {
            if (!checked) {
                layout = findLayout();
                checked = true;
                if (layout == null) {
                    FeatureManager.disableAtRuntime(Feature.ATHENA_COMPAT, "Athena's resource loader is not the version Silicium knows");
                }
            }
            return layout;
        }
    }

    private static Layout findLayout() throws ReflectiveOperationException {
        Class<?> loader;
        try {
            loader = Class.forName(LOADER, false, AthenaCompat.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            return null;
        }
        String internal = LOADER.replace('.', '/');
        if (!foreignMixinsHarmless(loader, internal) || !bytecodeMatches(loader, internal)) {
            return null;
        }
        Field getter = loader.getDeclaredField("getter");
        if (getter.getType() != Function.class) {
            return null;
        }
        getter.setAccessible(true);
        if (Modifier.isStatic(getter.getModifiers())) {
            return new Layout(getter, null);
        }
        Field instance = loader.getDeclaredField("INSTANCE");
        if (!Modifier.isStatic(instance.getModifiers()) || instance.getType() != loader) {
            return null;
        }
        instance.setAccessible(true);
        Object holder = instance.get(null);
        return holder != null ? new Layout(getter, holder) : null;
    }

    private static boolean foreignMixinsHarmless(Class<?> loader, String internal) {
        for (String mixin : MixinIntrospector.appliedForeignMixins(internal)) {
            try (InputStream in = loader.getClassLoader().getResourceAsStream(mixin.replace('.', '/') + ".class")) {
                if (in == null) {
                    return false;
                }
                byte[] bytes = in.readAllBytes();
                if (hasUtf8(bytes, "getData") || hasUtf8(bytes, "checkObject") || hasUtf8(bytes, "getter")) {
                    return false;
                }
            } catch (Exception e) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasUtf8(byte[] bytes, String value) {
        byte[] text = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        outer:
        for (int i = 0; i + 3 + text.length <= bytes.length; i++) {
            if (bytes[i] != 1 || bytes[i + 1] != (byte) (text.length >> 8) || bytes[i + 2] != (byte) text.length) {
                continue;
            }
            for (int j = 0; j < text.length; j++) {
                if (bytes[i + 3 + j] != text[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    private static boolean bytecodeMatches(Class<?> loader, String internal) {
        ClassNode node = new ClassNode();
        try (InputStream in = loader.getClassLoader().getResourceAsStream(internal + ".class")) {
            if (in == null) {
                return false;
            }
            new ClassReader(in.readAllBytes()).accept(node, 0);
        } catch (Exception e) {
            return false;
        }
        boolean getDataReads = false;
        boolean checkObjectTestsKey = false;
        boolean getDataUsesCheckObject = false;
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof FieldInsnNode field && field.owner.equals(internal) && field.name.equals("getter")
                        && (field.getOpcode() == Opcodes.GETFIELD || field.getOpcode() == Opcodes.GETSTATIC)) {
                    if (!method.name.equals("getData")) {
                        return false;
                    }
                    getDataReads = true;
                }
                if (method.name.equals("getData") && insn instanceof MethodInsnNode call && call.owner.equals(internal)
                        && call.name.equals("checkObject")) {
                    getDataUsesCheckObject = true;
                }
                if (method.name.equals("checkObject") && insn instanceof LdcInsnNode ldc && KEY.equals(ldc.cst)) {
                    checkObjectTestsKey = true;
                }
            }
        }
        return getDataReads && getDataUsesCheckObject && checkObjectTestsKey;
    }
}
