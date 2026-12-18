package dev.denismasterherobrine.silicium.search;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.SessionSearchTrees;
import net.minecraft.client.searchtree.FullTextSearchTree;
import net.minecraft.client.searchtree.IdSearchTree;
import net.minecraft.client.searchtree.SearchTree;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.CreativeModeTabSearchRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SearchTreeRelease {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int IDLE_TICKS = 20 * 60 * 5;
    private static int idleTicks;
    private static boolean screenOpen;

    private SearchTreeRelease() {
    }

    public static void tick(Minecraft minecraft) {
        boolean open = minecraft.screen instanceof CreativeModeInventoryScreen;
        if (open && !screenOpen) {
            rebuild(minecraft);
        }
        screenOpen = open;
        if (open) {
            idleTicks = 0;
        } else if (++idleTicks >= IDLE_TICKS) {
            idleTicks = 0;
            release();
        }
    }

    public static void release() {
        if (!FeatureManager.isEnabled(Feature.SEARCH_RELEASE)) {
            return;
        }
        try {
            int released = 0;
            for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
                if (!tab.hasSearchBar()) {
                    continue;
                }
                SessionSearchTrees.Key names = CreativeModeTabSearchRegistry.getNameSearchKey(tab);
                if (isIndex(CreativeModeTabSearchRegistry.getNameSearchTree(names))) {
                    CreativeModeTabSearchRegistry.putNameSearchTree(names, CompletableFuture.completedFuture(new Released(tab, false)));
                    released++;
                }
                SessionSearchTrees.Key tags = CreativeModeTabSearchRegistry.getTagSearchKey(tab);
                if (isIndex(CreativeModeTabSearchRegistry.getTagSearchTree(tags))) {
                    CreativeModeTabSearchRegistry.putTagSearchTree(tags, CompletableFuture.completedFuture(new Released(tab, true)));
                    released++;
                }
            }
            if (released > 0) {
                LOGGER.info("[Silicium] Released {} search indexes of the creative inventory, they are built again when it is opened", released);
            }
        } catch (RuntimeException | LinkageError e) {
            FeatureManager.disableAtRuntime(Feature.SEARCH_RELEASE, "releasing the creative search failed: " + e);
        }
    }

    private static boolean isIndex(CompletableFuture<SearchTree<ItemStack>> future) {
        if (!future.isDone() || future.isCompletedExceptionally()) {
            return false;
        }
        Class<?> type = future.join().getClass();
        return type == FullTextSearchTree.class || type == IdSearchTree.class;
    }

    private static boolean isReleased(CompletableFuture<SearchTree<ItemStack>> future) {
        return future.isDone() && !future.isCompletedExceptionally() && future.join() instanceof Released;
    }

    private static void rebuild(Minecraft minecraft) {
        ClientPacketListener connection = minecraft.getConnection();
        if (connection == null) {
            return;
        }
        for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
            if (tab.hasSearchBar()) {
                for (int i = 0; i < 2; i++) {
                    Released stand = new Released(tab, i == 1);
                    if (isReleased(stand.known())) {
                        stand.build(connection);
                    }
                }
            }
        }
    }

    private record Released(CreativeModeTab tab, boolean tags) implements SearchTree<ItemStack> {
        @Override
        public List<ItemStack> search(String text) {
            Minecraft minecraft = Minecraft.getInstance();
            SearchTree<ItemStack> index = minecraft.isSameThread() ? this.index(minecraft) : minecraft.submit(() -> this.index(minecraft)).join();
            return index.search(text);
        }

        private SearchTree<ItemStack> index(Minecraft minecraft) {
            ClientPacketListener connection = minecraft.getConnection();
            if (connection == null) {
                return SearchTree.empty();
            }
            idleTicks = 0;
            CompletableFuture<SearchTree<ItemStack>> known = this.known();
            if (isReleased(known)) {
                this.build(connection);
                known = this.known();
            }
            return known.join();
        }

        private CompletableFuture<SearchTree<ItemStack>> known() {
            return this.tags ? CreativeModeTabSearchRegistry.getTagSearchTree(CreativeModeTabSearchRegistry.getTagSearchKey(this.tab))
                    : CreativeModeTabSearchRegistry.getNameSearchTree(CreativeModeTabSearchRegistry.getNameSearchKey(this.tab));
        }

        private void build(ClientPacketListener connection) {
            List<ItemStack> items = List.copyOf(this.tab.getDisplayItems());
            if (this.tags) {
                connection.searchTrees().updateCreativeTags(items, CreativeModeTabSearchRegistry.getTagSearchKey(this.tab));
            } else {
                connection.searchTrees().updateCreativeTooltips(connection.registryAccess(), items, CreativeModeTabSearchRegistry.getNameSearchKey(this.tab));
            }
        }
    }
}
