package dev.cim.hud;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * docs/bugs.md #10 THE CARRIER INTERACTIONS: the carrier right-click is denied (the vanilla
 * use must not run) and the mod block's own interaction never reached Paper — a seat is a
 * block you cannot sit on. The interaction table names the blocks whose use Paper mirrors
 * itself ({@code visual-interactions.tsv} in the f2v dir:
 * {@code block_id<TAB>action<TAB>params}); the layer's census fills the file as mod uses are
 * measured. The route ships here:
 *
 * <ul>
 * <li>{@code sit} — the seat route: the player mounts an invisible non-persistent display at
 * the seat offset (the row's {@code x,y,z} in block space, or {@code top} = the stored
 * collision boxes' top, the {@link CarrierCollision} PDC). Vanilla's sneak-dismount law
 * ends the ride; a second click on the seat while seated dismounts too.</li>
 * </ul>
 *
 * <p>The seat entities are non-persistent and re-spawn on demand; the sweep (the 10-tick
 * loop) drops a seat whose carrier is gone or that nobody has ridden for 100+ ticks.
 */
final class CarrierInteractions {
    /** The interactions table: block id -> the seat offset in block space ({@code x,y,z}), or null (auto). */
    private static volatile Map<String, double[]> SITS = Map.of();
    /** The live seat entities per block, with the last tick a rider sat on them. */
    private static final Map<Block, Seat> SEATS = new HashMap<>();
    /** A passenger-less seat older than this is swept (5 seconds). */
    private static final long SEAT_IDLE_TICKS = 100;

    private record Seat(Entity entity, long lastRideTick) {
    }

    private CarrierInteractions() {
    }

    /**
     * Reads {@code visual-interactions.tsv} (optional; a missing file = an empty table). Rows:
     * {@code block_id<TAB>sit<TAB>x,y,z|top}. Unknown actions and malformed rows are skipped.
     */
    static void load(Path f2vDir) {
        Path file = f2vDir.resolve("visual-interactions.tsv");
        Map<String, double[]> sits = new HashMap<>();
        if (Files.isRegularFile(file)) {
            try {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    if (line.startsWith("#")) {
                        continue;
                    }
                    String[] c = line.split("\t", -1);
                    if (c.length < 3 || !c[1].trim().equals("sit") || c[0].isBlank()) {
                        continue;
                    }
                    String params = c[2].trim();
                    double[] offset;
                    if (params.isEmpty() || params.equals("top")) {
                        offset = null; // the explicit auto row: the seat rides the stored collision top
                    } else {
                        offset = parseOffset(params);
                        if (offset == null) {
                            continue; // a malformed offset skips the row (it is not an auto row)
                        }
                    }
                    sits.put(c[0].trim(), offset);
                }
            } catch (IOException readFailed) {
                java.util.logging.Logger.getLogger("cim.interactions").warning(
                        "[c-imagine] interactions table read failed: " + readFailed.getMessage());
            }
        }
        SITS = java.util.Collections.unmodifiableMap(sits); // null values = the auto (top) rows ride
    }

    /** The offset text ({@code x,y,z} in block space, or {@code top}) as {x,y,z}, null = auto (top). */
    static double[] parseOffset(String text) {
        if (text == null || text.isEmpty() || text.equals("top")) {
            return null;
        }
        String[] n = text.split(",");
        if (n.length != 3) {
            return null;
        }
        try {
            return new double[]{Double.parseDouble(n[0]), Double.parseDouble(n[1]), Double.parseDouble(n[2])};
        } catch (NumberFormatException malformed) {
            return null;
        }
    }

    /** True when the table names {@code moddedId} as a seat. */
    static boolean isSeat(String moddedId) {
        return SITS.containsKey(moddedId);
    }

    /**
     * docs/bugs.md #10 THE SIT ROUTE: the player mounts the seat at {@code at}. False when the
     * table has no seat row for {@code moddedId} (the caller's existing flow stands) or the
     * mount refused (an invalid world state). A second click while seated dismounts.
     */
    static boolean sit(org.bukkit.entity.Player player, Block at, String moddedId) {
        if (!SITS.containsKey(moddedId) || !player.isValid()) {
            return false;
        }
        Seat seat = SEATS.get(at);
        if (seat != null && (!seat.entity().isValid() || seat.entity().isDead())) {
            SEATS.remove(at);
            seat = null;
        }
        if (seat != null && seat.entity().getPassengers().contains(player)) {
            player.leaveVehicle(); // the second click unseats, as sneak does
            return true;
        }
        if (!DisplayCarriers.isDisplayCarrier(at.getType())) {
            return false;
        }
        Entity entity = seatEntity(at, SITS.get(moddedId));
        if (entity == null || !entity.addPassenger(player)) {
            return false;
        }
        SEATS.put(at, new Seat(entity, nowTick()));
        return true;
    }

    /** The seat's display entity at {@code at}: the row's offset, or the stored collision top. */
    private static Entity seatEntity(Block at, double[] offset) {
        double ox = 0.5, oy = 0.4, oz = 0.5; // the auto offset: the seat rides a slab-height centre
        if (offset == null) {
            List<org.bukkit.util.BoundingBox> boxes = CarrierCollision.stored(at);
            if (boxes != null) {
                double top = 0;
                for (org.bukkit.util.BoundingBox box : boxes) {
                    top = Math.max(top, box.getMaxY());
                }
                oy = Math.min(top, 1.0);
                double cx = 0, cz = 0;
                for (org.bukkit.util.BoundingBox box : boxes) {
                    cx += box.getCenterX();
                    cz += box.getCenterZ();
                }
                ox = cx / boxes.size();
                oz = cz / boxes.size();
            }
        } else {
            ox = offset[0];
            oy = offset[1];
            oz = offset[2];
        }
        Location at2 = at.getLocation().add(ox, oy, oz);
        return at.getWorld().spawn(at2, ItemDisplay.class, e -> {
            e.setPersistent(false);
            e.setInvisible(true);
            e.setSilent(true);
            e.setInvulnerable(true);
            e.setGravity(false);
        });
    }

    /** The carrier at {@code at} goes: its seat with it (called from the display family's removal). */
    static void remove(Block at) {
        Seat seat = SEATS.remove(at);
        if (seat != null) {
            seat.entity().remove();
        }
    }

    /** A chunk unloads: its seats vanish with it (the entities are non-persistent). */
    static void chunkUnloaded(org.bukkit.Chunk chunk) {
        SEATS.keySet().removeIf(at -> at.getWorld().equals(chunk.getWorld())
                && at.getX() >> 4 == chunk.getX() && at.getZ() >> 4 == chunk.getZ());
    }

    /** The plugin disables: every seat goes. */
    static void removeAll() {
        for (Seat seat : SEATS.values()) {
            seat.entity().remove();
        }
        SEATS.clear();
    }

    /** The sweep (the 10-tick loop): a gone carrier or an idle seat is dropped. */
    static void sweep() {
        long now = nowTick();
        for (Map.Entry<Block, Seat> e : new ArrayList<>(SEATS.entrySet())) {
            Block at = e.getKey();
            Seat seat = e.getValue();
            boolean ridden = seat.entity().isValid() && !seat.entity().getPassengers().isEmpty();
            if (!seat.entity().isValid() || !DisplayCarriers.isDisplayCarrier(at.getType())
                    || (!ridden && now - seat.lastRideTick() > SEAT_IDLE_TICKS)) {
                seat.entity().remove();
                SEATS.remove(at);
                continue;
            }
            if (ridden) {
                SEATS.put(at, new Seat(seat.entity(), now));
            }
        }
    }

    private static long nowTick() {
        return org.bukkit.Bukkit.isPrimaryThread() ? org.bukkit.Bukkit.getCurrentTick() : 0L;
    }

    // ---------------------------------------------------------------- selftest

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("--selftest")) {
            System.exit(selftest() ? 0 : 1);
        }
        System.err.println("usage: CarrierInteractions --selftest");
        System.exit(2);
    }

    static boolean selftest() throws IOException {
        List<String> fails = new ArrayList<>();
        // the table parse: the sit rows ride, the unknown actions and the malformed rows are skipped
        Path dir = java.nio.file.Files.createTempDirectory("cim-int");
        java.nio.file.Files.writeString(dir.resolve("visual-interactions.tsv"), """
                # the interactions the layer's census named
                fakemod:chair\tsit\ttop
                fakemod:stool\tsit\t0.5,0.4375,0.5
                fakemod:lever\ttoggle\t0,0,0
                fakemod:broken\tsit\tnot,an,offset
                fakemod:short\tsit
                """, StandardCharsets.UTF_8);
        load(dir);
        check(fails, "the table loads the two seat rows", SITS.size() == 2);
        check(fails, "chair is a seat (auto/top)", isSeat("fakemod:chair") && SITS.get("fakemod:chair") == null);
        check(fails, "stool's offset parses", SITS.get("fakemod:stool") != null
                && SITS.get("fakemod:stool")[1] == 0.4375);
        check(fails, "the unknown action and the bad offset are skipped", !SITS.containsKey("fakemod:lever")
                && !SITS.containsKey("fakemod:broken") && !SITS.containsKey("fakemod:short"));
        // a missing file = an empty table (the route ships before the census fills it)
        Path empty = java.nio.file.Files.createTempDirectory("cim-int-empty");
        load(empty);
        check(fails, "a missing file = an empty table", SITS.isEmpty() && !isSeat("fakemod:chair"));
        // the offset parse contract
        check(fails, "parseOffset: top = auto", parseOffset("top") == null && parseOffset("") == null);
        double[] off = parseOffset("0.25,0.5,0.75");
        check(fails, "parseOffset: the triple", off != null && off[0] == 0.25 && off[2] == 0.75);
        check(fails, "parseOffset: the garbage is auto", parseOffset("x,y,z") == null
                && parseOffset("0.5") == null);
        // reload replaces the table (the pack can refresh mid-run)
        java.nio.file.Files.writeString(dir.resolve("visual-interactions.tsv"),
                "fakemod:bench\tsit\ttop\n", StandardCharsets.UTF_8);
        load(dir);
        check(fails, "reload replaces the table", isSeat("fakemod:bench") && !isSeat("fakemod:chair"));
        java.nio.file.Files.writeString(dir.resolve("visual-interactions.tsv"), "", StandardCharsets.UTF_8);
        load(dir);
        check(fails, "an empty file = an empty table", SITS.isEmpty());
        System.out.println(fails.isEmpty() ? "CarrierInteractions selftest ALL OK"
                : "CarrierInteractions selftest FAILED: " + fails);
        return fails.isEmpty();
    }

    private static void check(List<String> fails, String what, boolean ok) {
        if (!ok) {
            fails.add(what);
        }
    }
}
