package dev.denismasterherobrine.silicium.lambda;

import java.lang.invoke.CallSite;
import java.lang.invoke.ConstantCallSite;
import java.lang.invoke.LambdaMetafactory;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Consumer;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

public final class LazyLambdas {
    private static final MethodHandles.Lookup LOOKUP = MethodHandles.lookup();
    private static final String CLASS_NAME = Type.getInternalName(LazyLambdas.class).replace("LazyLambdas", "Silicium$$Lambda");
    //? if >=1.20.5 {
    private static final int CLASS_VERSION = Opcodes.V21;
    //?} else {
    /*private static final int CLASS_VERSION = Opcodes.V17;
    *///?}
    private static final String HANDLE = Type.getInternalName(MethodHandle.class);
    private static final String CLASS = Type.getInternalName(Class.class);

    private record Key(Class<?> type, String name, MethodType samType) {
    }

    private static final Map<Key, Optional<MethodHandle>> CLASSES = new ConcurrentHashMap<>();
    private static volatile Set<String> leftToJdk = Set.of();
    private static volatile boolean playing;
    private static final LongAdder SHARED = new LongAdder();
    private static final LongAdder JDK = new LongAdder();

    private LazyLambdas() {
    }

    public static CallSite metafactory(MethodHandles.Lookup caller, String name, MethodType type, MethodType samType, MethodHandle impl,
                                       MethodType instance) throws Throwable {
        MethodHandle constructor = type.parameterCount() == 0 && !playing && mayShare(type.returnType()) ? sharedClass(type.returnType(), name, samType) : null;
        if (constructor != null) {
            MethodHandle target;
            try {
                // asFixedArity: asType on a varargs handle would wrap the array argument again.
                target = impl.asFixedArity().asType(instance).asType(samType);
            } catch (RuntimeException e) {
                target = null;
            }
            if (target != null) {
                Object lambda = constructor.invoke(target, caller.lookupClass());
                SHARED.increment();
                return new ConstantCallSite(MethodHandles.constant(type.returnType(), lambda));
            }
        }
        JDK.increment();
        return LambdaMetafactory.metafactory(caller, name, type, samType, impl, instance);
    }

    // NeoForge's event bus reads the event a listener wants from the class of its Consumer.
    private static boolean mayShare(Class<?> type) {
        return type != Consumer.class && !leftToJdk.contains(type.getName());
    }

    // Calling a shared lambda takes up to 3 ns more: the compiler only inlines one with a class of its own. What is created while
    // a world runs is what play is made of; what is created before mostly runs once.
    static void playing(boolean inWorld) {
        playing = inWorld;
    }

    // Interfaces whose lambdas always keep a class of their own.
    static void leaveToJdk(Set<String> interfaces) {
        leftToJdk = interfaces;
    }

    private static MethodHandle sharedClass(Class<?> type, String name, MethodType samType) {
        if (!type.isInterface() || !accessible(type) || !accessible(samType.returnType())) {
            return null;
        }
        for (Class<?> parameter : samType.parameterArray()) {
            if (!accessible(parameter)) {
                return null;
            }
        }
        Key key = new Key(type, name, samType);
        Optional<MethodHandle> known = CLASSES.get(key);
        if (known == null) {
            // Defined outside the map: defining may run other lambdas' bootstraps
            Optional<MethodHandle> made = define(key);
            known = CLASSES.putIfAbsent(key, made);
            if (known == null) {
                known = made;
            }
        }
        return known.orElse(null);
    }

    private static boolean accessible(Class<?> type) {
        while (type.isArray()) {
            type = type.getComponentType();
        }
        if (type.isPrimitive()) {
            return true;
        }
        Module own = LazyLambdas.class.getModule();
        Module module = type.getModule();
        return Modifier.isPublic(type.getModifiers()) && own.canRead(module) && module.isExported(type.getPackageName(), own);
    }

    private static Optional<MethodHandle> define(Key key) {
        try {
            MethodHandles.Lookup hidden = LOOKUP.defineHiddenClass(bytes(key), false);
            MethodHandle constructor = hidden.findConstructor(hidden.lookupClass(), MethodType.methodType(void.class, MethodHandle.class, Class.class));
            return Optional.of(constructor.asType(MethodType.methodType(Object.class, MethodHandle.class, Class.class)));
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    private static byte[] bytes(Key key) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(CLASS_VERSION, Opcodes.ACC_FINAL | Opcodes.ACC_SUPER | Opcodes.ACC_SYNTHETIC, CLASS_NAME, null, "java/lang/Object",
                new String[]{Type.getInternalName(key.type())});
        writer.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "target", "L" + HANDLE + ";", null, null).visitEnd();
        writer.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "owner", "L" + CLASS + ";", null, null).visitEnd();

        MethodVisitor init = writer.visitMethod(Opcodes.ACC_PRIVATE, "<init>", "(L" + HANDLE + ";L" + CLASS + ";)V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitVarInsn(Opcodes.ALOAD, 1);
        init.visitFieldInsn(Opcodes.PUTFIELD, CLASS_NAME, "target", "L" + HANDLE + ";");
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitVarInsn(Opcodes.ALOAD, 2);
        init.visitFieldInsn(Opcodes.PUTFIELD, CLASS_NAME, "owner", "L" + CLASS + ";");
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();

        MethodVisitor toString = writer.visitMethod(Opcodes.ACC_PUBLIC, "toString", "()Ljava/lang/String;", null, null);
        toString.visitCode();
        toString.visitVarInsn(Opcodes.ALOAD, 0);
        toString.visitVarInsn(Opcodes.ALOAD, 0);
        toString.visitFieldInsn(Opcodes.GETFIELD, CLASS_NAME, "owner", "L" + CLASS + ";");
        toString.visitMethodInsn(Opcodes.INVOKESTATIC, Type.getInternalName(LazyLambdas.class), "describe",
                "(Ljava/lang/Object;L" + CLASS + ";)Ljava/lang/String;", false);
        toString.visitInsn(Opcodes.ARETURN);
        toString.visitMaxs(0, 0);
        toString.visitEnd();

        String descriptor = key.samType().toMethodDescriptorString();
        MethodVisitor call = writer.visitMethod(Opcodes.ACC_PUBLIC, key.name(), descriptor, null, null);
        call.visitCode();
        call.visitVarInsn(Opcodes.ALOAD, 0);
        call.visitFieldInsn(Opcodes.GETFIELD, CLASS_NAME, "target", "L" + HANDLE + ";");
        int slot = 1;
        for (Type argument : Type.getArgumentTypes(descriptor)) {
            call.visitVarInsn(argument.getOpcode(Opcodes.ILOAD), slot);
            slot += argument.getSize();
        }
        call.visitMethodInsn(Opcodes.INVOKEVIRTUAL, HANDLE, "invokeExact", descriptor, false);
        call.visitInsn(Type.getReturnType(descriptor).getOpcode(Opcodes.IRETURN));
        call.visitMaxs(0, 0);
        call.visitEnd();

        writer.visitEnd();
        return writer.toByteArray();
    }

    public static String describe(Object lambda, Class<?> owner) {
        return owner.getName() + "$$Lambda@" + Integer.toHexString(lambda.hashCode());
    }

    public static long shared() {
        return SHARED.sum();
    }

    public static long createdByJdk() {
        return JDK.sum();
    }

    public static long classes() {
        return CLASSES.values().stream().filter(Optional::isPresent).count();
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        result.put("lambdasShared", shared());
        result.put("lambdasByJdk", createdByJdk());
        result.put("lambdaSharedClasses", classes());
    }
}
