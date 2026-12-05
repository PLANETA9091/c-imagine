package dev.cim.hud;

import java.util.ArrayList;
import java.util.List;

/**
 * The diff of a multipart block's displays (pure: no Paper types, so it is self-tested without a server).
 *
 * <p>{@code want} is the signature of each part the placed state activates ({@code DisplayCarriers.partSig});
 * {@code have} is the signature of each display the block already has. The plan keeps a display whose
 * signature matches exactly, updates (item and transform, in place) a display whose part index matches
 * but whose model or rotation changed, spawns the rest and removes the displays nothing claims.
 * A part's signature is {@code partIndex|model|rotX,rotY}; the part index is the text before the first '|'.
 */
final class PartPlan {
    /** What one wanted part does: {@code from} is the existing display index it reuses, or -1 to spawn. */
    record Step(int want, int from, boolean changed) {
    }

    /** The steps (one per wanted part, in want order) and the existing displays to remove. */
    record Plan(List<Step> steps, List<Integer> removed) {
        /** True when nothing spawns, updates or goes: the displays already show exactly the wanted set. */
        boolean unchanged() {
            return removed.isEmpty() && steps.stream().allMatch(s -> s.from() >= 0 && !s.changed());
        }
    }

    private PartPlan() {
    }

    /** The part index of a signature: the text before its first '|' (the whole text when there is none). */
    static String partKey(String sig) {
        int bar = sig.indexOf('|');
        return bar < 0 ? sig : sig.substring(0, bar);
    }

    static Plan plan(List<String> want, List<String> have) {
        boolean[] used = new boolean[have.size()];
        int[] from = new int[want.size()];
        boolean[] same = new boolean[want.size()];
        java.util.Arrays.fill(from, -1);
        // pass 1: exact matches keep their display
        for (int i = 0; i < want.size(); i++) {
            for (int j = 0; j < have.size(); j++) {
                if (!used[j] && have.get(j).equals(want.get(i))) {
                    used[j] = true;
                    from[i] = j;
                    same[i] = true;
                    break;
                }
            }
        }
        // pass 2: a display of the same part index is updated in place
        for (int i = 0; i < want.size(); i++) {
            if (from[i] >= 0) {
                continue;
            }
            for (int j = 0; j < have.size(); j++) {
                if (!used[j] && partKey(have.get(j)).equals(partKey(want.get(i)))) {
                    used[j] = true;
                    from[i] = j;
                    break;
                }
            }
        }
        // pass 2.5 — 14-e337 THE SMOOTH-UPDATE LAW (docs/bugs.md #11): a
        // connecting fence or a wall growing an arm changes EVERY part's
        // variant key at once, so pass 1 and pass 2 match nothing and the
        // plan removed-and-respawned the whole block — the client despawned
        // and re-spawned every display and the block blinked. ANY leftover
        // display is reused in place: the retune swaps the item and the
        // transform on the live entity (the client never despawns), so the
        // update is smooth whatever the count delta. The removals shrink to
        // the true leftovers (the have displays nothing claims — the want
        // count dropped) and the spawns to the wants beyond the have count.
        for (int i = 0; i < want.size(); i++) {
            if (from[i] >= 0) {
                continue;
            }
            for (int j = 0; j < have.size(); j++) {
                if (!used[j]) {
                    used[j] = true;
                    from[i] = j;
                    break;
                }
            }
        }
        List<Step> steps = new ArrayList<>();
        for (int i = 0; i < want.size(); i++) {
            steps.add(new Step(i, from[i], from[i] >= 0 && !same[i]));
        }
        List<Integer> removed = new ArrayList<>();
        for (int j = 0; j < have.size(); j++) {
            if (!used[j]) {
                removed.add(j);
            }
        }
        return new Plan(steps, removed);
    }

    // ---------------------------------------------------------------- selftest

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--selftest")) {
            System.exit(selftest() ? 0 : 1);
        }
        System.err.println("usage: PartPlan --selftest");
        System.exit(2);
    }

    static boolean selftest() {
        List<String> fails = new ArrayList<>();
        // unchanged set, any order
        Plan same = plan(List.of("0|m/post|0,0", "1|m/s|0,90"), List.of("1|m/s|0,90", "0|m/post|0,0"));
        check(fails, "unchanged set needs no work", same.unchanged());
        // one arm added: the post and the old arm keep their displays, one spawns
        Plan add = plan(List.of("0|m/post|0,0", "1|m/s|0,90", "2|m/s|0,180"), List.of("0|m/post|0,0", "1|m/s|0,90"));
        check(fails, "added arm spawns only", add.removed().isEmpty() && add.steps().get(0).from() == 0
                && add.steps().get(1).from() == 1 && add.steps().get(2).from() == -1);
        // one arm removed: only its display goes
        Plan drop = plan(List.of("0|m/post|0,0"), List.of("0|m/post|0,0", "1|m/s|0,90"));
        check(fails, "removed arm goes alone", drop.removed().equals(List.of(1)) && drop.steps().get(0).from() == 0
                && !drop.unchanged() && !drop.steps().get(0).changed());
        // the same part index with a new model is updated in place, not respawned
        Plan model = plan(List.of("0|m/post2|0,0"), List.of("0|m/post|0,0"));
        check(fails, "changed model updates in place", model.steps().get(0).from() == 0 && model.steps().get(0).changed()
                && model.removed().isEmpty());
        // 14-e337 THE SMOOTH-UPDATE LAW (docs/bugs.md #11): the same part
        // COUNT with every signature changed reuses every display in place —
        // a connecting fence changes all its variant keys at once and must
        // retune, never blink
        Plan smooth = plan(List.of("0|m/n|0,0", "1|m/e|90,0"), List.of("0|m/none|0,0", "2|m/s|0,90"));
        check(fails, "same count: all reuse in place (no blink)",
                smooth.removed().isEmpty() && smooth.steps().stream().allMatch(s -> s.from() >= 0 && s.changed()));
        // a part index the state no longer activates with a COUNT CHANGE goes:
        // one display spawns or removes, never a wholesale respawn
        Plan swap = plan(List.of("3|m/x|0,0", "4|m/y|0,0"), List.of("1|m/s|0,90"));
        check(fails, "count change: one spawns, none removed", swap.removed().isEmpty()
                && swap.steps().stream().filter(s -> s.from() == -1).count() == 1
                && swap.steps().stream().filter(s -> s.from() >= 0).count() == 1);
        Plan shrink = plan(List.of("3|m/x|0,0"), List.of("1|m/s|0,90", "2|m/t|0,180"));
        check(fails, "count shrink: one removes, one keeps", shrink.removed().size() == 1
                && shrink.steps().stream().filter(s -> s.from() >= 0).count() == 1);
        // duplicates in have are each claimed once
        Plan dup = plan(List.of("1|m/s|0,90", "1|m/s|0,90"), List.of("1|m/s|0,90"));
        check(fails, "a display is claimed once", dup.steps().get(1).from() == -1 && dup.removed().isEmpty());
        // empty have: everything spawns; empty want: everything goes
        check(fails, "empty have spawns all", plan(List.of("0|a|0,0"), List.of()).steps().get(0).from() == -1);
        check(fails, "empty want removes all", plan(List.of(), List.of("0|a|0,0", "1|b|0,0")).removed().size() == 2);
        check(fails, "partKey of default", partKey("default").equals("default"));
        System.out.println(fails.isEmpty() ? "PartPlan selftest ALL OK" : "PartPlan selftest FAILED: " + fails);
        return fails.isEmpty();
    }

    private static void check(List<String> fails, String what, boolean ok) {
        if (!ok) {
            fails.add(what);
        }
    }
}
