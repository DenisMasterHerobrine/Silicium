package dev.denismasterherobrine.silicium.jvm;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.extensibility.IMixinConfig;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

public final class MixinDataRelease {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static volatile Layout layout;
    private static volatile boolean broken;
    private static int released;
    private static int stubbed;
    private static int kept;

    private MixinDataRelease() {
    }

    private record Layout(Field unhandledTargets, Field mixins, Field state, Field classNode) {
        static Layout find(Object config, Object mixin) throws ReflectiveOperationException {
            Field unhandled = field(config.getClass(), "unhandledTargets");
            Field mixins = field(config.getClass(), "mixins");
            Field state = field(mixin.getClass(), "state");
            if (unhandled == null || mixins == null || state == null || !Collection.class.isAssignableFrom(unhandled.getType())
                    || !List.class.isAssignableFrom(mixins.getType())) {
                return null;
            }
            Field classNode = field(state.getType(), "classNode");
            if (classNode == null || classNode.getType() != ClassNode.class) {
                return null;
            }
            return new Layout(unhandled, mixins, state, classNode);
        }

        private static Field field(Class<?> type, String name) {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                try {
                    Field field = c.getDeclaredField(name);
                    field.setAccessible(true);
                    return field;
                } catch (NoSuchFieldException ignored) {
                    // Look in the superclass
                }
            }
            return null;
        }
    }

    public static synchronized int release() {
        if (broken || !FeatureManager.isEnabled(Feature.MIXIN_DATA_RELEASE)) {
            return 0;
        }
        int count = 0;
        int seen = 0;
        int waiting = 0;
        try {
            List<?> configs = activeConfigs();
            for (Object config : configs) {
                if (!(config instanceof IMixinConfig mixinConfig)) {
                    continue;
                }
                Layout l = layout;
                List<?> mixins;
                if (l == null) {
                    Object sample = firstMixin(mixinConfig);
                    if (sample == null) {
                        continue;
                    }
                    l = layout = Layout.find(mixinConfig, sample);
                    if (l == null) {
                        broken = true;
                        FeatureManager.disableAtRuntime(Feature.MIXIN_DATA_RELEASE, "Mixin's internal structure is not the expected one");
                        return 0;
                    }
                }
                Set<String> pending = normalized((Collection<?>) l.unhandledTargets().get(mixinConfig));
                mixins = (List<?>) l.mixins().get(mixinConfig);
                for (Object mixin : List.copyOf(mixins)) {
                    seen++;
                    if (!(mixin instanceof IMixinInfo info)) {
                        continue;
                    }
                    if (!done(info, pending)) {
                        waiting++;
                    } else if (stub(l, info)) {
                        count++;
                    }
                }
            }
            LOGGER.debug("[Silicium] Mixin data: {} configs, {} mixins, {} still waiting for targets, {} released now",
                    configs.size(), seen, waiting, count);
        } catch (Throwable t) {
            broken = true;
            FeatureManager.disableAtRuntime(Feature.MIXIN_DATA_RELEASE, "releasing mixin data failed: " + t);
            return count;
        }
        if (count > 0) {
            released += count;
            LOGGER.info("[Silicium] Released the parsed classes of {} mixins whose targets are all loaded ({} so far, {} kept because they read back differently)", count, released, kept);
        }
        return count;
    }

    public static int released() {
        return released;
    }

    private static final List<Sample> SAMPLES = new ArrayList<>();

    private record Sample(IMixinInfo info, int methods, int fields) {
    }

    public static synchronized List<String> selfTest() {
        if (SAMPLES.isEmpty()) {
            return List.of("mixin data: nothing released to check");
        }
        int ok = 0;
        List<String> problems = new ArrayList<>();
        for (Sample sample : SAMPLES) {
            IMixinInfo info = sample.info();
            try {
                ClassNode node = info.getClassNode(0);
                if (node != null && node.name != null && node.name.replace('/', '.').equals(info.getClassName())
                        && node.methods.size() == sample.methods() && node.fields.size() == sample.fields()) {
                    ok++;
                } else {
                    problems.add(info.getClassName());
                }
            } catch (Throwable t) {
                problems.add(info.getClassName() + ": " + t);
            }
        }
        return List.of("mixin data: " + SAMPLES.size() + " released mixins read again, " + ok + " complete"
                + (problems.isEmpty() ? "" : ", problems: " + String.join("; ", problems)));
    }

    private static List<?> activeConfigs() throws ReflectiveOperationException {
        Object transformer = MixinEnvironment.getCurrentEnvironment().getActiveTransformer();
        if (transformer == null) {
            return List.of();
        }
        Field processorField = Layout.field(transformer.getClass(), "processor");
        Object processor = processorField != null ? processorField.get(transformer) : null;
        Field configsField = processor != null ? Layout.field(processor.getClass(), "configs") : null;
        if (configsField == null || !(configsField.get(processor) instanceof List<?> configs)) {
            throw new IllegalStateException("Mixin's configuration list was not found");
        }
        synchronized (configs) {
            return List.copyOf(configs);
        }
    }

    private static Object firstMixin(IMixinConfig config) throws ReflectiveOperationException {
        Field mixins = Layout.field(config.getClass(), "mixins");
        if (mixins == null || !(mixins.get(config) instanceof List<?> list) || list.isEmpty()) {
            return null;
        }
        return list.get(0);
    }

    private static boolean sameShape(ClassNode a, ClassNode b) {
        if (b == null || !java.util.Objects.equals(a.name, b.name) || !java.util.Objects.equals(a.superName, b.superName)
                || !java.util.Objects.equals(a.interfaces, b.interfaces) || a.fields.size() != b.fields.size()
                || a.methods.size() != b.methods.size()) {
            return false;
        }
        for (int i = 0; i < a.fields.size(); i++) {
            if (!a.fields.get(i).name.equals(b.fields.get(i).name) || !a.fields.get(i).desc.equals(b.fields.get(i).desc)) {
                return false;
            }
        }
        for (int i = 0; i < a.methods.size(); i++) {
            if (!a.methods.get(i).name.equals(b.methods.get(i).name) || !a.methods.get(i).desc.equals(b.methods.get(i).desc)
                    || a.methods.get(i).instructions.size() != b.methods.get(i).instructions.size()) {
                return false;
            }
        }
        return true;
    }

    private static Set<String> normalized(Collection<?> names) {
        Set<String> out = new HashSet<>();
        for (Object name : names) {
            out.add(String.valueOf(name).replace('/', '.'));
        }
        return out;
    }

    private static boolean done(IMixinInfo info, Set<String> pending) {
        List<String> targets = info.getTargetClasses();
        if (targets == null || targets.isEmpty()) {
            return false;
        }
        for (String target : targets) {
            if (pending.contains(target.replace('/', '.'))) {
                return false;
            }
        }
        return true;
    }

    private static boolean stub(Layout l, IMixinInfo info) throws ReflectiveOperationException {
        Object state = l.state().get(info);
        if (state == null || !state.getClass().getName().endsWith("MixinInfo$State")) {
            return false;
        }
        Object node = l.classNode().get(state);
        if (!(node instanceof ClassNode classNode) || node instanceof RereadNode) {
            return false;
        }
        ClassNode again;
        try {
            again = RereadNode.read(info.getClassName());
        } catch (Exception e) {
            kept++;
            return false;
        }
        if (!sameShape(classNode, again)) {
            kept++;
            return false;
        }
        l.classNode().set(state, new RereadNode(info.getClassName(), classNode));
        if (SAMPLES.size() < 50 && stubbed++ % 20 == 0) {
            SAMPLES.add(new Sample(info, classNode.methods.size(), classNode.fields.size()));
        }
        return true;
    }

    static final class RereadNode extends ClassNode {
        private final String className;

        RereadNode(String className, ClassNode original) {
            super(Opcodes.ASM9);
            this.className = className;
            this.version = original.version;
            this.access = original.access;
            this.name = original.name;
            this.signature = original.signature;
            this.superName = original.superName;
            this.interfaces = new ArrayList<>(original.interfaces);
            this.sourceFile = original.sourceFile;
        }

        static ClassNode read(String className) throws Exception {
            //? if forge {
            /*return MixinService.getService().getBytecodeProvider().getClassNode(className, true);
            *///?} else {
            boolean expand = MixinEnvironment.getCurrentEnvironment().getOption(MixinEnvironment.Option.CLASSREADER_EXPAND_FRAMES);
            return MixinService.getService().getBytecodeProvider().getClassNode(className, true, expand ? ClassReader.EXPAND_FRAMES : 0);
            //?}
        }

        @Override
        public void accept(ClassVisitor visitor) {
            ClassNode full;
            try {
                full = read(this.className);
            } catch (Exception e) {
                throw new IllegalStateException("Silicium: could not read the released mixin class " + this.className + " again", e);
            }
            full.accept(visitor);
        }
    }
}
