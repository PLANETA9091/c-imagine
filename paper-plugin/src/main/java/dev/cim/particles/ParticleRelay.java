package dev.cim.particles;

import java.util.ArrayList;
import java.util.List;

/**
 * The server-side particle relay's line format, shared by the layer (live-mod {@code ParticleRelay}, which
 * writes it) and Paper ({@link ModParticles}, which reads it). One line per {@code sendParticles} call the
 * layer's facade received during a tick:
 *
 * <pre>
 * particle TAB ns:id TAB x TAB y TAB z TAB dx TAB dy TAB dz TAB speed TAB count
 * </pre>
 *
 * <p>Pure: no Paper types. {@link #selftest()} covers the format, the malformed rows and the clamp.
 */
public final class ParticleRelay {

    /** The line prefix; {@code LiveBridge.tick} dispatches on it. */
    public static final String PREFIX = "particle\t";
    /** The most particles one event may ask for (a vanilla explosion asks for far more; the carrier is capped here). */
    public static final int MAX_COUNT = 64;
    /** The most relay lines one layer tick may send (the layer drops the rest and counts them). */
    public static final int MAX_PER_TICK = 256;

    /** One relayed {@code sendParticles}: the registry id, the position, the offsets, the speed and the count. */
    public record Event(String id, double x, double y, double z, double dx, double dy, double dz, double speed, int count) {
    }

    private ParticleRelay() {
    }

    /** The line of an event (the layer's writer; kept identical to live-mod ParticleRelay.format). */
    public static String format(Event e) {
        return PREFIX + e.id() + '\t' + e.x() + '\t' + e.y() + '\t' + e.z() + '\t' + e.dx() + '\t' + e.dy() + '\t'
                + e.dz() + '\t' + e.speed() + '\t' + e.count();
    }

    /** The event a line carries, or null for a line that is not a well-formed relay row. */
    public static Event parse(String line) {
        if (!line.startsWith(PREFIX)) {
            return null;
        }
        String[] c = line.substring(PREFIX.length()).split("\t", -1);
        if (c.length != 9 || c[0].indexOf(':') <= 0) {
            return null;
        }
        try {
            double x = finite(c[1]);
            double y = finite(c[2]);
            double z = finite(c[3]);
            double dx = finite(c[4]);
            double dy = finite(c[5]);
            double dz = finite(c[6]);
            double speed = finite(c[7]);
            int count = Integer.parseInt(c[8]);
            if (count < 0) {
                return null;
            }
            return new Event(c[0], x, y, z, dx, dy, dz, speed, count);
        } catch (NumberFormatException bad) {
            return null;
        }
    }

    private static double finite(String s) {
        double v = Double.parseDouble(s);
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            throw new NumberFormatException(s);
        }
        return v;
    }

    /** The event with its count clamped to {@link #MAX_COUNT}. */
    public static Event clamp(Event e) {
        return e.count() <= MAX_COUNT ? e : new Event(e.id(), e.x(), e.y(), e.z(), e.dx(), e.dy(), e.dz(), e.speed(), MAX_COUNT);
    }

    /** Self-test. Returns true when all pass. */
    public static boolean selftest() {
        List<String> fails = new ArrayList<>();
        Event e = new Event("create:steam_jet", 12.5, -60.0, 9.25, 0.1, 0.0, -0.1, 0.02, 3);
        check(fails, parse(format(e)).equals(e), "round trip");
        check(fails, format(e).startsWith(PREFIX + "create:steam_jet\t12.5\t-60.0\t"), "format shape");
        check(fails, parse("ticked\t0") == null, "a non-particle line is not an event");
        check(fails, parse(PREFIX + "nocolon\t1\t2\t3\t0\t0\t0\t0\t1") == null, "an id without a namespace is rejected");
        check(fails, parse(PREFIX + "a:b\t1\t2\t3\t0\t0\t0\t0") == null, "a short row is rejected");
        check(fails, parse(PREFIX + "a:b\tNaN\t2\t3\t0\t0\t0\t0\t1") == null, "NaN is rejected");
        check(fails, parse(PREFIX + "a:b\t1\t2\t3\t0\t0\t0\t0\t-1") == null, "a negative count is rejected");
        check(fails, parse(PREFIX + "a:b\t1\t2\t3\t0\t0\t0\t0\tmany") == null, "a non-integer count is rejected");
        check(fails, clamp(new Event("a:b", 0, 0, 0, 0, 0, 0, 0, 500)).count() == MAX_COUNT, "count clamps to MAX_COUNT");
        check(fails, clamp(e).count() == 3, "a small count is kept");
        for (String f : fails) {
            System.err.println("ParticleRelay selftest FAIL: " + f);
        }
        if (fails.isEmpty()) {
            System.out.println("ParticleRelay selftest OK");
        }
        return fails.isEmpty();
    }

    private static void check(List<String> fails, boolean ok, String what) {
        if (!ok) {
            fails.add(what);
        }
    }

    /** CLI: {@code --selftest} runs {@link #selftest()}. */
    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--selftest")) {
            System.exit(selftest() ? 0 : 1);
        }
        System.err.println("usage: ParticleRelay --selftest");
        System.exit(2);
    }
}
