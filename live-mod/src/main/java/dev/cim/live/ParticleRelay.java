package dev.cim.live;

import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/**
 * The layer's half of the server-side particle relay. A mod's server-side {@code sendParticles} (block ticks,
 * block entities of placed mod blocks) reaches the facade, which has no players to send to. It is recorded
 * here and sent to Paper as one {@code particle} line per call, appended to the tick answer ({@link #drainTo}).
 * The line format is the one Paper parses in {@code dev.cim.particles.ParticleRelay}:
 *
 * <pre>
 * particle TAB ns:id TAB x TAB y TAB z TAB dx TAB dy TAB dz TAB speed TAB count TAB data
 * </pre>
 *
 * <p>{@code data} is {@code -} or, for the tinted dust options only, {@code dust,RRGGBB,scale} or
 * {@code dust_transition,RRGGBB,RRGGBB,scale} (the colours of {@link #hex}). Any other options' data
 * (an item stack, a block) does not travel: Paper spawns the carrier or vanilla type of the particle's id.
 *
 * <p>A tick sends at most {@link #MAX_PER_TICK} lines; the rest are dropped.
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
        appendLine(LINES, id.toString(), x, y, z, dx, dy, dz, speed, count, dataOf(options));
        pending++;
    }

    /** The data column of an event: the tint of a dust option, else {@code -}. */
    static String dataOf(ParticleOptions options) {
        if (options instanceof DustParticleOptions dust) {
            return "dust," + hex(dust.getColor()) + "," + dust.getScale();
        }
        if (options instanceof DustColorTransitionOptions transition) {
            return "dust_transition," + hex(transition.getFromColor()) + "," + hex(transition.getToColor()) + ","
                    + transition.getScale();
        }
        return "-";
    }

    /** RRGGBB of a colour given as components in 0..1 (the way the mod options carry it). */
    static String hex(Vector3f c) {
        int rgb = (channel(c.x()) << 16) | (channel(c.y()) << 8) | channel(c.z());
        String s = Integer.toHexString(rgb);
        return "000000".substring(s.length()) + s;
    }

    private static int channel(float v) {
        return Math.max(0, Math.min(255, Math.round(v * 255f)));
    }

    /** The line of one event, without a newline. Same shape as Paper's {@code ParticleRelay.format}. */
    static void appendLine(StringBuilder out, String id, double x, double y, double z, double dx, double dy,
                           double dz, double speed, int count, String data) {
        out.append(PREFIX).append(id).append('\t').append(x).append('\t').append(y).append('\t').append(z)
                .append('\t').append(dx).append('\t').append(dy).append('\t').append(dz).append('\t')
                .append(speed).append('\t').append(count).append('\t').append(data);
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
