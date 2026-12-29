package dev.cim.f2v;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Paper end of live menus (roadmap M6.3): a mod menu's clicks run in the mod's own
 * code in the c-imagine layer, and what comes back is drawn. The layer's cimlive mod
 * publishes one {@code Function<String, String>} under the JVM-wide system property
 * {@code cim.live}; without the layer (plain Paper) there is none and the HUD keeps its
 * local behaviour.
 *
 * <p>Items cross whole: the layer's JSON of each stack (id, count and the mod's data
 * components) rides on the Paper stack in its persistent data, so a filter's list or a
 * backpack's contents are the mod's own data on every trip.
 */
final class LiveBridge {

    private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern COUNT = Pattern.compile("\"count\"\\s*:\\s*(\\d+)");

    /** One slot as the layer's menu has it, in the order the screen draws them. */
    /** {@code x, y}: where the menu puts the slot; pairs it with the captured screen's slot. */
    /** {@code pickable}: false for a slot the mod only displays in, which its screen draws itself. */
    record Slot(int menuIndex, boolean player, int containerSlot, String stack, int x, int y, boolean pickable) {
    }

    /** What the layer's menu holds after a command. */
    record State(String menuType, String menuClass, List<Slot> slots, String carried, String[] inventory,
                 List<String> dropped, String pressed, String blockEntity, String error, List<String> feedback) {
        boolean open() {
            return menuType != null;
        }
    }

    private final NamespacedKey key;
    private final org.bukkit.plugin.Plugin plugin;
    private final Function<String, ItemStack> carrier;
    private final Function<ItemStack, String> moddedId;

    LiveBridge(org.bukkit.plugin.Plugin plugin, Function<String, ItemStack> carrier,
               Function<ItemStack, String> moddedId) {
        this.key = new NamespacedKey(plugin, "live_stack");
        this.plugin = plugin;
        this.carrier = carrier;
        this.moddedId = moddedId;
    }

    @SuppressWarnings("unchecked")
    static Function<String, String> entry() {
        Object f = System.getProperties().get("cim.live");
        return f instanceof Function<?, ?> fn ? (Function<String, String>) fn : null;
    }

    static boolean available() {
        return entry() != null;
    }

    /**
     * A right click on a mod block: the block's own use, on a block entity holding the data
     * Paper kept for it (none the first time, as a freshly placed block has none).
     */
    State openBlock(Player player, org.bukkit.block.Block block, String blockId) {
        return openBlock(player, block, blockId, false);
    }

    /**
     * {@code fresh}: the block as just placed, whatever was there before (the gallery places a
     * new block for every page, as the truth walk does); its kept data is dropped too.
     */
    State openBlock(Player player, org.bukkit.block.Block block, String blockId, boolean fresh) {
        saveFresh(block, blockId);
        StringBuilder in = new StringBuilder("open-block\t").append(player.getUniqueId()).append('\t')
                .append(player.getName()).append('\t').append(blockId).append('\t')
                .append(block.getX()).append('\t').append(block.getY()).append('\t').append(block.getZ());
        // The state it was placed with (a fresh block has none): the layer sets it over the default.
        String placed = fresh ? null : placedState(block);
        if (placed != null) {
            in.append('\t').append(placed);
        }
        appendInventory(in, player, false);
        org.bukkit.persistence.PersistentDataContainer chunk = block.getChunk().getPersistentDataContainer();
        if (fresh) {
            chunk.remove(blockKey(block, blockId));
            forgetPlacedState(block);
            in.append("\nfresh");
        }
        String kept = chunk.get(blockKey(block, blockId), PersistentDataType.STRING);
        if (kept != null) {
            in.append("\nbe\t").append(kept);
        }
        heldSlots.put(player.getUniqueId(), 0);
        openBlocks.put(player.getUniqueId(), block);
        openBlockIds.put(player.getUniqueId(), blockId);
        return parse(call(in.toString()));
    }

    /** Per player: the mod block whose menu is open, and the held slot the layer's slot 0 stands for. */
    private final java.util.Map<java.util.UUID, org.bukkit.block.Block> openBlocks = new java.util.HashMap<>();
    private final java.util.Map<java.util.UUID, Integer> heldSlots = new java.util.HashMap<>();

    private final java.util.Map<java.util.UUID, String> openBlockIds = new java.util.HashMap<>();

    /**
     * Paper keeps a mod block entity's data in its chunk, under the block's position and id: a
     * different block put there later never reads it (measured: a vibration chamber opened with
     * the previous page's machine contents in its fuel slot).
     */
    private NamespacedKey blockKey(org.bukkit.block.Block block, String blockId) {
        return new NamespacedKey(key.getNamespace(),
                "be_" + block.getX() + "_" + block.getY() + "_" + block.getZ() + "_" + sanitize(blockId));
    }

    /** Per placed block (world, position): the block state text Paper keeps for it, as the layer reports it. */
    private final java.util.Map<String, String> placedStates = new java.util.HashMap<>();

    /**
     * The chunk PDC key of a placed block's state text: {@code bs_x_y_z}, the position only. The state is
     * kept while the block stands; a block broken or replaced takes it away.
     */
    private static String stateKeyName(org.bukkit.block.Block block) {
        return "bs_" + block.getX() + "_" + block.getY() + "_" + block.getZ();
    }

    private NamespacedKey stateKey(org.bukkit.block.Block block) {
        return new NamespacedKey(key.getNamespace(), stateKeyName(block));
    }

    /** The placed block's state text kept in its chunk (for /cim inspect; no layer needed), or null. */
    static String placedState(org.bukkit.plugin.Plugin plugin, org.bukkit.block.Block block) {
        return block.getChunk().getPersistentDataContainer().get(
                new NamespacedKey(plugin, stateKeyName(block)), PersistentDataType.STRING);
    }

    /** The placed block's state text as Paper holds it: remembered here and kept in its chunk, or null. */
    String placedState(org.bukkit.block.Block block) {
        String known = placedStates.get(where(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
        if (known != null) {
            return known;
        }
        return block.getChunk().getPersistentDataContainer().get(stateKey(block), PersistentDataType.STRING);
    }

    /** A mod block Paper now holds: the state it was placed with (null when the layer gave none, which forgets it). */
    void keepPlacedState(org.bukkit.block.Block block, String state) {
        if (state == null) {
            forgetPlacedState(block);
            return;
        }
        String previous=placedState(block);
        NativeDynamicContextTrial.invalidate(block);
        placedStates.put(where(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()), state);
        block.getChunk().getPersistentDataContainer().set(stateKey(block), PersistentDataType.STRING, state);
        if(!java.util.Objects.equals(previous,state))NativeLightCoordinator.originalChanged(block);
    }

    /** The block at {@code block} is broken, replaced or gone: its kept state goes with it. */
    void forgetPlacedState(org.bukkit.block.Block block) {
        String previous=placedState(block);
        NativeDynamicContextTrial.invalidate(block);
        placedStates.remove(where(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
        block.getChunk().getPersistentDataContainer().remove(stateKey(block));
        if(previous!=null)NativeLightCoordinator.originalChanged(block);
    }

    /** The state the layer's facade holds at {@code block} (its full state text), or null when it holds none. */
    String blockAt(org.bukkit.block.Block block) {
        for (String line : call("blockat\t" + block.getX() + "\t" + block.getY() + "\t" + block.getZ()).split("\n")) {
            if (line.startsWith("state\t")) {
                return line.substring("state\t".length());
            }
        }
        return null;
    }

    /** The layer's block entity at {@code block} as JSON (saveWithFullMetadata), or null when it holds none. */
    String blockEntityAt(org.bukkit.block.Block block) {
        for (String line : call("inspect-be\t" + block.getX() + "\t" + block.getY() + "\t" + block.getZ()).split("\n")) {
            if (line.startsWith("be\t")) {
                return line.substring("be\t".length());
            }
        }
        return null;
    }

    private static String sanitize(String blockId) {
        return blockId.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");
    }

    /** A placed mod block in a loaded chunk, whose block entity ticks in the layer. */
    record Tracked(String world, int x, int y, int z, String blockId) {
        int chunkX() {
            return x >> 4;
        }

        int chunkZ() {
            return z >> 4;
        }
    }

    /** Ticking placed block entities by world and position; the layer ticks each one every tick. */
    private final java.util.Map<String, Tracked> ticking = new java.util.HashMap<>();

    private static String where(String world, int x, int y, int z) {
        return world + ":" + x + ":" + y + ":" + z;
    }

    /** How many placed block entities tick in the layer now. */
    int tickingCount() {
        return ticking.size();
    }

    /** True while any placed block entity ticks: the Paper tick drives the layer for them too. */
    boolean hasTicking() {
        return !ticking.isEmpty();
    }

    /** True when a tracked ticking carrier lives in this chunk: the worldgen backfill must not
     *  drop its plugin chunk ticket while the carrier's block entity ticks there (a ticket drop
     *  let Paper's chunk GC unload the chunk mid-smoke, the tracker released and re-adopted on
     *  the reload — the ticking flap the survival smoke's 40-tick window caught). */
    boolean hasTickingIn(String world, int chunkX, int chunkZ) {
        for (Tracked t : ticking.values()) {
            if (t.world().equals(world) && t.chunkX() == chunkX && t.chunkZ() == chunkZ) {
                return true;
            }
        }
        return false;
    }

    /**
     * The placed mod block at {@code block} starts ticking in the layer, with the data Paper kept
     * for it. True when the set grew; a layer that refuses it leaves the set as it was.
     */
    boolean track(org.bukkit.block.Block block, String blockId, String blockEntity) {
        return track(block,blockId,blockEntity,null);
    }
    private boolean track(org.bukkit.block.Block block,String blockId,String blockEntity,
                          java.util.function.Function<org.bukkit.block.Block,String> actualCarrier) {
        String at = where(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        // The layer keys its block entities by position alone: another world's block there would share it.
        for (Tracked t : ticking.values()) {
            if (t.x() == block.getX() && t.y() == block.getY() && t.z() == block.getZ()
                    && !t.world().equals(block.getWorld().getName())) {
                return false;
            }
        }
        String placed = placedState(block);
        String in = "adopt\t" + block.getX() + "\t" + block.getY() + "\t" + block.getZ() + "\t" + blockId
                + (placed == null ? "" : "\t" + placed)
                + (blockEntity == null ? "" : "\nbe\t" + blockEntity);
        boolean visualContext=NativeObservedMaterialVisual.wants(plugin,placed);
        if(NativeDynamicContextTrial.requested()||visualContext)in+="\nsource-world\t"+block.getWorld().getUID();
        if(visualContext)in+="\nnative-visual-context\t1";
        java.util.UUID dynamicAdoption=null;
        if(actualCarrier!=null&&placed!=null&&blockEntity!=null&&NativeDynamicContextTrial.requested()&&Boolean.getBoolean("cim.nativePersistedDynamicContext")){
            java.util.List<String> exact=adoptionNeighborhood(block,actualCarrier);
            if(exact.size()==27){
                dynamicAdoption=java.util.UUID.randomUUID();
                in+="\nnative-dynamic-adopt\t"+dynamicAdoption+"\n"+String.join("\n",exact);
            }
        }
        String adoptionReply=call(in);
        if (parse(adoptionReply).error() != null) {
            return false;
        }
        NativeObservedMaterialVisual.adopted(plugin,block,blockId,placed,adoptionReply);
        if(dynamicAdoption!=null)NativeDynamicContextTrial.acceptedAdoption(plugin,block,blockId,placed,blockEntity,dynamicAdoption,adoptionReply);
        // 14-e258 THE TICKET LAW: a tracked ticking carrier holds its chunk with a PLUGIN
        // chunk ticket — Paper's chunk GC cannot unload the chunk under the block entity
        // (the measured flap: the tracker released "by chunk-unload" twice inside the
        // 40-tick window even with the backfill's ticket-retention, because the depot's
        // chunk carried NO backfill ticket by then — the TickingCheck hook only guards the
        // backfill's own release path, not the GC). The ticket rides the tracker's life:
        // added here, dropped in release() when the chunk's last tracker leaves.
        boolean grew = ticking.put(at, new Tracked(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(),
                blockId)) == null;
        if (grew) {
            block.getChunk().addPluginChunkTicket(plugin);
            trackedChunks.merge(chunkKey(block.getX(), block.getZ()), 1, Integer::sum);
        }
        return grew;
    }

    /**
     * The block at {@code block} stops ticking. Its data is kept in {@code keepIn} when given (a
     * chunk unload), else the block is gone (broken). True when the set shrank.
     */
    boolean release(org.bukkit.block.Block block, org.bukkit.Chunk keepIn) {
        return release(block, keepIn, false, "ungated");
    }

    /** The release with its caller named: the 14-e256 diagnostic — the survival smoke's ticking
     *  flap (1 -> 0 -> 1 inside the 40-tick window) could not be attributed from the logs, so
     *  every release names who released. Debug-gated by -Dcim.live.release.debug=true. */
    boolean release(org.bukkit.block.Block block, org.bukkit.Chunk keepIn, String by) {
        return release(block, keepIn, false, by);
    }

    boolean release(org.bukkit.block.Block block, org.bukkit.Chunk keepIn, boolean gone) {
        return release(block, keepIn, gone, "ungated");
    }

    /**
     * As {@link #release(Block, Chunk)}. {@code gone}: Paper no longer holds a block there (a command's fill,
     * an explosion, a piston), so the layer's facade drops its block at the cell too, not only the ticking entry.
     */
    boolean release(org.bukkit.block.Block block, org.bukkit.Chunk keepIn, boolean gone, String by) {
        String at = where(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        Tracked t = ticking.get(at);
        if (t == null) {
            return false;
        }
        State state = parse(call("release\t" + block.getX() + "\t" + block.getY() + "\t" + block.getZ()
                + (gone ? "\tgone" : "")));
        if (keepIn != null && state.blockEntity() != null) {
            put(keepIn.getPersistentDataContainer(), block, t.blockId(), state.blockEntity());
        }
        ticking.remove(at);
        trackedChunks.computeIfPresent(chunkKey(block.getX(), block.getZ()), (k, n) -> n <= 1 ? null : n - 1);
        // 14-e258 THE TICKET LAW (the drop side): the chunk's plugin ticket lifts only
        // when its last tracked ticking carrier leaves — the GC may unload the chunk
        // again, the kept-in-chunk data re-adopts on the next load (adoptChunk).
        // NEVER sync-load here (the e253 wedge class): only a LOADED chunk gets the
        // removal; an unloaded chunk's ticket died with its unload already.
        if (!hasTickingIn(t.world(), t.chunkX(), t.chunkZ())) {
            org.bukkit.World w = plugin.getServer().getWorld(t.world());
            if (w != null && w.isChunkLoaded(t.chunkX(), t.chunkZ())) {
                w.getChunkAt(t.chunkX(), t.chunkZ()).removePluginChunkTicket(plugin);
            }
        }
        if (Boolean.getBoolean("cim.live.release.debug")) {
            plugin.getLogger().warning("[cim-live] released " + t.blockId() + " at " + at + " by " + by
                    + " (kept in chunk: " + (keepIn != null) + ")");
        }
        return true;
    }

    /**
     * A loaded chunk: each placed mod block its PDC keeps (under its position and id) starts
     * ticking, when a carrier of that id stands there. True when the set grew.
     */
    boolean adoptChunk(org.bukkit.Chunk chunk, java.util.function.Function<org.bukkit.block.Block, String> carriedId) {
        org.bukkit.persistence.PersistentDataContainer pdc = chunk.getPersistentDataContainer();
        boolean grew = false;
        for (NamespacedKey k : pdc.getKeys()) {
            if (!k.getNamespace().equals(key.getNamespace()) || !k.getKey().startsWith("be_")) {
                continue;
            }
            java.util.regex.Matcher m = KEPT.matcher(k.getKey());
            if (!m.matches()) {
                continue;
            }
            org.bukkit.block.Block block = chunk.getWorld().getBlockAt(
                    Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
            String id = carriedId.apply(block);
            String kept = pdc.get(k, PersistentDataType.STRING);
            // A kept entry no carrier of its id stands on is stale: it waits for its block.
            if (id == null || !sanitize(id).equals(m.group(4)) || kept == null) {
                continue;
            }
            grew |= track(block,id,kept,carriedId);
        }
        return grew;
    }

    private static final Pattern KEPT = Pattern.compile("be_(-?\\d+)_(-?\\d+)_(-?\\d+)_(.+)");

    /** A chunk unloads: its placed block entities stop ticking, their data kept in the chunk. True when the set shrank. */
    boolean releaseChunk(org.bukkit.Chunk chunk) {
        boolean shrank = false;
        for (Tracked t : new ArrayList<>(ticking.values())) {
            if (t.world().equals(chunk.getWorld().getName()) && t.chunkX() == chunk.getX() && t.chunkZ() == chunk.getZ()) {
                shrank |= release(chunk.getWorld().getBlockAt(t.x(), t.y(), t.z()), chunk, "chunk-unload");
            }
        }
        return shrank;
    }

    /** True when a ticking entry for {@code tracked} no longer matches the carrier Paper holds ({@code carriedNow}, null for none). */
    static boolean staleCarrier(String tracked, String carriedNow) {
        return tracked != null && !tracked.equals(carriedNow);
    }

    /**
     * The layer's ticking entries among the cells around a use (see {@link #neighbourCentres}) whose carrier
     * Paper no longer holds are released as gone. Paper's own edits (a fill, a piston, a plugin) never tell the
     * layer; without this its facade keeps the block of the cell, and the next use reads it as occupied.
     */
    void dropStale(org.bukkit.block.Block clicked, org.bukkit.block.BlockFace face,
                   java.util.function.Function<org.bukkit.block.Block, String> carriedId) {
        if (ticking.isEmpty()) {
            return;
        }
        for (org.bukkit.util.BlockVector c : neighbourCentres(clicked, face)) {
            org.bukkit.block.Block centre = clicked.getWorld().getBlockAt(c.getBlockX(), c.getBlockY(), c.getBlockZ());
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        org.bukkit.block.Block cell = centre.getRelative(dx, dy, dz);
                        Tracked t = ticking.get(where(cell.getWorld().getName(), cell.getX(), cell.getY(), cell.getZ()));
                        if (t != null && staleCarrier(t.blockId(), carriedId.apply(cell))) {
                            cell.getChunk().getPersistentDataContainer().remove(blockKey(cell, t.blockId()));
                            forgetPlacedState(cell);
                            release(cell, null, true);
                        }
                    }
                }
            }
        }
    }

    /** A ticking block's data as it is now, kept in its chunk, before a menu or a break reads the chunk. */
    private void saveFresh(org.bukkit.block.Block block, String blockId) {
        Tracked t = ticking.get(where(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
        // Only the block that ticking is for: a stale entry's data must not be kept under another id.
        if (t != null && t.blockId().equals(blockId)) {
            State state = parse(call("save\t" + block.getX() + "\t" + block.getY() + "\t" + block.getZ()));
            if (state.blockEntity() != null) {
                keepPlaced(block, blockId, state.blockEntity());
            }
        }
    }

    /**
     * Every ticking block's data as it is now, kept in its chunk: the periodic and world-save write.
     * A ticking block whose carrier no longer stands (an explosion, a piston, a set by a command)
     * stops ticking and its kept data goes with it. True when the set shrank.
     */
    boolean saveAll(java.util.function.Function<org.bukkit.block.Block, String> carriedId) {
        boolean shrank = false;
        for (Tracked t : new ArrayList<>(ticking.values())) {
            org.bukkit.World world = org.bukkit.Bukkit.getWorld(t.world());
            if (world == null || !world.isChunkLoaded(t.chunkX(), t.chunkZ())) {
                continue;
            }
            org.bukkit.block.Block block = world.getBlockAt(t.x(), t.y(), t.z());
            if (!t.blockId().equals(carriedId.apply(block))) {
                block.getChunk().getPersistentDataContainer().remove(blockKey(block, t.blockId()));
                forgetPlacedState(block);
                shrank |= release(block, null, true, "save-shrink-carrier-mismatch");
                continue;
            }
            State state = parse(call("save\t" + t.x() + "\t" + t.y() + "\t" + t.z()));
            if (state.blockEntity() != null) {
                keepPlaced(block, t.blockId(), state.blockEntity());
            }
        }
        return shrank;
    }

    /** The block entity's data the close handed back, stored for the next opening. */
    void keepBlockEntity(Player player, State state) {
        org.bukkit.block.Block block = openBlocks.remove(player.getUniqueId());
        String id = openBlockIds.remove(player.getUniqueId());
        if (block != null && id != null && state.blockEntity() != null) {
            put(block.getChunk().getPersistentDataContainer(),block,id,state.blockEntity());
        }
    }

    private java.util.Set<String> layerItemIds;

    private boolean isPaperOnly(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        if (layerItemIds == null) {
            String answer = call("item-ids");
            if (!answer.startsWith("item-ids\n")) {
                return false;
            }
            layerItemIds = java.util.Set.copyOf(answer.lines().skip(1).toList());
        }
        String id = moddedId.apply(stack);
        return id.startsWith("minecraft:") && !layerItemIds.contains(id);
    }

    private void appendInventory(StringBuilder in, Player player, boolean heldFirst) {
        in.append("\nmode\t").append(player.getGameMode()==org.bukkit.GameMode.CREATIVE?"creative":"survival");
        ItemStack[] contents = player.getInventory().getStorageContents();
        int held = player.getInventory().getHeldItemSlot();
        for (int i = 0; i < contents.length; i++) {
            int to = !heldFirst ? i : i == held ? 0 : i == 0 ? held : i;
            if (isPaperOnly(contents[i])) {
                continue;
            }
            String stack = toLayer(contents[i]);
            if (!stack.equals("-")) {
                in.append("\ninv\t").append(to).append('\t').append(stack);
            }
        }
    }

    /** A walk-proven opener done in the facade beside the player (part placement, an item on a block). */
    State openUse(Player player, org.bukkit.block.Block block, String opener) {
        StringBuilder in = new StringBuilder("open-use\t").append(player.getUniqueId()).append('\t')
                .append(player.getName()).append('\t').append(opener).append('\t')
                .append(block.getX()).append('\t').append(block.getY()).append('\t').append(block.getZ());
        appendInventory(in, player, false);
        heldSlots.put(player.getUniqueId(), 0);
        return parse(call(in.toString()));
    }

    /** What a right click with a mod item on a block did: a menu, and/or a block it placed. */
    /** Re-adopt only a missing native cell, preserving its actual saved state
     * and block-entity data. Needed for cold-loaded native door interactions. */
    void ensureDoorTracked(org.bukkit.block.Block at,String id){
        if(isTracked(at.getWorld().getName(),at.getX(),at.getY(),at.getZ())&&java.util.Objects.equals(placedState(at),blockAt(at)))return;
        String kept=at.getChunk().getPersistentDataContainer().get(blockKey(at,id),PersistentDataType.STRING);
        track(at,id,kept);
    }

    record DoorStep(float progress,boolean settled,List<Placement> cells,State feedback){}
    DoorStep doorStep(org.bukkit.block.Block lower,String id,boolean advance){
        String answer=call("door-step\t"+lower.getX()+"\t"+lower.getY()+"\t"+lower.getZ()+"\t"+id+"\t"+(advance?"1":"0"));
        String[] lines=answer.split("\n");
        if(lines.length==0||!lines[0].startsWith("door-pose\t")){
            plugin.getLogger().info("[cim-door] native step refused "+answer.strip());return null;
        }
        try{
            String[] header=lines[0].split("\t");float progress=Float.parseFloat(header[1]);
            if(!Float.isFinite(progress)||progress<0||progress>1)return null;
            List<Placement> cells=new ArrayList<>();
            for(String line:lines){
                String[] row=line.split("\t",7);
                switch(row[0]){
                    case "placed" -> cells.add(new Placement(row[1],Integer.parseInt(row[2]),Integer.parseInt(row[3]),Integer.parseInt(row[4]),row[5],null,new ArrayList<>()));
                    case "placedbox","placedselect" -> {
                        var box=new org.bukkit.util.BoundingBox(Double.parseDouble(row[1]),Double.parseDouble(row[2]),Double.parseDouble(row[3]),Double.parseDouble(row[4]),Double.parseDouble(row[5]),Double.parseDouble(row[6]));
                        (row[0].equals("placedbox")?cells.getLast().collision():cells.getLast().selection()).add(box);
                    }
                    case "placededge" -> cells.getLast().edges().add(new NativeSelectionOutline.Edge(Double.parseDouble(row[1]),Double.parseDouble(row[2]),Double.parseDouble(row[3]),Double.parseDouble(row[4]),Double.parseDouble(row[5]),Double.parseDouble(row[6])));
                    default -> {}
                }
            }
            if(cells.size()!=2)return null;
            return new DoorStep(progress,Boolean.parseBoolean(header[2]),List.copyOf(cells),parse(answer));
        }catch(RuntimeException malformed){plugin.getLogger().warning("[cim-door] invalid native pose receipt "+malformed);return null;}
    }

    String doorOutline(String nativeState) {
        return call("door-outline\t" + nativeState);
    }

    Boolean useDoor(Player player, org.bukkit.block.Block bottom, String lowerState, String upperState,
                    org.bukkit.block.BlockFace face) {
        String reply = call("door-use\t" + player.getUniqueId() + "\t" + player.getName()
                + "\t" + bottom.getX() + "\t" + bottom.getY() + "\t" + bottom.getZ()
                + "\t" + lowerState + "\t" + upperState
                + "\t" + face.name().toLowerCase(java.util.Locale.ROOT));
        return reply.startsWith("door\t") ? Boolean.parseBoolean(reply.substring(5)) : null;
    }

    record Placement(String id, int x, int y, int z, String state, String blockEntity,
                     List<org.bukkit.util.BoundingBox> collision,List<org.bukkit.util.BoundingBox> selection,List<NativeSelectionOutline.Edge> edges) {
        Placement(String id,int x,int y,int z,String state,String blockEntity,List<org.bukkit.util.BoundingBox> collision){
            this(id,x,y,z,state,blockEntity,collision,new java.util.ArrayList<>(),new java.util.ArrayList<>());
        }
    }

    /**
     * A use-on's answer: the layer's state, the blocks it placed, and whether the clicked mod block's own
     * interaction (useItemOn / useWithoutItem) consumed the click (blockActed): then the layer's inventory
     * and block entity are the truth, and Paper does not run the vanilla use of the same click.
     */
    record UseOn(State state, List<Placement> placements, boolean blockActed,
                 List<org.bukkit.util.BlockVector> centres, NativePlacementSwing.Receipt useResult,
                 java.util.UUID actionNonce, java.util.Map<NativeDynamicActionReceipt.Cell,NativeDynamicContextTrial.Evidence> dynamicEvidence,
                 String deferredUsedEntity) {
        /**
         * True when the cell is inside the neighbourhood the layer was sent: the 3x3x3 box around the clicked
         * block and the one around its target (see {@link #neighbourCentres}). A change the layer makes there
         * is authoritative, whatever Paper holds in the cell.
         */
        boolean covers(int x, int y, int z) {
            for (org.bukkit.util.BlockVector c : centres) {
                if (Math.abs(c.getBlockX() - x) <= 1 && Math.abs(c.getBlockY() - y) <= 1
                        && Math.abs(c.getBlockZ() - z) <= 1) {
                    return true;
                }
            }
            return false;
        }
        String placedId() { return placements.isEmpty() ? null : placements.getFirst().id(); }
        int x() { return placements.getFirst().x(); }
        int y() { return placements.getFirst().y(); }
        int z() { return placements.getFirst().z(); }
        String placedBlockEntity() { return placements.getFirst().blockEntity(); }
        /** The full state text the placed block has (kept by Paper), or null when none was placed. */
        String placedState() { return placements.isEmpty() ? null : placements.getFirst().state(); }
    }

    /**
     * The point a click on {@code face} of {@code clicked} lands on: the player's eye ray to the block
     * (what the client aimed at), else the middle of that face.
     */
    private static org.bukkit.util.Vector hitOnFace(Player player, org.bukkit.block.Block clicked,
                                                   org.bukkit.block.BlockFace face) {
        org.bukkit.Location eye = player.getEyeLocation();
        org.bukkit.util.RayTraceResult trace = clicked.rayTrace(eye, eye.getDirection(), 6.0,
                org.bukkit.FluidCollisionMode.NEVER);
        if (trace != null) {
            return trace.getHitPosition();
        }
        return clicked.getLocation().toVector().add(new org.bukkit.util.Vector(0.5, 0.5, 0.5))
                .add(face.getDirection().multiply(0.5));
    }

    /**
     * A right click with the held item on a block of Paper's world, by the item's own code:
     * {@code clickedId} is the mod block clicked, or null for a world block.
     */
    UseOn useOn(Player player, org.bukkit.block.Block clicked, org.bukkit.block.BlockFace face, String clickedId) {
        return useOn(player, clicked, face, clickedId, player.isSneaking());
    }

    UseOn useOn(Player player, org.bukkit.block.Block clicked, org.bukkit.block.BlockFace face, String clickedId,
                boolean sneaking) {
        return useOn(player, clicked, face, clickedId, sneaking, null);
    }

    /**
     * As {@link #useOn(Player, Block, BlockFace, String, boolean)}, with the player's look and the
     * real hit point on the face: {@code hit} is the absolute world point the click landed on, or null
     * to find it by a ray from the player's eye (the face centre when that ray misses).
     */
    UseOn useOn(Player player, org.bukkit.block.Block clicked, org.bukkit.block.BlockFace face, String clickedId,
                boolean sneaking, org.bukkit.util.Vector hit) {
        return useOn(player, clicked, face, clickedId, sneaking, hit, null);
    }

    /**
     * As {@link #useOn(Player, Block, BlockFace, String, boolean, Vector)}, with the real neighbourhood of
     * the target cell (see {@link #neighbourLines}): {@code moddedAt} names the mod block a block stands
     * for (null for a vanilla one), and is null itself when the caller sends no neighbourhood at all.
     */
    UseOn useOn(Player player, org.bukkit.block.Block clicked, org.bukkit.block.BlockFace face, String clickedId,
                boolean sneaking, org.bukkit.util.Vector hit, java.util.function.Function<org.bukkit.block.Block, String> moddedAt) {
        StringBuilder in = new StringBuilder("use-on\t").append(player.getUniqueId()).append('\t')
                .append(player.getName()).append('\t').append(clicked.getX()).append('\t').append(clicked.getY())
                .append('\t').append(clicked.getZ()).append('\t').append(face.name().toLowerCase(java.util.Locale.ROOT))
                .append('\t').append(clickedId == null ? "-" : clickedId).append('\t').append(sneaking ? "1" : "0");
        // Trailing context (see UseContext on the layer): hit x y z, feet x y z, yaw, pitch.
        org.bukkit.util.Vector at = hit != null ? hit : hitOnFace(player, clicked, face);
        org.bukkit.Location feet = player.getLocation();
        in.append('\t').append(at.getX()).append('\t').append(at.getY()).append('\t').append(at.getZ())
                .append('\t').append(feet.getX()).append('\t').append(feet.getY()).append('\t').append(feet.getZ())
                .append('\t').append(feet.getYaw()).append('\t').append(feet.getPitch());
        java.util.UUID actionNonce=NativeDynamicContextTrial.requested()&&moddedAt!=null?java.util.UUID.randomUUID():null;
        if(actionNonce!=null)in.append('\t').append(clicked.getWorld().getUID()).append('\t').append(actionNonce);
        if (moddedAt != null) {
            dropStale(clicked, face, moddedAt);
            // Both boxes: the target's (a placed block's neighbours) and the clicked block's (its own use, e.g. a
            // sapling's bone meal, reads the soil under the clicked block, which the target's box does not reach).
            java.util.LinkedHashSet<String> lines = new java.util.LinkedHashSet<>(
                    neighbourLines(clicked.getRelative(face), moddedAt));
            lines.addAll(neighbourLines(clicked, moddedAt));
            for (String line : lines) {
                in.append('\n').append(line);
            }
        }
        if (clickedId != null) {
            // The clicked mod block's kept block entity: the layer loads it before the block's own code runs.
            String kept = clicked.getChunk().getPersistentDataContainer().get(blockKey(clicked, clickedId),
                    PersistentDataType.STRING);
            if (kept != null) {
                in.append("\nclickbe\t").append(kept);
            }
        }
        if(Boolean.getBoolean("cim.f2v.liveGameplay"))PlacementObstruction.append(in,player,clicked);
        appendInventory(in, player, true);
        heldSlots.put(player.getUniqueId(), player.getInventory().getHeldItemSlot());
        String answer = call(in.toString());
        List<Placement> placements = new ArrayList<>();
        boolean blockActed = false;
        NativePlacementSwing.Receipt useResult = null;
        int useResultRows = 0;
        String deferredUsedEntity=null;
        int deferredRows=0;
        for (String line : answer.split("\n")) {
            if(line.startsWith("use-result\t")){
                useResultRows++;
                useResult=NativePlacementSwing.parse(line);
                continue;
            }
            if (line.equals("blockacted\t1")) {
                blockActed = true;
            } else if (line.startsWith("usedbe\t") && clickedId != null) {
                // The clicked block's block entity after its own interaction: kept for the next opening.
                if(actionNonce==null)put(clicked.getChunk().getPersistentDataContainer(), clicked, clickedId, line.substring("usedbe\t".length()));
                else {deferredUsedEntity=line.substring("usedbe\t".length());deferredRows++;}
            } else if (line.startsWith("placed\t")) {
                String[] p = line.split("\t", 6);
                placements.add(new Placement(p[1], Integer.parseInt(p[2]), Integer.parseInt(p[3]),
                        Integer.parseInt(p[4]), p.length == 6 ? p[5] : p[1], null, new ArrayList<>()));
            } else if (line.startsWith("placedbox\t") && !placements.isEmpty()) {
                String[] p = line.split("\t", 7);
                placements.getLast().collision().add(new org.bukkit.util.BoundingBox(
                        Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                        Double.parseDouble(p[4]), Double.parseDouble(p[5]), Double.parseDouble(p[6])));
            } else if (line.startsWith("placedselect\t")&&!placements.isEmpty()) {
                String[] p=line.split("\t",7);
                placements.getLast().selection().add(new org.bukkit.util.BoundingBox(Double.parseDouble(p[1]),Double.parseDouble(p[2]),Double.parseDouble(p[3]),Double.parseDouble(p[4]),Double.parseDouble(p[5]),Double.parseDouble(p[6])));
            } else if (line.startsWith("placededge\t")&&!placements.isEmpty()) {
                String[] p=line.split("\t",7);
                placements.getLast().edges().add(new NativeSelectionOutline.Edge(Double.parseDouble(p[1]),Double.parseDouble(p[2]),Double.parseDouble(p[3]),Double.parseDouble(p[4]),Double.parseDouble(p[5]),Double.parseDouble(p[6])));
            } else if (line.startsWith("placedbe\t") && !placements.isEmpty()) {
                Placement last = placements.removeLast();
                placements.add(new Placement(last.id(), last.x(), last.y(), last.z(), last.state(),
                        line.substring(9), last.collision(),last.selection(),last.edges()));
            }
        }
        State state = parse(answer);
        if (state.open() && placements.isEmpty()) {
            openBlocks.remove(player.getUniqueId());
            openBlockIds.remove(player.getUniqueId());
            if (blockActed && clickedId != null) {
                // The menu is the clicked mod block's own (its useWithoutItem): its data is kept on close, as
                // a menu opened by the block's click is (see keepBlockEntity).
                openBlocks.put(player.getUniqueId(), clicked);
                openBlockIds.put(player.getUniqueId(), clickedId);
            }
        }
        java.util.Map<NativeDynamicActionReceipt.Cell,NativeDynamicContextTrial.Evidence> dynamicEvidence=java.util.Map.of();
        if(actionNonce!=null&&state.error()==null){
            try{
                var candidates=new java.util.LinkedHashMap<NativeDynamicActionReceipt.Cell,NativeDynamicContextTrial.Candidate>();
                for(var p:placements)if(p.blockEntity()!=null){
                    var candidatePos=new NativeDynamicActionReceipt.Cell(p.x(),p.y(),p.z());
                    if(candidates.putIfAbsent(candidatePos,new NativeDynamicContextTrial.Candidate(p.state(),p.blockEntity(),true))!=null)
                        throw new java.io.IOException("duplicate original placement candidate");
                }
                if(deferredRows>1)throw new java.io.IOException("duplicate original changed entity");
                if(deferredUsedEntity!=null){
                    var current=placedState(clicked);
                    if(current==null||candidates.putIfAbsent(NativeDynamicContextTrial.pos(clicked),new NativeDynamicContextTrial.Candidate(current,deferredUsedEntity,false))!=null)
                        throw new java.io.IOException("unbound original clicked entity");
                }
                dynamicEvidence=NativeDynamicContextTrial.parse(answer,clicked.getWorld().getUID(),actionNonce,candidates);
            }catch(java.io.IOException|RuntimeException gap){
                plugin.getLogger().warning("[cim-light] original action receipt refused: "+gap);
            }
        }
        return new UseOn(state, placements.stream().map(p -> new Placement(
                p.id(), p.x(), p.y(), p.z(), p.state(), p.blockEntity(), List.copyOf(p.collision()),List.copyOf(p.selection()),List.copyOf(p.edges()))).toList(), blockActed,
                neighbourCentres(clicked, face),useResultRows==1?useResult:null,actionNonce,dynamicEvidence,deferredUsedEntity);
    }

    /** The actual Paper plan has accepted this action. Only here commit
     * provisional original used-BE data and bind the current dynamic context. */
    void commitDynamicAction(org.bukkit.block.Block clicked,UseOn result,boolean placed,java.util.function.Function<org.bukkit.block.Block,String> carried){
        if(result.actionNonce()==null||result.state().error()!=null)return;
        if(result.blockActed()&&result.deferredUsedEntity()!=null){
            String id=carried.apply(clicked);
            if(id!=null)put(clicked.getChunk().getPersistentDataContainer(),clicked,id,result.deferredUsedEntity());
        }
        for(var e:result.dynamicEvidence().entrySet()){
            var p=e.getKey();var v=e.getValue();
            if(v.candidate().placed()&&!placed||!v.candidate().placed()&&!result.blockActed())continue;
            var at=clicked.getWorld().getBlockAt(p.x(),p.y(),p.z());
            if(!NativeDynamicContextTrial.accepted(plugin,at,result.actionNonce(),v,carried.apply(at),result.centres()))
                plugin.getLogger().warning("[cim-light] original action commit identity gap at "+p);
        }
    }

    /**
     * The centres of the two 3x3x3 boxes a use-on sends (see {@link #neighbourLines}): the clicked block and
     * its target, the block on {@code face}. Shared by the send and the apply, so both agree on the set.
     */
    static List<org.bukkit.util.BlockVector> neighbourCentres(org.bukkit.block.Block clicked, org.bukkit.block.BlockFace face) {
        org.bukkit.block.Block target = clicked.getRelative(face);
        return List.of(new org.bukkit.util.BlockVector(clicked.getX(), clicked.getY(), clicked.getZ()),
                new org.bukkit.util.BlockVector(target.getX(), target.getY(), target.getZ()));
    }

    /**
     * The real neighbourhood of a use-on's target cell: every non-air block in the 3x3x3 box around it
     * (the clicked block is one of them, air included), as {@code nb TAB x TAB y TAB z TAB state} lines for the
     * layer's Neighbour. A mod block (moddedAt non-null) sends the state it was placed with, else its id; a vanilla
     * block sends Paper's 26.3 state text as it is, which the layer translates (Neighbour.layerState, the
     * bootstrap's drift table).
     */
    private List<String> adoptionNeighborhood(org.bukkit.block.Block origin,java.util.function.Function<org.bukkit.block.Block,String> carried){
        var rows=new java.util.ArrayList<String>();var w=origin.getWorld();
        for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++){
            int x=origin.getX()+dx,y=origin.getY()+dy,z=origin.getZ()+dz;
            if(y<w.getMinHeight()||y>=w.getMaxHeight()||!w.isChunkLoaded(x>>4,z>>4))return List.of();
            var b=w.getBlockAt(x,y,z);String id=carried.apply(b);String state;
            if(id==null)state=b.getBlockData().getAsString();
            else{state=placedState(b);if(state==null||!state.split("\\[",2)[0].equals(id))return List.of();}
            rows.add("nb\t"+x+"\t"+y+"\t"+z+"\t"+state);
        }
        return rows;
    }
    List<String> neighbourLines(org.bukkit.block.Block target, java.util.function.Function<org.bukkit.block.Block, String> moddedAt) {
        List<String> out = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    org.bukkit.block.Block cell = target.getRelative(dx, dy, dz);
                    // Air is sent too: a cell Paper holds as air must be air in the facade, whatever the
                    // layer kept there from an earlier placement (only non-air cells used to be sent).
                    String modded = cell.getType().isAir() ? null : moddedAt.apply(cell);
                    String state;
                    if (cell.getType().isAir()) {
                        state = "minecraft:air";
                    } else if (modded != null) {
                        String placed = placedState(cell);
                        state = placed != null ? placed : modded;
                    } else {
                        state = cell.getBlockData().getAsString();
                    }
                    if (state != null) {
                        out.add("nb\t" + cell.getX() + "\t" + cell.getY() + "\t" + cell.getZ() + "\t" + state);
                    }
                }
            }
        }
        return out;
    }

    /** What breaking a mod block did: the stacks it spilled, the player's inventory after. */
    record Broken(boolean removed, List<ItemStack> spilled, State state, List<Placement> changed) {
    }

    /**
     * The player breaks a mod block of Paper's world by the block's own code, with the data
     * Paper kept for it; the kept data goes with the block.
     */
    record NativeMine(float progress,boolean harvest,String hitSound,float volume,float pitch){}
    NativeMine miningProgress(Player player,org.bukkit.block.Block block,String sourceState,
                              java.util.function.Function<org.bukkit.block.Block,String> moddedAt){
        if(sourceState==null)return null;
        var at=player.getLocation();
        StringBuilder in=new StringBuilder("mine-progress\t").append(player.getUniqueId()).append('\t')
                .append(player.getName()).append('\t').append(sourceState).append('\t')
                .append(block.getX()).append('\t').append(block.getY()).append('\t').append(block.getZ())
                .append('\t').append(at.getX()).append('\t').append(at.getY()).append('\t').append(at.getZ())
                .append('\t').append(player.isOnGround());
        appendInventory(in,player,true);
        // Mining context is read-only and must not invent a default native
        // state if a neighbouring carrier lacks its persisted state.
        for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++){
            var cell=block.getRelative(dx,dy,dz);
            if(!cell.getWorld().isChunkLoaded(cell.getX()>>4,cell.getZ()>>4))continue;
            String nativeId=cell.getType().isAir()?null:moddedAt.apply(cell);
            String exact=nativeId==null?cell.getBlockData().getAsString():placedState(cell);
            if(exact!=null)in.append("\nnb\t").append(cell.getX()).append('\t').append(cell.getY())
                .append('\t').append(cell.getZ()).append('\t').append(exact);
        }
        String answer=call(in.toString());
        String[] f=answer.strip().split("\\t");
        if(f.length!=6||!f[0].equals("mine-progress")){
            plugin.getLogger().info("[cim-mining] source query gap "+answer.strip());
            return null;
        }
        try{
            float delta=Float.parseFloat(f[1]),volume=Float.parseFloat(f[4]),pitch=Float.parseFloat(f[5]);
            if(!Float.isFinite(delta)||delta<0||!Float.isFinite(volume)||!Float.isFinite(pitch))return null;
            return new NativeMine(delta,Boolean.parseBoolean(f[2]),f[3],volume,pitch);
        }catch(NumberFormatException e){return null;}
    }

    Broken breakBlock(Player player, org.bukkit.block.Block block, String blockId,
                      java.util.function.Function<org.bukkit.block.Block, String> moddedAt) {
        saveFresh(block, blockId);
        StringBuilder in = new StringBuilder("break\t").append(player.getUniqueId()).append('\t')
                .append(player.getName()).append('\t').append(blockId).append('\t')
                .append(block.getX()).append('\t').append(block.getY()).append('\t').append(block.getZ());
        appendInventory(in, player, true);
        heldSlots.put(player.getUniqueId(), player.getInventory().getHeldItemSlot());
        org.bukkit.persistence.PersistentDataContainer chunk = block.getChunk().getPersistentDataContainer();
        String kept = chunk.get(blockKey(block, blockId), PersistentDataType.STRING);
        // The state it was placed with: the layer breaks the block as that state (else its default).
        String placed = placedState(block);
        if (placed != null) {
            in.append("\nstate\t").append(placed);
        }
        if (kept != null) {
            in.append("\nbe\t").append(kept);
        }
        // S5: the real neighbourhood, so the layer recomputes the shapes the break leaves around it
        for (String nb : neighbourLines(block, moddedAt)) {
            in.append('\n').append(nb);
        }
        String answer = call(in.toString());
        boolean removed = false;
        List<ItemStack> spilled = new ArrayList<>();
        List<Placement> changed = new ArrayList<>();
        for (String line : answer.split("\n")) {
            if (line.startsWith("broken\t")) {
                removed = Boolean.parseBoolean(line.substring(7));
            } else if (line.startsWith("spill\t")) {
                ItemStack stack = toPaper(line.substring(6));
                if (stack != null) {
                    spilled.add(stack);
                }
            } else if (line.startsWith("placed\t")) {
                String[] p = line.split("\t", 6);
                changed.add(new Placement(p[1], Integer.parseInt(p[2]), Integer.parseInt(p[3]),
                        Integer.parseInt(p[4]), p.length == 6 ? p[5] : p[1], null, new ArrayList<>()));
            }
        }
        State state = parse(answer);
        if (removed) {
            chunk.remove(blockKey(block, blockId));
            forgetPlacedState(block);
        }
        return new Broken(removed, spilled, state, changed);
    }

    /** A block's destroy time (-1 unbreakable, 0 instant) and whether its drops need the right tool. */
    record BlockInfo(float hardness, boolean requiresTool) {
    }

    /** The layer's answers per block id: static for the id, so asked once. */
    private final java.util.Map<String, BlockInfo> blockInfos = new java.util.HashMap<>();

    /** The layer's block info for {@code blockId}, or null when it cannot answer (nothing is kept then). */
    BlockInfo blockInfo(String blockId) {
        BlockInfo known = blockInfos.get(blockId);
        if (known != null) {
            return known;
        }
        for (String line : call("blockinfo\t" + blockId).split("\n")) {
            String[] p = line.split("\t");
            if (p.length == 3 && p[0].equals("block")) {
                BlockInfo info = new BlockInfo(Float.parseFloat(p[1]), p[2].equals("1"));
                blockInfos.put(blockId, info);
                return info;
            }
        }
        return null;
    }

    /**
     * What the held stack does against a mod block and a reference block: its destroy speed on the mod
     * block, whether it is a correct tool for the mod block's drops, and its destroy speed on the reference.
     */
    record Dig(float speed, boolean correct, float refSpeed) {
    }

    /**
     * The layer's {@link Dig} for the held stack, or null when the layer cannot answer. The reference speed
     * is taken for the host item Paper holds (a mod item is a vanilla carrier item): Paper's own note-block
     * progress runs at the host's speed, not the mod item's.
     */
    Dig digSpeed(ItemStack held, String blockId, String refBlockId) {
        String host = held.getType().isAir() ? "-" : toLayer(new ItemStack(held.getType()));
        for (String line : call("digspeed\t" + blockId + "\t" + refBlockId + "\t" + toLayer(held) + "\t" + host)
                .split("\n")) {
            String[] p = line.split("\t");
            if (p.length == 4 && p[0].equals("digspeed")) {
                return new Dig(Float.parseFloat(p[1]), p[2].equals("1"), Float.parseFloat(p[3]));
            }
        }
        return null;
    }

    /** A record payload rebuilt from the plain values the real client's press sent. */
    State payload(Player player, String payloadClass, String values) {
        return parse(call("payload\t" + player.getUniqueId() + "\t" + payloadClass + "\t" + values));
    }

    /** A vanilla menu packet a screen's button sends ("button" id or "trade" offer), by the server's handler. */
    State vanilla(Player player, String kind, int n) {
        return parse(call("vanilla\t" + player.getUniqueId() + "\t" + kind + "\t" + n));
    }

    /** A mod block Paper now holds: its block entity's data, kept for its first opening. */
    void keepPlaced(org.bukkit.block.Block block, String blockId, String blockEntity) {
        put(block.getChunk().getPersistentDataContainer(), block, blockId, blockEntity);
    }

    private void put(org.bukkit.persistence.PersistentDataContainer pdc, org.bukkit.block.Block block, String blockId,
                     String blockEntity) {
        if (blockEntity != null) {
            if(NativeDynamicContextTrial.requested()){
                String previous=pdc.get(blockKey(block,blockId),PersistentDataType.STRING);
                if(!java.util.Objects.equals(previous,blockEntity))NativeDynamicContextTrial.invalidate(block);
            }
            pdc.set(blockKey(block, blockId), PersistentDataType.STRING, blockEntity);
        }
    }

    /** The held item's own use(), with the player's inventory mirrored first. */
    State openHeld(Player player) {
        return openHeld(player, player.isSneaking());
    }

    /** {@code sneaking}: the use as a sneaking player makes it (some items open their menu so only). */
    State openHeld(Player player, boolean sneaking) {
        StringBuilder in = new StringBuilder("open-item\t").append(player.getUniqueId()).append('\t')
                .append(player.getName()).append('\t').append(sneaking ? "1" : "0");
        // The layer's player holds slot 0 selected: the held stack goes there, the stack
        // there goes where the held one was, so no item is lost or doubled.
        appendInventory(in, player, true);
        heldSlots.put(player.getUniqueId(), player.getInventory().getHeldItemSlot());
        return parse(call(in.toString()));
    }


    /** Native layout belongs to exactly the open actor menu. Reject stale or
     * unrelated slot identities before a translated screen can send clicks. */
    dev.cim.hud.DeclarativeMenuLayout.Native nativeMenuLayout(Player player, State state) {
        if (!state.open() || state.error() != null) throw new IllegalStateException("no native menu");
        var schema=dev.cim.hud.DeclarativeMenuLayout.Native.parse(call("menu-layout\t"+player.getUniqueId()));
        if (!schema.type().equals(state.menuType()) || !schema.menuClass().equals(state.menuClass().replace('.', '/')))
            throw new IllegalStateException("native menu identity changed");
        var stateIndices=state.slots().stream().map(Slot::menuIndex).collect(java.util.stream.Collectors.toSet());
        var schemaIndices=schema.rawSlots().isEmpty()?schema.slots().stream().map(dev.cim.hud.DeclarativeMenuLayout.NativeSlot::index)
                .collect(java.util.stream.Collectors.toSet()):schema.rawSlots().stream().map(dev.cim.hud.DeclarativeMenuLayout.RawSlot::index).collect(java.util.stream.Collectors.toSet());
        for(var raw:schema.rawSlots()){
            var actual=state.slots().stream().filter(slot->slot.menuIndex()==raw.index()).findFirst().orElseThrow();
            if(actual.containerSlot()!=raw.containerSlot()||actual.player()!=raw.owner().equals("player"))throw new IllegalStateException("native slot identity changed");
        }
        if (!schemaIndices.equals(stateIndices)) throw new IllegalStateException("native menu slot schema incomplete");
        return schema;
    }

    int number(Player p,long epoch,dev.cim.hud.DeclarativeMenuLayout.Numeric n,Integer write){
        String command="menu-number\t"+p.getUniqueId()+"\t"+epoch+"\t"+n.getter()+"\t"+n.action()+"\t"+n.payloadClass();
        if(write!=null)command+="\t"+write;
        String answer=call(command);
        if(!answer.startsWith("menu-number\t"))throw new IllegalStateException("native numeric "+answer);
        return Integer.parseInt(answer.strip().split("\\t")[1]);
    }

    State guardedClick(Player p,long epoch,int slot,int button){
        return parse(call("menu-click\t"+p.getUniqueId()+"\t"+epoch+"\t"+slot+"\t"+button));
    }
    State navigation(Player p,long epoch,dev.cim.hud.DeclarativeMenuLayout.Navigation widget){
        StringBuilder cmd=new StringBuilder("menu-factory\t").append(p.getUniqueId()).append('\t')
                .append(epoch).append('\t').append(widget.payloadClass()).append('\t').append(widget.factory());
        for(String arg:widget.args())cmd.append('\t').append(arg);
        return parse(call(cmd.toString()));
    }

    State click(Player player, int menuIndex, int button, String type) {
        return parse(call("click\t" + player.getUniqueId() + "\t" + menuIndex + "\t" + button + "\t" + type));
    }

    /** A scanned button of the open menu: its payload, built in the layer, to the mod's handler. */
    State press(Player player, LiveButtons.Button b) {
        StringBuilder cmd = new StringBuilder("button\t").append(player.getUniqueId()).append('\t')
                .append(b.payload()).append('\t').append(b.constructorDesc());
        for (String a : b.args()) {
            cmd.append('\t').append(a);
        }
        return parse(call(cmd.toString()));
    }

    /** Each stateful widget's live state on the open menu: ordinal to {active, visible}. */
    java.util.Map<Integer, boolean[]> widgets(Player player, List<LiveButtons.Stateful> widgets) {
        StringBuilder cmd = new StringBuilder("widgets\t").append(player.getUniqueId());
        for (LiveButtons.Stateful w : widgets) {
            cmd.append('\n').append(w.ordinal()).append('\t').append(w.active()).append('\t').append(w.visible());
        }
        java.util.Map<Integer, boolean[]> out = new java.util.HashMap<>();
        for (String line : call(cmd.toString()).split("\n")) {
            String[] p = line.split("\t");
            if (p.length == 4 && p[0].equals("widget")) {
                // An expression the layer could not ground (null) leaves the widget as drawn.
                out.put(Integer.parseInt(p[1]), new boolean[]{!"false".equals(p[2]), !"false".equals(p[3])});
            }
        }
        return out;
    }

    /** The open menu as it is now. */
    State state(Player player) {
        return parse(call("state\t" + player.getUniqueId()));
    }

    /** One tick of the open live block menus, once per Paper tick. */
    /**
     * One server tick of the layer's menus and placed block entities. What they spilled drops in
     * Paper's world at the block that spilled it; nothing is kept for a later break to hand out.
     */
    /** The cells a tick changed near tracked blocks (S3c); the shared empty list when none did (no allocation). */
    private static final List<Placement> NO_CHANGES = List.of();

    /** randomTickSpeed as last sent to the layer; the gamerule is sent only when it changes. */
    private int sentRandomTickSpeed = -1;
    /** Neighbour events since the last tick: "neighbour\tx\ty\tz\tid" lines, sent with the next tick. */
    private final List<String> pendingNeighbours = new ArrayList<>();
    /** Chunk keys holding a tracked block: the quick reject before a neighbour event looks at its six cells. */
    private final java.util.HashMap<Long, Integer> trackedChunks = new java.util.HashMap<>();

    static long chunkKey(int x, int z) {
        return ((long) (x >> 4) & 0xFFFFFFFFL) | (((long) (z >> 4) & 0xFFFFFFFFL) << 32);
    }

    /** True when the block at x y z in the named world is a tracked (ticking) block: a neighbour event filter. */
    boolean isTracked(String world, int x, int y, int z) {
        return trackedChunks.containsKey(chunkKey(x, z)) && ticking.containsKey(where(world, x, y, z));
    }

    /** A block changed in the world at x y z to id: each tracked neighbour gets a neighbour update in the next tick. */
    void neighbourChanged(String world, int x, int y, int z, String id) {
        for (int[] d : NEIGHBOURS) {
            if (isTracked(world, x + d[0], y + d[1], z + d[2])) {
                pendingNeighbours.add("neighbour\t" + x + "\t" + y + "\t" + z + "\t" + id);
                return;
            }
        }
    }

    private static final int[][] NEIGHBOURS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    List<Placement> tick() {
        Function<String, String> fn = entry();
        if (fn == null) {
            pendingNeighbours.clear();
            return NO_CHANGES;
        }
        // Paper's randomTickSpeed (gamerule of the first world), sent only when it changes.
        String speed = "-";
        if (!org.bukkit.Bukkit.getWorlds().isEmpty()) {
            Integer v = org.bukkit.Bukkit.getWorlds().get(0).getGameRuleValue(org.bukkit.GameRule.RANDOM_TICK_SPEED);
            int now = v == null ? 3 : v;
            if (now != sentRandomTickSpeed) {
                sentRandomTickSpeed = now;
                speed = Integer.toString(now);
            }
        }
        StringBuilder req = new StringBuilder("tick\t").append(speed);
        for (String n : pendingNeighbours) {
            req.append('\n').append(n);
        }
        pendingNeighbours.clear();
        String answer = fn.apply(req.toString());
        if (answer.indexOf('\n') < 0) {
            return NO_CHANGES; // nothing spilled or changed: the common tick splits nothing
        }
        List<Placement> changed = null;
        for (String line : answer.split("\n")) {
            if (line.startsWith("spill\t")) {
                drop(line);
            } else if (line.startsWith("placed\t")) {
                String[] p = line.split("\t", 6);
                if (changed == null) {
                    changed = new ArrayList<>();
                }
                changed.add(new Placement(p[1], Integer.parseInt(p[2]), Integer.parseInt(p[3]),
                        Integer.parseInt(p[4]), p[5], null, List.of()));
            }
        }
        return changed == null ? NO_CHANGES : changed;
    }

    /** The world a tracked (ticking or menu-held) block stands at {@code x,y,z} in, or null (the layer keys by position). */
    org.bukkit.World worldAt(int x, int y, int z) {
        for (Tracked t : ticking.values()) {
            if (t.x() == x && t.y() == y && t.z() == z) {
                return org.bukkit.Bukkit.getWorld(t.world());
            }
        }
        for (org.bukkit.block.Block b : openBlocks.values()) {
            if (b.getX() == x && b.getY() == y && b.getZ() == z) {
                return b.getWorld();
            }
        }
        return null;
    }

    private void drop(String line) {
        String[] p = line.split("\t", 5);
        int x = Integer.parseInt(p[1]);
        int y = Integer.parseInt(p[2]);
        int z = Integer.parseInt(p[3]);
        org.bukkit.World world = null;
        for (Tracked t : ticking.values()) {
            if (t.x() == x && t.y() == y && t.z() == z) {
                world = org.bukkit.Bukkit.getWorld(t.world());
                break;
            }
        }
        for (org.bukkit.block.Block b : openBlocks.values()) {
            if (world == null && b.getX() == x && b.getY() == y && b.getZ() == z) {
                world = b.getWorld();
            }
        }
        ItemStack stack = toPaper(p[4]);
        if (world != null && stack != null) {
            world.dropItemNaturally(new org.bukkit.Location(world, x + 0.5, y + 0.5, z + 0.5), stack);
        }
    }

    State close(Player player) {
        return parse(call("close\t" + player.getUniqueId()));
    }

    /**
     * The layer's inventory back on Paper, but only the slots the layer changed since {@code before} (Paper's
     * storage at the click). A slot the layer left as it was keeps Paper's value, so an in-tick vanilla pickup
     * is not overwritten. A changed slot Paper holds a paper-only stack in is not overwritten either; the layer's
     * stack there is handed to the player.
     */
    void applyInventoryChanged(Player player, State state, ItemStack[] before) {
        int heldSlot = heldSlots.getOrDefault(player.getUniqueId(), 0);
        var inventory = player.getInventory();
        ItemStack[] current = inventory.getStorageContents();
        List<ItemStack> displaced = new ArrayList<>();
        for (int i = 0; i < state.inventory().length && i < current.length; i++) {
            int to = i == 0 ? heldSlot : i == heldSlot ? 0 : i;
            if (to >= current.length) {
                continue;
            }
            ItemStack after = toPaper(state.inventory()[i]);
            if (sameStack(before == null || to >= before.length ? null : before[to], after)) {
                continue;
            }
            if (isPaperOnly(current[to])) {
                if (after != null) {
                    displaced.add(after);
                }
                continue;
            }
            current[to] = after;
        }
        inventory.setStorageContents(current);
        for (ItemStack stack : displaced) {
            inventory.addItem(stack).values().forEach(leftover ->
                    player.getWorld().dropItem(player.getLocation(), leftover));
        }
        for (String json : state.dropped()) {
            ItemStack stack = toPaper(json);
            if (stack != null) {
                player.getWorld().dropItem(player.getLocation(), stack);
            }
        }
    }

    /** Equal stacks, with air and null the same. */
    private static boolean sameStack(ItemStack a, ItemStack b) {
        if (a != null && a.getType().isAir()) {
            a = null;
        }
        if (b != null && b.getType().isAir()) {
            b = null;
        }
        return java.util.Objects.equals(a, b);
    }

    /** The layer's inventory back on Paper, slot for slot (the held swap undone). */
    void applyInventory(Player player, State state) {
        int heldSlot = heldSlots.getOrDefault(player.getUniqueId(), 0);
        var inventory = player.getInventory();
        ItemStack[] original = inventory.getStorageContents();
        ItemStack[] out = new ItemStack[original.length];
        List<ItemStack> displaced = new ArrayList<>();
        for (int i = 0; i < out.length && i < state.inventory().length; i++) {
            int to = i == 0 ? heldSlot : i == heldSlot ? 0 : i;
            out[to] = toPaper(state.inventory()[i]);
        }
        for (int slot = 0; slot < original.length; slot++) {
            if (isPaperOnly(original[slot])) {
                if (out[slot] != null) {
                    displaced.add(out[slot]);
                }
                out[slot] = original[slot];
            }
        }
        inventory.setStorageContents(out);
        for (ItemStack stack : displaced) {
            inventory.addItem(stack).values().forEach(leftover ->
                    player.getWorld().dropItem(player.getLocation(), leftover));
        }
        // What the mod's code dropped from its player falls where the real player stands.
        for (String json : state.dropped()) {
            ItemStack stack = toPaper(json);
            if (stack != null) {
                player.getWorld().dropItem(player.getLocation(), stack);
            }
        }
    }

    /**
     * After a layer break, the held slot takes the layer's tool again: Paper's own break (the event is not
     * cancelled) may have worn the carrier as a vanilla tool, and the layer's wear is the only one.
     */
    void resyncHeld(Player player, State state) {
        int slot = heldSlots.getOrDefault(player.getUniqueId(), player.getInventory().getHeldItemSlot());
        player.getInventory().setItem(slot, toPaper(state.inventory()[0]));
    }

    /** Latched once the layer's real server is up; until then interactions are refused. */
    private static volatile boolean ready;

    /**
     * Whether the layer's real server is up (its resources exist): a use, place or break
     * in the first seconds after boot would otherwise reach a server with none.
     */
    public static boolean ready() {
        if (!ready) {
            ready = call("ready").startsWith("ready");
        }
        return ready;
    }

    private static String call(String request) {
        Function<String, String> fn = entry();
        return fn == null ? "error\tno layer" : fn.apply(request);
    }

    private static State parse(String answer) {
        String type = null;
        String menuClass = null;
        String pressed = null;
        String blockEntity = null;
        String error = null;
        String carried = "-";
        List<Slot> slots = new ArrayList<>();
        List<String> dropped = new ArrayList<>();
        List<String> feedback = new ArrayList<>();
        String[] inventory = new String[41];
        java.util.Arrays.fill(inventory, "-");
        for (String line : answer.split("\n")) {
            String[] p = line.split("\t", 6);
            switch (p[0]) {
                case "menu" -> {
                    type = p[1];
                    menuClass = p.length > 2 ? p[2] : null;
                }
                case "pressed" -> pressed = p.length > 1 ? p[1] : "";
                case "be" -> blockEntity = line.substring(3);
                case "slot" -> {
                    // stack JSON never holds a tab, so the position follows it.
                    String[] q = line.split("\t");
                    int x = q.length > 7 ? Integer.parseInt(q[6]) : Integer.MIN_VALUE;
                    int y = q.length > 7 ? Integer.parseInt(q[7]) : Integer.MIN_VALUE;
                    boolean pickable = q.length <= 8 || !q[8].equals("0");
                    slots.add(new Slot(Integer.parseInt(q[2]), q[3].equals("player"), Integer.parseInt(q[4]), q[5], x, y,
                            pickable));
                }
                case "carried" -> carried = p[1];
                case "inv" -> {
                    String[] q = line.split("\t", 3);
                    int i = Integer.parseInt(q[1]);
                    if (i < inventory.length) {
                        inventory[i] = q[2];
                    }
                }
                case "drop" -> dropped.add(p[1]);
                case "sound","particle","block-break","block-debris","level-event" -> feedback.add(line);
                case "error" -> error = line;
                default -> {
                }
            }
        }
        return new State(type, menuClass, slots, carried, inventory, dropped, pressed, blockEntity, error,List.copyOf(feedback));
    }

    /** A Paper stack for a mod item, as {@link #toPaper} makes it. */
    ItemStack stackOf(String itemId, int count) {
        return toPaper("{\"id\":\"" + itemId + "\",\"count\":" + count + "}");
    }

    /**
     * A Paper stack as the layer reads it: its own JSON when it has been there before. The damage is the
     * Paper stack's own when Paper changed it since (a vanilla hit on the carrier, an armour hit): the
     * layer's stack takes it, so the layer is the one source either way.
     */
    String toLayer(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return "-";
        }
        String json = LayerStackData.stripPrototype(withEnchantments(stackJson(stack), stack));
        int paperDamage = paperDamage(stack);
        if (paperDamage != LayerStackData.damageOf(json)) {
            json = LayerStackData.withDamage(json, paperDamage);
        }
        return json;
    }

    private String stackJson(ItemStack stack) {
        String json = stack.hasItemMeta()
                ? stack.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING) : null;
        if (json != null) {
            // Paper may have changed the count (a stack split, a pick-up); the rest is the mod's.
            return COUNT.matcher(json).replaceFirst("\"count\":" + stack.getAmount());
        }
        String id = moddedId.apply(stack);
        return "{\"id\":\"" + id + "\",\"count\":" + stack.getAmount() + "}";
    }

    /** The damage Paper's stack carries (0 when it has none). */
    static int paperDamage(ItemStack stack) {
        return stack.hasItemMeta() && stack.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable d
                ? d.getDamage() : 0;
    }

    /**
     * The layer's {@code minecraft:enchantments} component (1.21.1 form, {@code {"levels":{id:level}}})
     * carries the Paper stack's enchantments: the layer runs the mod's effect from them (Create's
     * capacity and potato recovery). A stack with no enchantments drops a stale component.
     */
    static String withEnchantments(String json, ItemStack stack) {
        java.util.Map<org.bukkit.enchantments.Enchantment, Integer> enchants = dev.cim.f2v.PaperBridge.enchantsOf(stack);
        java.util.Map<String, Integer> levels = new java.util.LinkedHashMap<>();
        for (java.util.Map.Entry<org.bukkit.enchantments.Enchantment, Integer> e : enchants.entrySet()) {
            levels.put(e.getKey().getKey().toString(), e.getValue());
        }
        return dev.cim.f2v.PaperBridge.layerJson(json, levels);
    }

    /** A fresh stack of a layer item (count 1), with the prototype data the layer knows; null when it cannot answer. */
    ItemStack fresh(String itemId) {
        for (String line : call("fresh\t" + itemId).split("\n")) {
            if (line.startsWith("fresh\t")) {
                String json = line.substring(6);
                return json.equals("-") ? null : toPaper(json);
            }
        }
        return null;
    }

    /**
     * A layer stack on Paper: the vanilla item, or the modded item's carrier, with its JSON kept. The
     * prototype data goes on the carrier: a mod item's max damage (its durability, one to a stack) and its
     * enchantability (0 when the layer sends none), the damage the layer holds, the enchantments it carries.
     */
    ItemStack toPaper(String json) {
        if (json == null || json.equals("-")) {
            return null;
        }
        Matcher id = ID.matcher(json);
        Matcher count = COUNT.matcher(json);
        if (!id.find()) {
            return null;
        }
        String itemId = id.group(1);
        int amount = count.find() ? Integer.parseInt(count.group(1)) : 1;
        ItemStack stack;
        if (itemId.startsWith("minecraft:")) {
            Material m = Material.matchMaterial(itemId);
            stack = new ItemStack(m == null ? Material.AIR : m);
        } else {
            stack = carrier.apply(itemId);
        }
        boolean standIn = stack.getType().isAir();
        if (standIn) {
            // No carrier for this item (it has no look in the pack): a plain stand-in keeps
            // the item itself, so a mod's stack never vanishes from the player.
            stack = new ItemStack(Material.PAPER);
        }
        stack.setAmount(amount);
        boolean modded = !itemId.startsWith("minecraft:");
        int maxDamage = LayerStackData.maxDamageOf(json);
        int damage = LayerStackData.damageOf(json);
        java.util.Map<String, Integer> enchants = LayerStackData.enchantmentsOf(json);
        // Only a stack with data of its own needs its JSON: a bare one rebuilds from its id.
        boolean keep = standIn || json.contains("\"components\"") || maxDamage > 0;
        if (keep || modded || !enchants.isEmpty()) {
            org.bukkit.inventory.meta.ItemMeta meta = stack.getItemMeta();
            if (keep) {
                meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, LayerStackData.stripPrototype(json));
            }
            if (meta instanceof org.bukkit.inventory.meta.Damageable d) {
                if (maxDamage > 0) {
                    d.setMaxDamage(maxDamage);
                }
                if (damage > 0) {
                    d.setDamage(damage);
                }
            }
            if (maxDamage > 0) {
                meta.setMaxStackSize(1);
            }
            if (modded) {
                // Paper (26.3) rejects enchantable <= 0 with IllegalArgumentException, which aborted
                // applyInventory: a value of 0 or no value means no component at all.
                int enchantable = LayerStackData.enchantableComponentOf(json);
                if (enchantable > 0) {
                    meta.setEnchantable(enchantable);
                }
            }
            for (java.util.Map.Entry<String, Integer> e : enchants.entrySet()) {
                org.bukkit.enchantments.Enchantment enchantment = org.bukkit.enchantments.Enchantment.getByKey(
                        NamespacedKey.fromString(e.getKey()));
                if (enchantment != null) {
                    meta.addEnchant(enchantment, e.getValue(), true);
                }
            }
            stack.setItemMeta(meta);
        }
        // The 1.21.1 prototype's components (food, tool, armour, equippable, rarity...) as 26.3 components.
        return modded ? CarrierApply.apply(stack, json) : stack;
    }

}
