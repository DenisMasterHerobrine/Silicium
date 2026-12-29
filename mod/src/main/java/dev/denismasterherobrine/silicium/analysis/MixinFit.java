package dev.denismasterherobrine.silicium.analysis;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.service.MixinService;

// Mixin only tolerates a method that is gone; a changed one, or a missing shadowed member, crashes the game. No game classes here.
public final class MixinFit {
    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/";
    private static final String MIXIN_EXTRAS = "Lcom/llamalad7/mixinextras/injector/";
    private static final String SHADOW = MIXIN + "Shadow;";
    private static final String COERCE = MIXIN + "injection/Coerce;";
    private static final String INJECT = MIXIN + "injection/Inject;";
    private static final String MODIFY_RETURN_VALUE = MIXIN_EXTRAS + "ModifyReturnValue;";
    private static final String CALLBACK = MIXIN + "injection/callback/CallbackInfo;";
    private static final String CALLBACK_RETURNABLE = MIXIN + "injection/callback/CallbackInfoReturnable;";

    public static final String NO_TARGET = "the class is not there";

    private MixinFit() {
    }

    // What does not fit, or null.
    public static String problem(String targetClass, String mixinClass) {
        // The game's own classes are checked when Silicium is built.
        if (targetClass.startsWith("net.minecraft.") || targetClass.startsWith("com.mojang.")) {
            return null;
        }
        ClassNode target;
        ClassNode mixin;
        try {
            mixin = MixinService.getService().getBytecodeProvider().getClassNode(mixinClass);
        } catch (Exception | LinkageError e) {
            return null;
        }
        try {
            target = MixinService.getService().getBytecodeProvider().getClassNode(targetClass);
        } catch (ClassNotFoundException e) {
            return NO_TARGET;
        } catch (Exception | LinkageError e) {
            return null;
        }
        return problem(target, mixin);
    }

    static String problem(ClassNode target, ClassNode mixin) {
        for (FieldNode field : mixin.fields) {
            if (annotation(field.visibleAnnotations, field.invisibleAnnotations, SHADOW) == null) {
                continue;
            }
            FieldNode real = target.fields.stream().filter(f -> f.name.equals(field.name)).findFirst().orElse(null);
            if (real == null || !real.desc.equals(field.desc) || isStatic(real.access) != isStatic(field.access)) {
                return "the field " + field.name + (real == null ? " is gone" : " changed");
            }
        }
        for (MethodNode method : mixin.methods) {
            if (annotation(method.visibleAnnotations, method.invisibleAnnotations, SHADOW) != null) {
                // One inherited from another class cannot be looked up here.
                if ("java/lang/Object".equals(target.superName)
                        && target.methods.stream().noneMatch(m -> m.name.equals(method.name) && m.desc.equals(method.desc))) {
                    return "the method " + method.name + " is gone or changed";
                }
                continue;
            }
            List<AnnotationNode> annotations = new ArrayList<>();
            if (method.visibleAnnotations != null) {
                annotations.addAll(method.visibleAnnotations);
            }
            if (method.invisibleAnnotations != null) {
                annotations.addAll(method.invisibleAnnotations);
            }
            for (AnnotationNode annotation : annotations) {
                if (!annotation.desc.startsWith(MIXIN + "injection/") && !annotation.desc.startsWith(MIXIN_EXTRAS)) {
                    continue;
                }
                for (Object selector : list(value(annotation, "method"))) {
                    MethodNode found = find(target, selector.toString());
                    if (found != null && !fits(annotation.desc, found, method)) {
                        return "the method " + found.name + found.desc + " changed";
                    }
                }
            }
        }
        return null;
    }

    // As Mixin does: the first method of that name, or the one with that descriptor.
    private static MethodNode find(ClassNode target, String selector) {
        int paren = selector.indexOf('(');
        String name = paren < 0 ? selector : selector.substring(0, paren);
        String desc = paren < 0 ? null : selector.substring(paren);
        for (MethodNode method : target.methods) {
            if (method.name.equals(name) && (desc == null || method.desc.equals(desc))) {
                return method;
            }
        }
        return null;
    }

    private static boolean fits(String injector, MethodNode method, MethodNode handler) {
        boolean inject = injector.equals(INJECT);
        if (isStatic(method.access) != isStatic(handler.access) && (inject || isStatic(method.access))) {
            return false;
        }
        Type result = Type.getReturnType(method.desc);
        Type[] own = Type.getArgumentTypes(method.desc);
        Type[] given = Type.getArgumentTypes(handler.desc);
        if (injector.equals(MODIFY_RETURN_VALUE)) {
            return given.length > 0 && given[0].equals(result) && Type.getReturnType(handler.desc).equals(result)
                    && given.length - 1 <= own.length && sameArguments(own, given, 1, given.length - 1, handler);
        }
        if (!inject) {
            return true;
        }
        String callback = result == Type.VOID_TYPE ? CALLBACK : CALLBACK_RETURNABLE;
        int at = 0;
        while (at < given.length && !given[at].getDescriptor().equals(CALLBACK) && !given[at].getDescriptor().equals(CALLBACK_RETURNABLE)) {
            at++;
        }
        // Only the callback, or all of the method's arguments before it.
        return at < given.length && given[at].getDescriptor().equals(callback) && (at == 0 || at == own.length && sameArguments(own, given, 0, at, handler));
    }

    private static boolean sameArguments(Type[] own, Type[] given, int offset, int count, MethodNode handler) {
        for (int i = 0; i < count; i++) {
            Type wanted = given[offset + i];
            if (!wanted.equals(own[i]) && !(own[i].getSort() >= Type.ARRAY && wanted.getSort() >= Type.ARRAY && coerced(handler, offset + i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean coerced(MethodNode handler, int parameter) {
        return Arrays.asList(handler.visibleParameterAnnotations, handler.invisibleParameterAnnotations).stream()
                .anyMatch(all -> all != null && parameter < all.length && annotation(all[parameter], null, COERCE) != null);
    }

    private static boolean isStatic(int access) {
        return (access & Opcodes.ACC_STATIC) != 0;
    }

    private static AnnotationNode annotation(List<AnnotationNode> visible, List<AnnotationNode> invisible, String desc) {
        for (List<AnnotationNode> annotations : Arrays.asList(visible, invisible)) {
            if (annotations != null) {
                for (AnnotationNode annotation : annotations) {
                    if (annotation.desc.equals(desc)) {
                        return annotation;
                    }
                }
            }
        }
        return null;
    }

    private static Object value(AnnotationNode annotation, String key) {
        if (annotation.values != null) {
            for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
                if (key.equals(annotation.values.get(i))) {
                    return annotation.values.get(i + 1);
                }
            }
        }
        return null;
    }

    private static List<?> list(Object value) {
        return value == null ? List.of() : value instanceof List<?> all ? all : List.of(value);
    }
}
