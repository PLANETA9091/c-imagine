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
        // a part index the state no longer activates is removed; a new one spawns
        Plan swap = plan(List.of("3|m/x|0,0"), List.of("1|m/s|0,90"));
        check(fails, "other part index: remove and spawn", swap.removed().equals(List.of(0))
                && swap.steps().get(0).from() == -1);
        // duplicates in have are each claimed once
        Plan dup = plan(List.of("1|m/s|0,90", "1|m/s|0,90"), List.of("1|m/s|0,90"));
        check(fails, "a display is claimed once", dup.steps().get(1).from() == -1 && dup.removed().isEmpty());
        // empty have: everything spawns; empty want: everything goes
        check(fails, "empty have spawns all", plan(List.of("0|a|0,0"), List.of()).steps().get(0).from() == -1);
        check(fails, "empty want removes all", plan(List.of(), List.of("0|a|0,0", "1|b|0,0")).removed().size() == 2);
        // companions (block-entity draw groups) use the same plan: signature ber:<index>|model|digest
        Plan comp = plan(List.of("ber:0|c-imagine:_ber/a/0|1,2", "ber:1|c-imagine:_ber/a/1|3,4"),
                List.of("ber:0|c-imagine:_ber/a/0|1,2", "ber:1|c-imagine:_ber/a/1|3,4"));
        check(fails, "companions unchanged need no work", comp.unchanged());
        Plan compTune = plan(List.of("ber:0|c-imagine:_ber/a/0|9,9"), List.of("ber:0|c-imagine:_ber/a/0|1,2"));
        check(fails, "a companion with a new transform is retuned in place", compTune.steps().get(0).from() == 0
                && compTune.steps().get(0).changed() && compTune.removed().isEmpty());
        Plan compGone = plan(List.of("ber:0|c-imagine:_ber/a/0|1,2"), List.of("ber:0|c-imagine:_ber/a/0|1,2",
                "ber:1|c-imagine:_ber/a/1|3,4", "ber:2|c-imagine:_ber/a/2|5,6"));
        check(fails, "surplus companions are removed, the kept one stays", compGone.removed().equals(List.of(1, 2))
                && compGone.steps().get(0).from() == 0 && !compGone.steps().get(0).changed());
        check(fails, "companion part key is ber:<index>", partKey("ber:3|m|1,1").equals("ber:3"));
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
