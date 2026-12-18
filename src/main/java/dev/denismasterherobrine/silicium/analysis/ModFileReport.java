package dev.denismasterherobrine.silicium.analysis;

import java.util.List;

public record ModFileReport(
        String key,
        String fileName,
        List<String> modIds,
        int classCount,
        List<ScanHit> hits,
        List<MixinDecl> mixins,
        String error) {

    public String primaryModId() {
        return this.modIds.isEmpty() ? "?" : this.modIds.getFirst();
    }
}
