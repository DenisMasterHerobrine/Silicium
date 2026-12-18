package dev.denismasterherobrine.silicium.analysis;

import java.util.List;

public record MixinDecl(String modId, String mixinClass, List<String> targets) {
}
