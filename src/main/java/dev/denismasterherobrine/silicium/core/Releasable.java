package dev.denismasterherobrine.silicium.core;

public interface Releasable {
    enum Cost {
        FREE,
        CHEAP,
        HITCH
    }

    String name();

    Cost cost();

    String release();

    static Releasable of(String name, Cost cost, java.util.function.Supplier<String> release) {
        return new Releasable() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public Cost cost() {
                return cost;
            }

            @Override
            public String release() {
                return release.get();
            }
        };
    }
}
