package dev.cim.live;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Which block entity instances have had their first tick. A block entity may set itself up on
 * its first tick (Create's deployer builds its fake player there), and a real server ticks it
 * before a player's next interaction. The gate hands out that first tick once per instance: a
 * weak set, so a replaced block entity at the same position gets a fresh first tick.
 */
final class FirstTickGate {

    private final Set<Object> ticked = Collections.newSetFromMap(new WeakHashMap<>());

    /** True exactly once per instance: the caller runs the first tick when this returns true. */
    synchronized boolean claim(Object blockEntity) {
        return ticked.add(blockEntity);
    }
}
