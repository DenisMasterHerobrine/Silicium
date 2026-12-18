package dev.denismasterherobrine.silicium.analysis;

public record ScanHit(String probeId, String modId, String className, Kind kind, String detail) {
    public static final String IN_MIXIN = "mixin";

    public enum Kind {
        DIRECT,
        REFLECTION,
        MIXIN
    }

    public boolean inMixin() {
        return IN_MIXIN.equals(this.detail);
    }

    public String describe() {
        String what = switch (this.kind) {
            case DIRECT -> this.inMixin() ? "references (from mixin code)" : "references";
            case REFLECTION -> "accesses by reflection";
            case MIXIN -> "mixes into";
        };
        String suffix = this.detail.isEmpty() || this.inMixin() ? "" : " [" + this.detail + "]";
        return this.modId + " (" + this.className.replace('/', '.') + ") " + what + " " + this.probeId + suffix;
    }
}
