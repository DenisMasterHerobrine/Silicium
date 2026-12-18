package dev.denismasterherobrine.silicium.model;

import java.util.AbstractMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.UnbakedModel;

public final class LazyTopLevelModels extends AbstractMap<ModelResourceLocation, UnbakedModel> {
    private final Map<ModelResourceLocation, UnbakedModel> kept = new HashMap<>();
    private final Map<ModelResourceLocation, UnbakedModel> rebuilt = new HashMap<>();
    private final Function<ModelResourceLocation, Map<ModelResourceLocation, UnbakedModel>> rebuild;

    public LazyTopLevelModels(Function<ModelResourceLocation, Map<ModelResourceLocation, UnbakedModel>> rebuild,
                              Map<ModelResourceLocation, UnbakedModel> kept) {
        this.rebuild = rebuild;
        this.kept.putAll(kept);
    }

    @Override
    public synchronized UnbakedModel get(Object key) {
        if (!(key instanceof ModelResourceLocation location)) {
            return null;
        }
        UnbakedModel model = this.kept.get(location);
        if (model != null) {
            return model;
        }
        model = this.rebuilt.get(location);
        if (model == null && !this.rebuilt.containsKey(location)) {
            Map<ModelResourceLocation, UnbakedModel> built = this.rebuild.apply(location);
            built.forEach((sibling, siblingModel) -> {
                if (!this.kept.containsKey(sibling)) {
                    this.rebuilt.put(sibling, siblingModel);
                }
            });
            model = built.get(location);
            if (model == null) {
                this.rebuilt.put(location, null);
            }
        }
        return model;
    }

    @Override
    public boolean containsKey(Object key) {
        return this.get(key) != null;
    }

    @Override
    public synchronized UnbakedModel put(ModelResourceLocation key, UnbakedModel value) {
        UnbakedModel previous = this.rebuilt.remove(key);
        UnbakedModel replaced = this.kept.put(key, value);
        return replaced != null ? replaced : previous;
    }

    @Override
    public synchronized int size() {
        return this.kept.size() + this.rebuilt.size();
    }

    public synchronized int releaseRebuilt() {
        int count = this.rebuilt.size();
        this.rebuilt.clear();
        return count;
    }

    @Override
    public synchronized Set<Entry<ModelResourceLocation, UnbakedModel>> entrySet() {
        Map<ModelResourceLocation, UnbakedModel> copy = new HashMap<>(this.kept);
        this.rebuilt.forEach((location, model) -> {
            if (model != null) {
                copy.put(location, model);
            }
        });
        return copy.entrySet();
    }
}
