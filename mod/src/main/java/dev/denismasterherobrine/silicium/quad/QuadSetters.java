package dev.denismasterherobrine.silicium.quad;

import dev.denismasterherobrine.silicium.analysis.AccessorCalls;
import dev.denismasterherobrine.silicium.platform.LoadedMod;
import dev.denismasterherobrine.silicium.platform.Names;
import dev.denismasterherobrine.silicium.platform.Platform;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Whether the setters other mods add to BakedQuad are only used before Silicium shares the quad. Must not reference game classes.
public final class QuadSetters {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String BAKED_QUAD = Names.type("net/minecraft/client/renderer/block/model/BakedQuad");
    private static final String BUILDER = Names.type("net/minecraft/client/resources/model/SimpleBakedModel$Builder");
    // Their quads are new; the builder is where quads are shared, after all other mods' handlers.
    private static final Set<String> BUILDING = Set.of(Names.type("net/minecraft/client/renderer/block/model/FaceBakery"),
            Names.type("net/minecraft/client/renderer/block/model/BlockModel"), BUILDER);

    private static final List<Setter> SETTERS = Collections.synchronizedList(new ArrayList<>());

    record Setter(String mixin, String name, String desc, List<String> interfaces) {
    }

    private QuadSetters() {
    }

    static void add(Setter setter) {
        SETTERS.add(setter);
    }

    // Null if sharing is safe. Called once models are about to be loaded; reads the jars only if there are such setters.
    public static String verify() {
        List<Setter> setters;
        synchronized (SETTERS) {
            setters = List.copyOf(SETTERS);
            SETTERS.clear();
        }
        for (Setter setter : setters) {
            long start = System.nanoTime();
            String problem = check(setter);
            if (problem != null) {
                return problem;
            }
            LOGGER.debug("[Silicium] BakedQuad.{} of {} is only used while quads are built ({} ms)", setter.name(), setter.mixin(),
                    (System.nanoTime() - start) / 1_000_000);
        }
        return null;
    }

    private static String check(Setter setter) {
        LoadedMod owner = AccessorCalls.modOf(setter.mixin());
        if (owner == null) {
            return "the jar of " + setter.mixin() + " was not found";
        }
        byte[] name = setter.name().getBytes(StandardCharsets.UTF_8);
        String[] problem = {null};
        Set<String> owners;
        try {
            owners = owners(owner, setter);
        } catch (IOException | RuntimeException e) {
            return "could not read " + owner.fileName() + ": " + e;
        }
        for (LoadedMod mod : Platform.mods()) {
            if (mod != owner && Collections.disjoint(mod.required(), owner.ids())) {
                continue;
            }
            try {
                mod.visit((file, content) -> {
                    if (problem[0] != null || !file.endsWith(".class")) {
                        return;
                    }
                    byte[] bytes = content.read();
                    if (AccessorCalls.contains(bytes, name)) {
                        ClassNode node = new ClassNode();
                        new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                        problem[0] = checkCaller(node, setter, owners);
                    }
                });
            } catch (IOException | RuntimeException e) {
                return "could not read " + mod.fileName() + ": " + e;
            }
            if (problem[0] != null) {
                return problem[0];
            }
        }
        return null;
    }

    // Types a call of the setter can name: BakedQuad, the mixin, and the interfaces it adds with their parents.
    private static Set<String> owners(LoadedMod mod, Setter setter) throws IOException {
        Set<String> owners = new HashSet<>(Set.of(BAKED_QUAD, setter.mixin()));
        Deque<String> pending = new ArrayDeque<>(setter.interfaces());
        while (!pending.isEmpty()) {
            Set<String> files = new HashSet<>();
            while (!pending.isEmpty()) {
                String type = pending.poll();
                if (owners.add(type)) {
                    files.add(type + ".class");
                }
            }
            if (!files.isEmpty()) {
                mod.visit((file, content) -> {
                    if (files.contains(file)) {
                        pending.addAll(List.of(new ClassReader(content.read()).getInterfaces()));
                    }
                });
            }
        }
        return owners;
    }

    static String checkCaller(ClassNode caller, Setter setter, Set<String> owners) {
        if (caller.name.equals(setter.mixin())) {
            return null; // Calls inside of BakedQuad are checked in the final class
        }
        for (MethodNode method : caller.methods) {
            Frame<SourceValue>[] frames = null;
            for (int i = 0; i < method.instructions.size(); i++) {
                AbstractInsnNode insn = method.instructions.get(i);
                if (insn instanceof InvokeDynamicInsnNode indy) {
                    for (Object argument : indy.bsmArgs) {
                        if (argument instanceof Handle handle && handle.getName().equals(setter.name()) && owners.contains(handle.getOwner())) {
                            return describe(caller, method, setter);
                        }
                    }
                }
                if (!(insn instanceof MethodInsnNode call) || !call.name.equals(setter.name()) || !call.desc.equals(setter.desc())
                        || !owners.contains(call.owner)) {
                    continue;
                }
                if (runsBeforeSharing(caller, method)) {
                    continue;
                }
                if (frames == null) {
                    try {
                        frames = new Analyzer<>(new OriginInterpreter()).analyze(caller.name, method);
                    } catch (AnalyzerException e) {
                        return describe(caller, method, setter);
                    }
                }
                Frame<SourceValue> frame = frames[i];
                if (frame != null && !isNewQuad(frame.getStack(frame.getStackSize() - 1 - Type.getArgumentTypes(call.desc).length))) {
                    return describe(caller, method, setter);
                }
            }
        }
        return null;
    }

    private static String describe(ClassNode caller, MethodNode method, Setter setter) {
        return caller.name.replace('/', '.') + "." + method.name + " calls BakedQuad." + setter.name() + " on finished quads, so identical quads cannot be shared";
    }

    private static boolean isNewQuad(SourceValue value) {
        return !value.insns.isEmpty() && value.insns.stream()
                .allMatch(insn -> insn.getOpcode() == Opcodes.NEW && ((TypeInsnNode) insn).desc.equals(BAKED_QUAD));
    }

    // A handler of a mixin into the code that makes quads and builds models from them.
    private static boolean runsBeforeSharing(ClassNode caller, MethodNode method) {
        List<String> targets = mixinTargets(caller);
        if (targets.isEmpty() || !BUILDING.containsAll(targets)) {
            return false;
        }
        return !targets.contains(BUILDER) || injectsBeforeAdding(method);
    }

    private static boolean injectsBeforeAdding(MethodNode method) {
        boolean found = false;
        for (AnnotationNode annotation : all(method.visibleAnnotations, method.invisibleAnnotations)) {
            for (Object at : list(value(annotation, "at"))) {
                if (at instanceof AnnotationNode point) {
                    if (!Set.of("HEAD", "INVOKE").contains(String.valueOf(value(point, "value"))) || value(point, "shift") != null) {
                        return false;
                    }
                    found = true;
                }
            }
        }
        return found;
    }

    private static List<String> mixinTargets(ClassNode node) {
        List<String> targets = new ArrayList<>();
        for (AnnotationNode annotation : all(node.visibleAnnotations, node.invisibleAnnotations)) {
            if (annotation.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")) {
                for (Object type : list(value(annotation, "value"))) {
                    targets.add(((Type) type).getInternalName());
                }
                for (Object type : list(value(annotation, "targets"))) {
                    targets.add(String.valueOf(type).replace('.', '/'));
                }
            }
        }
        return targets;
    }

    private static List<AnnotationNode> all(List<AnnotationNode> visible, List<AnnotationNode> invisible) {
        List<AnnotationNode> all = new ArrayList<>();
        if (visible != null) {
            all.addAll(visible);
        }
        if (invisible != null) {
            all.addAll(invisible);
        }
        return all;
    }

    private static Object value(AnnotationNode annotation, String name) {
        for (int i = 0; annotation.values != null && i + 1 < annotation.values.size(); i += 2) {
            if (name.equals(annotation.values.get(i))) {
                return annotation.values.get(i + 1);
            }
        }
        return null;
    }

    private static List<?> list(Object value) {
        return value == null ? List.of() : value instanceof List<?> many ? many : List.of(value);
    }

    // Follows values through copies and casts back to the instruction that made them.
    private static final class OriginInterpreter extends SourceInterpreter {
        private static final AbstractInsnNode PARAMETER = new InsnNode(Opcodes.NOP);

        OriginInterpreter() {
            super(Opcodes.ASM9);
        }

        // Without an origin of its own, a parameter would vanish where a branch merges it with a new quad.
        @Override
        public SourceValue newParameterValue(boolean isInstanceMethod, int local, Type type) {
            return new SourceValue(type.getSize(), PARAMETER);
        }

        @Override
        public SourceValue copyOperation(AbstractInsnNode insn, SourceValue value) {
            return value;
        }

        @Override
        public SourceValue unaryOperation(AbstractInsnNode insn, SourceValue value) {
            return insn.getOpcode() == Opcodes.CHECKCAST ? value : super.unaryOperation(insn, value);
        }
    }
}
