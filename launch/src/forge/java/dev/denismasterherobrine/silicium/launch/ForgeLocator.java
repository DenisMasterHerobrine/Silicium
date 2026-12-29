package dev.denismasterherobrine.silicium.launch;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.moddiscovery.AbstractJarFileModLocator;

public final class ForgeLocator extends AbstractJarFileModLocator {
    @Override
    public java.util.stream.Stream<Path> scanCandidates() {
        Path jar = NestedMod.extract(FMLLoader.versionInfo().mcVersion(), "forge", FMLPaths.GAMEDIR.get());
        return jar != null ? List.of(jar).stream() : java.util.stream.Stream.empty();
    }

    @Override
    public String name() {
        return "silicium mod for this game version";
    }

    @Override
    public void initArguments(Map<String, ?> arguments) {
    }
}
