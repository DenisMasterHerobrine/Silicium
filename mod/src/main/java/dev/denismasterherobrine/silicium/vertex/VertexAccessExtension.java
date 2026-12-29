package dev.denismasterherobrine.silicium.vertex;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.SiliciumBootstrap;
import dev.denismasterherobrine.silicium.core.SiliciumExtension;
import dev.denismasterherobrine.silicium.platform.Names;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

// Runs while classes are transformed: must not reference game classes.
public final class VertexAccessExtension implements SiliciumExtension {
    private static final String OWNER = Names.type("net/minecraft/client/renderer/block/model/BakedQuad");
    private static final String FIELD = Names.field("net/minecraft/client/renderer/block/model/BakedQuad", "vertices");
    private static final String FIELD_DESC = "[I";
    private static final String HELPER_OWNER = "dev/denismasterherobrine/silicium/vertex/QuadVertices";
    private static final String HELPER_DESC = "(L" + OWNER + ";)[I";
    private static final String DUCK = "dev/denismasterherobrine/silicium/vertex/CompressedQuad";

    private static final Set<String> FOREIGN = Collections.synchronizedSet(new TreeSet<>());
    private static volatile int quadReads = -1;
    private static volatile String problem;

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
        try {
            if (node.name.equals(OWNER)) {
                if (!node.interfaces.contains(DUCK)) {
                    problem = "Silicium's BakedQuad mixin was not applied";
                    quadReads = 0;
                    return;
                }
                int reads = rewrite(node, true);
                if (reads == 0) {
                    problem = "no reads of BakedQuad.vertices were found";
                }
                quadReads = reads;
            } else if (SiliciumBootstrap.mixinsApplied(Feature.QUAD_COMPRESSION) && rewrite(node, false) > 0) {
                FOREIGN.add(node.name.replace('/', '.'));
            }
        } catch (RuntimeException e) {
            problem = "rewriting " + node.name + " failed: " + e;
        }
    }

    @Override
    public void export(MixinEnvironment env, String name, boolean force, ClassNode classNode) {
    }

    @Override
    public boolean argentumClassOnly(String internalName) {
        return !internalName.equals(OWNER) && problem == null;
    }

    private static int rewrite(ClassNode node, boolean quadClass) {
        int rewritten = 0;
        for (MethodNode method : node.methods) {
            if (quadClass && (method.name.equals("<init>") || method.name.contains("silicium$"))) {
                continue;
            }
            List<AbstractInsnNode> reads = null;
            for (AbstractInsnNode insn : method.instructions) {
                if (insn.getOpcode() == Opcodes.GETFIELD && insn instanceof FieldInsnNode field
                        && field.owner.equals(OWNER) && field.name.equals(FIELD) && field.desc.equals(FIELD_DESC)) {
                    if (reads == null) {
                        reads = new ArrayList<>();
                    }
                    reads.add(insn);
                }
            }
            if (reads != null) {
                for (AbstractInsnNode read : reads) {
                    method.instructions.set(read, new MethodInsnNode(Opcodes.INVOKESTATIC, HELPER_OWNER, "vertices", HELPER_DESC, false));
                }
                rewritten += reads.size();
            }
        }
        return rewritten;
    }

    public static String problem() {
        if (quadReads < 0) {
            return "BakedQuad was not transformed by Silicium's Mixin extension";
        }
        return problem;
    }

    public static int quadReads() {
        return quadReads;
    }

    public static Set<String> foreignClasses() {
        synchronized (FOREIGN) {
            return Set.copyOf(FOREIGN);
        }
    }
}
