package dev.denismasterherobrine.silicium.model;

import dev.denismasterherobrine.silicium.platform.LoadedMod;
import dev.denismasterherobrine.silicium.analysis.AccessorCalls;
import dev.denismasterherobrine.silicium.analysis.MapLookups;
import dev.denismasterherobrine.silicium.analysis.MixinIntrospector;
import dev.denismasterherobrine.silicium.analysis.ValueUseCheck;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class BakeryMapUse {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String MODEL_BAKERY = "net/minecraft/client/resources/model/ModelBakery";

    public record Accessor(String mixin, String name, String desc, String field) {
    }

    public record Result(Map<String, Set<String>> blocking, Map<String, Set<String>> lookupOnly, List<Accessor> accessors) {
    }

    private BakeryMapUse() {
    }

    static boolean answersAnywhere(String field) {
        return field.equals("topLevelModels") || field.equals("modelResources");
    }

    static boolean takesPuts(String field) {
        return !field.equals("modelResources");
    }

    // Runs while ModelBakery is transformed: ASM only.
    // `callers`: methods whose lookups Silicium answers for the maps that are not answered everywhere.
    public static Result classify(ClassNode bakery, Set<String> fields, Set<String> callers, Set<String> innerClassFields) {
        Map<String, Set<String>> blocking = new HashMap<>();
        Map<String, Set<String>> lookupOnly = new HashMap<>();
        List<Accessor> accessors = new ArrayList<>();
        for (String field : fields) {
            if (innerClassFields == null || innerClassFields.contains(field)) {
                blocking.computeIfAbsent(field, k -> new TreeSet<>()).add(innerClassFields == null ? "unreadable inner classes" : "their inner classes");
            }
        }
        for (MethodNode method : bakery.methods) {
            String mixin = MixinIntrospector.mergedBy(method);
            if (mixin == null || MixinIntrospector.isOwn(mixin)) {
                continue;
            }
            String accessed = accessorField(method, fields);
            if (accessed != null) {
                if (answersAnywhere(accessed)) {
                    accessors.add(new Accessor(mixin.replace('.', '/'), method.name, method.desc, accessed));
                } else {
                    blocking.computeIfAbsent(accessed, k -> new TreeSet<>()).add(mixin);
                }
                continue;
            }
            for (AbstractInsnNode insn : method.instructions) {
                if (!(insn instanceof FieldInsnNode field) || !field.owner.equals(MODEL_BAKERY) || !fields.contains(field.name)) {
                    continue;
                }
                boolean harmless = insn.getOpcode() == Opcodes.GETFIELD
                        && (answersAnywhere(field.name) || onlyCalledFrom(bakery, method, callers))
                        && ValueUseCheck.check(bakery, List.of(method),
                                MapLookups.fieldReads(MODEL_BAKERY, Set.of(field.name), takesPuts(field.name))) == null;
                (harmless ? lookupOnly : blocking).computeIfAbsent(field.name, k -> new TreeSet<>()).add(mixin);
            }
        }
        blocking.forEach((field, mixins) -> {
            Set<String> lookups = lookupOnly.get(field);
            if (lookups != null) {
                lookups.removeAll(mixins);
            }
        });
        return new Result(blocking, lookupOnly, accessors);
    }

    public static String checkAccessorCallers(Accessor accessor) {
        LoadedMod owner = AccessorCalls.modOf(accessor.mixin());
        if (owner == null) {
            return "the jar of " + accessor.mixin() + " was not found";
        }
        byte[] ownerName = accessor.mixin().getBytes(StandardCharsets.UTF_8);
        byte[] methodName = accessor.name().getBytes(StandardCharsets.UTF_8);
        ValueUseCheck.Policy policy = MapLookups.callResults(accessor.mixin(), accessor.name(), accessor.desc(), takesPuts(accessor.field()));
        int[] callers = {0};
        String[] problem = {null};
        try {
            owner.visit((name, content) -> {
                if (problem[0] != null || !name.endsWith(".class")) {
                    return;
                }
                byte[] bytes = content.read();
                if (!AccessorCalls.contains(bytes, ownerName) || !AccessorCalls.contains(bytes, methodName)) {
                    return;
                }
                ClassNode node = new ClassNode();
                new ClassReader(bytes).accept(node, 0);
                if (!node.name.equals(accessor.mixin())) {
                    callers[0]++;
                    problem[0] = ValueUseCheck.check(node, node.methods, policy);
                }
            });
            if (problem[0] != null) {
                return problem[0];
            }
        } catch (IOException | RuntimeException e) {
            return "could not read " + owner.fileName() + ": " + e;
        }
        LOGGER.debug("[Silicium] {}.{} is only used for lookups ({} calling classes)", accessor.mixin(), accessor.name(), callers[0]);
        return null;
    }

    private static boolean onlyCalledFrom(ClassNode owner, MethodNode method, Set<String> allowed) {
        boolean called = false;
        for (MethodNode caller : owner.methods) {
            for (AbstractInsnNode insn : caller.instructions) {
                boolean calls = insn instanceof MethodInsnNode call && call.owner.equals(owner.name)
                        && call.name.equals(method.name) && call.desc.equals(method.desc)
                        || insn instanceof InvokeDynamicInsnNode indy && indy.bsmArgs.length >= 2 && indy.bsmArgs[1] instanceof Handle handle
                        && handle.getOwner().equals(owner.name) && handle.getName().equals(method.name) && handle.getDesc().equals(method.desc);
                if (calls) {
                    if (allowed.stream().noneMatch(name -> isOrWraps(caller.name, name))) {
                        return false;
                    }
                    called = true;
                }
            }
        }
        return called;
    }

    private static boolean isOrWraps(String method, String target) {
        return method.equals(target) || method.startsWith(target + "$") || method.contains("$" + target + "$");
    }

    private static String accessorField(MethodNode method, Set<String> fields) {
        List<AbstractInsnNode> real = new ArrayList<>();
        for (AbstractInsnNode insn : method.instructions) {
            if (insn.getOpcode() >= 0) {
                real.add(insn);
            }
        }
        if (real.size() == 3 && real.get(0).getOpcode() == Opcodes.ALOAD && real.get(1) instanceof FieldInsnNode field
                && field.getOpcode() == Opcodes.GETFIELD && field.owner.equals(MODEL_BAKERY) && fields.contains(field.name)
                && real.get(2).getOpcode() == Opcodes.ARETURN) {
            return field.name;
        }
        return null;
    }
}
