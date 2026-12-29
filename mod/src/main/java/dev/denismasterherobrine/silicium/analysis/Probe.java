package dev.denismasterherobrine.silicium.analysis;

import java.util.Set;

public record Probe(String id, Set<String> owners, String member, Kind kind) {
    public enum Kind {
        FIELD,
        METHOD,
        NAME
    }
}
