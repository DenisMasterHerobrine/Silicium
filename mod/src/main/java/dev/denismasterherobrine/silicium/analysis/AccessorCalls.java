package dev.denismasterherobrine.silicium.analysis;

import dev.denismasterherobrine.silicium.platform.LoadedMod;
import dev.denismasterherobrine.silicium.platform.Platform;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

// How a mod uses the field accessors its mixins generate. Must not reference game classes.
public final class AccessorCalls {
    public enum Kind {
        GETTER, SETTER
    }

    private AccessorCalls() {
    }

    public static Kind kind(ClassNode owner, MethodNode method) {
        List<AbstractInsnNode> real = new ArrayList<>();
        for (AbstractInsnNode insn : method.instructions) {
            if (insn.getOpcode() >= 0 && insn.getOpcode() != Opcodes.CHECKCAST) {
                real.add(insn);
            }
        }
        if (real.size() == 3 && real.get(0).getOpcode() == Opcodes.ALOAD && real.get(1).getOpcode() == Opcodes.GETFIELD
                && ((FieldInsnNode) real.get(1)).owner.equals(owner.name) && real.get(2).getOpcode() == Opcodes.ARETURN) {
            return Kind.GETTER;
        }
        if (real.size() == 4 && real.get(0).getOpcode() == Opcodes.ALOAD && real.get(1).getOpcode() == Opcodes.ALOAD
                && real.get(2).getOpcode() == Opcodes.PUTFIELD && ((FieldInsnNode) real.get(2)).owner.equals(owner.name)
                && real.get(3).getOpcode() == Opcodes.RETURN) {
            return Kind.SETTER;
        }
        return null;
    }

    // Null if the mod never calls the accessor, or only sets the field to null with it.
    public static String check(String mixin, MethodNode accessor, Kind kind) {
        LoadedMod mod = modOf(mixin);
        if (mod == null) {
            return "the jar of " + mixin + " was not found";
        }
        byte[] owner = mixin.getBytes(StandardCharsets.UTF_8);
        String declared = declaredName(accessor.name);
        byte[] name = declared.getBytes(StandardCharsets.UTF_8);
        String[] problem = {null};
        try {
            mod.visit((file, content) -> {
                if (problem[0] != null || !file.endsWith(".class")) {
                    return;
                }
                byte[] bytes = content.read();
                if (contains(bytes, owner) && contains(bytes, name)) {
                    ClassNode node = new ClassNode();
                    new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                    problem[0] = checkCaller(node, mixin, declared, kind);
                }
            });
        } catch (IOException | RuntimeException e) {
            return "could not read " + mod.fileName() + ": " + e;
        }
        return problem[0];
    }

    private static String checkCaller(ClassNode caller, String mixin, String accessor, Kind kind) {
        for (MethodNode method : caller.methods) {
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof MethodInsnNode call && call.owner.equals(mixin) && call.name.equals(accessor)) {
                    if (kind == Kind.GETTER || MixinIntrospector.previous(insn).getOpcode() != Opcodes.ACONST_NULL) {
                        return "used by " + caller.name.replace('/', '.') + "." + method.name;
                    }
                } else if (insn instanceof InvokeDynamicInsnNode indy) {
                    for (Object argument : indy.bsmArgs) {
                        if (argument instanceof Handle handle && handle.getOwner().equals(mixin) && handle.getName().equals(accessor)) {
                            return "used by " + caller.name.replace('/', '.') + "." + method.name;
                        }
                    }
                }
            }
        }
        return null;
    }

    // Mixin appends "_$md$<session>$<number>" when it has to rename an accessor.
    private static String declaredName(String name) {
        int suffix = name.indexOf("_$md$");
        return suffix > 0 ? name.substring(0, suffix) : name;
    }

    public static LoadedMod modOf(String className) {
        int slash = className.lastIndexOf('/');
        String pkg = slash > 0 ? className.substring(0, slash).replace('/', '.') : "";
        for (LoadedMod mod : Platform.mods()) {
            if (mod.packages().contains(pkg)) {
                return mod;
            }
        }
        return null;
    }

    public static boolean contains(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i + needle.length <= haystack.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }
}
