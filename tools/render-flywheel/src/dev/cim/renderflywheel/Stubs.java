package dev.cim.renderflywheel;

import java.lang.reflect.Field;
import java.util.function.Supplier;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * Harness stubs, each one forced by a failure seen while running (see the design doc, Stage 4 result).
 *
 * <p>Block constructors call {@code BuiltInRegistries.BLOCK.createIntrusiveHolder}, which throws
 * "Registry is already frozen" after bootstrap. Create's blocks are normally registered by its mod
 * constructor, which this harness does not run. This stub clears the registry's frozen flag for the
 * duration of one constructor call, then restores it. The block is not added to the registry map.
 */
public final class Stubs {

    private static final Field FROZEN;

    static {
        try {
            FROZEN = MappedRegistry.class.getDeclaredField("frozen");
            FROZEN.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private Stubs() {}

    public static <T> T unfrozenBlockRegistry(Supplier<T> constructor) {
        return unfrozen(BuiltInRegistries.BLOCK, constructor);
    }

    public static <T> T unfrozenBlockEntityTypeRegistry(Supplier<T> constructor) {
        return unfrozen(BuiltInRegistries.BLOCK_ENTITY_TYPE, constructor);
    }

    private static synchronized <T> T unfrozen(Object registry, Supplier<T> constructor) {
        MappedRegistry<?> r = (MappedRegistry<?>) registry;
        try {
            FROZEN.setBoolean(r, false);
            return constructor.get();
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        } finally {
            try {
                FROZEN.setBoolean(r, true);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
