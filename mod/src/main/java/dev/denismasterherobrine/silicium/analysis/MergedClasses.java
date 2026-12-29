package dev.denismasterherobrine.silicium.analysis;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.SiliciumExtension;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

// Keeps a few classes as they are after all mixins, for checks that run later. Must not reference game classes.
public final class MergedClasses implements SiliciumExtension {
    public static final String NOT_INSTALLED = "the Mixin extension that inspects merged classes could not be installed";
    private static final String ATHENA_LOADER = "earth/terrarium/athena/impl/loading/AthenaResourceLoader";
    private static final String FUSION = "com/supermartijn642/fusion/";
    private static final Map<String, Merged> MERGED = new ConcurrentHashMap<>();
    private static volatile boolean installed;

    private final Set<String> classes = new HashSet<>();
    private final boolean fusion;

    public MergedClasses(Collection<Feature> pending) {
        if (pending.contains(Feature.INGREDIENT_RELEASE)) {
            this.classes.add(CompatProbes.INGREDIENT);
        }
        //? if bakery {
        if (pending.contains(Feature.MODEL_BAKERY_TRIM)) {
            this.classes.add(CompatProbes.MODEL_BAKER_IMPL);
        }
        //?}
        if (pending.contains(Feature.ATHENA_COMPAT)) {
            this.classes.add(ATHENA_LOADER);
        }
        this.fusion = pending.contains(Feature.FUSION_COMPAT);
    }

    // The features that were switched off meanwhile never ask for their class.
    public static void forgetUnused() {
        forget(Feature.INGREDIENT_RELEASE, CompatProbes.INGREDIENT);
        forget(Feature.MODEL_BAKERY_TRIM, CompatProbes.MODEL_BAKER_IMPL);
        forget(Feature.ATHENA_COMPAT, ATHENA_LOADER);
        if (!FeatureManager.isEnabled(Feature.FUSION_COMPAT)) {
            MERGED.keySet().removeIf(name -> name.startsWith(FUSION));
        }
    }

    private static void forget(Feature feature, String name) {
        if (!FeatureManager.isEnabled(feature)) {
            MERGED.remove(name);
        }
    }

    // innerClassFields: null if they could not be read.
    public record Merged(ClassNode node, Set<String> innerClassFields) {
    }

    public static void setInstalled(boolean value) {
        installed = value;
    }

    public static boolean installed() {
        return installed;
    }

    // Null if no mixin was applied to the class (or it is not loaded yet).
    public static Merged take(String internalName) {
        Merged merged = MERGED.remove(internalName);
        return merged == null ? null : new Merged(copy(merged.node()), merged.innerClassFields());
    }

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
        if (!this.classes.contains(node.name) && !(this.fusion && node.name.startsWith(FUSION)
                && node.fields.stream().anyMatch(field -> field.desc.equals("Ljava/util/BitSet;")))) {
            return;
        }
        Set<String> innerClassFields;
        try {
            innerClassFields = MixinIntrospector.innerClassFields(context);
        } catch (ReflectiveOperationException | RuntimeException e) {
            innerClassFields = null;
        }
        // The live node: injectors of other extensions that run after this one end up in it too.
        MERGED.put(node.name, new Merged(node, innerClassFields));
    }

    @Override
    public void export(MixinEnvironment env, String name, boolean force, ClassNode classNode) {
    }

    @Override
    public boolean argentumClassOnly(String internalName) {
        return !this.classes.contains(internalName) && !(this.fusion && internalName.startsWith(FUSION));
    }

    // With correct stack sizes, which the analyzer needs, and without frames.
    private static ClassNode copy(ClassNode node) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9, super.visitMethod(access, name, desc, signature, exceptions)) {
                    @Override
                    public void visitFrame(int type, int numLocal, Object[] local, int numStack, Object[] stack) {
                    }

                    @Override
                    public void visitLocalVariable(String name, String desc, String signature, Label start, Label end, int index) {
                    }
                };
            }
        });
        ClassNode copy = new ClassNode();
        new ClassReader(writer.toByteArray()).accept(copy, 0);
        return copy;
    }
}
