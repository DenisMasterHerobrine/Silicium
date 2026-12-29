package dev.denismasterherobrine.silicium.report;

import dev.denismasterherobrine.silicium.analysis.ModAnalysis;
import dev.denismasterherobrine.silicium.analysis.ModFileReport;
import dev.denismasterherobrine.silicium.cache.CacheRelease;
import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.SiliciumBootstrap;
import dev.denismasterherobrine.silicium.ingredient.IngredientRelease;
import dev.denismasterherobrine.silicium.jvm.HeapAdvisor;
import dev.denismasterherobrine.silicium.jvm.MemoryGovernor;
import dev.denismasterherobrine.silicium.jvm.MemoryReturn;
import dev.denismasterherobrine.silicium.nested.NestedJars;
import dev.denismasterherobrine.silicium.structure.StructureUpgradeCache;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
//? if >=1.20.2 {
import net.minecraft.world.item.crafting.RecipeHolder;
//?}
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.block.Block;
import dev.denismasterherobrine.silicium.platform.Platform;

public final class MemoryReport {
    private static volatile Consumer<StringBuilder> clientSections;
    private static volatile Consumer<StringBuilder> clientSummary;

    private MemoryReport() {
    }

    public static void registerClientSections(Consumer<StringBuilder> summary, Consumer<StringBuilder> sections) {
        clientSummary = summary;
        clientSections = sections;
    }

    public static List<String> statusLines() {
        List<String> lines = new ArrayList<>();
        MemorySnapshot memory = MemorySnapshot.take();
        lines.add("Heap " + MemorySnapshot.mb(memory.heapUsed()) + " / " + MemorySnapshot.mb(memory.heapMax())
                + ", process " + MemorySnapshot.mb(memory.residentBytes()));
        for (Feature feature : Feature.values()) {
            FeatureManager.Status status = FeatureManager.status(feature);
            lines.add(feature.id() + ": " + status.source().text());
        }
        if (FeatureManager.isEnabled(Feature.MEMORY_RETURN)) {
            lines.addAll(MemoryReturn.statusLines());
        }
        lines.addAll(MemoryGovernor.statusLines());
        lines.addAll(NestedJars.statusLines());
        for (String advice : HeapAdvisor.advice()) {
            lines.add("Advice: " + advice);
        }
        if (FeatureManager.isEnabled(Feature.CACHE_RELEASE)) {
            lines.addAll(CacheRelease.statusLines());
        }
        lines.addAll(IngredientRelease.statusLines());
        lines.addAll(StructureUpgradeCache.statusLines());
        if (clientSummary != null) {
            StringBuilder summary = new StringBuilder();
            clientSummary.accept(summary);
            summary.toString().lines().filter(line -> !line.isBlank()).forEach(lines::add);
        }
        return lines;
    }

    public static Path write(MinecraftServer server, RecipeManager clientRecipes) throws IOException {
        String text = render(server, clientRecipes);
        Path dir = Platform.gameDir().resolve("silicium-reports");
        Files.createDirectories(dir);
        Path file = dir.resolve("memory-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")) + ".txt");
        Files.writeString(file, text, StandardCharsets.UTF_8);
        return file;
    }

    public static String render(MinecraftServer server, RecipeManager clientRecipes) {
        StringBuilder out = new StringBuilder();
        out.append("Silicium memory report - ").append(LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)).append("\n\n");

        MemorySnapshot memory = MemorySnapshot.afterGc();
        out.append("== JVM (after GC) ==\n");
        out.append("Heap used:        ").append(MemorySnapshot.mb(memory.heapUsed())).append('\n');
        out.append("Heap committed:   ").append(MemorySnapshot.mb(memory.heapCommitted())).append('\n');
        out.append("Heap max:         ").append(MemorySnapshot.mb(memory.heapMax())).append('\n');
        out.append("Metaspace:        ").append(MemorySnapshot.mb(memory.metaspaceUsed())).append('\n');
        out.append("Direct buffers:   ").append(MemorySnapshot.mb(memory.directBytes())).append('\n');
        out.append("Process resident: ").append(MemorySnapshot.mb(memory.residentBytes())).append('\n');
        for (String line : MemoryReturn.statusLines()) {
            out.append(line).append('\n');
        }
        out.append('\n');

        out.append("== Silicium ==\n");
        for (Feature feature : Feature.values()) {
            FeatureManager.Status status = FeatureManager.status(feature);
            out.append(feature.id()).append(": ").append(status.source().text()).append('\n');
        }
        if (clientSummary != null) {
            clientSummary.accept(out);
        }
        out.append('\n');

        if (clientSections != null) {
            clientSections.accept(out);
        }

        appendContent(out, server, clientRecipes);
        appendMixins(out);
        return out.toString();
    }

    private static void appendContent(StringBuilder out, MinecraftServer server, RecipeManager clientRecipes) {
        Map<String, long[]> byNamespace = new TreeMap<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            long[] row = byNamespace.computeIfAbsent(BuiltInRegistries.BLOCK.getKey(block).getNamespace(), k -> new long[4]);
            row[0]++;
            row[1] += block.getStateDefinition().getPossibleStates().size();
        }
        for (ResourceLocation item : BuiltInRegistries.ITEM.keySet()) {
            byNamespace.computeIfAbsent(item.getNamespace(), k -> new long[4])[2]++;
        }
        RecipeManager recipes = server != null ? server.getRecipeManager() : clientRecipes;
        if (recipes != null) {
            //? if >=1.21.11 {
            /*for (RecipeHolder<?> recipe : recipes.getRecipes()) {
                byNamespace.computeIfAbsent(recipe.id().identifier().getNamespace(), k -> new long[4])[3]++;
            *///?} elif >=1.21.2 {
            /*for (RecipeHolder<?> recipe : recipes.getRecipes()) {
                byNamespace.computeIfAbsent(recipe.id().location().getNamespace(), k -> new long[4])[3]++;
            *///?} elif >=1.20.2 {
            for (RecipeHolder<?> recipe : recipes.getRecipes()) {
                byNamespace.computeIfAbsent(recipe.id().getNamespace(), k -> new long[4])[3]++;
            //?} else {
            /*for (net.minecraft.world.item.crafting.Recipe<?> recipe : recipes.getRecipes()) {
                byNamespace.computeIfAbsent(recipe.getId().getNamespace(), k -> new long[4])[3]++;
            *///?}
            }
        }
        List<Map.Entry<String, long[]>> rows = new ArrayList<>(byNamespace.entrySet());
        rows.sort(Comparator.comparingLong((Map.Entry<String, long[]> e) -> e.getValue()[1] + e.getValue()[3]).reversed());
        out.append("== Content by mod ==\n");
        out.append(String.format(Locale.ROOT, "%-28s %8s %12s %8s %8s%n", "namespace", "blocks", "blockstates", "items", "recipes"));
        long[] total = new long[4];
        for (Map.Entry<String, long[]> row : rows) {
            long[] v = row.getValue();
            out.append(String.format(Locale.ROOT, "%-28s %8d %12d %8d %8d%n", row.getKey(), v[0], v[1], v[2], v[3]));
            for (int i = 0; i < 4; i++) {
                total[i] += v[i];
            }
        }
        out.append(String.format(Locale.ROOT, "%-28s %8d %12d %8d %8d%n%n", "TOTAL", total[0], total[1], total[2], total[3]));
    }

    private static void appendMixins(StringBuilder out) {
        ModAnalysis analysis = SiliciumBootstrap.analysis();
        if (analysis == null) {
            return;
        }
        Map<String, int[]> perMod = new HashMap<>();
        for (ModFileReport file : analysis.files()) {
            int[] row = perMod.computeIfAbsent(file.primaryModId(), k -> new int[2]);
            row[0] += file.classCount();
            row[1] += file.mixins().size();
        }
        List<Map.Entry<String, int[]>> rows = new ArrayList<>(perMod.entrySet());
        rows.sort(Comparator.comparingInt((Map.Entry<String, int[]> e) -> e.getValue()[1]).reversed()
                .thenComparing(Map.Entry::getKey));
        out.append("== Code by mod (static analysis) ==\n");
        out.append(String.format(Locale.ROOT, "%-32s %8s %8s%n", "mod", "classes", "mixins"));
        for (Map.Entry<String, int[]> row : rows) {
            out.append(String.format(Locale.ROOT, "%-32s %8d %8d%n", row.getKey(), row.getValue()[0], row.getValue()[1]));
        }
        out.append("\nSee logs/silicium-analysis.txt for the compatibility decisions.\n");
    }
}
