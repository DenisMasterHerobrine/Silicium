package dev.denismasterherobrine.silicium.client;

import dev.denismasterherobrine.silicium.mixin.texture.TextureAtlasAccess;
import dev.denismasterherobrine.silicium.mixin.texture.SpriteContentsAccess;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;

// What differs between Minecraft versions and loaders in how the client is asked for things.
public final class Game {
    private Game() {
    }

    public static Overlay overlay(Minecraft minecraft) {
        //? if >=26.2 {
        /*return minecraft.gui.overlay();
        *///?} else {
        return minecraft.getOverlay();
        //?}
    }

    public static Screen screen(Minecraft minecraft) {
        //? if >=26.2 {
        /*return minecraft.gui.screen();
        *///?} else {
        return minecraft.screen;
        //?}
    }

    static void show(Minecraft minecraft, Screen screen) {
        //? if >=26.2 {
        /*minecraft.gui.setScreen(screen);
        *///?} else {
        minecraft.setScreen(screen);
        //?}
    }

    public static Collection<TextureAtlasSprite> sprites(TextureAtlas atlas) {
        return ((TextureAtlasAccess) atlas).silicium$texturesByName().values();
    }

    public static NativeImage originalImage(SpriteContents contents) {
        return ((SpriteContentsAccess) contents).silicium$originalImage();
    }

    //? if >=26.2 {
    /*public static int uniformAlignment() {
        return RenderSystem.getDevice().getDeviceInfo().limits().minUniformOffsetAlignment();
    }

    public static int maxTextureSize() {
        return RenderSystem.getDevice().getDeviceInfo().limits().maxTextureSize();
    }
    *///?} elif >=1.21.11 {
    /*public static int uniformAlignment() {
        return RenderSystem.getDevice().getUniformOffsetAlignment();
    }

    public static int maxTextureSize() {
        return RenderSystem.getDevice().getMaxTextureSize();
    }
    *///?}

    // atlas: the name of its definition, for example minecraft:blocks. Before 1.21.11 only the model manager's atlases.
    public static TextureAtlas atlas(ResourceLocation atlas) {
        //? if >=1.21.11 {
        /*return Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(atlas);
        *///?} else {
        return Minecraft.getInstance().getModelManager().getAtlas(atlas.withPath(path -> "textures/atlas/" + path + ".png"));
        //?}
    }

    // For tests: the atlas as it is in graphics memory, and where its sprites are.
    public static void dump(TextureAtlas atlas, Path directory) throws IOException {
        Files.createDirectories(directory);
        //? if >=26.4 {
        /*atlas.getTexture().dumpContents(atlas.location(), directory);
        atlas.dumpSpriteNames(atlas.location(), directory);
        *///?} else {
        atlas.dumpContents(atlas.location(), directory);
        //?}
    }

    // Runs after what the render thread is doing right now, never inside it.
    public static void runNext(Runnable task) {
        //? if >=1.21.2 {
        /*Minecraft.getInstance().schedule(task);
        *///?} else {
        Minecraft.getInstance().tell(task);
        //?}
    }

    public static int pixel(NativeImage image, int x, int y) {
        //? if >=1.21.2 {
        /*return image.getPixel(x, y);
        *///?} else {
        return image.getPixelRGBA(x, y);
        //?}
    }
}
