package dev.denismasterherobrine.silicium.model;

import java.util.AbstractMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.Lock;
import java.util.function.Function;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.UnbakedModel;

public final class LazyTopLevelModels extends AbstractMap<ModelResourceLocation, UnbakedModel> {
    private final Map<ModelResourceLocation, UnbakedModel> kept = new HashMap<>();
    private final Map<ModelResourceLocation, UnbakedModel> rebuilt = new HashMap<>();
    private final Function<ModelResourceLocation, Map<ModelResourceLocation, UnbakedModel>> rebuild;
    private final Lock lock;

    public LazyTopLevelModels(Function<ModelResourceLocation, Map<ModelResourceLocation, UnbakedModel>> rebuild,
                              Map<ModelResourceLocation, UnbakedModel> kept, Lock lock) {
        this.rebuild = rebuild;
        this.lock = lock;
        this.kept.putAll(kept);
    }

    @Override
    public UnbakedModel get(Object key) {
        this.lock.lock();
        try {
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
        } finally {
            this.lock.unlock();
        }
    }

    @Override
    public boolean containsKey(Object key) {
        return this.get(key) != null;
    }

    @Override
    public UnbakedModel put(ModelResourceLocation key, UnbakedModel value) {
        this.lock.lock();
        try {
            UnbakedModel previous = this.rebuilt.remove(key);
            UnbakedModel replaced = this.kept.put(key, value);
            return replaced != null ? replaced : previous;
        } finally {
            this.lock.unlock();
        }
    }

    @Override
    public int size() {
        this.lock.lock();
        try {
            int size = this.kept.size();
            for (UnbakedModel model : this.rebuilt.values()) {
                if (model != null) {
                    size++;
                }
            }
            return size;
        } finally {
            this.lock.unlock();
        }
    }

    public int releaseRebuilt() {
        this.lock.lock();
        try {
            int count = this.rebuilt.size();
            this.rebuilt.clear();
            return count;
        } finally {
            this.lock.unlock();
        }
    }

    @Override
    public Set<Entry<ModelResourceLocation, UnbakedModel>> entrySet() {
        this.lock.lock();
        try {
            Map<ModelResourceLocation, UnbakedModel> copy = new HashMap<>(this.kept);
            this.rebuilt.forEach((location, model) -> {
                if (model != null) {
                    copy.put(location, model);
                }
            });
            return copy.entrySet();
        } finally {
            this.lock.unlock();
        }
    }
}
