package dev.denismasterherobrine.silicium.recipe;

import java.util.List;
import java.util.Map;
//? if recipesync {
import dev.denismasterherobrine.silicium.core.Background;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.report.Benchmark;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
//?}

// In singleplayer the client keeps the recipes its own server sent instead of the copies it decoded.
public final class SharedRecipes {
    //? if recipesync {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int SAMPLES = 4000;

    // ofWorld: the recipes with something of the server's own registries, which the client's are not equal to.
    private record Sent(List<RecipeHolder<?>> recipes, CompletableFuture<BitSet> ofWorld) {
    }

    // A loader can send several lists, one for each serializer.
    private static final Map<Object, Sent> SENT = new ConcurrentHashMap<>();
    private static final AtomicBoolean REPORT_PLANNED = new AtomicBoolean();
    private static volatile int received;
    private static volatile int shared;
    private static volatile int ofWorld;
    private static int compared;
    private static int different;
    private static int unreadable;

    // Called for every recipe packet; the client's decoder creates its packets on a network thread.
    public static void created(List<RecipeHolder<?>> recipes) {
        IntegratedServer server = Minecraft.getInstance() != null ? Minecraft.getInstance().getSingleplayerServer() : null;
        if (server == null || !server.isSameThread() || recipes.isEmpty() || !FeatureManager.isEnabled(Feature.RECIPE_SHARING)) {
            return;
        }
        Sent before = SENT.get(key(recipes));
        if (before != null && same(before.recipes(), recipes)) {
            return;
        }
        RegistryAccess registries = server.registryAccess();
        SENT.put(key(recipes), new Sent(recipes, CompletableFuture.supplyAsync(() -> ofWorld(recipes, registries))));
    }

    public static List<RecipeHolder<?>> share(List<RecipeHolder<?>> decoded, RegistryAccess registries) {
        Sent sent = decoded.isEmpty() ? null : SENT.remove(key(decoded));
        if (sent == null || Minecraft.getInstance().getSingleplayerServer() == null || decoded.size() != sent.recipes().size()) {
            return decoded;
        }
        BitSet own;
        try {
            own = sent.ofWorld().join();
        } catch (RuntimeException e) {
            LOGGER.warn("[Silicium] Could not check the server's recipes; the client keeps its copies", e);
            return decoded;
        }
        List<RecipeHolder<?>> result = new ArrayList<>(decoded.size());
        int step = Math.max(1, decoded.size() / SAMPLES);
        int same = 0;
        for (int i = 0; i < decoded.size(); i++) {
            RecipeHolder<?> copy = decoded.get(i);
            RecipeHolder<?> original = sent.recipes().get(i);
            if (!own.get(i) && copy.id().equals(original.id()) && copy.value().getClass() == original.value().getClass()) {
                if (Benchmark.SELFTEST && registries != null && i % step == 0) {
                    compare(copy, original, registries);
                }
                result.add(original);
                same++;
            } else {
                result.add(copy);
            }
        }
        received += decoded.size();
        shared += same;
        ofWorld += own.cardinality();
        // Fabric's packet has a list for every serializer.
        if (REPORT_PLANNED.compareAndSet(false, true)) {
            Background.schedule(() -> {
                REPORT_PLANNED.set(false);
                if (received > 0) {
                    LOGGER.info("[Silicium] The client uses {} of the {} recipes of its own server instead of a copy", shared, received);
                }
            }, 1, TimeUnit.SECONDS);
        }
        return result;
    }

    // Also called when a world closes: must not keep the server's recipes.
    public static void forget() {
        SENT.clear();
        received = 0;
        shared = 0;
        ofWorld = 0;
    }

    // The same for the list that was sent and the one that was decoded.
    private static Object key(List<RecipeHolder<?>> recipes) {
        return recipes.get(0).value().getSerializer();
    }

    private static boolean same(List<RecipeHolder<?>> first, List<RecipeHolder<?>> second) {
        return first.size() == second.size() && IntStream.range(0, first.size()).allMatch(i -> first.get(i) == second.get(i));
    }

    private static BitSet ofWorld(List<RecipeHolder<?>> recipes, RegistryAccess registries) {
        BitSet found = new BitSet(recipes.size());
        IntStream.of(IntStream.range(0, recipes.size()).parallel().filter(i -> ofWorld(recipes.get(i), registries)).toArray()).forEach(found::set);
        return found;
    }

    // Written and read back: whatever looks into a registry of the world does so in one of the two.
    private static boolean ofWorld(RecipeHolder<?> recipe, RegistryAccess registries) {
        WatchedRegistries watched = new WatchedRegistries(registries);
        RegistryFriendlyByteBuf buffer = buffer(watched);
        try {
            RecipeHolder.STREAM_CODEC.encode(buffer, recipe);
            RecipeHolder.STREAM_CODEC.decode(buffer);
            return watched.askedForWorld();
        } catch (RuntimeException e) {
            return true;
        } finally {
            buffer.release();
        }
    }

    private static void compare(RecipeHolder<?> copy, RecipeHolder<?> original, RegistryAccess registries) {
        try {
            compared++;
            byte[] first = encode(copy, registries);
            byte[] second = encode(original, registries);
            // Entries of a hash map are written in any order.
            if (!Arrays.equals(first, second) && !Arrays.equals(sorted(first), sorted(second))) {
                different++;
                LOGGER.warn("[Silicium] Self-test: recipe {} is written differently by server and client", original.id());
            }
        } catch (RuntimeException e) {
            unreadable++;
        }
    }

    private static byte[] encode(RecipeHolder<?> recipe, RegistryAccess registries) {
        RegistryFriendlyByteBuf buffer = buffer(registries);
        try {
            RecipeHolder.STREAM_CODEC.encode(buffer, recipe);
            return ByteBufUtil.getBytes(buffer);
        } finally {
            buffer.release();
        }
    }

    private static byte[] sorted(byte[] bytes) {
        byte[] sorted = bytes.clone();
        Arrays.sort(sorted);
        return sorted;
    }

    private static RegistryFriendlyByteBuf buffer(RegistryAccess registries) {
        //? if neoforge {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), registries, net.neoforged.neoforge.network.connection.ConnectionType.NEOFORGE);
        //?} else {
        /*return new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
        *///?}
    }

    public static List<String> selfTest() {
        if (received == 0) {
            return List.of("recipes: not shared");
        }
        return List.of(String.format(Locale.ROOT, "recipes: %d of %d shared with the server (%d use a registry of the world), %d compared, %d mismatched, "
                + "%d could not be compared", shared, received, ofWorld, compared, different, unreadable));
    }

    public static void addFigures(Map<String, Object> result) {
        result.put("recipesReceived", received);
        result.put("recipesShared", shared);
    }
    //?} else {
    /*public static void forget() {
    }

    public static List<String> selfTest() {
        return List.of();
    }

    public static void addFigures(Map<String, Object> result) {
    }
    *///?}

    private SharedRecipes() {
    }
}
