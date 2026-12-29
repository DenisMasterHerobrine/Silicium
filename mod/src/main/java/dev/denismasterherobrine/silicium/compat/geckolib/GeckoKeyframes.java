package dev.denismasterherobrine.silicium.compat.geckolib;

import dev.denismasterherobrine.silicium.core.Feature;
import dev.denismasterherobrine.silicium.core.FeatureManager;
import dev.denismasterherobrine.silicium.core.UnsafeAccess;
import dev.denismasterherobrine.silicium.intern.ValueInterner;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.reflect.RecordComponent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class GeckoKeyframes {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final String CONSTANT = "software.bernie.geckolib.loading.math.value.Constant";
    private static final ValueInterner CONSTANTS = new ValueInterner();

    private static volatile Class<?> constantClass;
    private static volatile MethodHandle constantValue;
    private static volatile boolean failed;

    private GeckoKeyframes() {
    }

    public static Object value(Object value) {
        if (value == null || failed) {
            return value;
        }
        Class<?> type = constantClass;
        if (type == null) {
            if (!value.getClass().getName().equals(CONSTANT) || (type = init(value.getClass())) == null) {
                return value;
            }
        }
        if (value.getClass() != type || !enabled()) {
            return value;
        }
        try {
            double number = (double) constantValue.invokeExact(value);
            return CONSTANTS.intern(Double.doubleToRawLongBits(number), value);
        } catch (Throwable t) {
            failed = true;
            return value;
        }
    }

    private static boolean enabled() {
        FeatureManager.Status status = FeatureManager.peek(Feature.GECKOLIB_COMPAT);
        return status != null && status.enabled() && !FeatureManager.isRuntimeDisabled(Feature.GECKOLIB_COMPAT);
    }

    private static synchronized Class<?> init(Class<?> type) {
        if (constantClass != null || failed) {
            return constantClass;
        }
        RecordComponent[] components = type.getRecordComponents();
        if (components == null || components.length != 1 || components[0].getType() != double.class) {
            failed = true;
            FeatureManager.disableAtRuntime(Feature.GECKOLIB_COMPAT, "GeckoLib's Constant is no longer a record of one number");
            return null;
        }
        try {
            constantValue = UnsafeAccess.trustedLookup().unreflect(components[0].getAccessor())
                    .asType(MethodType.methodType(double.class, Object.class));
            constantClass = type;
            return type;
        } catch (ReflectiveOperationException | RuntimeException e) {
            failed = true;
            FeatureManager.disableAtRuntime(Feature.GECKOLIB_COMPAT, "GeckoLib's Constant cannot be read: " + e);
            return null;
        }
    }

    public static void loadingFinished() {
        int distinct = CONSTANTS.clear();
        if (distinct > 0) {
            LOGGER.info("[Silicium] GeckoLib: keyframes share {} distinct constants ({} of {} constants loaded so far were duplicates)",
                    distinct, CONSTANTS.shared(), CONSTANTS.seen());
        }
    }

    public static long shared() {
        return CONSTANTS.shared();
    }
}
