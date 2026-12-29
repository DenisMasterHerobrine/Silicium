package dev.denismasterherobrine.silicium.quad;

import java.util.stream.Collectors;
import java.util.stream.Stream;
import dev.denismasterherobrine.silicium.platform.Names;
import dev.denismasterherobrine.silicium.analysis.MixinIntrospector;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.SiliciumBootstrap;
import dev.denismasterherobrine.silicium.core.SiliciumExtension;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

// Runs while classes are transformed: must not reference game classes.
public final class QuadStateCheckExtension implements SiliciumExtension {
    private static final String BAKED_QUAD = Names.type("net/minecraft/client/renderer/block/model/BakedQuad");
    // hasAmbientOcclusion is NeoForge's and Forge's, lightEmission came with 1.21.2.
    private static final Set<String> VANILLA_FIELDS = Stream.of("vertices", "tintIndex", "direction", "sprite", "shade", "lightEmission", "hasAmbientOcclusion")
            .map(name -> Names.field("net/minecraft/client/renderer/block/model/BakedQuad", name)).collect(Collectors.toUnmodifiableSet());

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
        if (!node.name.equals(BAKED_QUAD)) {
            return;
        }
        try {
            Map<String, FieldNode> compared = new LinkedHashMap<>();
            List<QuadSetters.Setter> setters = new ArrayList<>();
            String problem = findExternallyWrittenField(node, compared, setters);
            if (problem == null && !compared.isEmpty() && SiliciumBootstrap.mixinsApplied(Feature.BAKED_QUAD_DEDUP)) {
                problem = compareFields(node, compared.values()) ? null : "the comparison of other mods' BakedQuad fields could not be installed";
                setters.forEach(QuadSetters::add);
            }
            if (problem != null) {
                FeatureManager.disableAtRuntime(Feature.BAKED_QUAD_DEDUP, problem);
            }
        } catch (RuntimeException e) {
            FeatureManager.disableAtRuntime(Feature.BAKED_QUAD_DEDUP, "could not verify BakedQuad: " + e);
        }
    }

    @Override
    public void export(MixinEnvironment env, String name, boolean force, ClassNode classNode) {
    }

    @Override
    public boolean argentumClassOnly(String internalName) {
        return !internalName.equals(BAKED_QUAD);
    }

    // `compared`: fields set from outside through `setters`; QuadSetters checks later who calls those.
    static String findExternallyWrittenField(ClassNode node, Map<String, FieldNode> compared, List<QuadSetters.Setter> setters) {
        Set<String> added = new HashSet<>();
        for (FieldNode field : node.fields) {
            if ((field.access & Opcodes.ACC_STATIC) == 0 && !VANILLA_FIELDS.contains(field.name)
                    && !field.name.startsWith("silicium$")) {
                added.add(field.name);
            }
        }
        if (added.isEmpty()) {
            return null;
        }

        Map<String, MethodNode> methods = new HashMap<>();
        for (MethodNode method : node.methods) {
            methods.put(method.name + method.desc, method);
        }
        Set<String> construction = new HashSet<>();
        Deque<MethodNode> queue = new ArrayDeque<>();
        for (MethodNode method : node.methods) {
            if (method.name.equals("<init>")) {
                construction.add(method.name + method.desc);
                queue.add(method);
            }
        }
        while (!queue.isEmpty()) {
            for (AbstractInsnNode insn : queue.poll().instructions) {
                if (insn instanceof MethodInsnNode call && call.owner.equals(node.name)) {
                    MethodNode target = methods.get(call.name + call.desc);
                    if (target != null && (target.access & Opcodes.ACC_PRIVATE) != 0 && construction.add(call.name + call.desc)) {
                        queue.add(target);
                    }
                }
            }
        }

        for (MethodNode method : node.methods) {
            if (construction.contains(method.name + method.desc)) {
                continue;
            }
            for (AbstractInsnNode insn : method.instructions) {
                if (insn.getOpcode() == Opcodes.PUTFIELD && insn instanceof FieldInsnNode field
                        && field.owner.equals(node.name) && added.contains(field.name)
                        && !isLazyInitialization(node, method, field) && !isCacheReset(field)) {
                    String mixin = MixinIntrospector.mergedBy(method);
                    if (mixin != null && (method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) == 0 && !calledInside(node, method)) {
                        node.fields.stream().filter(candidate -> candidate.name.equals(field.name)).forEach(candidate -> compared.put(candidate.name, candidate));
                        QuadSetters.Setter setter = new QuadSetters.Setter(mixin.replace('.', '/'), method.name, method.desc, List.copyOf(node.interfaces));
                        if (!setters.contains(setter)) {
                            setters.add(setter);
                        }
                        continue;
                    }
                    return "BakedQuad." + field.name + " is modified after construction by "
                            + (mixin != null ? mixin : "BakedQuad." + method.name) + ", so identical quads cannot be shared";
                }
            }
        }
        return null;
    }

    private static boolean calledInside(ClassNode node, MethodNode method) {
        for (MethodNode caller : node.methods) {
            for (AbstractInsnNode insn : caller.instructions) {
                if (caller != method && insn instanceof MethodInsnNode call && call.name.equals(method.name) && call.desc.equals(method.desc)) {
                    return true;
                }
            }
        }
        return false;
    }

    // Writes the bodies of QuadState's methods, which BakedQuadStateMixin added.
    private static boolean compareFields(ClassNode node, Collection<FieldNode> fields) {
        MethodNode same = null;
        MethodNode hash = null;
        for (MethodNode method : node.methods) {
            if (method.name.equals("silicium$sameState")) {
                same = method;
            } else if (method.name.equals("silicium$stateHash")) {
                hash = method;
            }
        }
        if (same == null || hash == null) {
            return false;
        }
        InsnList equal = new InsnList();
        InsnList code = new InsnList();
        code.add(new InsnNode(Opcodes.ICONST_0));
        for (FieldNode field : fields) {
            LabelNode next = new LabelNode();
            for (int instance = 0; instance < 2; instance++) {
                equal.add(new VarInsnNode(Opcodes.ALOAD, instance));
                equal.add(new FieldInsnNode(Opcodes.GETFIELD, node.name, field.name, field.desc));
                addBits(equal, field.desc);
            }
            boolean string = field.desc.equals("Ljava/lang/String;");
            if (string) {
                equal.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/util/Objects", "equals", "(Ljava/lang/Object;Ljava/lang/Object;)Z", false));
                equal.add(new JumpInsnNode(Opcodes.IFNE, next));
            } else if (isLong(field.desc)) {
                equal.add(new InsnNode(Opcodes.LCMP));
                equal.add(new JumpInsnNode(Opcodes.IFEQ, next));
            } else {
                equal.add(new JumpInsnNode(field.desc.length() > 1 ? Opcodes.IF_ACMPEQ : Opcodes.IF_ICMPEQ, next));
            }
            equal.add(new InsnNode(Opcodes.ICONST_0));
            equal.add(new InsnNode(Opcodes.IRETURN));
            equal.add(next);

            code.add(new IntInsnNode(Opcodes.BIPUSH, 31));
            code.add(new InsnNode(Opcodes.IMUL));
            code.add(new VarInsnNode(Opcodes.ALOAD, 0));
            code.add(new FieldInsnNode(Opcodes.GETFIELD, node.name, field.name, field.desc));
            addBits(code, field.desc);
            if (string) {
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/util/Objects", "hashCode", "(Ljava/lang/Object;)I", false));
            } else if (isLong(field.desc)) {
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Long", "hashCode", "(J)I", false));
            } else if (field.desc.length() > 1) {
                code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/System", "identityHashCode", "(Ljava/lang/Object;)I", false));
            }
            code.add(new InsnNode(Opcodes.IADD));
        }
        equal.add(new InsnNode(Opcodes.ICONST_1));
        equal.add(new InsnNode(Opcodes.IRETURN));
        code.add(new InsnNode(Opcodes.IRETURN));
        replaceBody(same, equal, 2);
        replaceBody(hash, code, 1);
        return true;
    }

    private static boolean isLong(String desc) {
        return desc.equals("J") || desc.equals("D");
    }

    private static void addBits(InsnList code, String desc) {
        if (desc.equals("F")) {
            code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Float", "floatToIntBits", "(F)I", false));
        } else if (desc.equals("D")) {
            code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Double", "doubleToLongBits", "(D)J", false));
        }
    }

    private static void replaceBody(MethodNode method, InsnList code, int locals) {
        method.instructions.clear();
        method.instructions.add(code);
        method.tryCatchBlocks.clear();
        method.localVariables = null;
        method.maxStack = 5;
        method.maxLocals = locals;
    }

    // `if (field is not computed yet) field = compute();`, also with the field in a local variable or masked.
    private static boolean isLazyInitialization(ClassNode node, MethodNode method, FieldInsnNode write) {
        if (!method.desc.startsWith("()") || (method.access & Opcodes.ACC_STATIC) != 0) {
            return false;
        }
        Frame<SourceValue>[] frames;
        try {
            frames = new Analyzer<>(new DerivedInterpreter()).analyze(node.name, method);
        } catch (AnalyzerException e) {
            return false;
        }
        int end = method.instructions.indexOf(write);
        // A new value made from the old one (a counter) is not a cache.
        if (frames[end] == null || readsField(frames[end].getStack(frames[end].getStackSize() - 1), write)) {
            return false;
        }
        for (int i = 0; i < end; i++) {
            int op = method.instructions.get(i).getOpcode();
            Frame<SourceValue> frame = frames[i];
            if (frame == null || !isConditionalJump(op)) {
                continue;
            }
            int size = frame.getStackSize();
            if (readsField(frame.getStack(size - 1), write)
                    || op >= Opcodes.IF_ICMPEQ && op <= Opcodes.IF_ACMPNE && readsField(frame.getStack(size - 2), write)) {
                return true;
            }
        }
        return false;
    }

    private static boolean readsField(SourceValue value, FieldInsnNode write) {
        return value.insns.stream().anyMatch(insn -> insn.getOpcode() == Opcodes.GETFIELD && insn instanceof FieldInsnNode read
                && read.owner.equals(write.owner) && read.name.equals(write.name));
    }

    private static boolean isCacheReset(FieldInsnNode write) {
        AbstractInsnNode value = write.getPrevious();
        while (value != null && value.getOpcode() < 0) {
            value = value.getPrevious();
        }
        return value != null && value.getOpcode() == Opcodes.ACONST_NULL;
    }

    private static boolean isConditionalJump(int op) {
        return op >= Opcodes.IFEQ && op <= Opcodes.IF_ACMPNE || op == Opcodes.IFNULL || op == Opcodes.IFNONNULL;
    }

    // Keeps where a value came from through copies, casts and arithmetic.
    private static final class DerivedInterpreter extends SourceInterpreter {
        DerivedInterpreter() {
            super(Opcodes.ASM9);
        }

        @Override
        public SourceValue copyOperation(AbstractInsnNode insn, SourceValue value) {
            return value;
        }

        @Override
        public SourceValue unaryOperation(AbstractInsnNode insn, SourceValue value) {
            int op = insn.getOpcode();
            SourceValue result = super.unaryOperation(insn, value);
            return op >= Opcodes.INEG && op <= Opcodes.I2S || op == Opcodes.CHECKCAST ? new SourceValue(result.size, value.insns) : result;
        }

        @Override
        public SourceValue binaryOperation(AbstractInsnNode insn, SourceValue value1, SourceValue value2) {
            int op = insn.getOpcode();
            SourceValue result = super.binaryOperation(insn, value1, value2);
            if (op >= Opcodes.IALOAD && op <= Opcodes.SALOAD) {
                return result;
            }
            Set<AbstractInsnNode> insns = new HashSet<>(value1.insns);
            insns.addAll(value2.insns);
            return new SourceValue(result.size, insns);
        }
    }
}
