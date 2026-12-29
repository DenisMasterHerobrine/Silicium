package dev.denismasterherobrine.silicium.analysis;

import dev.denismasterherobrine.silicium.platform.Names;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;

public final class OwoWrapperMixins {
    public static final String FORWARDS_ONLY = "forwards-lookups-only";
    private static final Set<String> MAP_TYPES = Set.of(Names.type("net/minecraft/core/component/DataComponentMap"),
            Names.type("net/minecraft/core/component/PatchedDataComponentMap"), CompatProbes.OWO_DERIVED_MAP);
    private static final Set<String> READS = Set.of("get", "getOrDefault", "has", "keySet", "size", "isEmpty", "asPatch", "iterator",
            "stream", "spliterator", "forEach", "getTyped", "typed", "copy", "toString", "hashCode", "equals");
    private static final Set<String> MEMBER_ANNOTATIONS = Set.of("Lorg/spongepowered/asm/mixin/gen/Accessor;",
            "Lorg/spongepowered/asm/mixin/gen/Invoker;");
    private static final String SHADOW = "Lorg/spongepowered/asm/mixin/Shadow;";
    private static final String CALLBACK_RETURNABLE = "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable";

    private OwoWrapperMixins() {
    }

    static String classify(byte[] bytes) {
        try {
            ClassNode node = new ClassNode();
            new ClassReader(bytes).accept(node, ClassReader.SKIP_FRAMES);
            Set<String> own = new HashSet<>();
            for (FieldNode field : node.fields) {
                if (!annotated(field.visibleAnnotations, Set.of(SHADOW)) && !annotated(field.invisibleAnnotations, Set.of(SHADOW))) {
                    own.add(field.name);
                }
            }
            for (MethodNode method : node.methods) {
                if (annotated(method.visibleAnnotations, MEMBER_ANNOTATIONS) || annotated(method.invisibleAnnotations, MEMBER_ANNOTATIONS)
                        || !onlyReads(node.name, own, method) || !returnsLookups(node.name, method)) {
                    return "";
                }
            }
            return FORWARDS_ONLY;
        } catch (RuntimeException | AnalyzerException e) {
            return "";
        }
    }

    private static boolean onlyReads(String className, Set<String> own, MethodNode method) {
        for (AbstractInsnNode insn : method.instructions) {
            int op = insn.getOpcode();
            if ((op == Opcodes.PUTFIELD || op == Opcodes.PUTSTATIC) && insn instanceof FieldInsnNode write
                    && !(write.owner.equals(className) && own.contains(write.name))) {
                return false;
            }
            if (insn instanceof MethodInsnNode call) {
                if (MAP_TYPES.contains(call.owner) && !READS.contains(call.name) && !call.name.equals("<init>")) {
                    return false;
                }
                if (call.owner.equals(CALLBACK_RETURNABLE) && call.name.startsWith("setReturnValue")) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean returnsLookups(String className, MethodNode method) throws AnalyzerException {
        if (Type.getReturnType(method.desc) == Type.VOID_TYPE || method.instructions.size() == 0) {
            return true;
        }
        Frame<SourceValue>[] frames = new Analyzer<>(new SourceInterpreter()).analyze(className, method);
        AbstractInsnNode[] insns = method.instructions.toArray();
        for (int i = 0; i < insns.length; i++) {
            int op = insns[i].getOpcode();
            if (op < Opcodes.IRETURN || op > Opcodes.ARETURN || frames[i] == null) {
                continue;
            }
            if (!fromLookups(method, frames, frames[i].getStack(frames[i].getStackSize() - 1), 0)) {
                return false;
            }
        }
        return true;
    }

    private static boolean fromLookups(MethodNode method, Frame<SourceValue>[] frames, SourceValue value, int depth) {
        for (AbstractInsnNode source : value.insns) {
            if (source.getOpcode() == Opcodes.CHECKCAST && depth < 4) {
                Frame<SourceValue> frame = frames[method.instructions.indexOf(source)];
                if (frame == null || !fromLookups(method, frames, frame.getStack(frame.getStackSize() - 1), depth + 1)) {
                    return false;
                }
            } else if (!(source instanceof MethodInsnNode call) || !MAP_TYPES.contains(call.owner) || !call.name.equals(method.name)) {
                return false;
            }
        }
        return true;
    }

    private static boolean annotated(List<AnnotationNode> annotations, Set<String> descriptors) {
        if (annotations != null) {
            for (AnnotationNode annotation : annotations) {
                if (descriptors.contains(annotation.desc)) {
                    return true;
                }
            }
        }
        return false;
    }
}
