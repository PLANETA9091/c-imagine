package dev.cim.spin;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Drives the general spin path (SpinChain): one ItemDisplay per rotating part, updated once per segment with an
 * interpolated transformation. Call {@link #tick} once per server tick.
 *
 * LOD: a chain is updated only while a player is within {@link #LOD_RADIUS} blocks. When one comes back, the
 * chain resumes from the phase the formula gives for the current tick (a snap, duration 0), so the phase is still
 * Create's. Packets are counted per update (one transformation write), see {@link #updatesLastSecond()}.
 */
public final class SpinChainManager {

    /** Distance (blocks) within which a chain keeps updating. */
    public static final double LOD_RADIUS = 48.0;

    /** One rotating part. Angles are Create's: offset + 6 * rpm * t / 20. */
    static final class Chain {
        final UUID display;
        final World world;
        final double[] axis;      // unit axis
        final double[] d;         // pivot offset from the model centre, block units
        final double[] worldPivot;
        final double rpm;
        final double offsetDeg;
        final long startTick;
        final int interval;
        long lastUpdateTick;
        boolean active = true;

        Chain(UUID display, World world, double[] axis, double[] d, double[] worldPivot, double rpm,
                double offsetDeg, long startTick) {
            this.display = display;
            this.world = world;
            this.axis = axis;
            this.d = d;
            this.worldPivot = worldPivot;
            this.rpm = rpm;
            this.offsetDeg = offsetDeg;
            this.startTick = startTick;
            this.interval = SpinChain.intervalTicks(rpm);
            this.lastUpdateTick = startTick;
        }
    }

    private final Map<UUID, Chain> chains = new HashMap<>();
    private long tick;
    private int updatesThisSecond;
    private int updatesLastSecond;
    /** Server-side packet counter: transform updates sent in the current and the last whole minute (1200 ticks). */
    private long updatesTotal;
    private int updatesThisMinute;
    private int updatesLastMinute;

    /** Spawns the display of a chain at the world pivot and starts it at the phase for the current tick. */
    public UUID spawn(World world, double[] worldPivot, double[] axis, double[] d, double rpm, double offsetDeg,
            ItemStack stack) {
        double[] loc = SpinChain.entityLocation(worldPivot, d);
        ItemDisplay display = world.spawn(new Location(world, loc[0], loc[1], loc[2]), ItemDisplay.class, e -> {
            e.setItemStack(stack);
            e.setInterpolationDuration(0);
        });
        Chain c = new Chain(display.getUniqueId(), world, axis, d, worldPivot, rpm, offsetDeg, tick);
        chains.put(c.display, c);
        apply(display, c, offsetDeg, 0);
        return c.display;
    }

    /** Changes a chain's speed: restarts it from the current phase (snap, then the new segments). */
    public void setSpeed(UUID id, double rpm) {
        Chain old = chains.get(id);
        if (old == null) {
            return;
        }
        double phase = SpinChain.angleDeg(old.offsetDeg, old.rpm, tick - old.startTick);
        Chain c = new Chain(id, old.world, old.axis, old.d, old.worldPivot, rpm, phase, tick);
        chains.put(id, c);
        Entity e = old.world.getEntity(id);
        if (e instanceof ItemDisplay display) {
            apply(display, c, phase, 0);
        }
    }

    /** Whether a chain with this display id exists. */
    public boolean has(UUID id) {
        return chains.containsKey(id);
    }

    public void remove(UUID id) {
        Chain c = chains.remove(id);
        if (c != null) {
            Entity e = c.world.getEntity(id);
            if (e != null) {
                e.remove();
            }
        }
    }

    /** One server tick: updates each chain that is due and has a player near it. */
    public void tick(Collection<Player> players) {
        tick++;
        if (tick % 20 == 0) {
            updatesLastSecond = updatesThisSecond;
            updatesThisSecond = 0;
        }
        if (tick % 1200 == 0) {
            updatesLastMinute = updatesThisMinute;
            updatesThisMinute = 0;
        }
        for (Iterator<Chain> it = chains.values().iterator(); it.hasNext();) {
            Chain c = it.next();
            Entity e = c.world.getEntity(c.display);
            if (!(e instanceof ItemDisplay display)) {
                it.remove();
                continue;
            }
            if (tick - c.lastUpdateTick < c.interval || !near(c, players)) {
                // Far away: no update. The next near tick resyncs with a snap to the formula's phase.
                if (!near(c, players)) {
                    c.active = false;
                }
                continue;
            }
            boolean resync = !c.active;
            c.active = true;
            double angle = SpinChain.angleDeg(c.offsetDeg, c.rpm, tick - c.startTick);
            apply(display, c, angle, resync ? 0 : c.interval);
            c.lastUpdateTick = tick;
            updatesThisSecond++;
            updatesThisMinute++;
            updatesTotal++;
        }
    }

    /** Transform updates sent in the last whole minute (all chains): the packets/s measure is this divided by 60. */
    public int updatesLastMinute() {
        return updatesLastMinute;
    }

    /** Transform updates sent since the chains were created. */
    public long updatesTotal() {
        return updatesTotal;
    }

    public int chainCount() {
        return chains.size();
    }

    /** Transform updates sent in the last whole second (all chains). */
    public int updatesLastSecond() {
        return updatesLastSecond;
    }

    public List<UUID> active() {
        List<UUID> out = new ArrayList<>();
        for (Chain c : chains.values()) {
            if (c.active) {
                out.add(c.display);
            }
        }
        return out;
    }

    private static boolean near(Chain c, Collection<Player> players) {
        for (Player p : players) {
            if (p.getWorld().equals(c.world) && p.getLocation().distanceSquared(
                    new Location(c.world, c.worldPivot[0], c.worldPivot[1], c.worldPivot[2])) <= LOD_RADIUS * LOD_RADIUS) {
                return true;
            }
        }
        return false;
    }

    /** Writes the transform for {@code angleDeg}: left rotation about the axis, translation keeping the pivot fixed. */
    private static void apply(ItemDisplay display, Chain c, double angleDeg, int durationTicks) {
        double[] q = SpinChain.quaternion(c.axis, angleDeg);
        double[] t = SpinChain.translation(q, c.d);
        display.setInterpolationDuration(durationTicks);
        display.setTransformation(new Transformation(new Vector3f((float) t[0], (float) t[1], (float) t[2]),
                new Quaternionf((float) q[0], (float) q[1], (float) q[2], (float) q[3]), new Vector3f(1, 1, 1),
                new Quaternionf()));
    }
}
