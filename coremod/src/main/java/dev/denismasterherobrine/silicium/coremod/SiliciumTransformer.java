package dev.denismasterherobrine.silicium.coremod;

import cpw.mods.modlauncher.api.ITransformer;
import cpw.mods.modlauncher.api.ITransformerVotingContext;
import cpw.mods.modlauncher.api.TargetType;
import cpw.mods.modlauncher.api.TransformerVoteResult;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

final class SiliciumTransformer implements ITransformer<ClassNode> {
    record Redirect(int flag, String owner, String name, String desc, String helper, String helperName) {
        String helperDesc() {
            return "(L" + this.owner + ";)" + this.desc;
        }
    }

    static final Redirect PIXELS = new Redirect(ClassIndex.PIXELS_GET, ClassIndex.NATIVE_IMAGE, "pixels", "J",
            "dev/denismasterherobrine/silicium/texture/ImageEviction", "pixels");
    static final Redirect VERTICES = new Redirect(ClassIndex.VERTICES_GET, ClassIndex.BAKED_QUAD, "vertices", "[I",
            "dev/denismasterherobrine/silicium/vertex/QuadVertices", "vertices");

    private final Map<String, Integer> classes;

    SiliciumTransformer(Map<String, Integer> classes) {
        this.classes = Map.copyOf(classes);
    }

    @Override
    public ClassNode transform(ClassNode node, ITransformerVotingContext context) {
        Integer flags = this.classes.get(node.name);
        if (flags == null) {
            return node;
        }
        try {
            int fields = 0;
            for (Redirect redirect : new Redirect[]{PIXELS, VERTICES}) {
                if ((flags & redirect.flag()) != 0) {
                    fields += rewrite(node, redirect);
                }
            }
            if (fields > 0) {
                CoremodState.transformed(node.name);
            }
            if ((flags & ClassIndex.LAMBDAS) != 0) {
                CoremodState.lambdasRewritten(LambdaRewrite.rewrite(node));
            }
        } catch (RuntimeException e) {
            SiliciumCoreMod.LOGGER.warn("[Silicium] Transforming {} failed: {}", node.name, e.toString());
        }
        return node;
    }

    static int rewrite(ClassNode node, Redirect redirect) {
        int count = 0;
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; ) {
                AbstractInsnNode next = insn.getNext();
                if (insn.getOpcode() == Opcodes.GETFIELD && insn instanceof FieldInsnNode field && field.owner.equals(redirect.owner())
                        && field.name.equals(redirect.name()) && field.desc.equals(redirect.desc())) {
                    method.instructions.set(insn, new MethodInsnNode(Opcodes.INVOKESTATIC, redirect.helper(), redirect.helperName(),
                            redirect.helperDesc(), false));
                    count++;
                }
                insn = next;
            }
        }
        return count;
    }

    @Override
    public TransformerVoteResult castVote(ITransformerVotingContext context) {
        return TransformerVoteResult.YES;
    }

    @Override
    public Set<Target<ClassNode>> targets() {
        Set<Target<ClassNode>> targets = new HashSet<>();
        for (String name : this.classes.keySet()) {
            targets.add(Target.targetClass(name.replace('/', '.')));
        }
        return targets;
    }

    @Override
    public TargetType<ClassNode> getTargetType() {
        return TargetType.CLASS;
    }

    @Override
    public String[] labels() {
        return new String[]{"silicium"};
    }
}
