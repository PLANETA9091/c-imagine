package dev.cim.f2v;

import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * docs/bugs.md #9 THE CARRIER COLLISION: the display family's carrier is a barrier — full-cell
 * collision — and the mod block's own shape never reached Paper: a slab is walked through, a
 * door's open half is solid, a seat has no face to stand on. The layer reports the placed
 * block's collision boxes with every placement (the {@code placedbox} lines, block-relative
 * spans exactly like the door-shape reply) — this system rides them: the {@link DoorCollision}
 * route (the vanilla-collision shulker proxies) generalized from the door family to EVERY
 * display carrier.
 *
 * <p>The boxes persist in the chunk PDC ({@code col_x_y_z}) so a chunk reload re-adopts them
 * (the proxy entities are non-persistent and vanish with the chunk, exactly like the door
 * shells). The validity sweep re-spawns a dead proxy from the stored boxes and forgets a
 * position whose barrier is gone.
 *
 * <p>THE FULL-CELL LAW: a box that covers the whole cell adds nothing over the barrier's own
 * collision — such a placement spawns no proxies (the pre-fix behavior stands, one shulker
 * per custom cube is not spent). The sweep and the adopt never force-load a chunk.
 *
 * <p>THE YIELD LAW (14-e350, the #9 remaining half the 14-e348 legs measured): a non-full-cell
 * shape's carrier STEPS ASIDE — the barrier's full-cell collision trumps the shape's own proxies
 * (the cow stood at the cell top +1.0: a slab's half height is unreachable while the barrier
 * stands). The yielded holder is LIGHT at level 0 — no collision, no light, no render, not
 * replaceable — and the shape's proxies own the collision alone. A full-cell cell keeps the
 * barrier (its collision IS the shape).
 */
final class CarrierCollision {
    private static final String NS = "cim";
    /** The chunk PDC key of a position's collision boxes: {@code col_x_y_z}. */
    private static final NamespacedKey KEY_PREFIX = new NamespacedKey(NS, "col_");
    private static final Pattern KEY = Pattern.compile("col_(-?\\d+)_(-?\\d+)_(-?\\d+)");

    /** The live proxies per block position (the DoorCollision route's handles). */
    private static final Map<Block, List<DoorCollision.Proxy>> PROXIES = new HashMap<>();

    private CarrierCollision() {
    }

    /**
     * The display carrier at {@code at} shows {@code boxes} (block-relative, the layer's
     * placedbox spans): the stale proxies and the stored key go, non-empty boxes are stored
     * in the chunk and their proxies spawn. EMPTY boxes are a keep-existing no-op (the tick
     * protocol's changed cells carry no boxes — a shape the layer did not re-report must
     * keep the collision it was placed with).
     */
    static void place(Block at, List<BoundingBox> boxes) {
        if (boxes == null || boxes.isEmpty()) {
            return;
        }
        remove(at);
        boolean partial = !fullCell(boxes);
        yieldHolder(at, partial); // the yield law: the carrier steps aside for a non-full-cell shape
        if (!partial) {
            return; // the barrier's own collision is the shape: no proxies, no key
        }
        store(at, boxes);
        spawn(at);
    }

    /** New source-authoritative route: prepare every original shape and
     * verify every NEW actual native entity box before changing any holder
     * or retiring old Shulkers. Explicit unknown source shape is never here. */
    static void applyNative(Block at,NativeSourceCollisionPlan.Plan plan){applyNativeBatch(Map.of(at,plan));}
    private record NativeChange(Block at,NativeSourceCollisionPlan.Plan plan,
                     org.bukkit.block.data.BlockData oldData,String oldText,List<DoorCollision.Proxy> old,
                     List<DoorCollision.Proxy> next) {}
    static void applyNativeBatch(Map<Block,NativeSourceCollisionPlan.Plan> shapes){
        if(!org.bukkit.Bukkit.isPrimaryThread()||shapes.size()>2048||shapes.values().stream().mapToLong(p->p.cubes().size()).sum()>4096)throw new IllegalStateException("Native source collision cohort bound/thread");
        List<NativeChange> staged=new ArrayList<>();
        try{
            // No host block mutation or old Shulker cleanup during preparation.
            for(var entry:shapes.entrySet()){
                Block at=entry.getKey();var plan=entry.getValue();
                if(!at.getWorld().isChunkLoaded(at.getX()>>4,at.getZ()>>4)||!DisplayCarriers.isDisplayCarrier(at.getType()))
                    throw new IllegalStateException("Native source collision requires a loaded projected host carrier");
                var oldData=at.getBlockData().clone();var pdc=at.getChunk().getPersistentDataContainer();
                String oldText=pdc.get(key(at),PersistentDataType.STRING);
                List<DoorCollision.Proxy> old=PROXIES.get(at),next=List.of();
                if(plan.mode()==NativeSourceCollisionPlan.Mode.SHULKER_PROXIES)next=DoorCollision.spawn(at,plan.boxes());
                var stagedChange=new NativeChange(at,plan,oldData,oldText,old,next);staged.add(stagedChange);
                if(next.size()!=plan.cubes().size())throw new IllegalStateException("Native source proxy extent");
                for(int i=0;i<next.size();i++){
                    var cube=plan.cubes().get(i).clone().shift(at.getX(),at.getY(),at.getZ());
                    var shell=next.get(i).shell();
                    if(!shell.isValid()||!NativeSourceCollisionPlan.sameBounds(shell.getBoundingBox(),cube,1e-6))
                        throw new IllegalStateException("Actual native Shulker bounds differ from original source box");
                }
            }
        }catch(RuntimeException refused){
            for(var c:staged)for(var proxy:c.next)proxy.remove();
            throw refused;
        }
        try{
            for(var c:staged){
                yieldHolder(c.at,c.plan.mode()!=NativeSourceCollisionPlan.Mode.FULL_NATIVE_CELL);
                if(c.plan.mode()==NativeSourceCollisionPlan.Mode.SHULKER_PROXIES)store(c.at,c.plan.boxes());
                else c.at.getChunk().getPersistentDataContainer().remove(key(c.at));
            }
        }catch(RuntimeException refused){
            for(var c:staged){
                for(var proxy:c.next)proxy.remove();
                c.at.setBlockData(c.oldData,false);
                var pdc=c.at.getChunk().getPersistentDataContainer();
                if(c.oldText==null)pdc.remove(key(c.at));else pdc.set(key(c.at),PersistentDataType.STRING,c.oldText);
            }
            throw refused;
        }
        for(var c:staged)if(c.next.isEmpty())PROXIES.remove(c.at);else PROXIES.put(c.at,c.next);
        for(var c:staged)if(c.old!=null)for(var proxy:c.old)proxy.remove();
    }

    /** The holder material per shape class: a non-full-cell shape yields to the level-0 light, a full cell keeps the barrier. */
    static Material holderFor(boolean yield) {
        return yield ? Material.LIGHT : Material.BARRIER;
    }

    /**
     * The block at {@code at} becomes its shape class's own holder (idempotent). The yielded
     * holder's level drops to 0: the vanilla {@code light} block's default state is 15, and the
     * holder must emit nothing (the live-brightness law, docs/bugs.md #5, samples the neighbours).
     */
    private static void yieldHolder(Block at, boolean yield) {
        Material want = holderFor(yield);
        if (at.getType() == want) {
            return;
        }
        at.setType(want, false);
        if (yield) {
            org.bukkit.block.data.type.Light data = (org.bukkit.block.data.type.Light) at.getBlockData();
            data.setLevel(0);
            at.setBlockData(data, false);
        }
    }

    /** The carrier at {@code at} goes: the proxies and the stored boxes with it. */
    static void remove(Block at) {
        List<DoorCollision.Proxy> proxies = PROXIES.remove(at);
        if (proxies != null) {
            for (DoorCollision.Proxy proxy : proxies) {
                proxy.remove();
            }
        }
        at.getChunk().getPersistentDataContainer().remove(key(at));
    }

    /** A chunk unloads: its proxies vanish with it; the map forgets (the PDC keys stay). */
    static void chunkUnloaded(Chunk chunk) {
        PROXIES.keySet().removeIf(at -> sameChunk(at, chunk));
    }

    /** The plugin disables: every proxy goes (the PDC keys stay for the next boot's adopt). */
    static void removeAll() {
        for (List<DoorCollision.Proxy> proxies : PROXIES.values()) {
            for (DoorCollision.Proxy proxy : proxies) {
                proxy.remove();
            }
        }
        PROXIES.clear();
    }

    /**
     * A chunk loaded: its stored positions re-spawn their proxies (the entities are
     * non-persistent). Only loaded chunks are read; the pass is idempotent.
     */
    static void adopt(Chunk chunk) {
        PersistentDataContainer pdc = chunk.getPersistentDataContainer();
        for (NamespacedKey key : new ArrayList<>(pdc.getKeys())) {
            Matcher m = KEY.matcher(key.getKey());
            if (!m.matches()) {
                continue;
            }
            Block at = chunk.getWorld().getBlockAt(Integer.parseInt(m.group(1)),
                    Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
            List<BoundingBox> boxes = parse(pdc.get(key, PersistentDataType.STRING));
            if (boxes.isEmpty() || !DisplayCarriers.isDisplayCarrier(at.getType())) {
                pdc.remove(key); // the carrier is gone (or the text is stale): the key goes
                continue;
            }
            if (!PROXIES.containsKey(at)) {
                store(at, boxes);
                spawn(at);
            }
        }
    }

    /**
     * The validity sweep (the 10-tick loop): a dead or unmounted shell re-spawns from the
     * stored boxes; a position whose barrier is gone (or whose chunk unloaded) is forgotten.
     */
    static void sweep() {
        for (Map.Entry<Block, List<DoorCollision.Proxy>> e : new ArrayList<>(PROXIES.entrySet())) {
            Block at = e.getKey();
            if (!at.getChunk().isLoaded() || !DisplayCarriers.isDisplayCarrier(at.getType())) {
                forget(at);
                continue;
            }
            boolean alive = !e.getValue().isEmpty();
            for (DoorCollision.Proxy proxy : e.getValue()) {
                alive &= proxy.shell().isValid() && proxy.shell().getVehicle() == proxy.mount();
            }
            if (!alive) {
                forget(at);
                List<BoundingBox> boxes = parse(at.getChunk().getPersistentDataContainer()
                        .get(key(at), PersistentDataType.STRING));
                if (!boxes.isEmpty()) {
                    store(at, boxes);
                    spawn(at);
                }
            }
        }
    }

    /** The stored boxes at {@code at}, or null (the seat route's "top" offset reads them). */
    static List<BoundingBox> stored(Block at) {
        if (!DisplayCarriers.isDisplayCarrier(at.getType())) {
            return null;
        }
        List<BoundingBox> boxes = parse(at.getChunk().getPersistentDataContainer()
                .get(key(at), PersistentDataType.STRING));
        return boxes.isEmpty() ? null : boxes;
    }

    /**
     * The live collision proxies at {@code at} (the survival smoke's receipt: a non-full shape
     * spawns them, the full-cell law and a cleanup remove them — docs/bugs.md #9's falsifier).
     */
    static int proxyCount(Block at) {
        List<DoorCollision.Proxy> proxies = PROXIES.get(at);
        return proxies == null ? 0 : proxies.size();
    }

    // ---------------------------------------------------------------- internals

    private static void spawn(Block at) {
        List<BoundingBox> boxes = parse(at.getChunk().getPersistentDataContainer()
                .get(key(at), PersistentDataType.STRING));
        if (boxes.isEmpty()) {
            return;
        }
        try {
            PROXIES.put(at, DoorCollision.spawn(at, boxes));
        } catch (RuntimeException failure) {
            // the shape is beyond the shulker route (thinner than 1/16, over the budget):
            // the barrier's own collision stands, the gap is named in the log
            java.util.logging.Logger.getLogger("cim.collision").warning(
                    "[c-imagine] carrier collision skipped at " + at.getX() + "," + at.getY() + ","
                            + at.getZ() + ": " + failure.getMessage());
            PROXIES.remove(at);
        }
    }

    private static void forget(Block at) {
        List<DoorCollision.Proxy> proxies = PROXIES.remove(at);
        if (proxies != null) {
            for (DoorCollision.Proxy proxy : proxies) {
                proxy.remove();
            }
        }
    }

    private static void store(Block at, List<BoundingBox> boxes) {
        StringBuilder sb = new StringBuilder();
        for (BoundingBox box : boxes) {
            if (!sb.isEmpty()) {
                sb.append(';');
            }
            sb.append(num(box.getMinX())).append(',').append(num(box.getMinY())).append(',')
                    .append(num(box.getMinZ())).append(',').append(num(box.getMaxX())).append(',')
                    .append(num(box.getMaxY())).append(',').append(num(box.getMaxZ()));
        }
        at.getChunk().getPersistentDataContainer().set(key(at), PersistentDataType.STRING, sb.toString());
    }

    /** Binary64 round-trip text: preserve original coordinates on reload.
     * Older saved three-decimal values remain readable; no reconstruction. */
    private static String num(double v) {
        return Double.toString(v);
    }

    /** The boxes' PDC text back to boxes; malformed fragments are skipped. */
    static List<BoundingBox> parse(String text) {
        List<BoundingBox> out = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return out;
        }
        for (String part : text.split(";")) {
            String[] n = part.split(",");
            if (n.length != 6) {
                continue;
            }
            try {
                out.add(new BoundingBox(Double.parseDouble(n[0]), Double.parseDouble(n[1]),
                        Double.parseDouble(n[2]), Double.parseDouble(n[3]), Double.parseDouble(n[4]),
                        Double.parseDouble(n[5])));
            } catch (NumberFormatException malformed) {
                // skipped: the collision is advisory, the barrier's own collision stands
            }
        }
        return out;
    }

    /** True when one box covers the whole cell (the barrier's collision already is the shape). */
    static boolean fullCell(List<BoundingBox> boxes) {
        for (BoundingBox box : boxes) {
            if (box.getMinX() <= 0.01 && box.getMinY() <= 0.01 && box.getMinZ() <= 0.01
                    && box.getMaxX() >= 0.99 && box.getMaxY() >= 0.99 && box.getMaxZ() >= 0.99) {
                return true;
            }
        }
        return false;
    }

    private static NamespacedKey key(Block at) {
        return new NamespacedKey(NS, "col_" + at.getX() + "_" + at.getY() + "_" + at.getZ());
    }

    private static boolean sameChunk(Block at, Chunk chunk) {
        return at.getWorld().equals(chunk.getWorld()) && at.getX() >> 4 == chunk.getX()
                && at.getZ() >> 4 == chunk.getZ();
    }

    // ---------------------------------------------------------------- selftest

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--selftest")) {
            System.exit(selftest() ? 0 : 1);
        }
        System.err.println("usage: CarrierCollision --selftest");
        System.exit(2);
    }

    static boolean selftest() {
        List<String> fails = new ArrayList<>();
        // the parse round trip: the boxes' text -> boxes (block-relative spans)
        String text = "0,0,0,1,0.5,1;0.4,0.5,0.4,0.6,1,0.6";
        List<BoundingBox> boxes = parse(text);
        boolean ok = boxes.size() == 2
                && Math.abs(boxes.get(0).getMinY() - 0.0) < 1e-9 && Math.abs(boxes.get(0).getMaxY() - 0.5) < 1e-9
                && Math.abs(boxes.get(1).getMinX() - 0.4) < 1e-9 && Math.abs(boxes.get(1).getMaxZ() - 0.6) < 1e-9;
        check(fails, "parse: two spans round trip", ok);
        check(fails, "parse: null/empty/malformed are safe", parse(null).isEmpty() && parse("").isEmpty()
                && parse("0,0,0").isEmpty() && parse("a,b,c,d,e,f").isEmpty());
        // the store text shape: three-place decimals, trailing zeros trimmed
        check(fails, "num trims the trailing zeros", num(1.0).equals("1") && num(0.5).equals("0.5")
                && num(0.4375).equals("0.438"));
        // the full-cell law
        check(fails, "full cell detected", fullCell(List.of(new BoundingBox(0, 0, 0, 1, 1, 1))));
        check(fails, "full cell with slop detected", fullCell(List.of(
                new BoundingBox(0.005, 0, 0, 0.995, 1, 1))));
        check(fails, "a slab is not a full cell", !fullCell(List.of(new BoundingBox(0, 0, 0, 1, 0.5, 1))));
        check(fails, "empty boxes are not a full cell", !fullCell(List.of()));
        // the key contract: the chunk PDC spells col_x_y_z (the adopt's regex reads it)
        check(fails, "key pattern matches the PDC spelling", KEY.matcher("col_-5_-60_9").matches()
                && KEY.matcher("col_x_y_z").matches() == false
                && KEY.matcher("cim.col_1_2_3").matches() == false);
        // the stored text survives the round trip through num()
        StringBuilder sb = new StringBuilder();
        for (BoundingBox box : boxes) {
            if (!sb.isEmpty()) {
                sb.append(';');
            }
            sb.append(num(box.getMinX())).append(',').append(num(box.getMinY())).append(',')
                    .append(num(box.getMinZ())).append(',').append(num(box.getMaxX())).append(',')
                    .append(num(box.getMaxY())).append(',').append(num(box.getMaxZ()));
        }
        check(fails, "store text re-parses to the same spans", parse(sb.toString()).size() == 2
                && Math.abs(parse(sb.toString()).get(1).getMinX() - 0.4) < 1e-9);
        check(fails, "unused constant holds its namespace", KEY_PREFIX.getNamespace().equals("cim"));
        // THE YIELD LAW (14-e350): the holder material per shape class; the display-carrier law
        check(fails, "the holder law: a non-full-cell shape yields to the light, a full cell keeps the barrier",
                holderFor(false) == Material.BARRIER && holderFor(true) == Material.LIGHT);
        check(fails, "the display carriers are the barrier and the yielded light, nothing else",
                DisplayCarriers.isDisplayCarrier(Material.BARRIER) && DisplayCarriers.isDisplayCarrier(Material.LIGHT)
                        && !DisplayCarriers.isDisplayCarrier(Material.STONE)
                        && !DisplayCarriers.isDisplayCarrier(Material.NOTE_BLOCK));
        System.out.println(fails.isEmpty() ? "CarrierCollision selftest ALL OK"
                : "CarrierCollision selftest FAILED: " + fails);
        return fails.isEmpty();
    }

    private static void check(List<String> fails, String what, boolean ok) {
        if (!ok) {
            fails.add(what);
        }
    }
}
