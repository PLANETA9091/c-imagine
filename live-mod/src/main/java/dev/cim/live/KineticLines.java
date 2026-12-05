package dev.cim.live;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Speed and axis of kinetic block entities, reported in the tick reply for Paper's spin displays (spin runtime).
 *
 * Create is not a compile dependency of this mod, so the speed is read by reflection from the first
 * class in the block entity's superclass chain named {@link #KINETIC_BASE}: that is the one adapter
 * point. The axis is the block state's property named "axis" with {@code Direction.Axis} values, which
 * is how Create's kinetic blocks store it (no class name is needed for it).
 *
 * Reply lines (one per change, not per tick):
 * <pre>
 *   kinetic TAB x TAB y TAB z TAB blockId TAB speedRpm TAB axis        speed or axis changed (or first seen)
 *   kinetic-gone TAB x TAB y TAB z                                     a reported kinetic block is no longer tracked
 * </pre>
 * speedRpm is Java's Float.toString of {@code getSpeed()} (RPM, signed); axis is x, y or z.
 */
final class KineticLines {

    /** The one Create class this reads, by name; Create's kinetic block entities all extend it. */
    static final String KINETIC_BASE = "com.simibubi.create.content.kinetics.base.KineticBlockEntity";

    private static final Map<Class<?>, Method> SPEED_METHOD = new HashMap<>();
    /** The last line-signature reported per position (BlockPos.asLong). */
    private static final Map<Long, String> REPORTED = new HashMap<>();
    /** Positions observed in the current tick. */
    private static final Set<Long> SEEN = new HashSet<>();

    private KineticLines() {
    }

    /** The line for one kinetic block at x y z. Pure formatting, testable without a world. */
    static String kineticLine(int x, int y, int z, String blockId, float speed, String axis) {
        return "kinetic\t" + x + "\t" + y + "\t" + z + "\t" + blockId + "\t" + speed + "\t" + axis;
    }

    /** The line for a block that was kinetic and is no longer tracked. */
    static String goneLine(int x, int y, int z) {
        return "kinetic-gone\t" + x + "\t" + y + "\t" + z;
    }

    /** Starts a tick's observations. */
    static void begin() {
        SEEN.clear();
    }

    /** Observes the block entity at {@code pos}; appends a line to {@code out} when its speed or axis changed. */
    static void observe(StringBuilder out, BlockPos pos, BlockEntity be, BlockState state) {
        if (be == null || state == null) {
            return;
        }
        Method speed = speedMethod(be.getClass());
        if (speed == null) {
            return;
        }
        String axis = axisName(state);
        if (axis == null) {
            return;
        }
        float rpm;
        try {
            rpm = (Float) speed.invoke(be);
        } catch (ReflectiveOperationException e) {
            return;
        }
        long key = pos.asLong();
        SEEN.add(key);
        String blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        String signature = Integer.toHexString(Float.floatToRawIntBits(rpm)) + "|" + axis + "|" + blockId;
        if (!signature.equals(REPORTED.get(key))) {
            REPORTED.put(key, signature);
            out.append('\n').append(kineticLine(pos.getX(), pos.getY(), pos.getZ(), blockId, rpm, axis));
        }
    }

    /** Ends a tick: every reported position not observed this tick is reported gone. */
    static void end(StringBuilder out) {
        if (REPORTED.isEmpty()) {
            return;
        }
        for (Long key : new HashSet<>(REPORTED.keySet())) {
            if (!SEEN.contains(key)) {
                REPORTED.remove(key);
                BlockPos p = BlockPos.of(key);
                out.append('\n').append(goneLine(p.getX(), p.getY(), p.getZ()));
            }
        }
    }

    /** The axis name of the block state's "axis" property, or null when it has none. */
    static String axisName(BlockState state) {
        for (Property<?> p : state.getProperties()) {
            if (p.getName().equals("axis") && p.getValueClass() == Direction.Axis.class) {
                return ((Direction.Axis) state.getValue(p)).getSerializedName();
            }
        }
        return null;
    }

    private static Method speedMethod(Class<?> c) {
        if (SPEED_METHOD.containsKey(c)) {
            return SPEED_METHOD.get(c);
        }
        Method found = null;
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            if (k.getName().equals(KINETIC_BASE)) {
                try {
                    Method m = k.getMethod("getSpeed");
                    if (m.getReturnType() == float.class) {
                        found = m;
                    }
                } catch (NoSuchMethodException e) {
                    found = null;
                }
                break;
            }
        }
        SPEED_METHOD.put(c, found);
        return found;
    }
}
