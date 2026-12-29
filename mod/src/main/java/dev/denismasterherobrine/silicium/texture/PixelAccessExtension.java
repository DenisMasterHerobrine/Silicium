package dev.denismasterherobrine.silicium.texture;

import dev.denismasterherobrine.silicium.platform.Names;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.SiliciumBootstrap;
import dev.denismasterherobrine.silicium.core.SiliciumExtension;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

public final class PixelAccessExtension implements SiliciumExtension {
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
        if (node.name.equals(Names.type("com/mojang/blaze3d/platform/NativeImage"))) {
            return; // rewritten with its own exclusions by the mixin plugin
        }
        if (SiliciumBootstrap.mixinsApplied(Feature.SPRITE_COMPRESSION) && NativeImagePixelsRewriter.rewriteForeign(node) > 0) {
            REWRITTEN.add(node.name.replace('/', '.'));
        }
    }

    @Override
    public void export(MixinEnvironment env, String name, boolean force, ClassNode classNode) {
    }

    @Override
    public boolean argentumClassOnly(String internalName) {
        return true;
    }

    public static Set<String> rewrittenClasses() {
        synchronized (REWRITTEN) {
            return Set.copyOf(REWRITTEN);
        }
    }
}
