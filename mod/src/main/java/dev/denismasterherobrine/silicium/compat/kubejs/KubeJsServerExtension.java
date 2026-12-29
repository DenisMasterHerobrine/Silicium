package dev.denismasterherobrine.silicium.compat.kubejs;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.SiliciumExtension;
import java.io.IOException;
import java.io.InputStream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;
import org.spongepowered.asm.service.MixinService;

// Runs while classes are transformed: must not reference game classes.
public final class KubeJsServerExtension implements SiliciumExtension {
    private static final String TARGET = "dev/latvian/mods/kubejs/web/KJSHTTPServer";
    private static final String SERVER = "dev/latvian/apps/tinyserver/HTTPServer";
    private static final String SOCKET = "java/nio/channels/ServerSocketChannel";
    private static final String COMPAT = "dev/denismasterherobrine/silicium/compat/kubejs/TinyServerCompat";

    private static volatile boolean applied;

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
        if (!TARGET.equals(node.name) || FeatureManager.isRuntimeDisabled(Feature.KUBEJS_COMPAT)) {
            return;
        }
        ClassNode server = serverNode();
        String problem = check(node, server);
        if (problem != null) {
            FeatureManager.disableAtRuntime(Feature.KUBEJS_COMPAT, "KubeJS's web server " + problem);
            return;
        }
        MethodNode started = find(server, "serverStarted", "()V");
        node.methods.add(override(started.access & ~(Opcodes.ACC_FINAL | Opcodes.ACC_SYNCHRONIZED), "serverStarted", "()V", "loopStarted", Opcodes.RETURN));
        node.methods.add(override(Opcodes.ACC_PUBLIC, "isRunning", "()Z", "beforeRound", Opcodes.IRETURN));
        applied = true;
    }

    private static String check(ClassNode node, ClassNode server) {
        if (!SERVER.equals(node.superName)) {
            return "no longer extends tiny-java-server's HTTPServer";
        }
        if (find(node, "isRunning", "()Z") != null || find(node, "serverStarted", "()V") != null) {
            return "overrides the server loop's methods itself";
        }
        if (server == null) {
            return "library class could not be read";
        }
        MethodNode running = find(server, "isRunning", "()Z");
        MethodNode started = find(server, "serverStarted", "()V");
        MethodNode run = find(server, "run", "()V");
        MethodNode start = find(server, "start", "()I");
        if (running == null || started == null || run == null || start == null
                || (running.access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) != Opcodes.ACC_PUBLIC
                || (started.access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) != 0) {
            return "library methods changed";
        }
        if (!calls(run, SERVER, "serverStarted", "()V") || !calls(run, SERVER, "isRunning", "()Z")
                || !calls(run, SERVER, "acceptClient", "(L" + SOCKET + ";)V")) {
            return "loop changed";
        }
        if (!setsNonBlocking(start)) {
            return "socket is not polled (no busy loop to fix)";
        }
        return null;
    }

    private static ClassNode serverNode() {
        try {
            return MixinService.getService().getBytecodeProvider().getClassNode(SERVER.replace('/', '.'), false);
        } catch (Exception e) {
            // Not found by Mixin's class provider
        }
        try {
            Class<?> server = Class.forName(SERVER.replace('/', '.'), false, KubeJsServerExtension.class.getClassLoader());
            String resource = SERVER + ".class";
            try (InputStream in = server.getModule().isNamed() ? server.getModule().getResourceAsStream(resource)
                    : server.getClassLoader().getResourceAsStream(resource)) {
                if (in == null) {
                    return null;
                }
                ClassNode node = new ClassNode();
                new ClassReader(in.readAllBytes()).accept(node, 0);
                return node;
            }
        } catch (ClassNotFoundException | IOException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static MethodNode find(ClassNode node, String name, String desc) {
        if (node == null) {
            return null;
        }
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(desc)) {
                return method;
            }
        }
        return null;
    }

    private static boolean calls(MethodNode method, String owner, String name, String desc) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(desc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean setsNonBlocking(MethodNode method) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call && call.name.equals("configureBlocking") && call.owner.equals(SOCKET)
                    && previousInstruction(insn) != null && previousInstruction(insn).getOpcode() == Opcodes.ICONST_0) {
                return true;
            }
        }
        return false;
    }

    private static AbstractInsnNode previousInstruction(AbstractInsnNode insn) {
        AbstractInsnNode previous = insn.getPrevious();
        while (previous != null && previous.getOpcode() < 0) {
            previous = previous.getPrevious();
        }
        return previous;
    }

    private static MethodNode override(int access, String name, String desc, String hook, int returnOpcode) {
        MethodNode method = new MethodNode(access, name, desc, null, null);
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, COMPAT, hook, "()V", false));
        method.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, SERVER, name, desc, false));
        method.instructions.add(new InsnNode(returnOpcode));
        method.maxStack = 1;
        method.maxLocals = 1;
        return method;
    }

    @Override
    public void export(MixinEnvironment env, String name, boolean force, ClassNode classNode) {
    }

    @Override
    public boolean argentumClassOnly(String internalName) {
        return !internalName.equals(TARGET);
    }

    public static boolean applied() {
        return applied;
    }
}
