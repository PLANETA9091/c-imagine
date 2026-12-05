package dev.cim.hud;

import dev.cim.f2v.BlockLooks;
import dev.cim.f2v.BerTable;
import dev.cim.f2v.BlockParts;
import dev.cim.f2v.F2vPack;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.logging.Logger;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The display family: a mod block with no note or mushroom slot left. In Paper's world it is a
 * barrier (the collision, invisible) with an {@code ItemDisplay} of the block's own model at its
 * centre. The item's item_model is {@link F2vPack#displayItemModel}, so the client draws the block.
 *
 * <p>Identity is O(1) and lives in the chunk: a chunk PDC key {@code disp_x_y_z} holds
 * {@code <modid>|<display uuid>} for every display position. The display entity carries its
 * block id and position in its own PDC, so a reconcile can tell its own displays from anything
 * else. A display is spawned on placement, removed with its barrier, and reconciled on every chunk
 * load: a display whose barrier is gone (or whose mod is gone) is removed, and a barrier whose
 * display is missing gets one. Entities persist with their chunk, so an unload needs no work.
 *
 * <p>Display size and place: an item_display in the NONE context draws the model unscaled, so the
 * 16-unit block model fills the block at identity scale, centred at the block centre (the gallery
 * rig measured this). The 26.3 renderer yaws every item_display by PI, so the left rotation carries
 * a counter-yaw of PI (the same correction the gallery composites apply).
 *
 * <p>Per-state looks (S3a): a display block whose state is known (the placed-state text Paper keeps,
 * {@code bs_x_y_z}) shows the look {@link BlockLooks#resolve} picks for that state: its item_model,
 * and as the right rotation the look's x/y ({@link BlockLooks#rotation}). The rig's left rotation is
 * unchanged, so the renderer's yaw still cancels. A block with no state, or no look row, keeps the
 * default item and identity right rotation (the pre-S3a display).
 *
 * <p>Multipart (S5): a multipart block has one display per ACTIVE part of its placed state
 * ({@link BlockParts#active}), each an ItemDisplay with the part's item and rotation, tagged with its part
 * signature. A sync keeps the displays already showing the wanted set and replaces the rest. Neighbour
 * changes arrive as placements (use-on and break report the cells whose shape the layer recomputed), so a
 * fence's connections follow its neighbours.
 */
final class DisplayCarriers {
    private static final String NS = "cim";
    /** On the display entity: the mod block id it stands for. */
    private static final NamespacedKey ENTITY_ID = new NamespacedKey(NS, "display_id");
    /** On the display entity: the block position it stands at ({@code x,y,z}). */
    private static final NamespacedKey ENTITY_AT = new NamespacedKey(NS, "display_at");
    /** On the display entity: the part it shows for a multipart block ({@link #partSig}); absent on a single display. */
    private static final NamespacedKey ENTITY_SIG = new NamespacedKey(NS, "display_sig");
    private static final String KEY_PREFIX = "disp_";
    private static final Pattern KEY = Pattern.compile(KEY_PREFIX + "(-?\\d+)_(-?\\d+)_(-?\\d+)");

    /** The per-state look table of the running pack ({@link BlockLooks#load}); empty until set. */
    private static volatile Map<String, List<BlockLooks.Look>> looks = Map.of();

    /** The display entities by block position, per chunk (see {@link DisplayIndex}); a chunk is indexed on first use. */
    private static final DisplayIndex INDEX = new DisplayIndex();

    private DisplayCarriers() {
    }

    /** The multipart part table of the running pack ({@link BlockParts#load}); empty until set (S5). */
    private static volatile Map<String, List<BlockParts.Row>> parts = Map.of();

    /** Installs the running pack's look table (called where the block rows are read at boot). */
    static void setLooks(Map<String, List<BlockLooks.Look>> table) {
        looks = table == null ? Map.of() : table;
        BlockLooks.invalidateCache();
    }

    /**
     * The block-entity companions of the running pack, keyed by host block ({@link BerTable}). Empty until
     * {@link #setBer} is called; nothing calls it at boot, so no companion is spawned unless a table is installed.
     */
    private static volatile Map<String, List<BerTable.Companion>> ber = Map.of();

    /** Installs the block-entity companion table (not called at boot: untested in game). */
    static void setBer(Map<String, List<BerTable.Companion>> table) {
        ber = table == null ? Map.of() : table;
    }

    /** Installs the running pack's multipart part table (called where the look table is read at boot). */
    static void setParts(Map<String, List<BlockParts.Row>> table) {
        parts = table == null ? Map.of() : table;
        BlockParts.invalidateCache();
    }

    /** A chunk unloads: its index goes (its entities go with it). Called from the chunk unload event. */
    static void chunkUnloaded(Chunk chunk) {
        INDEX.clearChunk(chunkKey(chunk));
    }

    /** True when the pack's part table names {@code moddedId} as a multipart block: one display per active part. */
    static boolean isMultipart(String moddedId) {
        return BlockParts.isMultipart(parts, moddedId);
    }

    /** The mod id of the display at a barrier's position, or null (O(1): the chunk's PDC; no entity scan). */
    static String idAt(Block block) {
        if (block == null || block.getType() != Material.BARRIER) {
            return null;
        }
        String v = block.getChunk().getPersistentDataContainer().get(slot(block), PersistentDataType.STRING);
        return v == null ? null : idOf(v);
    }

    /** The chunk's value {@code <id>|<uuid>} with the uuid taken off. */
    private static String idOf(String value) {
        int bar = value.indexOf('|');
        return bar < 0 ? value : value.substring(0, bar);
    }

    /**
     * The display stack: a paper item whose item_model names the display items/ definition. {@code itemModel}
     * is the look's (null: the block's default display item).
     */
    static ItemStack stack(String moddedId, String itemModel) {
        ItemStack stack = new ItemStack(Material.PAPER);
        org.bukkit.inventory.meta.ItemMeta meta = stack.getItemMeta();
        NamespacedKey model = NamespacedKey.fromString(itemModel != null ? itemModel : F2vPack.displayItemModel(moddedId));
        if (model != null) {
            meta.setItemModel(model);
        }
        stack.setItemMeta(meta);
        return stack;
    }

    /**
     * The rig: identity scale at the block centre (set by the caller), counter-yawed by PI for the renderer's
     * yaw on the left; {@code look} is the right rotation (the look's x/y, identity for the default).
     */
    private static Transformation rig(Quaternionf look) {
        return new Transformation(new Vector3f(0f, 0f, 0f), new Quaternionf().rotateY((float) Math.PI),
                new Vector3f(1f, 1f, 1f), look);
    }

    /** The look {@code state} shows at {@code at}, or null (no state, or no row matches it). */
    static BlockLooks.Look lookAt(Block at, String moddedId, String state) {
        if (state == null) {
            return null;
        }
        return BlockLooks.resolve(looks, moddedId, state, at.getX(), at.getY(), at.getZ());
    }

    /** Debug flag {@code -Dcim.looks.debug=true}: one INFO line per applied look (off by default). */
    private static final boolean LOOKS_DEBUG = Boolean.getBoolean("cim.looks.debug");
    private static final Logger LOOKS_LOG = Logger.getLogger("cim.looks");

    /** Logs the look a display takes for {@code state} (block, state text, chosen row, rotations). */
    static void debugLook(Block at, String moddedId, String state, BlockLooks.Look look) {
        if (!LOOKS_DEBUG) {
            return;
        }
        LOOKS_LOG.info("CIM-LOOK block=" + moddedId + " at=" + at.getX() + "," + at.getY() + "," + at.getZ()
                + " state=" + state + " variant=" + (look == null ? "null" : look.variantKey())
                + " item_model=" + (look == null ? "null" : look.itemModel())
                + " rotX=" + (look == null ? 0 : look.rotX()) + " rotY=" + (look == null ? 0 : look.rotY()));
    }

    /** Sets a display to the look of {@code state} at {@code at} (item_model and right rotation). */
    private static void apply(ItemDisplay display, Block at, String moddedId, String state) {
        BlockLooks.Look look = lookAt(at, moddedId, state);
        debugLook(at, moddedId, state, look);
        display.setItemStack(stack(moddedId, look == null ? null : look.itemModel()));
        display.setTransformation(rig(look == null ? new Quaternionf()
                : BlockLooks.rotation(look.rotX(), look.rotY())));
    }

    /**
     * Places the display family's block at {@code at} in {@code state} (the layer's placed state; null when
     * none): the barrier, its display entity and the chunk's key.
     */
    static void place(Block at, String moddedId, String state) {
        remove(at); // a stale display at this position goes first
        if (isMultipart(moddedId)) {
            List<ItemDisplay> now = syncParts(at, moddedId, state, List.of());
            keyTo(at, moddedId, now.getFirst());
            return;
        }
        ItemDisplay display = spawn(at, moddedId, state);
        at.getChunk().getPersistentDataContainer().set(slot(at), PersistentDataType.STRING,
                moddedId + "|" + display.getUniqueId());
        spawnCompanions(at, moddedId);
    }

    /**
     * A display block's state changed (the layer's use-on reported the block's new state): its display
     * shows the new look and the chunk keeps nothing new (the caller keeps the state text). False when the
     * block has no display entity to update (the chunk reconcile then gives it one with the state).
     */
    static boolean updateState(Block at, String moddedId, String state) {
        Chunk chunk = at.getChunk();
        if (isMultipart(moddedId)) {
            List<ItemDisplay> here = displaysAt(chunk, at);
            if (here.isEmpty()) {
                return false;
            }
            keyTo(at, moddedId, syncParts(at, moddedId, state, here).getFirst());
            return true;
        }
        String value = chunk.getPersistentDataContainer().get(slot(at), PersistentDataType.STRING);
        ItemDisplay display = value == null ? null : displayOf(at.getWorld(), value);
        if (display == null) {
            List<ItemDisplay> here = displaysAt(chunk, at);
            if (!here.isEmpty()) {
                display = here.get(0);
            }
        }
        if (display == null) {
            return false;
        }
        apply(display, at, moddedId, state);
        return true;
    }

    /** The display entity for {@code moddedId} at {@code at} in {@code state} (the block centre, FIXED billboard). */
    private static ItemDisplay spawn(Block at, String moddedId, String state) {
        BlockLooks.Look look = lookAt(at, moddedId, state);
        debugLook(at, moddedId, state, look);
        return spawnWith(at, moddedId, look, null);
    }

    /** One display at the block centre showing {@code look} (null: the default item); {@code sig} marks a part. */
    private static ItemDisplay spawnWith(Block at, String moddedId, BlockLooks.Look look, String sig) {
        World world = at.getWorld();
        Location centre = at.getLocation().add(0.5, 0.5, 0.5);
        String where = where(at);
        Chunk chunk = at.getChunk();
        ensureIndexed(chunk);
        ItemDisplay spawned = world.spawn(centre, ItemDisplay.class, e -> {
            e.setItemStack(stack(moddedId, look == null ? null : look.itemModel()));
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            e.setBillboard(Display.Billboard.FIXED);
            e.setTransformation(rig(look == null ? new Quaternionf()
                    : BlockLooks.rotation(look.rotX(), look.rotY())));
            PersistentDataContainer pdc = e.getPersistentDataContainer();
            pdc.set(ENTITY_ID, PersistentDataType.STRING, moddedId);
            pdc.set(ENTITY_AT, PersistentDataType.STRING, where);
            if (sig != null) {
                pdc.set(ENTITY_SIG, PersistentDataType.STRING, sig);
            }
        });
        INDEX.put(chunkKey(chunk), where, spawned.getUniqueId());
        return spawned;
    }

    /**
     * The part signature of a multipart display: its part index, item and rotation. The default display of a
     * block with no active part is {@code default}.
     */
    static String partSig(BlockLooks.Look look) {
        return look == null ? "default" : look.variantKey() + "|" + look.itemModel() + "|" + look.rotX() + "," + look.rotY();
    }

    /**
     * Makes a multipart block's displays show the parts its placed state activates: one display per active part
     * (the default one when none is active). A display whose signature matches a wanted part is kept as it is; one
     * whose part index matches is updated in place (item and transform); the rest are spawned or removed.
     * Returns the block's displays (never empty).
     */
    private static List<ItemDisplay> syncParts(Block at, String moddedId, String state, List<ItemDisplay> existing) {
        List<BlockLooks.Look> active = BlockParts.active(parts, moddedId, state == null ? "" : state,
                at.getX(), at.getY(), at.getZ());
        List<BlockLooks.Look> wanted = new ArrayList<>();
        if (active.isEmpty()) {
            wanted.add(null);
        } else {
            wanted.addAll(active);
        }
        List<String> want = new ArrayList<>();
        for (BlockLooks.Look l : wanted) {
            want.add(partSig(l));
        }
        List<String> have = new ArrayList<>();
        for (ItemDisplay d : existing) {
            String sig = d.getPersistentDataContainer().get(ENTITY_SIG, PersistentDataType.STRING);
            have.add(sig == null ? "" : sig);
        }
        PartPlan.Plan plan = PartPlan.plan(want, have);
        if (plan.unchanged()) {
            return new ArrayList<>(existing);
        }
        for (int j : plan.removed()) {
            kill(existing.get(j));
        }
        List<ItemDisplay> out = new ArrayList<>();
        for (PartPlan.Step step : plan.steps()) {
            BlockLooks.Look look = wanted.get(step.want());
            if (step.from() < 0) {
                out.add(spawnWith(at, moddedId, look, want.get(step.want())));
            } else {
                ItemDisplay d = existing.get(step.from());
                if (step.changed()) {
                    retune(d, moddedId, look, want.get(step.want()));
                }
                out.add(d);
            }
        }
        return out;
    }

    /** A kept display takes another part's item, transform and signature in place (no spawn, no removal). */
    private static void retune(ItemDisplay display, String moddedId, BlockLooks.Look look, String sig) {
        display.setItemStack(stack(moddedId, look == null ? null : look.itemModel()));
        display.setTransformation(rig(look == null ? new Quaternionf()
                : BlockLooks.rotation(look.rotX(), look.rotY())));
        display.getPersistentDataContainer().set(ENTITY_SIG, PersistentDataType.STRING, sig);
    }

    /** The loaded displays standing at {@code at}: the chunk's index (built once per chunk), no entity scan. */
    private static List<ItemDisplay> displaysAt(Chunk chunk, Block at) {
        ensureIndexed(chunk);
        String key = chunkKey(chunk);
        String where = where(at);
        List<ItemDisplay> out = new ArrayList<>();
        for (UUID uuid : INDEX.get(key, where)) {
            Entity e = chunk.getWorld().getEntity(uuid);
            if (e instanceof ItemDisplay d && d.isValid()) {
                out.add(d);
            } else {
                INDEX.drop(key, uuid); // gone outside the display family: forget it
            }
        }
        return out;
    }

    /** Indexes a chunk on first use: one scan of its entities (later calls are O(1)). */
    private static void ensureIndexed(Chunk chunk) {
        if (!INDEX.hasChunk(chunkKey(chunk))) {
            indexChunk(chunk, null);
        }
    }

    /** Rebuilds a chunk's index from its entities (on load and on first use); {@code found} receives the scan if given. */
    private static Map<String, List<ItemDisplay>> indexChunk(Chunk chunk, Map<String, List<ItemDisplay>> found) {
        String key = chunkKey(chunk);
        INDEX.clearChunk(key);
        INDEX.markChunk(key);
        Map<String, List<ItemDisplay>> byPos = found != null ? found : new HashMap<>();
        for (Entity e : chunk.getEntities()) {
            if (e instanceof ItemDisplay d) {
                String at = d.getPersistentDataContainer().get(ENTITY_AT, PersistentDataType.STRING);
                if (at != null) {
                    INDEX.put(key, at, d.getUniqueId());
                    byPos.computeIfAbsent(at, k -> new ArrayList<>()).add(d);
                }
            }
        }
        return byPos;
    }

    /** The index key of a chunk: its world and its chunk coordinates. */
    private static String chunkKey(Chunk chunk) {
        return chunk.getWorld().getUID() + ":" + chunk.getX() + ":" + chunk.getZ();
    }

    /** A display goes: its index entry and its entity. */
    private static void kill(ItemDisplay display) {
        INDEX.drop(chunkKey(display.getChunk()), display.getUniqueId());
        display.remove();
    }

    /** The chunk key of {@code at} names {@code display} (its uuid) and the mod id. */
    private static void keyTo(Block at, String moddedId, ItemDisplay display) {
        at.getChunk().getPersistentDataContainer().set(slot(at), PersistentDataType.STRING,
                moddedId + "|" + display.getUniqueId());
    }

    /**
     * The display at {@code at} goes: its entity and its chunk key. The entity is found by the uuid
     * the key holds; a chunk scan catches one the key lost. Safe on a position with no display.
     */
    static void remove(Block at) {
        Chunk chunk = at.getChunk();
        PersistentDataContainer pdc = chunk.getPersistentDataContainer();
        NamespacedKey key = slot(at);
        String value = pdc.get(key, PersistentDataType.STRING);
        pdc.remove(key);
        if (value != null) {
            ItemDisplay display = displayOf(at.getWorld(), value);
            if (display != null) {
                kill(display);
                if (!isMultipart(idOf(value))) {
                    sweepAt(chunk, at); // companions of a single display: from the index, no chunk entity scan
                    return;
                }
            }
        }
        // a multipart block has one display per part: the position is swept whether or not the key's one was there
        sweepAt(chunk, at);
    }

    /** Kills every display the index holds at {@code at} (the primary and any companions). */
    private static void sweepAt(Chunk chunk, Block at) {
        for (ItemDisplay d : displaysAt(chunk, at)) {
            kill(d);
        }
    }

    /** The companion table of a host block; empty for a multipart block or a block without companions. */
    static List<BerTable.Companion> companionsOf(String moddedId) {
        if (isMultipart(moddedId)) {
            return List.of();
        }
        return ber.getOrDefault(moddedId, List.of());
    }

    /** Spawns one companion display per table entry of {@code moddedId} at {@code at} (none when no table entry). */
    static void spawnCompanions(Block at, String moddedId) {
        for (BerTable.Companion c : companionsOf(moddedId)) {
            spawnCompanion(at, moddedId, c);
        }
    }

    /** One companion: an ItemDisplay at the block centre with the captured group's model and transform. */
    private static ItemDisplay spawnCompanion(Block at, String moddedId, BerTable.Companion c) {
        World world = at.getWorld();
        Location centre = at.getLocation().add(0.5, 0.5, 0.5);
        String where = where(at);
        Chunk chunk = at.getChunk();
        ensureIndexed(chunk);
        ItemDisplay spawned = world.spawn(centre, ItemDisplay.class, e -> {
            e.setItemStack(stack(moddedId, c.model()));
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            e.setBillboard(Display.Billboard.FIXED);
            e.setTransformation(companionTransformation(c));
            PersistentDataContainer pdc = e.getPersistentDataContainer();
            pdc.set(ENTITY_ID, PersistentDataType.STRING, moddedId);
            pdc.set(ENTITY_AT, PersistentDataType.STRING, where);
            pdc.set(ENTITY_SIG, PersistentDataType.STRING, BerTable.sig(c));
        });
        INDEX.put(chunkKey(chunk), where, spawned.getUniqueId());
        return spawned;
    }

    /** The Bukkit transformation of a companion (T, L, S, R from {@link BerTable}). */
    static Transformation companionTransformation(BerTable.Companion c) {
        double[] t = c.translation();
        double[] l = c.left();
        double[] s = c.scale();
        double[] r = c.right();
        return new Transformation(new Vector3f((float) t[0], (float) t[1], (float) t[2]),
                new Quaternionf((float) l[0], (float) l[1], (float) l[2], (float) l[3]),
                new Vector3f((float) s[0], (float) s[1], (float) s[2]),
                new Quaternionf((float) r[0], (float) r[1], (float) r[2], (float) r[3]));
    }

    /** A companion that stays in place takes the table's current item and transform (signature updated). */
    private static void retuneCompanion(ItemDisplay display, String moddedId, BerTable.Companion c) {
        display.setItemStack(stack(moddedId, c.model()));
        display.setTransformation(companionTransformation(c));
        display.getPersistentDataContainer().set(ENTITY_SIG, PersistentDataType.STRING, BerTable.sig(c));
    }

    /**
     * Brings a single block's companions in line with the table: PartPlan keeps those whose signature matches, retunes
     * one whose index matches, spawns the missing and removes the rest.
     */
    private static void reconcileCompanions(Block at, String moddedId, List<ItemDisplay> have) {
        List<BerTable.Companion> want = companionsOf(moddedId);
        List<String> wantSigs = new ArrayList<>();
        for (BerTable.Companion c : want) {
            wantSigs.add(BerTable.sig(c));
        }
        List<String> haveSigs = new ArrayList<>();
        for (ItemDisplay d : have) {
            String sig = d.getPersistentDataContainer().get(ENTITY_SIG, PersistentDataType.STRING);
            haveSigs.add(sig == null ? "" : sig);
        }
        PartPlan.Plan plan = PartPlan.plan(wantSigs, haveSigs);
        for (int j : plan.removed()) {
            kill(have.get(j));
        }
        for (PartPlan.Step step : plan.steps()) {
            BerTable.Companion c = want.get(step.want());
            if (step.from() < 0) {
                spawnCompanion(at, moddedId, c);
            } else if (step.changed()) {
                retuneCompanion(have.get(step.from()), moddedId, c);
            }
        }
    }

    /** The loaded display a chunk value's uuid names, or null (malformed, unloaded or not a display). */
    private static ItemDisplay displayOf(World world, String value) {
        int bar = value.indexOf('|');
        if (bar < 0) {
            return null;
        }
        try {
            Entity e = world.getEntity(UUID.fromString(value.substring(bar + 1)));
            return e instanceof ItemDisplay d ? d : null;
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    /** True when the chunk keeps a display key for {@code at} (the key names the display; the entity may be gone). */
    static boolean hasKey(Block at) {
        return at.getChunk().getPersistentDataContainer().has(slot(at), PersistentDataType.STRING);
    }

    /** True when a barrier at {@code block} is a display (the pistons and explosions read it). */
    static boolean displayed(Block block) {
        return idAt(block) != null;
    }

    /**
     * Reconciles a loaded chunk's displays. A key whose barrier stands and whose mod is {@code known}
     * keeps (or gets) exactly one display; every other key goes, with its display. A display no key
     * owns is removed. Does nothing until the chunk's entities are loaded (the caller retries then).
     */
    static void adopt(Chunk chunk, Predicate<String> known, Function<Block, String> stateOf) {
        if (!chunk.isEntitiesLoaded()) {
            return;
        }
        World world = chunk.getWorld();
        PersistentDataContainer pdc = chunk.getPersistentDataContainer();
        Map<String, List<ItemDisplay>> byPos = indexChunk(chunk, new HashMap<>()); // the load's one scan rebuilds the index
        List<NamespacedKey> keys = new ArrayList<>(pdc.getKeys());
        for (NamespacedKey key : keys) {
            if (!NS.equals(key.getNamespace()) || !key.getKey().startsWith(KEY_PREFIX)) {
                continue;
            }
            Matcher m = KEY.matcher(key.getKey());
            if (!m.matches()) {
                pdc.remove(key);
                continue;
            }
            int x = Integer.parseInt(m.group(1));
            int y = Integer.parseInt(m.group(2));
            int z = Integer.parseInt(m.group(3));
            Block at = world.getBlockAt(x, y, z);
            String value = pdc.get(key, PersistentDataType.STRING);
            String id = value == null ? null : idOf(value);
            if (id == null || at.getType() != Material.BARRIER || !known.test(id)) {
                pdc.remove(key); // no barrier, or the mod is gone: the display goes too
                continue;
            }
            String where = where(at);
            if (isMultipart(id)) {
                // one display per active part: the parts the state activates, the rest of the set goes
                String partState = stateOf == null ? null : stateOf.apply(at);
                List<ItemDisplay> shown = byPos.remove(where);
                List<ItemDisplay> now = syncParts(at, id, partState, shown == null ? List.of() : shown);
                keyTo(at, id, now.getFirst());
                continue;
            }
            List<ItemDisplay> all = byPos.remove(where);
            List<ItemDisplay> here = new ArrayList<>();
            List<ItemDisplay> companions = new ArrayList<>();
            if (all != null) {
                for (ItemDisplay d : all) {
                    String sig = d.getPersistentDataContainer().get(ENTITY_SIG, PersistentDataType.STRING);
                    (BerTable.isCompanionSig(sig) ? companions : here).add(d);
                }
            }
            // one display per position: the one the key names when it is there, else the first
            ItemDisplay keep = null;
            String uuid = value.substring(value.indexOf('|') + 1);
            for (ItemDisplay d : here) {
                if (d.getUniqueId().toString().equals(uuid)) {
                    keep = d;
                    break;
                }
            }
            if (keep == null && !here.isEmpty()) {
                keep = here.get(0);
            }
            String state = stateOf == null ? null : stateOf.apply(at);
            if (keep == null) {
                keep = spawn(at, id, state);
            } else {
                apply(keep, at, id, state); // a kept display takes the look of the state it stands in
            }
            for (ItemDisplay d : here) {
                if (d != keep) {
                    kill(d);
                }
            }
            reconcileCompanions(at, id, companions);
            pdc.set(key, PersistentDataType.STRING, id + "|" + keep.getUniqueId());
        }
        // displays no key owns: stale
        for (Map.Entry<String, List<ItemDisplay>> stale : byPos.entrySet()) {
            for (ItemDisplay d : stale.getValue()) {
                kill(d);
            }
        }
    }

    /** The block position as the display entity records it. */
    private static String where(Block at) {
        return at.getX() + "," + at.getY() + "," + at.getZ();
    }

    /** The chunk PDC key of a block's display position. */
    private static NamespacedKey slot(Block at) {
        return new NamespacedKey(NS, KEY_PREFIX + at.getX() + "_" + at.getY() + "_" + at.getZ());
    }
}
