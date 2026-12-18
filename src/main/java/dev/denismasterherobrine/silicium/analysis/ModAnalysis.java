package dev.denismasterherobrine.silicium.analysis;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public final class ModAnalysis {
    private final List<ModFileReport> files;
    private final int scannedFiles;
    private final int cachedFiles;
    private final long millis;

    ModAnalysis(List<ModFileReport> files, int scannedFiles, int cachedFiles, long millis) {
        this.files = List.copyOf(files);
        this.scannedFiles = scannedFiles;
        this.cachedFiles = cachedFiles;
        this.millis = millis;
    }

    public List<ModFileReport> files() {
        return this.files;
    }

    public boolean hasMod(String modId) {
        for (ModFileReport file : this.files) {
            if (file.modIds().contains(modId)) {
                return true;
            }
        }
        return false;
    }

    public int scannedFiles() {
        return this.scannedFiles;
    }

    public int cachedFiles() {
        return this.cachedFiles;
    }

    public long millis() {
        return this.millis;
    }

    public int totalClasses() {
        return this.files.stream().mapToInt(ModFileReport::classCount).sum();
    }

    public int totalMixins() {
        return this.files.stream().mapToInt(file -> file.mixins().size()).sum();
    }

    public List<ScanHit> hits(Probe probe, ScanHit.Kind... kinds) {
        Set<ScanHit.Kind> wanted = kinds.length == 0 ? EnumSet.allOf(ScanHit.Kind.class) : EnumSet.of(kinds[0], kinds);
        List<ScanHit> out = new ArrayList<>();
        for (ModFileReport file : this.files) {
            for (ScanHit hit : file.hits()) {
                if (hit.probeId().equals(probe.id()) && wanted.contains(hit.kind())) {
                    out.add(hit);
                }
            }
        }
        return out;
    }

    public Map<String, List<MixinDecl>> mixinsByTarget() {
        Map<String, List<MixinDecl>> out = new TreeMap<>();
        for (ModFileReport file : this.files) {
            for (MixinDecl mixin : file.mixins()) {
                for (String target : mixin.targets()) {
                    out.computeIfAbsent(target, k -> new ArrayList<>()).add(mixin);
                }
            }
        }
        return out;
    }

    public List<MixinDecl> mixinsTargeting(String internalName) {
        return this.mixinsByTarget().getOrDefault(internalName, List.of());
    }
}
