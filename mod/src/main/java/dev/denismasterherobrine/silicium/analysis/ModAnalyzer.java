package dev.denismasterherobrine.silicium.analysis;

import java.nio.file.Path;

public final class ModAnalyzer {
    private ModAnalyzer() {
    }

    public static ModAnalysis run(Path cacheFile, boolean useCache) {
        ModJarScanner.Result result = ModJarScanner.scanAll(cacheFile, useCache);
        return new ModAnalysis(result.reports(), result.scannedFiles(), result.cachedFiles(), result.millis());
    }
}
