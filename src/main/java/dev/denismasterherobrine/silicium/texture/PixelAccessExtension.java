package dev.denismasterherobrine.silicium.texture;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.SiliciumBootstrap;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.ext.IExtension;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

public final class PixelAccessExtension implements IExtension {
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
        ClassNode node = context.getClassNode();
        if (node.name.equals("com/mojang/blaze3d/platform/NativeImage")) {
            return; // rewritten with its own exclusions by the mixin plugin
        }
        if (SiliciumBootstrap.mixinsApplied(Feature.SPRITE_COMPRESSION) && NativeImagePixelsRewriter.rewriteForeign(node) > 0) {
            REWRITTEN.add(node.name.replace('/', '.'));
        }
    }

    @Override
    public void export(MixinEnvironment env, String name, boolean force, ClassNode classNode) {
    }

    public static Set<String> rewrittenClasses() {
        synchronized (REWRITTEN) {
            return Set.copyOf(REWRITTEN);
        }
    }
}
