package dev.cim.live;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/**
 * The layer's half of the server-side particle relay. A mod's server-side {@code sendParticles} (block ticks,
 * block entities of placed mod blocks) reaches the facade, which has no players to send to. It is recorded
 * here and sent to Paper as one {@code particle} line per call, appended to the tick answer ({@link #drainTo}).
 * The line format is the one Paper parses in {@code dev.cim.particles.ParticleRelay}:
 *
 * <pre>
 * particle TAB ns:id TAB x TAB y TAB z TAB dx TAB dy TAB dz TAB speed TAB count
 * </pre>
 *
 * <p>A tick sends at most {@link #MAX_PER_TICK} lines; the rest are dropped. The options' data
 * (a dust colour, an item stack) does not travel: Paper spawns the carrier of the particle's id.
 */
final class ParticleRelay {

    /** The line prefix (without the leading newline the tick answer puts before each line). */
    static final String PREFIX = "particle\t";
    /** The most relay lines one tick sends. */
    static final int MAX_PER_TICK = 256;

    /** The pending lines, each preceded by a newline (the tick answer's separator). */
    private static final StringBuilder LINES = new StringBuilder();
    private static int pending;

    private ParticleRelay() {
    }

    /** Record one {@code sendParticles} the facade received. Non-finite positions and unregistered types are dropped. */
    static synchronized void offer(ParticleOptions options, double x, double y, double z, int count,
                                   double dx, double dy, double dz, double speed) {
        ResourceLocation id = options == null ? null : BuiltInRegistries.PARTICLE_TYPE.getKey(options.getType());
        if (id == null || pending >= MAX_PER_TICK || !finite(x) || !finite(y) || !finite(z) || !finite(dx)
                || !finite(dy) || !finite(dz) || !finite(speed)) {
            return;
        }
        LINES.append('\n');
        appendLine(LINES, id.toString(), x, y, z, dx, dy, dz, speed, count);
        pending++;
    }

    /** The line of one event, without a newline. Same shape as Paper's {@code ParticleRelay.format}. */
    static void appendLine(StringBuilder out, String id, double x, double y, double z, double dx, double dy,
                           double dz, double speed, int count) {
        out.append(PREFIX).append(id).append('\t').append(x).append('\t').append(y).append('\t').append(z)
                .append('\t').append(dx).append('\t').append(dy).append('\t').append(dz).append('\t')
                .append(speed).append('\t').append(count);
    }

    /** Append the pending lines to a tick answer (each one preceded by a newline) and clear them. */
    static synchronized void drainTo(StringBuilder out) {
        if (pending == 0) {
            return;
        }
        out.append(LINES);
        LINES.setLength(0);
        pending = 0;
    }

    static boolean finite(double v) {
        return !Double.isNaN(v) && !Double.isInfinite(v);
    }
}
