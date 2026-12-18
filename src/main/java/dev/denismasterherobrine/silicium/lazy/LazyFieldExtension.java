package dev.denismasterherobrine.silicium.lazy;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.util.ArrayDeque;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.ClassInfo;
import org.spongepowered.asm.mixin.transformer.ext.IExtension;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;
import org.spongepowered.asm.service.MixinService;

// Runs while classes are transformed: must not reference game classes.
public final class LazyFieldExtension implements IExtension {
    private static final Set<String> COLLECTIONS = Set.of(
            "java/util/HashMap", "java/util/LinkedHashMap", "java/util/IdentityHashMap", "java/util/TreeMap", "java/util/WeakHashMap",
            "java/util/HashSet", "java/util/LinkedHashSet", "java/util/TreeSet", "java/util/ArrayList", "java/util/LinkedList",
            "java/util/ArrayDeque", "java/util/concurrent/ConcurrentHashMap",
            "it/unimi/dsi/fastutil/objects/Object2ObjectOpenHashMap", "it/unimi/dsi/fastutil/objects/Object2IntOpenHashMap",
            "it/unimi/dsi/fastutil/objects/Reference2ObjectOpenHashMap", "it/unimi/dsi/fastutil/objects/ObjectOpenHashSet",
            "it/unimi/dsi/fastutil/objects/ReferenceOpenHashSet", "it/unimi/dsi/fastutil/objects/ObjectArrayList",
            "it/unimi/dsi/fastutil/ints/IntArrayList", "it/unimi/dsi/fastutil/ints/Int2ObjectOpenHashMap",
            "it/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap", "it/unimi/dsi/fastutil/longs/LongOpenHashSet");

    private static final Set<String> REWRITTEN = Collections.synchronizedSet(new TreeSet<>());

    @Override
    public boolean checkActive(MixinEnvironment environment) {
        return true;
    }

    @Override
    public void preApply(ITargetClassContext context) {
    }

    @Override
    public void postApply(ITargetClassContext context) {
        if (FeatureManager.isRuntimeDisabled(Feature.LAZY_MIXIN_FIELDS)) {
            return;
        }
        ClassNode node = context.getClassNode();
        if ((node.access & Opcodes.ACC_INTERFACE) != 0) {
            return;
        }
        try {
            ClassInfo info = context.getClassInfo();
            Set<String> nestmateFields = null;
            for (FieldNode field : List.copyOf(node.fields)) {
                if ((field.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) != Opcodes.ACC_PRIVATE || field.desc.length() < 3
                        || field.desc.charAt(0) != 'L') {
                    continue;
                }
                ClassInfo.Field member = info.findField(field);
                if (member != null && !member.isInjected()) {
                    continue;
                }
                String collection = lazyCandidate(node, field);
                if (collection == null) {
                    continue;
                }
                if (nestmateFields == null) {
                    nestmateFields = fieldsReferencedByMixinInnerClasses(info);
                }
                if (nestmateFields == null || nestmateFields.contains(field.name)) {
                    continue;
                }
                makeLazy(node, field, collection);
                REWRITTEN.add(node.name.replace('/', '.') + "." + field.name + " (" + collection.substring(collection.lastIndexOf('/') + 1) + ")");
            }
        } catch (RuntimeException e) {
            // Leave the class as Mixin produced it
        }
    }

    @Override
    public void export(MixinEnvironment env, String name, boolean force, ClassNode classNode) {
    }

    private static String lazyCandidate(ClassNode node, FieldNode field) {
        String collection = null;
        for (MethodNode method : node.methods) {
            boolean constructor = method.name.equals("<init>");
            int assignments = 0;
            for (AbstractInsnNode insn : method.instructions) {
                if (insn.getOpcode() != Opcodes.PUTFIELD || !isField(insn, node, field)) {
                    continue;
                }
                String created = freshCollection(insn);
                if (created == null || collection != null && !collection.equals(created)) {
                    return null;
                }
                collection = created;
                assignments++;
            }
            if (constructor && assignments == 0 && !delegatesToThis(node, method)) {
                return null;
            }
        }
        return collection;
    }

    private static String freshCollection(AbstractInsnNode putfield) {
        AbstractInsnNode init = previous(putfield);
        AbstractInsnNode dup = previous(init);
        AbstractInsnNode create = previous(dup);
        if (!(init instanceof MethodInsnNode call) || call.getOpcode() != Opcodes.INVOKESPECIAL || !call.name.equals("<init>")
                || !call.desc.equals("()V") || dup == null || dup.getOpcode() != Opcodes.DUP
                || !(create instanceof TypeInsnNode type) || type.getOpcode() != Opcodes.NEW || !type.desc.equals(call.owner)
                || !COLLECTIONS.contains(type.desc)) {
            return null;
        }
        return type.desc;
    }

    private static Set<String> fieldsReferencedByMixinInnerClasses(ClassInfo info) {
        Set<String> names = new HashSet<>();
        for (IMixinInfo mixin : info.getAppliedMixins()) {
            Set<String> inner = new HashSet<>();
            if (!collectInnerClasses(mixin, "getInnerClasses", inner) || !collectInnerClasses(mixin, "getSyntheticInnerClasses", inner)) {
                return null;
            }
            for (String innerClass : inner) {
                try {
                    ClassNode innerNode = MixinService.getService().getBytecodeProvider().getClassNode(innerClass.replace('/', '.'), false);
                    for (MethodNode method : innerNode.methods) {
                        for (AbstractInsnNode insn : method.instructions) {
                            if (insn instanceof FieldInsnNode access) {
                                names.add(access.name);
                            }
                        }
                    }
                } catch (Exception e) {
                    return null;
                }
            }
        }
        return names;
    }

    private static boolean collectInnerClasses(IMixinInfo mixin, String accessor, Set<String> out) {
        try {
            Method method = mixin.getClass().getDeclaredMethod(accessor);
            method.setAccessible(true);
            if (method.invoke(mixin) instanceof Collection<?> classes) {
                for (Object name : classes) {
                    out.add(String.valueOf(name));
                }
                return true;
            }
            return false;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    private static boolean delegatesToThis(ClassNode node, MethodNode constructor) {
        Deque<String> created = new ArrayDeque<>();
        for (AbstractInsnNode insn : constructor.instructions) {
            if (insn.getOpcode() == Opcodes.NEW) {
                created.push(((TypeInsnNode) insn).desc);
            } else if (insn instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKESPECIAL && call.name.equals("<init>")) {
                if (!created.isEmpty() && created.peek().equals(call.owner)) {
                    created.pop();
                } else {
                    return call.owner.equals(node.name);
                }
            }
        }
        return false;
    }

    private static void makeLazy(ClassNode node, FieldNode field, String collection) {
        String getter = "silicium$lazy$" + field.name;
        String getterDesc = "(L" + node.name + ";)" + field.desc;
        String creatorDesc = getterDesc;
        String creator = "silicium$create$" + field.name;
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn.getOpcode() == Opcodes.PUTFIELD && isField(insn, node, field)) {
                    AbstractInsnNode init = previous(insn);
                    AbstractInsnNode dup = previous(init);
                    AbstractInsnNode create = previous(dup);
                    method.instructions.remove(init);
                    method.instructions.remove(dup);
                    method.instructions.set(create, new InsnNode(Opcodes.ACONST_NULL));
                } else if (insn.getOpcode() == Opcodes.GETFIELD && isField(insn, node, field)) {
                    method.instructions.set(insn, new MethodInsnNode(Opcodes.INVOKESTATIC, node.name, getter, getterDesc, false));
                }
            }
        }
        field.access &= ~Opcodes.ACC_FINAL;

        MethodNode get = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC, getter, getterDesc, null, null);
        LabelNode slow = new LabelNode();
        get.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        get.instructions.add(new FieldInsnNode(Opcodes.GETFIELD, node.name, field.name, field.desc));
        get.instructions.add(new InsnNode(Opcodes.DUP));
        get.instructions.add(new JumpInsnNode(Opcodes.IFNULL, slow));
        get.instructions.add(new InsnNode(Opcodes.ARETURN));
        get.instructions.add(slow);
        get.instructions.add(new InsnNode(Opcodes.POP));
        get.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        get.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, node.name, creator, creatorDesc, false));
        get.instructions.add(new InsnNode(Opcodes.ARETURN));
        get.maxStack = 2;
        get.maxLocals = 1;
        node.methods.add(get);

        MethodNode make = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC | Opcodes.ACC_SYNCHRONIZED,
                creator, creatorDesc, null, null);
        LabelNode done = new LabelNode();
        make.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        make.instructions.add(new FieldInsnNode(Opcodes.GETFIELD, node.name, field.name, field.desc));
        make.instructions.add(new InsnNode(Opcodes.DUP));
        make.instructions.add(new JumpInsnNode(Opcodes.IFNONNULL, done));
        make.instructions.add(new InsnNode(Opcodes.POP));
        make.instructions.add(new TypeInsnNode(Opcodes.NEW, collection));
        make.instructions.add(new InsnNode(Opcodes.DUP));
        make.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, collection, "<init>", "()V", false));
        make.instructions.add(new InsnNode(Opcodes.DUP));
        make.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        make.instructions.add(new InsnNode(Opcodes.SWAP));
        make.instructions.add(new FieldInsnNode(Opcodes.PUTFIELD, node.name, field.name, field.desc));
        make.instructions.add(done);
        make.instructions.add(new InsnNode(Opcodes.ARETURN));
        make.maxStack = 4;
        make.maxLocals = 1;
        node.methods.add(make);
    }

    private static boolean isField(AbstractInsnNode insn, ClassNode node, FieldNode field) {
        return insn instanceof FieldInsnNode access && access.owner.equals(node.name) && access.name.equals(field.name)
                && access.desc.equals(field.desc);
    }

    private static AbstractInsnNode previous(AbstractInsnNode insn) {
        if (insn == null) {
            return null;
        }
        AbstractInsnNode previous = insn.getPrevious();
        while (previous != null && previous.getOpcode() < 0) {
            previous = previous.getPrevious();
        }
        return previous;
    }

    public static List<String> rewritten() {
        synchronized (REWRITTEN) {
            return new ArrayList<>(REWRITTEN);
        }
    }

    private static volatile boolean logged;

    public static void logOnce() {
        if (logged) {
            return;
        }
        logged = true;
        List<String> fields = rewritten();
        if (!fields.isEmpty()) {
            org.slf4j.LoggerFactory.getLogger("Silicium").info("[Silicium] Made {} collection fields added by mixins lazy: {}",
                    fields.size(), String.join(", ", fields));
        }
    }

}
