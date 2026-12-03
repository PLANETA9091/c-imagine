package dev.cim.live;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;

/** The layer's per-tick rule for its own mod entities: tick once, drop the removed, contain the failing. */
final class EntityTickPassTest {

    /** A stand-in entity: counts its ticks, can remove itself, can throw. */
    private static final class Fake {
        final String cls;
        boolean removed;
        boolean removeOnTick;
        boolean throwOnTick;
        int ticks;

        Fake(String cls) {
            this.cls = cls;
        }
    }

    private static final EntityTickPass.Hooks<Fake> HOOKS = new EntityTickPass.Hooks<>() {
        @Override
        public boolean removed(Fake e) {
            return e.removed;
        }

        @Override
        public void tick(Fake e) {
            e.ticks++;
            if (e.removeOnTick) {
                e.removed = true;
            }
            if (e.throwOnTick) {
                throw new IllegalStateException("missing facade member");
            }
        }

        @Override
        public String classOf(Fake e) {
            return e.cls;
        }

        @Override
        public void firstFailure(String className, Throwable cause) {
            REPORTED_CLASSES.add(className);
        }
    };

    private static final List<String> REPORTED_CLASSES = new ArrayList<>();

    @Test
    void everyLiveEntityTicksOnce() {
        Fake a = new Fake("a.A");
        Fake b = new Fake("b.B");
        EntityTickPass<Fake> pass = new EntityTickPass<>(ConcurrentHashMap.newKeySet());
        EntityTickPass.Result<Fake> r = pass.run(List.of(a, b), HOOKS);
        assertEquals(1, a.ticks);
        assertEquals(1, b.ticks);
        assertEquals(2, r.ticked());
        assertEquals(0, r.failed());
        assertTrue(r.removed().isEmpty());
    }

    @Test
    void removedEntityIsNotTickedAndIsHandedBack() {
        Fake gone = new Fake("a.A");
        gone.removed = true;
        EntityTickPass<Fake> pass = new EntityTickPass<>(ConcurrentHashMap.newKeySet());
        EntityTickPass.Result<Fake> r = pass.run(List.of(gone), HOOKS);
        assertEquals(0, gone.ticks);
        assertEquals(0, r.ticked());
        assertEquals(1, r.removed().size());
        assertSame(gone, r.removed().get(0));
    }

    @Test
    void entityRemovedDuringItsTickIsHandedBack() {
        Fake dying = new Fake("a.A");
        dying.removeOnTick = true;
        EntityTickPass<Fake> pass = new EntityTickPass<>(ConcurrentHashMap.newKeySet());
        EntityTickPass.Result<Fake> r = pass.run(List.of(dying), HOOKS);
        assertEquals(1, dying.ticks);
        assertEquals(1, r.ticked());
        assertEquals(List.of(dying), r.removed());
    }

    @Test
    void failingTickIsContainedKeepsEntityAndReportsOncePerClass() {
        Set<String> reported = ConcurrentHashMap.newKeySet();
        REPORTED_CLASSES.clear();
        Fake broken = new Fake("c.C");
        broken.throwOnTick = true;
        Fake brokenToo = new Fake("c.C");
        brokenToo.throwOnTick = true;
        Fake fine = new Fake("d.D");
        EntityTickPass<Fake> pass = new EntityTickPass<>(reported);
        EntityTickPass.Result<Fake> first = pass.run(List.of(broken, brokenToo, fine), HOOKS);
        assertEquals(2, first.failed());
        assertEquals(1, first.ticked());
        assertTrue(first.removed().isEmpty(), "a failing entity stays in the store");
        assertEquals(List.of("c.C"), REPORTED_CLASSES, "reported once per class");

        EntityTickPass.Result<Fake> second = pass.run(List.of(broken, fine), HOOKS);
        assertEquals(2, broken.ticks, "the failing entity ticks again on the next pass");
        assertEquals(1, second.failed());
        assertEquals(List.of("c.C"), REPORTED_CLASSES, "a later failure of the same class is not reported again");
    }
}
