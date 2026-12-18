package dev.denismasterherobrine.silicium.client;

import dev.denismasterherobrine.silicium.compat.confluence.SharedBiomes;
import dev.denismasterherobrine.silicium.compat.tacz.TaczFiles;
import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
import dev.denismasterherobrine.silicium.search.SearchTreeRelease;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LoadingOverlay;

final class ClientMemoryReturn {
    private static final int INACTIVE_TICKS = 20 * 20;
    private static final int PAUSED_TICKS = 20 * 60;

    private static boolean wasLoading;
    private static boolean startedUp;
    private static boolean wasInWorld;
    private static int inactiveTicks;
    private static int pausedTicks;

    private ClientMemoryReturn() {
    }

    static void tick(Minecraft minecraft) {
        boolean loading = minecraft.getOverlay() instanceof LoadingOverlay;
        if (loading != wasLoading) {
            wasLoading = loading;
            if (loading) {
                MemoryReturn.loadingStarted();
            } else {
                MemoryReturn.loadingFinished(startedUp ? "reloading resources" : "start-up");
                startedUp = true;
            }
        }
        boolean inWorld = minecraft.level != null;
        if (wasInWorld && !inWorld && !loading) {
            SharedBiomes.clear();
            SearchTreeRelease.release();
            TaczFiles.worldLeft();
            MemoryReturn.released("leaving the world");
        }
        wasInWorld = inWorld;
        if (loading) {
            inactiveTicks = 0;
            pausedTicks = 0;
            return;
        }
        SearchTreeRelease.tick(minecraft);
        TaczFiles.tick();
        inactiveTicks = minecraft.isWindowActive() ? 0 : inactiveTicks + 1;
        if (inactiveTicks == INACTIVE_TICKS) {
            MemoryReturn.idle("the game window became inactive");
        }
        pausedTicks = minecraft.isPaused() ? pausedTicks + 1 : 0;
        if (pausedTicks == PAUSED_TICKS) {
            MemoryReturn.idle("the game was paused");
        }
    }
}
