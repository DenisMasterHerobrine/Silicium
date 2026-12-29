package dev.denismasterherobrine.silicium.model;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.locks.ReentrantLock;
import net.minecraft.client.resources.model.ModelBakery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class BakeryLock {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String MODERNFIX = "mfix$getLock";
    private static final MethodHandle MODERNFIX_LOCK = modernFixLock();

    private BakeryLock() {
    }

    public static ReentrantLock of(ModelBakery bakery) {
        if (MODERNFIX_LOCK != null) {
            try {
                ReentrantLock lock = (ReentrantLock) MODERNFIX_LOCK.invokeExact(bakery);
                if (lock != null) {
                    return lock;
                }
            } catch (Throwable t) {
                LOGGER.warn("[Silicium] ModernFix: its model lock could not be read ({})", t.toString());
            }
        }
        return new ReentrantLock();
    }

    private static MethodHandle modernFixLock() {
        try {
            return MethodHandles.publicLookup().findVirtual(ModelBakery.class, MODERNFIX, MethodType.methodType(ReentrantLock.class));
        } catch (NoSuchMethodException e) {
            return null;
        } catch (IllegalAccessException | RuntimeException | LinkageError e) {
            LOGGER.warn("[Silicium] ModernFix: its model lock is out of reach ({})", e.toString());
            return null;
        }
    }
}
