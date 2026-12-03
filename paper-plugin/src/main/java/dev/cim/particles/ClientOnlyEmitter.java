package dev.cim.particles;

import dev.cim.particles.AnimateTickScanner.Emission;
import dev.cim.particles.AnimateTickScanner.Span;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The client-only particles of mod blocks, emulated on Paper: each player sees, around their own position, the
 * particles the client would draw for the block types {@link AnimateTickScanner} found in {@code animateTick}.
 *
 * <p>The vanilla client runs {@code ClientLevel.animateTick} once per rendered frame: 667 iterations, and each
 * iteration calls {@code doAnimateTick} at range 16 and at range 32 (javap-verified on the 21.1.219 merged jar).
 * {@code doAnimateTick} picks a block at {@code c + nextInt(range) - nextInt(range)} on each axis and calls that
 * block's {@code animateTick} with the level's random, whatever block it is. The emulation keeps that draw and
 * runs it once per Paper tick, so the rate is the client's at 20 frames a second:
 * {@code 667 * 2 * 20} picks a second per player ({@link #picksPerTick} per tick). Each pick that lands on a
 * block with emissions runs them: a gated emission runs with its chance, and each spawn's position and velocity
 * are drawn uniformly from the spans.
 *
 * <p>Pure: the block lookup is an interface, so the Paper side and the self-test share the same plan.
 * Per-player spawns are capped at {@link #MAX_PARTICLES_PER_PLAYER_TICK}.
 */
public final class ClientOnlyEmitter {

    /** Iterations of {@code ClientLevel.animateTick} per frame (javap-verified: {@code sipush 667}). */
    public static final int ITERATIONS = 667;
    /** The two {@code doAnimateTick} ranges each iteration calls (javap-verified: 16 then 32). */
    public static final int[] RANGES = {16, 32};
    /** The most particles one player is sent in one tick: the emulation's per-player budget. */
    public static final int MAX_PARTICLES_PER_PLAYER_TICK = 16;

    /** Picks per tick: the client's per-frame picks at 20 frames a second, one tick per frame. */
    public static int picksPerTick() {
        return ITERATIONS * RANGES.length;
    }

    /** The block lookup of a pick: the id of the emitter block at x y z, or null when there is none. */
    public interface BlockIds {
        String at(int x, int y, int z);
    }

    /** One particle to send: its id and its position and velocity. */
    public record Spawn(String particleId, double x, double y, double z, double dx, double dy, double dz) {
    }

    /** declaring class (binary name) -> emissions, from the pack's index; installed at boot. */
    private static volatile Map<String, List<Emission>> byClass = Map.of();
    /** block id -> emissions, joined from the layer's block classes once they are known. */
    private static volatile Map<String, List<Emission>> byBlockId = Map.of();

    private ClientOnlyEmitter() {
    }

    /** Install the scan of the pack's index (declaring class -> emissions). */
    public static void install(Map<String, List<Emission>> scan) {
        byClass = Map.copyOf(scan);
        byBlockId = Map.of();
    }

    /** Join the block ids the layer reports (block id -> declaring class) to the installed scan. */
    public static void blockClasses(Map<String, String> classOfBlock) {
        Map<String, List<Emission>> joined = new java.util.HashMap<>();
        for (Map.Entry<String, String> e : classOfBlock.entrySet()) {
            List<Emission> es = byClass.get(e.getValue());
            if (es != null) {
                joined.put(e.getKey(), es);
            }
        }
        byBlockId = Map.copyOf(joined);
    }

    /** The emissions per block id, empty until both the index and the block classes are installed. */
    public static Map<String, List<Emission>> byBlockId() {
        return byBlockId;
    }

    /** One axis of a pick: {@code nextInt(range) - nextInt(range)}, as doAnimateTick draws it. */
    public static int offset(Random rnd, int range) {
        return rnd.nextInt(range) - rnd.nextInt(range);
    }

    /** The value of a span for the draw {@code u} in [0,1): the block coordinate (when the span has one) plus the interval. */
    public static double sample(Span s, int blockCoord, double u) {
        double v = s.lo() + (s.hi() - s.lo()) * u;
        return s.block() ? blockCoord + v : v;
    }

    /** True when a gated emission runs for the draw {@code u}; an ungated or unknown-chance one always runs. */
    public static boolean runs(AnimateTickScanner.Gate gate, double u) {
        return !(gate.chance() > 0) || u < gate.chance();
    }

    /** True when an emission's spans are all known (an unknown span is not emitted). */
    public static boolean bounded(Emission e) {
        return e.x().known() && e.y().known() && e.z().known() && e.dx().known() && e.dy().known() && e.dz().known();
    }

    /**
     * The particles one player is sent this tick: {@link #picksPerTick} picks around {@code (cx, cy, cz)}, the
     * emissions of each emitter block picked, capped at {@code cap}.
     */
    public static List<Spawn> plan(Random rnd, int cx, int cy, int cz, BlockIds blocks,
                                   Map<String, List<Emission>> byBlockId, int cap) {
        List<Spawn> out = new ArrayList<>();
        for (int range : RANGES) {
            for (int n = 0; n < ITERATIONS && out.size() < cap; n++) {
                int x = cx + offset(rnd, range);
                int y = cy + offset(rnd, range);
                int z = cz + offset(rnd, range);
                String id = blocks.at(x, y, z);
                List<Emission> emissions = id == null ? null : byBlockId.get(id);
                if (emissions == null) {
                    continue;
                }
                for (Emission e : emissions) {
                    if (out.size() >= cap) {
                        break;
                    }
                    if (!bounded(e) || !runs(e.gate(), rnd.nextDouble())) {
                        continue;
                    }
                    out.add(new Spawn(e.particleId(),
                            sample(e.x(), x, rnd.nextDouble()), sample(e.y(), y, rnd.nextDouble()),
                            sample(e.z(), z, rnd.nextDouble()),
                            sample(e.dx(), 0, rnd.nextDouble()), sample(e.dy(), 0, rnd.nextDouble()),
                            sample(e.dz(), 0, rnd.nextDouble())));
                }
            }
        }
        return out;
    }

    /** Self-test. Returns true when all pass. */
    public static boolean selftest() {
        List<String> fails = new ArrayList<>();
        check(fails, picksPerTick() == 1334, "667 iterations at two ranges: 1334 picks per tick");
        check(fails, picksPerTick() * 20 == 667 * 2 * 20, "per second at 20 ticks");
        Random rnd = new Random(1);
        boolean inRange = true;
        for (int i = 0; i < 20000; i++) {
            int o = offset(rnd, 16);
            inRange &= o > -16 && o < 16;
        }
        check(fails, inRange, "an offset lies strictly within the range");
        check(fails, sample(new Span(0.5, 0.5, true, true), 10, 0.3) == 10.5, "a block span adds the block coordinate");
        check(fails, sample(new Span(0, 0.1, false, true), 10, 0.5) == 0.05, "a velocity span interpolates");
        check(fails, runs(AnimateTickScanner.Gate.NONE, 0.99) && runs(new AnimateTickScanner.Gate("other", -1), 0.99),
                "an ungated or unknown-chance emission runs");
        check(fails, runs(new AnimateTickScanner.Gate("random", 0.25), 0.1) && !runs(new AnimateTickScanner.Gate("random", 0.25), 0.3),
                "a chance-gated emission runs below its chance");
        // a block at every pick of the first range, emitting a steam particle with a random velocity
        Map<String, List<Emission>> byBlock = Map.of("fakemod:leaves", List.of(new Emission("fakemod:steam_jet",
                AnimateTickScanner.Gate.NONE, new Span(0.5, 0.5, true, true), new Span(0, 1, true, true),
                new Span(0.5, 0.5, true, true), Span.constant(0), new Span(0, 0.1, false, true), Span.constant(0))));
        BlockIds everywhere = (x, y, z) -> "fakemod:leaves";
        List<Spawn> spawns = plan(new Random(7), 0, 64, 0, everywhere, byBlock, MAX_PARTICLES_PER_PLAYER_TICK);
        check(fails, spawns.size() == MAX_PARTICLES_PER_PLAYER_TICK, "spawns are capped per player per tick");
        check(fails, spawns.stream().allMatch(s -> s.particleId().equals("fakemod:steam_jet")), "the emission's id");
        check(fails, spawns.stream().allMatch(s -> s.dy() >= 0 && s.dy() <= 0.1), "the velocity lies in its span");
        List<Spawn> none = plan(new Random(7), 0, 64, 0, (x, y, z) -> null, byBlock, 16);
        check(fails, none.isEmpty(), "no emitter block, no spawn");
        Map<String, List<Emission>> unknown = Map.of("fakemod:leaves", List.of(new Emission("fakemod:x",
                AnimateTickScanner.Gate.NONE, Span.UNKNOWN, Span.UNKNOWN, Span.UNKNOWN, Span.UNKNOWN,
                Span.UNKNOWN, Span.UNKNOWN)));
        check(fails, plan(new Random(7), 0, 64, 0, everywhere, unknown, 16).isEmpty(),
                "an emission with unknown spans is not sent");
        for (String f : fails) {
            System.err.println("ClientOnlyEmitter selftest FAIL: " + f);
        }
        if (fails.isEmpty()) {
            System.out.println("ClientOnlyEmitter selftest OK");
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
        System.err.println("usage: ClientOnlyEmitter --selftest");
        System.exit(2);
    }
}
