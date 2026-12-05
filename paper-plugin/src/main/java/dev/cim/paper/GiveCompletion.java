package dev.cim.paper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Tab completion for {@code /cim give <player> <moddedItemId> [count]}: the pure matching, no server needed.
 *
 * <p>The item ids come from the layer (the allocated set and the manifest rows), never from a hand-kept list.
 * {@link Index} sorts and lower-cases them once, so each keystroke is a single linear scan of the strings.
 * Only the ops get completions (the command itself is op-only).
 */
final class GiveCompletion {

    /** The count suggestions offered for the optional count argument. */
    static final List<String> COUNTS = List.of("1", "16", "64");
    /** The subcommand this completer serves. */
    static final String GIVE = "give";
    /** A baked-look key suffix ({@code _x180_y270}): an internal look key, never a giveable item. */
    private static final Pattern BAKED_LOOK = Pattern.compile("_x\\d+_y\\d+");

    private GiveCompletion() {
    }

    /**
     * True for the layer's internal keys, which are never items a player can be given: a namespace or path
     * with a leading underscore ({@code _display_uv:...}, {@code _particle:...}, {@code _rig:...}), a path
     * segment with one ({@code c-imagine:_display_uv/...}), or a baked-look suffix ({@code _x180_y270}).
     */
    static boolean isInternal(String id) {
        int colon = id.indexOf(':');
        if (colon < 0) {
            return false;
        }
        String ns = id.substring(0, colon);
        String path = id.substring(colon + 1);
        return ns.startsWith("_") || path.startsWith("_") || path.contains("/_")
                || path.contains("_display_uv") || BAKED_LOOK.matcher(path).find();
    }

    /** The item ids, sorted (namespace-grouped) and unique, with their lower-cased forms cached. */
    static final class Index {
        private final String[] ids;
        private final String[] lower;

        private Index(String[] ids, String[] lower) {
            this.ids = ids;
            this.lower = lower;
        }

        static Index of(Collection<String> raw) {
            TreeSet<String> sorted = new TreeSet<>();
            for (String id : raw) {
                if (id != null && !id.isBlank() && !isInternal(id.strip())) {
                    sorted.add(id.strip());
                }
            }
            String[] ids = sorted.toArray(new String[0]);
            String[] lower = new String[ids.length];
            for (int i = 0; i < ids.length; i++) {
                lower[i] = ids[i].toLowerCase(Locale.ROOT);
            }
            return new Index(ids, lower);
        }

        int size() {
            return ids.length;
        }
    }

    /**
     * The ids that match {@code typed}, at most {@code max}: the ids that start with the typed text first
     * (the whole {@code namespace:path}), then, when the text has no namespace yet, the ids whose path starts
     * with it ({@code shaf} finds {@code create:shaft}). Each tier is in id order, so it is grouped by namespace.
     */
    static List<String> suggest(Index index, String typed, int max) {
        if (max <= 0) {
            return List.of();
        }
        String want = typed == null ? "" : typed.strip().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>(Math.min(max, 32));
        for (int i = 0; i < index.ids.length && out.size() < max; i++) {
            if (index.lower[i].startsWith(want)) {
                out.add(index.ids[i]);
            }
        }
        if (want.indexOf(':') < 0) {
            for (int i = 0; i < index.ids.length && out.size() < max; i++) {
                String id = index.lower[i];
                int colon = id.indexOf(':');
                if (colon >= 0 && !id.startsWith(want) && id.startsWith(want, colon + 1)) {
                    out.add(index.ids[i]);
                }
            }
        }
        return out;
    }

    /**
     * The did-you-mean list for an unknown id: the {@link #suggest(Index, String, int)} matches first, then the
     * ids that contain the typed text anywhere ({@code stairs} finds {@code biomesoplenty:black_sandstone_stairs}).
     * At most {@code max}, no duplicates.
     */
    static List<String> near(Index index, String typed, int max) {
        List<String> out = new ArrayList<>(suggest(index, typed, max));
        String want = typed == null ? "" : typed.strip().toLowerCase(Locale.ROOT);
        if (want.isEmpty()) {
            return out;
        }
        for (int i = 0; i < index.ids.length && out.size() < max; i++) {
            if (index.lower[i].contains(want) && !out.contains(index.ids[i])) {
                out.add(index.ids[i]);
            }
        }
        return out;
    }

    /** {@link #suggest(Index, String, int)} over a plain collection of ids (builds the index each call). */
    static List<String> suggest(Collection<String> ids, String typed, int max) {
        return suggest(Index.of(ids), typed, max);
    }

    /**
     * The completions for the whole argument array of {@code /cim} (the words after the command name).
     * {@code /cim give <player> <id> [count]}: the subcommand, the online player names, the ids, the counts.
     *
     * @param players the online player names
     */
    static List<String> arguments(String[] args, Index ids, Collection<String> players, int max) {
        if (args == null || args.length == 0) {
            return List.of();
        }
        if (args.length == 1) {
            return matchPrefix(List.of(GIVE), args[0]);
        }
        if (!args[0].equalsIgnoreCase(GIVE)) {
            return List.of();
        }
        switch (args.length) {
            case 2:
                TreeSet<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                names.addAll(players);
                return matchPrefix(new ArrayList<>(names), args[1], max);
            case 3:
                return suggest(ids, args[2], max);
            case 4:
                return matchPrefix(COUNTS, args[3]);
            default:
                return List.of();
        }
    }

    /** The entries of {@code options} that start with {@code typed} (case-insensitive). */
    private static List<String> matchPrefix(List<String> options, String typed) {
        return matchPrefix(options, typed, Integer.MAX_VALUE);
    }

    private static List<String> matchPrefix(List<String> options, String typed, int max) {
        String want = typed == null ? "" : typed.strip().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String option : options) {
            if (out.size() >= max) {
                break;
            }
            if (option.toLowerCase(Locale.ROOT).startsWith(want)) {
                out.add(option);
            }
        }
        return out;
    }

    /** {@code GiveCompletion --selftest}: the pure matching and the argument positions. Exit 0 on success. */
    public static void main(String[] args) {
        int bad = selftest();
        System.out.println(bad == 0 ? "GiveCompletion selftest: ALL PASS" : "GiveCompletion selftest: " + bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }

    static int selftest() {
        int bad = 0;
        Index ids = Index.of(Arrays.asList("create:shaft", "create:andesite_alloy", "create:cogwheel",
                "minecraft:paper", "cimtest:test_wand", "biomesoplenty:fir_log", "biomesoplenty:fir_sapling",
                "create:shaft", " ", null));
        bad += check(ids.size() == 7, "the index keeps unique, non-blank ids (got " + ids.size() + ")");
        bad += check(suggest(ids, "shaf", 100).equals(List.of("create:shaft")), "'shaf' finds create:shaft by path");
        bad += check(suggest(ids, "create:", 100).equals(List.of("create:andesite_alloy", "create:cogwheel",
                "create:shaft")), "'create:' lists the create namespace in id order");
        bad += check(suggest(ids, "fir_", 100).equals(List.of("biomesoplenty:fir_log", "biomesoplenty:fir_sapling")),
                "'fir_' matches the path of every namespace");
        bad += check(suggest(ids, "SHAF", 100).equals(List.of("create:shaft")), "matching ignores case");
        bad += check(suggest(ids, "create:sh", 100).equals(List.of("create:shaft")), "a typed namespace narrows the whole id");
        bad += check(suggest(ids, "shaft", 100).equals(List.of("create:shaft")), "an exact path matches");
        bad += check(suggest(ids, "", 2).size() == 2, "the cap holds for an empty prefix");
        bad += check(suggest(ids, "nothing_here", 100).isEmpty(), "no match gives no suggestion");
        bad += check(suggest(ids, "create:", 0).isEmpty(), "max 0 gives nothing");
        bad += check(suggest(ids, null, 100).size() == 7, "null typed text counts as empty");
        bad += check(suggest(ids, "c", 100).equals(List.of("cimtest:test_wand", "create:andesite_alloy",
                "create:cogwheel", "create:shaft")), "'c' lists the whole-id matches in namespace order");
        Index tiers = Index.of(List.of("create:shaft", "shade:blob"));
        bad += check(suggest(tiers, "sh", 100).equals(List.of("shade:blob", "create:shaft")),
                "a whole-id match comes before a path-only match, even when it sorts later");
        bad += check(suggest(ids, "cre", 100).size() == 3, "a namespace prefix is a whole-id match");
        String[] players = {"Zed", "alex", "Bob"};
        bad += check(arguments(new String[]{"give", ""}, ids, Arrays.asList(players), 100)
                .equals(List.of("alex", "Bob", "Zed")), "argument 2 is the sorted player list");
        bad += check(arguments(new String[]{"give", "b"}, ids, Arrays.asList(players), 100).equals(List.of("Bob")),
                "argument 2 filters players case-insensitively");
        bad += check(arguments(new String[]{"give", "bob", "fir"}, ids, Arrays.asList(players), 100)
                .equals(List.of("biomesoplenty:fir_log", "biomesoplenty:fir_sapling")), "argument 3 is the item id");
        bad += check(arguments(new String[]{"give", "bob", "create:shaft", ""}, ids, Arrays.asList(players), 100)
                .equals(COUNTS), "argument 4 is the count list");
        bad += check(arguments(new String[]{"give", "bob", "create:shaft", "6"}, ids, Arrays.asList(players), 100)
                .equals(List.of("64")), "a count prefix filters the counts");
        bad += check(arguments(new String[]{"give", "bob", "create:shaft", "1", "x"}, ids, Arrays.asList(players), 100)
                .isEmpty(), "no completion past the count");
        bad += check(arguments(new String[]{""}, ids, Arrays.asList(players), 100).equals(List.of("give")),
                "the subcommand is offered");
        bad += check(arguments(new String[]{"pack", "bob"}, ids, Arrays.asList(players), 100).isEmpty(),
                "other subcommands get no give completion");
        bad += check(arguments(new String[0], ids, Arrays.asList(players), 100).isEmpty(), "no words, no completion");
        // The layer's internal keys (the baked-look model keys of the pack) are never offered.
        Index internal = Index.of(Arrays.asList(
                "biomesoplenty:black_sandstone_stairs", "create:shaft", "biomesoplenty:black_sand",
                "_display_uv:biomesoplenty/block/black_sandstone_stairs_inner_x0_y180",
                "_display_uv:biomesoplenty/block/black_sandstone_stairs_inner_x0_y270",
                "c-imagine:_display_uv/biomesoplenty/block/black_sandstone_stairs_inner_x180_y270",
                "c-imagine:_display/biomesoplenty/black_sand",
                "_particle:biomesoplenty/binary", "_rig:create/shaft", "create:_hidden", "create:shaft_x1_y2"));
        bad += check(internal.size() == 3, "the internal keys are dropped from the index (got " + internal.size() + ")");
        bad += check(suggest(internal, "black_sand", 100).equals(List.of("biomesoplenty:black_sand",
                "biomesoplenty:black_sandstone_stairs")), "'black_sand' offers the real ids only");
        bad += check(suggest(internal, "stairs", 100).isEmpty(), "completion is prefix-only ('stairs' completes nothing)");
        bad += check(near(internal, "stairs", 5).equals(List.of("biomesoplenty:black_sandstone_stairs")),
                "a did-you-mean substring finds biomesoplenty:black_sandstone_stairs");
        bad += check(near(internal, "_display_uv", 5).isEmpty(), "did-you-mean never offers an internal key");
        bad += check(near(ids, "shft", 5).isEmpty(), "a typo with no close id gives no suggestion");
        bad += check(near(ids, "fir", 5).equals(List.of("biomesoplenty:fir_log", "biomesoplenty:fir_sapling")),
                "did-you-mean lists the prefix matches first");
        bad += check(near(ids, "a", 4).size() == 4 && near(ids, "a", 2).size() == 2, "did-you-mean is capped");
        bad += check(suggest(internal, "shaf", 100).equals(List.of("create:shaft")), "'shaf' offers create:shaft");
        bad += check(suggest(internal, "_", 100).isEmpty(), "a leading underscore offers nothing");
        bad += check(suggest(internal, "_display_uv", 100).isEmpty(), "the _display_uv keys are not offered");
        bad += check(suggest(internal, "c-imagine:", 100).isEmpty(), "the c-imagine display keys are not offered");
        bad += check(suggest(internal, "_x180", 100).isEmpty(), "the baked-look suffix is not offered");
        bad += check(!isInternal("create:shaft") && !isInternal("biomesoplenty:black_sandstone_stairs"),
                "real ids are not internal");
        return bad;
    }

    private static int check(boolean ok, String what) {
        if (!ok) {
            System.out.println("FAIL " + what);
            return 1;
        }
        return 0;
    }
}
