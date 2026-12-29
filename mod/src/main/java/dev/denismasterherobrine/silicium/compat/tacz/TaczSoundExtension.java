package dev.denismasterherobrine.silicium.compat.tacz;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.SiliciumExtension;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

// Runs while classes are transformed: must not reference game classes.
public final class TaczSoundExtension implements SiliciumExtension {
    static final String MANAGER = "com/tacz/guns/client/resource/manager/SoundAssetsManager";
    static final String INSTANCE = "com/tacz/guns/client/sound/GunSoundInstance";
    private static final String SOUND_DATA = MANAGER + "$SoundData";
    private static final String SOUND_BUFFER = "com/mojang/blaze3d/audio/SoundBuffer";
    private static final String COMPAT = "dev/denismasterherobrine/silicium/compat/tacz/TaczSounds";
    private static final String PREPARE_DESC = "(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)Ljava/util/Map;";
    private static final String APPLY_DESC = "(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V";
    private static final String GET_DATA_DESC = "(Lnet/minecraft/resources/ResourceLocation;)L" + SOUND_DATA + ";";
    private static final String GET_BUFFER_DESC = "()L" + SOUND_BUFFER + ";";
    private static final String OBJECT_OBJECT = "(Ljava/lang/Object;Ljava/lang/Object;)";

    private static volatile int patched;

    @Override
    public boolean checkActive(MixinEnvironment environment) {
        return true;
    }

    @Override
    public void preApply(ITargetClassContext context) {
    }

    @Override
    public void postApply(ITargetClassContext context) {
        ClassNode node = context.getClassNode();
        if (FeatureManager.isRuntimeDisabled(Feature.TACZ_COMPAT)) {
            return;
        }
        if (MANAGER.equals(node.name)) {
            patchManager(node);
        } else if (INSTANCE.equals(node.name)) {
            patchInstance(node);
        }
    }

    private static void patchManager(ClassNode node) {
        MethodNode prepare = find(node, "prepare", PREPARE_DESC);
        MethodNode apply = find(node, "apply", APPLY_DESC);
        MethodNode getData = find(node, "getData", GET_DATA_DESC);
        String problem = null;
        if (prepare == null || apply == null || getData == null) {
            problem = "its sound loader's methods were not found";
        } else if (!calls(prepare, "listMatchingResources") || !calls(prepare, "readAll") || !creates(prepare, SOUND_DATA)
                || !creates(prepare, "net/minecraft/client/sounds/JOrbisAudioStream")) {
            problem = "its sound loader no longer decodes the sound files as expected";
        } else if (!readsMapField(getData, node.name) || !calls(getData, "get")) {
            problem = "its sound loader no longer looks sounds up in its map";
        } else if (countFields(node, "Lnet/minecraft/resources/FileToIdConverter;") != 1) {
            problem = "its sound loader no longer lists sounds with one file converter";
        }
        if (problem != null) {
            FeatureManager.disableAtRuntime(Feature.TACZ_COMPAT, "TaCZ: " + problem);
            return;
        }
        InsnList prepareGuard = new InsnList();
        LabelNode original = new LabelNode();
        prepareGuard.add(new VarInsnNode(Opcodes.ALOAD, 0));
        prepareGuard.add(new VarInsnNode(Opcodes.ALOAD, 1));
        prepareGuard.add(new MethodInsnNode(Opcodes.INVOKESTATIC, COMPAT, "handlesPrepare", OBJECT_OBJECT + "Z", false));
        prepareGuard.add(new JumpInsnNode(Opcodes.IFEQ, original));
        prepareGuard.add(new VarInsnNode(Opcodes.ALOAD, 0));
        prepareGuard.add(new VarInsnNode(Opcodes.ALOAD, 1));
        prepareGuard.add(new MethodInsnNode(Opcodes.INVOKESTATIC, COMPAT, "prepare", OBJECT_OBJECT + "Ljava/util/Map;", false));
        prepareGuard.add(new InsnNode(Opcodes.ARETURN));
        prepareGuard.add(original);
        prepare.instructions.insert(prepareGuard);

        InsnList applyHook = new InsnList();
        applyHook.add(new VarInsnNode(Opcodes.ALOAD, 0));
        applyHook.add(new VarInsnNode(Opcodes.ALOAD, 1));
        applyHook.add(new MethodInsnNode(Opcodes.INVOKESTATIC, COMPAT, "applied", OBJECT_OBJECT + "V", false));
        apply.instructions.insert(applyHook);

        InsnList dataGuard = new InsnList();
        LabelNode lookup = new LabelNode();
        dataGuard.add(new VarInsnNode(Opcodes.ALOAD, 0));
        dataGuard.add(new VarInsnNode(Opcodes.ALOAD, 1));
        dataGuard.add(new MethodInsnNode(Opcodes.INVOKESTATIC, COMPAT, "handlesData", OBJECT_OBJECT + "Z", false));
        dataGuard.add(new JumpInsnNode(Opcodes.IFEQ, lookup));
        dataGuard.add(new VarInsnNode(Opcodes.ALOAD, 0));
        dataGuard.add(new VarInsnNode(Opcodes.ALOAD, 1));
        dataGuard.add(new MethodInsnNode(Opcodes.INVOKESTATIC, COMPAT, "data", OBJECT_OBJECT + "Ljava/lang/Object;", false));
        dataGuard.add(new TypeInsnNode(Opcodes.CHECKCAST, SOUND_DATA));
        dataGuard.add(new InsnNode(Opcodes.ARETURN));
        dataGuard.add(lookup);
        getData.instructions.insert(dataGuard);
        patched |= 1;
    }

    private static void patchInstance(ClassNode node) {
        MethodNode getBuffer = find(node, "getSoundBuffer", GET_BUFFER_DESC);
        if (getBuffer == null || !calls(getBuffer, "getSoundBuffers") || !creates(getBuffer, SOUND_BUFFER)
                || countFields(node, "Lnet/minecraft/resources/ResourceLocation;") < 1 || !hasField(node, "registryName") || !hasField(node, "mono")) {
            FeatureManager.disableAtRuntime(Feature.TACZ_COMPAT, "TaCZ: GunSoundInstance.getSoundBuffer no longer looks as expected");
            return;
        }
        InsnList guard = new InsnList();
        LabelNode original = new LabelNode();
        guard.add(new VarInsnNode(Opcodes.ALOAD, 0));
        guard.add(new MethodInsnNode(Opcodes.INVOKESTATIC, COMPAT, "handlesBuffer", "(Ljava/lang/Object;)Z", false));
        guard.add(new JumpInsnNode(Opcodes.IFEQ, original));
        guard.add(new VarInsnNode(Opcodes.ALOAD, 0));
        guard.add(new MethodInsnNode(Opcodes.INVOKESTATIC, COMPAT, "soundBuffer", "(Ljava/lang/Object;)L" + SOUND_BUFFER + ";", false));
        guard.add(new InsnNode(Opcodes.ARETURN));
        guard.add(original);
        getBuffer.instructions.insert(guard);
        patched |= 2;
    }

    private static MethodNode find(ClassNode node, String name, String desc) {
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(desc)) {
                return method;
            }
        }
        return null;
    }

    private static boolean calls(MethodNode method, String name) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call && call.name.equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean creates(MethodNode method, String type) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof TypeInsnNode create && create.getOpcode() == Opcodes.NEW && create.desc.equals(type)) {
                return true;
            }
        }
        return false;
    }

    private static boolean readsMapField(MethodNode method, String owner) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETFIELD && field.owner.equals(owner)
                    && field.desc.equals("Ljava/util/Map;")) {
                return true;
            }
        }
        return false;
    }

    private static int countFields(ClassNode node, String desc) {
        int count = 0;
        for (FieldNode field : node.fields) {
            if (field.desc.equals(desc) && (field.access & Opcodes.ACC_STATIC) == 0) {
                count++;
            }
        }
        return count;
    }

    private static boolean hasField(ClassNode node, String name) {
        for (FieldNode field : node.fields) {
            if (field.name.equals(name)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void export(MixinEnvironment env, String name, boolean force, ClassNode classNode) {
    }

    @Override
    public boolean argentumClassOnly(String internalName) {
        return !internalName.equals(MANAGER) && !internalName.equals(INSTANCE);
    }

    public static int patched() {
        return patched;
    }
}
