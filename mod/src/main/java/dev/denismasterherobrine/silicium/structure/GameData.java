package dev.denismasterherobrine.silicium.structure;

import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

final class GameData {
    private GameData() {
    }

    static int version() {
        //? if >=1.21.6 {
        /*return SharedConstants.getCurrentVersion().dataVersion().version();
        *///?} else {
        return SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        //?}
    }

    static String id() {
        //? if >=1.21.6 {
        /*return SharedConstants.getCurrentVersion().id();
        *///?} else {
        return SharedConstants.getCurrentVersion().getId();
        //?}
    }

    static CompoundTag read(Path file) throws IOException {
        //? if >=1.20.3 {
        return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        //?} else {
        /*return NbtIo.readCompressed(file.toFile());
        *///?}
    }

    static CompoundTag read(java.io.InputStream in) throws IOException {
        //? if >=1.20.3 {
        return NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
        //?} else {
        /*return NbtIo.readCompressed(in);
        *///?}
    }

    static void write(CompoundTag tag, Path file) throws IOException {
        //? if >=1.20.3 {
        NbtIo.writeCompressed(tag, file);
        //?} else {
        /*NbtIo.writeCompressed(tag, file.toFile());
        *///?}
    }
}
