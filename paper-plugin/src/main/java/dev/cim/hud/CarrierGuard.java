package dev.cim.hud;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataType;

import java.util.regex.Pattern;

/**
 * docs/bugs.md #8: THE POSITION-KEYED CARRIER GUARD (15-e4). The note family's carrier is a
 * note_block state the pack draws as a mod block; the map-based physics guard
 * ({@code ScreenHud#onCarrierPhysics} via {@code carried()}) cancels only while the live
 * state still matches a ledger row. A drifted state (or a placement the map missed)
 * re-derives the instrument from the block below on any shape update, the pack's state
 * mapping misses the drifted state, and the client renders the vanilla note block — the
 * visible "a block update near a custom block turns it into a note block".
 *
 * <p>The guard's own record rides the chunk PDC ({@code bs_x_y_z}, the same scheme the
 * collision boxes' {@code col_x_y_z} uses, absolute world coords): every note-family
 * carrier write records the placed state, and a physics event at a recorded position is
 * cancelled regardless of the live state. A drifted live state is REAPPLIED from the
 * record (the position heals — the client sees the mod block again). A cell whose carrier
 * leaves (the vanilla/air landing, the whole-footprint break law, the display transition,
 * the migration) forgets the record, so a plain vanilla block never inherits a carrier's
 * guard. Old placements get their record the first time the map-based guard guards them
 * (the lazy record), so the law needs no boot-time world scan.
 */
public final class CarrierGuard {

    private static final String NS = "cim";
    /** The chunk PDC key of a position's placed state: {@code bs_x_y_z} (absolute world coords). */
    static final Pattern KEY = Pattern.compile("bs_(-?\\d+)_(-?\\d+)_(-?\\d+)");

    private CarrierGuard() {
    }

    private static NamespacedKey key(Block at) {
        return new NamespacedKey(NS, "bs_" + at.getX() + "_" + at.getY() + "_" + at.getZ());
    }

    /** True when {@code s} is a well-formed placed-state key ({@code bs_x_y_z}). */
    static boolean isKey(String s) {
        return s != null && KEY.matcher(s).matches();
    }

    /**
     * The block materials a placed-state record can ride: the note family and the mushroom
     * hosts (the same family predicate {@code ScreenHud#isCarrierType} names, MINUS the
     * display holders — the barrier and the level-0 light ride {@link DisplayCarriers} and
     * carry no placed-state record).
     */
    public static boolean isCarrierMaterial(Material type) {
        return type == Material.NOTE_BLOCK || type == Material.BROWN_MUSHROOM_BLOCK
                || type == Material.RED_MUSHROOM_BLOCK || type == Material.MUSHROOM_STEM;
    }

    /** Records the placed state of a note-family carrier write (the guard's own memory). */
    public static void record(Block at, String state) {
        if (at == null || state == null || !isCarrierMaterial(at.getType())) {
            return;
        }
        at.getChunk().getPersistentDataContainer().set(key(at), PersistentDataType.STRING, state);
    }

    /** The placed state a position carries (null when the position has no record). */
    static String placedState(Block at) {
        if (at == null) {
            return null;
        }
        return at.getChunk().getPersistentDataContainer().get(key(at), PersistentDataType.STRING);
    }

    /** The record goes where the carrier goes (a vanilla/air landing, the break, a display transition). */
    public static void forget(Block at) {
        if (at == null) {
            return;
        }
        at.getChunk().getPersistentDataContainer().remove(key(at));
    }

    /** THE DRIFT LAW: the live state text differs from the placed record (null-safe). */
    static boolean drifted(String placed, String live) {
        return placed != null && live != null && !placed.equals(live);
    }

    /**
     * THE GUARD MATRIX (the physics/use decision, pure and self-tested):
     * <ul>
     *   <li>the position carries a carrier (the map answered or the record exists):
     *       CANCEL — the vanilla instrument re-derive never runs; and when the live state
     *       drifted from the record, CANCEL + HEAL: the record re-applies the placed state
     *       (the record wins over the map — the map is rebuilt from the ledger each boot
     *       and a remap can make it lie; the record is the placement's own memory, so a
     *       drifted state that became ANOTHER mod block's carrier heals too);</li>
     *   <li>neither: IGNORE — a plain vanilla note block stays vanilla.</li>
     * </ul>
     * The lazy record (an old placement joining the law) rides the map branch in the
     * handler: the record is written only where none exists, never over the authoritative one.
     */
    enum Decision {
        CANCEL_HEAL, CANCEL, IGNORE
    }

    static Decision decision(boolean mapMatch, boolean recordExists, boolean drifted) {
        if (mapMatch || recordExists) {
            return drifted ? Decision.CANCEL_HEAL : Decision.CANCEL;
        }
        return Decision.IGNORE;
    }

    /** The selftest: the pure contract (the key, the families, the drift, the matrix). */
    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--selftest")) {
            System.exit(selftest() ? 0 : 1);
        }
        System.err.println("usage: CarrierGuard --selftest");
        System.exit(2);
    }

    static boolean selftest() {
        int bad = 0;
        bad += check(isKey("bs_-4_3_2"), "the key matches absolute coords");
        bad += check(isKey("bs_0_0_0"), "the key matches zeros");
        bad += check(!isKey("col_-4_3_2"), "the key rejects the collision prefix");
        bad += check(!isKey("bs_x_y_z"), "the key rejects words");
        bad += check(!isKey("bs_1_2"), "the key rejects a short key");
        bad += check(!isKey(null), "the key rejects null");
        bad += check(isCarrierMaterial(Material.NOTE_BLOCK), "the note family rides the record");
        bad += check(isCarrierMaterial(Material.BROWN_MUSHROOM_BLOCK), "the mushroom family rides the record");
        bad += check(isCarrierMaterial(Material.MUSHROOM_STEM), "the mushroom stem rides the record");
        bad += check(!isCarrierMaterial(Material.BARRIER), "the display holder rides no record");
        bad += check(!isCarrierMaterial(Material.LIGHT), "the yielded holder rides no record");
        bad += check(!isCarrierMaterial(Material.PAPER), "paper rides no record");
        bad += check(!isCarrierMaterial(Material.STONE), "stone rides no record");
        bad += check(!drifted(null, "minecraft:note_block[instrument=harp,note=0]"), "no record: no drift");
        bad += check(!drifted("minecraft:note_block[instrument=harp,note=0]", null), "no live: no drift");
        bad += check(!drifted("minecraft:note_block[instrument=harp,note=0]",
                "minecraft:note_block[instrument=harp,note=0]"), "the same state: no drift");
        bad += check(drifted("minecraft:note_block[instrument=harp,note=0]",
                "minecraft:note_block[instrument=basedrum,note=0]"), "the re-derived instrument: drift");
        bad += check(decision(true, false, false) == Decision.CANCEL, "the map branch cancels");
        bad += check(decision(true, true, false) == Decision.CANCEL, "the intact carrier cancels");
        bad += check(decision(true, true, true) == Decision.CANCEL_HEAL,
                "the drifted-into-another-carrier heals (the record wins over the map)");
        bad += check(decision(false, true, true) == Decision.CANCEL_HEAL, "the drifted record heals");
        bad += check(decision(false, true, false) == Decision.CANCEL,
                "the map-missed placement stays a carrier");
        bad += check(decision(false, false, false) == Decision.IGNORE, "a plain note block stays vanilla");
        bad += check(decision(false, false, true) == Decision.IGNORE, "drift without a record cannot heal");
        System.out.println(bad == 0 ? "CarrierGuard selftest ALL OK" : "CarrierGuard selftest FAILED: " + bad + " leg(s)");
        return bad == 0;
    }

    private static int check(boolean ok, String what) {
        if (!ok) {
            System.out.println("FAIL: " + what);
        }
        return ok ? 0 : 1;
    }
}
