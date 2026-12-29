package dev.denismasterherobrine.silicium.share;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.world.level.biome.Climate;

public final class ValueSharing {
    private static final int MAX_PARAMETERS = 1 << 18;
    private static final int MAX_PARAMETER_SPACES = 1 << 18;

    private static final Map<Climate.Parameter, Climate.Parameter> PARAMETERS = new ConcurrentHashMap<>();
    private static final Map<SpaceKey, Climate.Parameter[]> PARAMETER_SPACES = new ConcurrentHashMap<>();
    private static final LongAdder PARAMETERS_SHARED = new LongAdder();
    private static final LongAdder SPACES_SHARED = new LongAdder();
    private static volatile long lastUse;

    private record SpaceKey(Climate.Parameter[] space, int hash) {
        SpaceKey(Climate.Parameter[] space) {
            this(space, space.length * 31 + identityHash(space));
        }

        private static int identityHash(Object[] values) {
            int hash = 1;
            for (Object value : values) {
                hash = hash * 31 + System.identityHashCode(value);
            }
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof SpaceKey key) || key.hash != this.hash || key.space.length != this.space.length) {
                return false;
            }
            for (int i = 0; i < this.space.length; i++) {
                if (key.space[i] != this.space[i]) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public int hashCode() {
            return this.hash;
        }
    }

    private ValueSharing() {
    }

    public static Climate.Parameter parameter(Climate.Parameter parameter) {
        if (parameter == null) {
            return null;
        }
        lastUse = System.nanoTime();
        Climate.Parameter canonical = PARAMETERS.get(parameter);
        if (canonical == null) {
            if (PARAMETERS.size() >= MAX_PARAMETERS) {
                return parameter;
            }
            canonical = PARAMETERS.putIfAbsent(parameter, parameter);
            if (canonical == null) {
                return parameter;
            }
        }
        if (canonical != parameter) {
            PARAMETERS_SHARED.increment();
        }
        return canonical;
    }

    public static Climate.Parameter[] parameterSpace(Climate.Parameter[] space) {
        if (space == null) {
            return null;
        }
        for (int i = 0; i < space.length; i++) {
            space[i] = parameter(space[i]);
        }
        if (PARAMETER_SPACES.size() >= MAX_PARAMETER_SPACES) {
            return space;
        }
        Climate.Parameter[] canonical = PARAMETER_SPACES.putIfAbsent(new SpaceKey(space), space);
        if (canonical == null) {
            return space;
        }
        SPACES_SHARED.increment();
        return canonical;
    }

    public static void forgetIfIdle() {
        if ((!PARAMETERS.isEmpty() || !PARAMETER_SPACES.isEmpty()) && System.nanoTime() - lastUse > 60_000_000_000L) {
            PARAMETERS.clear();
            PARAMETER_SPACES.clear();
        }
    }

    public static void addBenchmarkFigures(Map<String, Object> result) {
        NamespaceSharing.addBenchmarkFigures(result);
        TemplateSharing.addBenchmarkFigures(result);
        BlockCacheSharing.addBenchmarkFigures(result);
        result.put("sharedClimateParameters", PARAMETERS_SHARED.sum());
        result.put("sharedClimateParametersDistinct", PARAMETERS.size());
        result.put("sharedClimateSpaces", SPACES_SHARED.sum());
    }

}
