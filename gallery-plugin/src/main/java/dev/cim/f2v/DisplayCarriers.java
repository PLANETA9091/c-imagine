package dev.cim.f2v;

import dev.cim.f2v.BlockLooks;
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
import org.bukkit.plugin.Plugin;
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

    /** The part table's block ids (the survival smoke's #17 leg picks its carrier from them). */
    static java.util.Set<String> multipartIds() {
        return parts.keySet();
    }

    /**
     * The display family's carrier materials (14-e350, docs/bugs.md #9's remaining half): the
     * BARRIER (full-cell shapes — its own collision IS the shape) and the LIGHT at level 0 (the
     * yielded holder for non-full-cell shapes — the barrier's full-cell collision trumped the
     * shape's own proxies, the 14-e348 finding). Render-neutral: neither block draws anything
     * client-side; the level-0 light emits nothing (the live-brightness law rides untouched).
     */
    static boolean isDisplayCarrier(Material type) {
        return type == Material.BARRIER || type == Material.LIGHT;
    }

    /** The mod id of the display at a carrier's position, or null (O(1): the chunk's PDC; no entity scan). */
    static String idAt(Block block) {
        if (block == null || !isDisplayCarrier(block.getType())) {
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
     * docs/bugs.md #5 THE LIVE BRIGHTNESS: the last {block, sky} sample applied to each
     * display (uuid -> sample). The refresh loop (and every spawn/apply) re-samples the live
     * world light and writes the override only when the sample moved — one entity-metadata
     * write per real change, never per tick.
     */
    private static final Map<java.util.UUID, int[]> LIT = new java.util.concurrent.ConcurrentHashMap<>();

    /** The brightness loop's once-guard (the pack can install more than once per boot). */
    private static volatile boolean litLoopStarted;

    /**
     * docs/bugs.md #5: starts the live-brightness refresh loop (every 10 ticks, 0.5 s).
     * The display composites are world-lit (the pack's {@code worldLit} display route — no
     * {@code light_emission} floor), so the client multiplies the model by the Brightness
     * override and the override must carry the live world light: night darkens an outdoor
     * block, a torch next to it lights it, exactly like a real block's own shading.
     */
    static void startBrightnessLoop(Plugin plugin) {
        if (plugin == null || litLoopStarted) {
            return;
        }
        litLoopStarted = true;
        plugin.getServer().getScheduler().runTaskTimer(plugin, DisplayCarriers::refreshBrightness, 10L, 10L);
    }

    /** One refresh pass: every indexed display in every loaded chunk re-samples its world light,
     *  and the collision/seat systems sweep their validity (#9/#10 ride the same 10-tick beat). */
    private static void refreshBrightness() {
        CarrierCollision.sweep();
        CarrierInteractions.sweep();
        for (String key : INDEX.chunks()) {
            String[] parts = key.split(":");
            if (parts.length != 3) {
                continue;
            }
            org.bukkit.World world;
            try {
                world = org.bukkit.Bukkit.getWorld(java.util.UUID.fromString(parts[0]));
            } catch (IllegalArgumentException badUid) {
                continue;
            }
            if (world == null) {
                continue;
            }
            int cx, cz;
            try {
                cx = Integer.parseInt(parts[1]);
                cz = Integer.parseInt(parts[2]);
            } catch (NumberFormatException badCoord) {
                continue;
            }
            if (!world.isChunkLoaded(cx, cz)) {
                continue;
            }
            for (java.util.UUID uuid : INDEX.all(key)) {
                org.bukkit.entity.Entity e = world.getEntity(uuid);
                if (!(e instanceof ItemDisplay d) || !d.isValid()) {
                    LIT.remove(uuid); // gone outside the display family: forget the cache line too
                    continue;
                }
                String where = d.getPersistentDataContainer().get(ENTITY_AT, PersistentDataType.STRING);
                if (where == null) {
                    continue;
                }
                String[] xyz = where.split(",");
                if (xyz.length != 3) {
                    continue;
                }
                int x, y, z;
                try {
                    x = Integer.parseInt(xyz[0]);
                    y = Integer.parseInt(xyz[1]);
                    z = Integer.parseInt(xyz[2]);
                } catch (NumberFormatException badPos) {
                    continue;
                }
                applyBrightness(d, world.getBlockAt(x, y, z));
                refreshTint(d, world.getBlockAt(x, y, z),
                        d.getPersistentDataContainer().get(ENTITY_ID, PersistentDataType.STRING));
            }
        }
    }

    /** Event-driven original-source pin update for exactly one indexed display cell.
     * No global entity sweep and no fallback write when source revision incomplete. */
    static int refreshNativeSourceLight(World world,int x,int y,int z){
        if(!world.isChunkLoaded(x>>4,z>>4))return 0;
        String key=world.getUID()+":"+(x>>4)+":"+(z>>4),where=x+","+y+","+z;
        var ids=INDEX.get(key,where);if(ids.isEmpty())return 0;
        int[] source=LiveLight.sampleOriginal(world.getBlockAt(x,y,z));if(source==null)return 0;
        int changed=0;
        for(var id:ids){
            var entity=world.getEntity(id);
            if(!(entity instanceof ItemDisplay display)||!display.isValid()||!where.equals(display.getPersistentDataContainer().get(ENTITY_AT,PersistentDataType.STRING)))continue;
            int[] prev=LIT.get(id);if(prev!=null&&prev[0]==source[0]&&prev[1]==source[1])continue;
            LIT.put(id,source);display.setBrightness(new Display.Brightness(source[0],source[1]));changed++;
        }
        return changed;
    }

    /** Samples the live world light at {@code at} and writes the override when it moved. */
    private static void applyBrightness(ItemDisplay display, Block at) {
        int[] lit = LiveLight.sample(at);
        int[] prev = LIT.get(display.getUniqueId());
        if (prev != null && prev[0] == lit[0] && prev[1] == lit[1]) {
            return;
        }
        LIT.put(display.getUniqueId(), lit);
        display.setBrightness(new Display.Brightness(lit[0], lit[1]));
    }

    /**
     * The display stack: a paper item whose item_model names the display items/ definition. {@code itemModel}
     * is the look's (null: the block's default display item). {@code tint} >= 0 rides the LIVE biome
     * color as the stack's custom_model_data colors (docs/bugs.md #13 — the def's tint sources read
     * them; a tint of -1 writes nothing, the def's default stands).
     */
    static ItemStack stack(String moddedId, String itemModel, int tint) {
        ItemStack stack = new ItemStack(Material.PAPER);
        org.bukkit.inventory.meta.ItemMeta meta = stack.getItemMeta();
        NamespacedKey model = NamespacedKey.fromString(itemModel != null ? itemModel : F2vPack.displayItemModel(moddedId));
        if (model != null) {
            meta.setItemModel(model);
        }
        if (tint >= 0) {
            org.bukkit.inventory.meta.components.CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
            cmd.setColors(List.of(org.bukkit.Color.fromRGB(tint & 0xFFFFFF)));
            meta.setCustomModelDataComponent(cmd);
        }
        stack.setItemMeta(meta);
        return stack;
    }

    /** The stack without the live tint (the routes that have no block at hand). */
    static ItemStack stack(String moddedId, String itemModel) {
        return stack(moddedId, itemModel, -1);
    }

    /**
     * 14-e338 THE BREAK-PARTICLE ART (docs/bugs.md #12): the display family's carrier is a
     * barrier, and a position with no model generates no break burst — the break looked dead.
     * The burst's art = the display's own item stack (the CMD model the client already bakes
     * for the display), so the particles render the modded block's own look. The first display
     * standing at the block carries it; null when none does.
     */
    /** The persistent original mesh, only for single non-multipart displays. */
    /** Original carrier's saved display identity changes when an identical
     * block is replaced. Includes multipart displays' canonical first UUID. */
    static UUID miningIdentity(Block block) {
        if(block==null||!isDisplayCarrier(block.getType()))return null;
        String value=block.getChunk().getPersistentDataContainer().get(slot(block),PersistentDataType.STRING);
        if(value==null||value.indexOf('|')<0)return null;
        try{return UUID.fromString(value.substring(value.indexOf('|')+1));}
        catch(IllegalArgumentException invalid){return null;}
    }

    static ItemDisplay miningDisplay(Block block) {
        if(block==null||!isDisplayCarrier(block.getType())||!block.getWorld().isChunkLoaded(block.getX()>>4,block.getZ()>>4))return null;
        String id=idAt(block);
        if(id==null||isMultipart(id))return null;
        var displays=displaysAt(block.getChunk(),block);
        return displays.size()==1?displays.getFirst():null;
    }

    static ItemStack particleStack(Block block) {
        if (block == null || !isDisplayCarrier(block.getType())) {
            return null;
        }
        List<ItemDisplay> here = displaysAt(block.getChunk(), block);
        return here.isEmpty() ? null : here.getFirst().getItemStack();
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
        var observed=NativeObservedMaterialVisual.lookup(at,moddedId,state);
        if(observed!=null)return observed;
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

    /** Sets a display to the look of {@code state} at {@code at} (item_model, right rotation, live tint). */
    private static void apply(ItemDisplay display, Block at, String moddedId, String state) {
        apply(display,at,moddedId,state,null);
    }
    private static void apply(ItemDisplay display, Block at, String moddedId, String state, BlockLooks.Look prepared) {
        BlockLooks.Look look = prepared==null?lookAt(at,moddedId,state):prepared;
        debugLook(at, moddedId, state, look);
        ItemStack next=stack(moddedId, look == null ? null : look.itemModel(), LiveBiomeTint.tintAt(at, moddedId));
        if(!next.equals(display.getItemStack()))display.setItemStack(next);
        Transformation transform=rig(look == null ? new Quaternionf()
                : BlockLooks.rotation(look.rotX(), look.rotY()));
        if(!transform.equals(display.getTransformation()))display.setTransformation(transform);
    }

    /**
     * Places the display family's block at {@code at} in {@code state} (the layer's placed state; null when
     * none): the barrier, its display entity and the chunk's key.
     */
    static void place(Block at, String moddedId, String state) {
        place(at,moddedId,state,null);
    }

    /** Explicit preflight model for isolated observed-context trials. */
    static void place(Block at, String moddedId, String state, BlockLooks.Look prepared) {
        remove(at); // a stale display at this position goes first
        if (isMultipart(moddedId)) {
            if(prepared!=null)throw new IllegalArgumentException("prepared context conflicts with multipart table");
            List<ItemDisplay> now = syncParts(at, moddedId, state, List.of());
            keyTo(at, moddedId, now.getFirst());
            return;
        }
        ItemDisplay display = prepared==null?spawn(at,moddedId,state):spawnWith(at,moddedId,prepared,null);
        at.getChunk().getPersistentDataContainer().set(slot(at), PersistentDataType.STRING,
                moddedId + "|" + display.getUniqueId());
    }

    /**
     * A display block's state changed (the layer's use-on reported the block's new state): its display
     * shows the new look and the chunk keeps nothing new (the caller keeps the state text). False when the
     * block has no display entity to update (the chunk reconcile then gives it one with the state).
     */
    static boolean updateState(Block at, String moddedId, String state) {
        return updateState(at,moddedId,state,null);
    }
    static boolean updateState(Block at, String moddedId, String state, BlockLooks.Look prepared) {
        Chunk chunk = at.getChunk();
        if (isMultipart(moddedId)) {
            if(prepared!=null)throw new IllegalArgumentException("prepared context conflicts with multipart table");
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
        apply(display, at, moddedId, state, prepared);
        return true;
    }

    /** Preserve the original carrier identity while its native renderer's
     * separately tracked world-space assembly owns presentation. */
    static boolean maskNativeAssembly(Block at,String id){
        if(!id.equals(idAt(at)))return false;
        List<ItemDisplay> displays=displaysAt(at.getChunk(),at);
        if(displays.isEmpty())return false;
        for(ItemDisplay display:displays){
            if(display.getItemStack().getType()!=Material.AIR)display.setItemStack(new ItemStack(Material.AIR));
        }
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
        int[] lit = LiveLight.sample(at); // the first frame rides the live light already (#5)
        int tint = LiveBiomeTint.tintAt(at, moddedId); // the first frame rides the live biome tint (#13)
        ItemDisplay spawned = world.spawn(centre, ItemDisplay.class, e -> {
            e.setItemStack(stack(moddedId, look == null ? null : look.itemModel(), tint));
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            e.setBillboard(Display.Billboard.FIXED);
            e.setTransformation(rig(look == null ? new Quaternionf()
                    : BlockLooks.rotation(look.rotX(), look.rotY())));
            e.setBrightness(new Display.Brightness(lit[0], lit[1]));
            PersistentDataContainer pdc = e.getPersistentDataContainer();
            pdc.set(ENTITY_ID, PersistentDataType.STRING, moddedId);
            pdc.set(ENTITY_AT, PersistentDataType.STRING, where);
            if (sig != null) {
                pdc.set(ENTITY_SIG, PersistentDataType.STRING, sig);
            }
        });
        LIT.put(spawned.getUniqueId(), lit);
        if (tint >= 0) {
            TINTED.put(spawned.getUniqueId(), tint & 0xFFFFFF);
        }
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

    /** docs/bugs.md #13: the last live biome tint applied to each display (uuid -> RGB). */
    private static final Map<java.util.UUID, Integer> TINTED = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The live biome tint refresh: the display's stack's custom_model_data colors carry the
     * biome color at its position (the def's tint sources read them). Writes only when the
     * color moved — one stack metadata write per real change, never per tick.
     */
    private static void refreshTint(ItemDisplay display, Block at, String moddedId) {
        int tint = LiveBiomeTint.tintAt(at, moddedId);
        if (tint < 0) {
            return;
        }
        int rgb = tint & 0xFFFFFF;
        Integer prev = TINTED.get(display.getUniqueId());
        if (prev != null && prev == rgb) {
            return;
        }
        TINTED.put(display.getUniqueId(), rgb);
        ItemStack stack = display.getItemStack();
        if (stack == null || stack.getType() != Material.PAPER) {
            return;
        }
        stack.editMeta(m -> {
            org.bukkit.inventory.meta.components.CustomModelDataComponent cmd = m.getCustomModelDataComponent();
            cmd.setColors(List.of(org.bukkit.Color.fromRGB(rgb)));
            m.setCustomModelDataComponent(cmd);
        });
        display.setItemStack(stack);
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
        LIT.remove(display.getUniqueId());
        TINTED.remove(display.getUniqueId());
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
     * The carrier's collision proxies (#9) and its seat (#10) go with it.
     */
    static void remove(Block at) {
        CarrierCollision.remove(at);
        CarrierInteractions.remove(at);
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
                    return; // a single display the key names: no chunk entity scan (O(entities) per block)
                }
            }
        }
        // a multipart block has one display per part: the position is swept whether or not the key's one was there
        for (ItemDisplay d : displaysAt(chunk, at)) {
            kill(d);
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

    /** True when a carrier (a barrier or a yielded light) at {@code block} is a display (the pistons and explosions read it). */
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
            if (id == null || !isDisplayCarrier(at.getType()) || !known.test(id)) {
                pdc.remove(key); // no carrier (barrier or yielded light), or the mod is gone: the display goes too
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
            List<ItemDisplay> here = byPos.getOrDefault(where, new ArrayList<>());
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
                applyBrightness(keep, at); // and the live light it stands in (#5, the restart re-pin)
            }
            for (ItemDisplay d : here) {
                if (d != keep) {
                    kill(d);
                }
            }
            byPos.remove(where);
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
