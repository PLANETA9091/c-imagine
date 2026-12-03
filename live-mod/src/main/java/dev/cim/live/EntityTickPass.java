package dev.cim.live;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * One layer tick over the entities a placement made (the layer-only store): each live entity ticks once,
 * an entity that is removed (before or during its tick) is handed back for the store to drop, and a
 * throwing tick is contained. The first failure of a class is reported through the hook, once per class
 * (the same rule as the block-entity guard in {@link LiveProtocol}); the entity keeps its slot and ticks
 * again on the next pass.
 *
 * <p>Pure: no Minecraft types, so the rule is tested without a server.
 */
final class EntityTickPass<T> {

    /** What the pass asks of an entity; the Minecraft adapter lives in {@link LiveProtocol}. */
    interface Hooks<T> {
        boolean removed(T entity);

        void tick(T entity);

        String classOf(T entity);

        void firstFailure(String className, Throwable cause);
    }

    /** The counts of one pass and the entities that left the store (removed before or during their tick). */
    record Result<T>(int ticked, int failed, List<T> removed) {
    }

    private final Set<String> reported;

    /** {@code reported} is shared by every pass of one layer, so a class is reported once per run. */
    EntityTickPass(Set<String> reported) {
        this.reported = reported;
    }

    Result<T> run(Collection<T> entities, Hooks<T> hooks) {
        int ticked = 0;
        int failed = 0;
        List<T> removed = new ArrayList<>();
        for (T entity : entities) {
            if (hooks.removed(entity)) {
                removed.add(entity);
                continue;
            }
            try {
                hooks.tick(entity);
                ticked++;
            } catch (Throwable t) {
                failed++;
                String cls = hooks.classOf(entity);
                if (reported.add(cls)) {
                    hooks.firstFailure(cls, t);
                }
            }
            if (hooks.removed(entity)) {
                removed.add(entity);
            }
        }
        return new Result<>(ticked, failed, removed);
    }
}
