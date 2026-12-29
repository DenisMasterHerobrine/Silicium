package dev.denismasterherobrine.silicium.platform;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
//? if fabric {
/*import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModDependency;
import net.fabricmc.loader.api.metadata.ModOrigin;
*///?} else {
import java.lang.reflect.Field;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.moddiscovery.ModFile;
import net.neoforged.fml.loading.moddiscovery.ModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;
//?}

// Everything Silicium asks the mod loader. Must not reference game classes.
public final class Platform {
    //? if fabric {
    /*public static final String LOADER = "fabric";
    *///?} elif forge {
    /*public static final String LOADER = "forge";
    *///?} else {
    public static final String LOADER = "neoforge";
    //?}

    private Platform() {
    }

    public static Path gameDir() {
        //? if fabric {
        /*return FabricLoader.getInstance().getGameDir();
        *///?} else {
        return FMLPaths.GAMEDIR.get();
        //?}
    }

    public static Path configDir() {
        //? if fabric {
        /*return FabricLoader.getInstance().getConfigDir();
        *///?} else {
        return FMLPaths.CONFIGDIR.get();
        //?}
    }

    public static Path modsDir() {
        return gameDir().resolve("mods");
    }

    public static boolean client() {
        //? if fabric {
        /*return FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT;
        *///?} elif >=1.21.11 {
        /*return FMLLoader.getCurrent().getDist().isClient();
        *///?} else {
        return FMLLoader.getDist().isClient();
        //?}
    }

    public static boolean modLoaded(String id) {
        //? if fabric {
        /*return FabricLoader.getInstance().isModLoaded(id);
        *///?} elif >=1.21.11 {
        /*return FMLLoader.getCurrent().getLoadingModList().getModFileById(id) != null;
        *///?} else {
        return FMLLoader.getLoadingModList().getModFileById(id) != null;
        //?}
    }

    public static void behaveLikeProduction() throws Throwable {
        //? if !fabric {
        Field production = FMLLoader.class.getDeclaredField("production");
        //? if >=1.21.11 {
        /*UnsafeAccess.trustedLookup().unreflectSetter(production).invoke(FMLLoader.getCurrent(), true);
        *///?} else {
        UnsafeAccess.trustedLookup().unreflectSetter(production).invoke(true);
        //?}
        //?}
    }

    public static List<LoadedMod> mods() {
        List<LoadedMod> mods = new ArrayList<>();
        //? if fabric {
        /*for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            Set<String> required = new HashSet<>();
            for (ModDependency dependency : mod.getMetadata().getDependencies()) {
                if (dependency.getKind() == ModDependency.Kind.DEPENDS) {
                    required.add(dependency.getModId());
                }
            }
            List<String> ids = new ArrayList<>();
            ids.add(mod.getMetadata().getId());
            ids.addAll(mod.getMetadata().getProvides());
            Path file = mod.getOrigin().getKind() == ModOrigin.Kind.PATH && mod.getOrigin().getPaths().size() == 1
                    ? mod.getOrigin().getPaths().get(0) : null;
            String name = file != null ? file.getFileName().toString() : mod.getMetadata().getId() + "-" + mod.getMetadata().getVersion().getFriendlyString();
            mods.add(new FabricMod(mod, ids, required, name, file));
        }
        *///?} else {
        //? if >=1.21.11 {
        /*for (ModFileInfo info : FMLLoader.getCurrent().getLoadingModList().getModFiles()) {
        *///?} else {
        for (ModFileInfo info : FMLLoader.getLoadingModList().getModFiles()) {
        //?}
            Set<String> required = new HashSet<>();
            for (IModInfo mod : info.getMods()) {
                for (IModInfo.ModVersion dependency : mod.getDependencies()) {
                    //? if forge {
                    /*if (dependency.isMandatory()) {
                    *///?} else {
                    if (dependency.getType() == IModInfo.DependencyType.REQUIRED) {
                    //?}
                        required.add(dependency.getModId());
                    }
                }
            }
            ModFile file = (ModFile) info.getFile();
            mods.add(new FmlMod(file, info.getMods().stream().map(IModInfo::getModId).toList(), required, file.getFileName(), file.getFilePath()));
        }
        //?}
        return mods;
    }

    //? if fabric {
    /*private static final class FabricMod extends LoadedMod {
        private final ModContainer mod;

        FabricMod(ModContainer mod, List<String> ids, Set<String> required, String fileName, Path file) {
            super(List.copyOf(ids), required, fileName, file);
            this.mod = mod;
        }

        @Override
        protected void visitContents(Visitor visitor) throws IOException {
            for (Path root : this.mod.getRootPaths()) {
                visitTree(root, visitor);
            }
        }
    }
    *///?} else {
    private static final class FmlMod extends LoadedMod {
        private final ModFile modFile;

        FmlMod(ModFile modFile, List<String> ids, Set<String> required, String fileName, Path file) {
            super(ids, required, fileName, file);
            this.modFile = modFile;
        }

        @Override
        protected void visitContents(Visitor visitor) throws IOException {
            //? if >=1.21.11 {
            /*IOException[] failed = new IOException[1];
            this.modFile.getContents().visitContent((name, resource) -> {
                if (failed[0] == null) {
                    try {
                        visitor.file(name, resource::readAllBytes);
                    } catch (IOException e) {
                        failed[0] = e;
                    }
                }
            });
            if (failed[0] != null) {
                throw failed[0];
            }
            *///?} else {
            visitTree(this.modFile.getSecureJar().getRootPath(), visitor);
            //?}
        }
    }
    //?}
}
