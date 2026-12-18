package dev.denismasterherobrine.silicium.core;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import sun.misc.Unsafe;

public final class UnsafeAccess {
    private static volatile Unsafe unsafe;
    private static volatile MethodHandles.Lookup trusted;

    private UnsafeAccess() {
    }

    public static Unsafe unsafe() throws ReflectiveOperationException {
        Unsafe u = unsafe;
        if (u == null) {
            Field field = Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            unsafe = u = (Unsafe) field.get(null);
        }
        return u;
    }

    @SuppressWarnings("deprecation")
    public static MethodHandles.Lookup trustedLookup() throws ReflectiveOperationException {
        MethodHandles.Lookup lookup = trusted;
        if (lookup == null) {
            Field field = MethodHandles.Lookup.class.getDeclaredField("IMPL_LOOKUP");
            Unsafe u = unsafe();
            Object value = u.getObjectVolatile(u.staticFieldBase(field), u.staticFieldOffset(field));
            if (!(value instanceof MethodHandles.Lookup found)) {
                throw new NoSuchFieldException("MethodHandles.Lookup.IMPL_LOOKUP has an unexpected value");
            }
            trusted = lookup = found;
        }
        return lookup;
    }

    @SuppressWarnings("deprecation")
    public static long fieldOffset(Class<?> owner, String name, Class<?> type) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        if (field.getType() != type || Modifier.isStatic(field.getModifiers())) {
            throw new NoSuchFieldException(owner.getName() + "." + name + " is not a " + type.getSimpleName() + " field");
        }
        return unsafe().objectFieldOffset(field);
    }

    private static volatile MethodHandle findLoaded;
    private static volatile MethodHandle shouldBeInitialized;

    public static Class<?> initializedClass(String className, ClassLoader loader) {
        try {
            MethodHandle loaded = findLoaded;
            MethodHandle uninitialized = shouldBeInitialized;
            if (loaded == null || uninitialized == null) {
                MethodHandles.Lookup lookup = trustedLookup();
                Class<?> internal = Class.forName("jdk.internal.misc.Unsafe");
                Object jdkUnsafe = lookup.findStatic(internal, "getUnsafe", MethodType.methodType(internal)).invoke();
                findLoaded = loaded = lookup.findVirtual(ClassLoader.class, "findLoadedClass", MethodType.methodType(Class.class, String.class));
                shouldBeInitialized = uninitialized = lookup.findVirtual(internal, "shouldBeInitialized",
                        MethodType.methodType(boolean.class, Class.class)).bindTo(jdkUnsafe);
            }
            Class<?> type = (Class<?>) loaded.invoke(loader, className);
            return type == null || (boolean) uninitialized.invoke(type) ? null : type;
        } catch (Throwable t) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    public static <T> T readStatic(String className, String fieldName, Class<T> type, ClassLoader loader) {
        try {
            Class<?> owner = Class.forName(className, true, loader);
            Field field = owner.getDeclaredField(fieldName);
            if (!Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) {
                return null;
            }
            Unsafe u = unsafe();
            Object value = u.getObjectVolatile(u.staticFieldBase(field), u.staticFieldOffset(field));
            return type.isInstance(value) ? type.cast(value) : null;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            return null;
        }
    }
}
