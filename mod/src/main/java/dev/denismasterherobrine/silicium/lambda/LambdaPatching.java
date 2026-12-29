package dev.denismasterherobrine.silicium.lambda;

import dev.denismasterherobrine.silicium.platform.Names;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.IntUnaryOperator;
//? if fabric {
/*import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
*///?} else {
import net.neoforged.fml.classloading.transformation.ClassHierarchyRecomputationContext;
import net.neoforged.fml.classloading.transformation.ClassProcessorAuditLog;
import net.neoforged.fml.classloading.transformation.ClassProcessorSet;
import net.neoforged.fml.classloading.transformation.ClassTransformer;
import net.neoforged.fml.classloading.transformation.TransformingClassLoader;
import net.neoforged.neoforgespi.transformation.ProcessorName;
//?}

// Where classes pass on their way into the game after everything else has changed them. Older NeoForge: silicium-coremod.
public final class LambdaPatching {
    // The game itself and mods that make it fast keep the JDK's lambdas: many of theirs run for every block, entity or vertex.
    private static final String[] LEFT_ALONE = {"dev/denismasterherobrine/silicium/lambda/", "net/minecraft/", "com/mojang/", "net/caffeinemc/",
            "net/irisshaders/", "com/ishland/", "dev/engine_room/", "org/embeddedt/embeddium/"};
    private static final LongAdder CLASSES = new LongAdder();
    private static volatile String state = "not installed";
    private static volatile boolean installed;

    private LambdaPatching() {
    }

    public static boolean installed() {
        return installed;
    }

    public static String state() {
        return state;
    }

    public static void install() {
        try {
            // Merging shapes calls it for every cell.
            LazyLambdas.leaveToJdk(Set.of(Names.type("net/minecraft/world/phys/shapes/BooleanOp").replace('/', '.')));
            check();
            //? if fabric {
            /*wrapKnot();
            *///?} else {
            wrapTransformer();
            //?}
            installed = true;
            state = "installed";
        } catch (Throwable t) {
            state = "could not be installed: " + t + (t.getCause() != null ? " (" + t.getCause() + ")" : "");
        }
    }

    public static void playing(boolean inWorld) {
        LazyLambdas.playing(inWorld);
    }

    // One lambda made the way a changed class would. Also loads everything that takes, so that no class load ever has to wait for it.
    private static void check() throws Throwable {
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        MethodType type = MethodType.methodType(int.class, int.class);
        IntUnaryOperator twice = (IntUnaryOperator) LazyLambdas.metafactory(lookup, "applyAsInt", MethodType.methodType(IntUnaryOperator.class), type,
                lookup.findStatic(LambdaPatching.class, "twice", type), type).getTarget().invoke();
        if (twice.applyAsInt(21) != 42 || LazyLambdas.shared() == 0) {
            throw new IllegalStateException("a lambda made for a test does not work");
        }
        LambdaSites.redirect(new byte[10]);
    }

    private static int twice(int value) {
        return value * 2;
    }

    private static byte[] redirect(String internalName, byte[] bytes) {
        if (internalName == null) {
            return null;
        }
        for (String prefix : LEFT_ALONE) {
            if (internalName.startsWith(prefix)) {
                return null;
            }
        }
        try {
            byte[] changed = LambdaSites.redirect(bytes);
            if (changed != null) {
                CLASSES.increment();
            }
            return changed;
        } catch (IndexOutOfBoundsException e) {
            return null; // not a class as it should be: the JVM says so better
        }
    }

    //? if fabric {
    /*// Knot hands every class to Mixin and defines what comes back.
    private static void wrapKnot() throws Throwable {
        ClassLoader loader = LambdaPatching.class.getClassLoader();
        Object delegate = field(loader, "delegate").get(loader);
        Field field = field(delegate, "mixinTransformer");
        Class<?> type = field.getType();
        if (!type.isInterface()) {
            throw new IllegalStateException("Fabric Loader keeps its class transformer in another way");
        }
        Object stock = field.get(delegate);
        if (stock == null) {
            throw new IllegalStateException("Fabric Loader has no class transformer yet");
        }
        Object wrapped = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, arguments) -> {
            Object result;
            try {
                result = method.invoke(stock, arguments);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
            if (result instanceof byte[] bytes && method.getName().equals("transformClassBytes") && arguments[0] instanceof String name) {
                byte[] changed = redirect(name.replace('.', '/'), bytes);
                return changed != null ? changed : result;
            }
            return result;
        });
        field.set(delegate, wrapped);
    }

    private static Field field(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
    *///?} else {
    // The class loader of the game asks one object for the classes to define. This one asks the original, and with it whatever has hooked into it.
    private static void wrapTransformer() throws ReflectiveOperationException {
        ClassLoader loader = LambdaPatching.class.getClassLoader();
        Field field = TransformingClassLoader.class.getDeclaredField("classTransformer");
        field.setAccessible(true);
        ClassTransformer original = (ClassTransformer) field.get(loader);
        field.set(loader, new LastStep(original, (ClassProcessorSet) read(original, "processors"), (ClassProcessorAuditLog) read(original, "auditTrail")));
    }

    private static Object read(ClassTransformer owner, String name) throws ReflectiveOperationException {
        Field field = ClassTransformer.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    // Its fields are the original's: Argentum reads them.
    private static final class LastStep extends ClassTransformer {
        private final ClassTransformer original;

        LastStep(ClassTransformer original, ClassProcessorSet processors, ClassProcessorAuditLog auditTrail) {
            super(processors, auditTrail);
            this.original = original;
        }

        @Override
        public byte[] transform(byte[] input, String name, ProcessorName upTo, ClassHierarchyRecomputationContext hierarchy) {
            byte[] bytes = this.original.transform(input, name, upTo, hierarchy);
            // upTo: Mixin or the loader want to know a class, it is not being defined.
            byte[] changed = upTo == null ? redirect(name.replace('.', '/'), bytes) : null;
            return changed != null ? changed : bytes;
        }
    }
    //?}

    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("lambdaClassesChanged", CLASSES.sum());
        result.put("lambdaPatching", state);
    }
}
