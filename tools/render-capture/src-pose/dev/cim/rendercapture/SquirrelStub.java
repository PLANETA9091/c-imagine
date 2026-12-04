package dev.cim.rendercapture;

import java.lang.reflect.Field;
import samebutdifferent.ecologics.entity.Squirrel;
import sun.misc.Unsafe;

/**
 * Minimal stand-in for an Ecologics squirrel: the only entity member that
 * {@code SquirrelModel.setupAnim} reads is {@code isBaby()} (javap: two call sites, both
 * {@code invokevirtual Squirrel.isBaby()Z}; no other member of the entity is touched).
 *
 * <p>No world, no level and no registry entry is needed. The instance is created with
 * {@code Unsafe.allocateInstance}, so the constructor (which needs a Level) does not run. The
 * override returns a field, so the model reads exactly what it would read from a real entity.
 */
public final class SquirrelStub extends Squirrel {

    private boolean baby;

    private SquirrelStub() {
        super(null, null); // never run: instances come from allocate()
    }

    /** Creates an instance without running any constructor. */
    public static SquirrelStub allocate(boolean baby) {
        try {
            Field f = Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            Unsafe unsafe = (Unsafe) f.get(null);
            SquirrelStub s = (SquirrelStub) unsafe.allocateInstance(SquirrelStub.class);
            s.baby = baby;
            return s;
        } catch (ReflectiveOperationException e) { // includes InstantiationException
            throw new IllegalStateException("cannot allocate stub", e);
        }
    }

    @Override
    public boolean isBaby() {
        return baby;
    }
}
