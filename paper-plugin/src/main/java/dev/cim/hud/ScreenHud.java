package dev.cim.hud;

import dev.cim.f2v.F2vPack;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ProxiedCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Draws a scanned mod screen on the HUD, with a mouse.
 *
 * <p>A vanilla client sends no pointer position, so the look direction stands
 * in for it: each tick the change in yaw and pitch moves a virtual cursor.
 * Attack and use packets are the buttons. Esc is not visible to the server
 * when no vanilla screen is open, so sneaking closes.
 */
public final class ScreenHud implements HudService.Layer, Listener, CommandExecutor {

    /** The highest vanilla note value (25 notes, 0..24). */
    private static final int NOTE_MAX = 24;

    /** Where AbstractContainerScreen puts its labels. */
    private static final int TITLE_X = 8;
    private static final int TITLE_Y = 6;

    /** Half of a 1280x720 screen at GUI scale 3, the smallest common one. */
    private static final int POINTER_X = 210;
    private static final int POINTER_Y = 118;

    /** GUI pixels per degree of look. */
    static final double SENSITIVITY = 6.0;

    /** Virtual pointer state; pure so it tests without a server. */
    static final class Pointer {
        private final int halfW;
        private final int halfH;
        private double x;
        private double y;
        private float yaw;
        private float pitch;

        Pointer(int halfW, int halfH, float yaw, float pitch) {
            this.halfW = halfW;
            this.halfH = halfH;
            this.yaw = yaw;
            this.pitch = pitch;
        }

        /** Test harness: put the pointer on a spot, as if the mouse had gone there. */
        void moveTo(int newX, int newY) {
            x = clamp(newX, halfW);
            y = clamp(newY, halfH);
        }

        void look(float newYaw, float newPitch) {
            float dYaw = wrap(newYaw - yaw);
            x = clamp(x + dYaw * SENSITIVITY, halfW);
            y = clamp(y + (newPitch - pitch) * SENSITIVITY, halfH);
            yaw = newYaw;
            pitch = newPitch;
        }

        float yaw() {
            return yaw;
        }

        float pitch() {
            return pitch;
        }

        int halfW() {
            return halfW;
        }

        int halfH() {
            return halfH;
        }

        /** Whether a pointer-space target can be reached at all ({@code look()} clamps past the edge). */
        boolean reachable(int tx, int ty) {
            return Math.abs(tx) <= halfW && Math.abs(ty) <= halfH;
        }

        /**
         * The look that lands the pointer on ({@code tx}, {@code ty}): the inverse of
         * {@link #look(float, float)}, computed from the internal sub-pixel position so one
         * {@code look()} lands exactly (yaw wrapped, pitch clamped to ±90).
         */
        float[] anglesTo(int tx, int ty) {
            float newYaw = wrap(yaw + (float) ((tx - x) / SENSITIVITY));
            float newPitch = (float) Math.max(-90.0, Math.min(90.0, pitch + (ty - y) / SENSITIVITY));
            return new float[]{newYaw, newPitch};
        }

        int x() {
            return (int) Math.round(x);
        }

        int y() {
            return (int) Math.round(y);
        }

        private static float wrap(float degrees) {
            float d = degrees % 360f;
            return d >= 180f ? d - 360f : d < -180f ? d + 360f : d;
        }

        private static double clamp(double v, int half) {
            return Math.max(-half, Math.min(half, v));
        }
    }

    private static final class Session {
        final ScreenPack.Scene scene;
        final GuiCaptures.Capture capture;
        final Pointer pointer;
        final ItemStack[] held;
        final int originX;
        final int originY;
        ItemStack cursor;
        boolean pointerShown = true;
        /** The mod's own menu in the layer runs this screen's clicks (M6.3). */
        boolean live;
        /** The layer menu's slots, in the order the capture lists them. */
        List<LiveBridge.Slot> liveSlots = List.of();
        /** Per captured slot: whether the server's menu has a slot of that index (it draws that). */
        boolean[] liveHeld;
        /**
         * Captured slots past the end of the server's menu that a click emptied: the real client
         * predicts the pickup, the server ignores a slot it does not have and never sends that
         * slot back, so the client keeps it empty.
         */
        final java.util.Set<Integer> desynced = new java.util.HashSet<>();
        /** The layer menu's class, which picks the scanned buttons that belong to it. */
        String liveMenuClass;
        /** The layer menu's registry id (e.g. create:toolbox), for /cim inspect screen. */
        String menuType;
        /** Live state of the menu's stateful widgets, by scene widget index: {active, visible}. */
        java.util.Map<Integer, boolean[]> liveWidgets = java.util.Map.of();
        /** The recorded state on screen, after the last press that has one. */
        List<ScreenPack.Piece> pieces;
        /** Which press state that is (its widget index), or -1 for the menu as opened. */
        int stateIndex = -1;
        /** The opener that opened this screen ({@code block:<id>}, {@code item:<id>}, ...), or null. */
        String opener;

        /** The item a dynamic icon of this screen draws: the opener's block or item id, else null. */
        String openerItem() {
            if (opener == null) {
                return null;
            }
            if (opener.startsWith("block:")) {
                return opener.substring("block:".length());
            }
            return opener.startsWith("item:") ? opener.substring("item:".length()) : null;
        }

        Session(ScreenPack.Scene scene, GuiCaptures.Capture capture, Pointer pointer) {
            this.scene = scene;
            ScreenPack.Captured real = scene.captured();
            this.capture = real == null ? capture
                    : new GuiCaptures.Capture(null, scene.menu(), null, List.of(), real.slots());
            capture = this.capture;
            this.pointer = pointer;
            this.held = new ItemStack[capture == null ? 0 : capture.slots().size()];
            int minX = 0;
            int minY = 0;
            int maxX = scene.width();
            int maxY = scene.height();
            if (capture != null) {
                for (GuiCaptures.Slot s : capture.slots()) {
                    if (s.x() > -1000) {
                        minX = Math.min(minX, s.x() - 1);
                        minY = Math.min(minY, s.y() - 1);
                        maxX = Math.max(maxX, s.x() + 17);
                        maxY = Math.max(maxY, s.y() + 17);
                    }
                }
            }
            originX = real != null ? real.originX() : -(minX + maxX) / 2;
            originY = real != null ? real.originY() : -(minY + maxY) / 2;
        }

        /** Where a floating inventory panel goes: the first player slot is its (8, 17). */
        int[] panelAt() {
            if (capture != null) {
                for (GuiCaptures.Slot s : capture.slots()) {
                    if (s.player() && s.x() > -1000) {
                        return new int[]{s.x() - 8, s.y() - 17};
                    }
                }
            }
            return null;
        }

        /** The slot under the pointer, or -1. */
        /** Where a slot is drawn in the current state (a press may lay the screen out again). */
        int[] slotAt(GuiCaptures.Slot slot) {
            int[] moved = stateIndex >= 0 && scene.captured() != null ? scene.captured().placed(stateIndex, slot.menuIndex()) : null;
            return moved != null ? moved : new int[]{slot.x(), slot.y()};
        }

        /** Where the slots sit in the current press state, against where the menu opened. */
        int[] slotShift() {
            return stateIndex >= 0 && scene.captured() != null ? scene.captured().shift(stateIndex) : new int[]{0, 0};
        }

        int hover() {
            if (capture == null) {
                return -1;
            }
            int[] shift = slotShift();
            int x = pointer.x() - originX - shift[0];
            int y = pointer.y() - originY - shift[1];
            for (int i = 0; i < capture.slots().size(); i++) {
                GuiCaptures.Slot s = capture.slots().get(i);
                int[] at = slotAt(s);
                if (x >= at[0] - 1 && x < at[0] + 17 && y >= at[1] - 1 && y < at[1] + 17) {
                    return i;
                }
            }
            return -1;
        }
    }

    private final Logger log;
    /** The floating keyboard takes clicks first. */
    private java.util.function.Predicate<Player> busy = p -> false;
    private CameraLock camera;
    private org.bukkit.plugin.Plugin plugin;
    private boolean harnessFrame;
    private final List<ScreenPack.Scene> scenes;
    private Map<String, GuiCaptures.Capture> captures;
    private final Path scenesDir;
    private final ItemGlyphs glyphs;
    /** The opener of the screen about to open for a player, read when the session is made. */
    private final java.util.Map<java.util.UUID, String> pendingOpeners = new java.util.HashMap<>();
    private final Map<Float, String> itemCarriers = new HashMap<>();
    private final Map<String, F2vPack.VisualItem> carrierRows = new HashMap<>();
    /** Mod items the pack allocated a definition for (no manifest row): their stacks name it through item_model. */
    private final java.util.Set<String> allocatedItems = new java.util.HashSet<>();
    private final Map<String, String> blockCarriers = new HashMap<>();
    /** Per player: inventory slots the real client shows empty after a click its server ignored. */
    private final Map<UUID, java.util.Set<Integer>> clientEmptied = new HashMap<>();
    /** True when this build has display-family rows (the chunk PDC and the displays are read only then). */
    private boolean displayFamily;
    /** Mod block id to the note block that stands for it in Paper's world. */
    private final Map<String, F2vPack.VisualBlock> blockCarrierRows = new HashMap<>();
    private final Map<UUID, Session> open = new HashMap<>();
    /** Vanilla client's rightClickDelay: no use from the client sooner than this many ticks after the last. */
    static final int RIGHT_CLICK_DELAY_TICKS = 4;
    /** Server tick of each player's last modded block or air use, for the follow-up guard in onUse. */
    private final Map<UUID, Long> moddedUseTick = new HashMap<>();

    private final Path modsDir;

    /**
     * F2V's scan of every mod screen's buttons and stateful widgets: a full jar scan of every
     * mod, which takes tens of seconds, so it runs once in the background from boot. The
     * server thread never waits for it (a scan on it once froze the server into its watchdog).
     */
    private final java.util.concurrent.CompletableFuture<Object[]> liveScan;

    private final dev.cim.f2v.ItemText itemText;

    public ScreenHud(Logger log, Path modsDir) {
        this.log = log;
        this.modsDir = modsDir;
        itemText = new dev.cim.f2v.ItemText(modsDir, log);
        this.liveScan = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            // The layer loads its mods on its own thread: wait for cimlive, but not forever.
            for (int i = 0; i < 600 && !LiveBridge.available(); i++) {
                try {
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            if (!LiveBridge.available()) {
                return new Object[]{List.of(), List.of()};
            }
            try {
                List<LiveButtons.Button> b = LiveButtons.scan(modsDir);
                List<LiveButtons.Stateful> w = LiveButtons.stateful(modsDir);
                log.info("[cim-screen] live scan: " + b.size() + " proven payload buttons, " + w.size()
                        + " stateful widgets");
                return new Object[]{b, w};
            } catch (Exception e) {
                log.warning("[cim-screen] live scan failed: " + e);
                return new Object[]{List.of(), List.of()};
            }
        });
        List<ScreenPack.Scene> found = List.of();
        Map<String, GuiCaptures.Capture> known = Map.of();
        ItemGlyphs icons = null;
        Path root = modsDir.resolveSibling("c-imagine");
        scenesDir = root.resolve("scenes");
        try {
            found = ScreenPack.scenes(modsDir);
            known = GuiCaptures.byId(GuiCaptures.read(root.resolve("scenes")));
            icons = new ItemGlyphs(ScreenPack.iconsForRuntime(modsDir));
            readCarriers(root.resolve("f2v"));
        } catch (IOException e) {
            log.warning("[cim-screen] scan failed: " + e);
        }
        scenes = found;
        captures = known;
        glyphs = icons;
        log.info("[cim-screen] " + scenes.size() + " screen(s) scanned, " + captures.size() + " captured");
    }

    /** The walk's files can land after boot, as they do in the gallery. */
    private void refreshCaptures() {
        try {
            captures = GuiCaptures.byId(GuiCaptures.read(scenesDir));
        } catch (IOException e) {
            log.warning("[cim-screen] capture read failed: " + e);
        }
    }

    private void readCarriers(Path f2v) throws IOException {
        Path items = f2v.resolve("visual-items.resolved.tsv");
        if (Files.isRegularFile(items)) {
            for (F2vPack.VisualItem row : F2vPack.readManifest(items)) {
                itemCarriers.put(row.cmd(), row.moddedId());
                carrierRows.put(row.moddedId(), row);
            }
        }
        allocatedItems.clear();
        allocatedItems.addAll(F2vPack.readAllocatedItems(f2v));
        // the rows the pack was built from: the manifest plus the boot-time allocation
        for (F2vPack.VisualBlock row : F2vPack.readEffectiveBlocks(f2v)) {
            blockCarriers.put(row.key(), row.moddedBlockId());
            blockCarrierRows.put(row.moddedBlockId(), row);
            displayFamily |= row.isDisplay();
        }
        // S3a: the per-state looks of the multi-look blocks (absent before the S2 pack: no looks)
        DisplayCarriers.setLooks(dev.cim.f2v.BlockLooks.load(f2v));
        // S5: the multipart parts (one display per active part); absent before the S5 pack: no parts
        DisplayCarriers.setParts(dev.cim.f2v.BlockParts.load(f2v));
        // docs/bugs.md #10: the interaction table (the sit route; absent = no seats)
        CarrierInteractions.load(f2v);
        // docs/bugs.md #13: the tint classes + the vanilla colormaps (the live biome tint)
        LiveBiomeTint.load(f2v);
    }

    /** The placed state text Paper keeps at {@code block} (chunk PDC {@code bs_x_y_z}), or null. */
    private String stateAt(Block block) {
        return plugin == null ? null : LiveBridge.placedState(plugin, block);
    }

    private LiveBridge live;

    /** The live bridge for the layer's recipe export at boot; null without the layer. */
    LiveBridge liveBridge() {
        return live();
    }

    private LiveBridge live() {
        if (live == null && plugin != null && LiveBridge.available()) {
            live = new LiveBridge(plugin, this::carrier, this::itemId);
            startLiveTick();
            log.info("[cim-screen] live menus: the layer's cimlive answers, mod menus run their own code");
            // Chunks loaded before this plugin listened: their placed mod blocks start ticking now.
            boolean grew = false;
            for (org.bukkit.World world : org.bukkit.Bukkit.getWorlds()) {
                for (org.bukkit.Chunk chunk : world.getLoadedChunks()) {
                    grew |= live.adoptChunk(chunk, this::carried);
                }
            }
            if (grew) {
                logTicking();
            }
        }
        return live;
    }

    /**
     * S3c: the cells a layer tick changed (a machine's blockstate, a tree's growth) applied to Paper's world, as
     * {@link #applyPlacements} applies a use's: a mod block re-looks its display or keeps its new state (a note
     * carrier keeps the text); another mod block gets its carrier and its tracking follows the new id; a vanilla
     * block takes its exact state; air clears the cell. Each change is inside a tracked block's neighbourhood
     * (LiveProtocol.nearTracked), so the layer is authoritative there.
     */
    private void applyTickChanges(LiveBridge bridge, List<LiveBridge.Placement> changes) {
        for (LiveBridge.Placement p : changes) {
            org.bukkit.World world = bridge.worldAt(p.x(), p.y(), p.z());
            if (world == null) {
                continue;
            }
            Block at = world.getBlockAt(p.x(), p.y(), p.z());
            String kind = placementKind(p.id());
            if (kind.equals("mod")) {
                F2vPack.VisualBlock row = blockCarrierRows.get(p.id());
                if (row == null) {
                    continue;
                }
                String id = row.moddedBlockId();
                if (id.equals(carried(at))) {
                    // the same block in a new state: a display shows its look, a note carrier keeps the text
                    if (knownDisplay(id) && DisplayCarriers.idAt(at) != null) {
                        DisplayCarriers.updateState(at, id, p.state());
                    }
                    bridge.keepPlacedState(at, p.state());
                    continue;
                }
                // another mod block now: its carrier goes down and the tick tracking follows the new id
                if (knownDisplay(id)) {
                    CarrierGuard.forget(at); // the note record dies where the note carrier does
                    at.setType(Material.BARRIER, false);
                    DisplayCarriers.place(at, id, p.state());
                    CarrierCollision.place(at, p.collision()); // docs/bugs.md #9 (empty = keep-existing; a non-full-cell shape swaps the holder — the yield law)
                } else {
                    if (DisplayCarriers.isDisplayCarrier(at.getType())) {
                        DisplayCarriers.remove(at);
                    }
                    CarrierGuard.forget(at); // the note record dies where the note carrier does
                    at.setBlockData(org.bukkit.Bukkit.createBlockData(F2vPack.carrierState(row)), false);
                    CarrierGuard.record(at, at.getBlockData().getAsString()); // the FULL state text: the drift law compares live strings
                }
                bridge.keepPlacedState(at, p.state());
                bridge.release(at, null);
                if (bridge.track(at, id, null)) {
                    logTicking();
                }
            } else if (kind.equals("vanilla") && !readableState(p.state())) {
                continue;
            } else {
                if (DisplayCarriers.idAt(at) != null) {
                    DisplayCarriers.remove(at);
                }
                CarrierCollision.remove(at);
                CarrierInteractions.remove(at);
                CarrierGuard.forget(at); // the record goes where the carrier goes
                bridge.forgetPlacedState(at);
                bridge.release(at, null);
                at.setBlockData(org.bukkit.Bukkit.createBlockData(kind.equals("air") ? "minecraft:air" : p.state()), false);
            }
        }
    }

    /** The one line that says how many placed mod block entities tick in the layer now. */
    private void logTicking() {
        log.info("[c-imagine] live: ticking " + live.tickingCount() + " placed block entities");
    }

    /** A chunk loads: its placed mod blocks, kept in its PDC, tick in the layer from now on. */
    /**
     * Neighbour updates for the layer's tracked blocks: a redstone power change, a block placed or broken next
     * to one. Cheap: a chunk-keyed quick reject, then six cell lookups; only a hit queues a "neighbour" line,
     * which the next layer tick delivers (see LiveBridge.tick). BlockPhysicsEvent is not used (too hot).
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRedstoneNeighbour(org.bukkit.event.block.BlockRedstoneEvent event) {
        neighbourEvent(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlaceNeighbour(org.bukkit.event.block.BlockPlaceEvent event) {
        neighbourEvent(event.getBlockPlaced());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreakNeighbour(org.bukkit.event.block.BlockBreakEvent event) {
        neighbourEvent(event.getBlock());
    }

    /**
     * A piston extending moves blocks without a block event per cell: each moved block leaves its cell (air) and
     * lands one cell along the piston's direction, and the piston head appears in front of the piston. Each
     * changed cell is a neighbour change for the layer's tracked blocks next to it (the moved carriers
     * themselves are cancelled by onDisplayPush, so only plain neighbours land here).
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonPushNeighbour(org.bukkit.event.block.BlockPistonExtendEvent event) {
        pistonNeighbours(event.getBlock(), event.getDirection(), event.getBlocks(), true);
    }

    /** A piston retracting: the pulled blocks move back toward the piston and its head goes. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonPullNeighbour(org.bukkit.event.block.BlockPistonRetractEvent event) {
        pistonNeighbours(event.getBlock(), event.getDirection(), event.getBlocks(), false);
    }

    private void pistonNeighbours(Block piston, org.bukkit.block.BlockFace dir, List<Block> moved, boolean extend) {
        LiveBridge bridge = this.live;
        if (bridge == null) {
            return;
        }
        org.bukkit.block.BlockFace landing = extend ? dir : dir.getOppositeFace();
        pistonCell(bridge, piston.getRelative(dir), extend ? "minecraft:piston_head" : "minecraft:air");
        for (Block b : moved) {
            pistonCell(bridge, b, "minecraft:air");
            pistonCell(bridge, b.getRelative(landing), b.getType().getKey().toString());
        }
    }

    private static void pistonCell(LiveBridge bridge, Block cell, String id) {
        bridge.neighbourChanged(cell.getWorld().getName(), cell.getX(), cell.getY(), cell.getZ(), id);
    }

    private void neighbourEvent(org.bukkit.block.Block block) {
        LiveBridge bridge = this.live;
        if (bridge == null) {
            return;
        }
        bridge.neighbourChanged(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(),
                block.getType().getKey().toString());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(org.bukkit.event.world.ChunkLoadEvent event) {
        adoptDisplays(event.getChunk());
        migrateLegacyDoors(event.getChunk());
        restoreDoorAnchors(event.getChunk());
        if (!LiveBridge.available()) {
            return;
        }
        LiveBridge bridge = live();
        if (bridge != null && bridge.adoptChunk(event.getChunk(), this::carried)) {
            logTicking();
        }
    }

    /**
     * A loaded chunk's display-family blocks get their displays reconciled. A chunk whose entities
     * are not in yet is reconciled on the next tick.
     */
    private void adoptDisplays(org.bukkit.Chunk chunk) {
        if (!displayFamily) {
            return; // no display rows in this build: no chunk PDC to read
        }
        // Worldgen just placed display-family blocks (BOP leaves and friends):
        // the populator cannot spawn entities, so it queued them by position.
        // Writing the chunk PDC first lets the adopt below create the displays.
        try {
            int queued = dev.cim.worldgen.ModWorldgen.flushDisplays(chunk);
            if (queued > 0 && ModWorldgenDebug()) {
                log.info("[c-imagine] live: chunk " + chunk.getX() + "," + chunk.getZ()
                        + " carried " + queued + " display(s) from worldgen");
            }
        } catch (RuntimeException e) {
            log.warning("[c-imagine] live: display flush failed: " + e);
        }
        if (chunk.isEntitiesLoaded() || plugin == null) {
            migrateChunk(chunk, () -> {
                DisplayCarriers.adopt(chunk, this::knownDisplay, this::stateAt);
                CarrierCollision.adopt(chunk); // docs/bugs.md #9: the stored collision re-adopts
            });
            return;
        }
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
            if (chunk.isLoaded()) {
                migrateChunk(chunk, () -> {
                    DisplayCarriers.adopt(chunk, this::knownDisplay, this::stateAt);
                    CarrierCollision.adopt(chunk);
                });
            }
        });
    }

    /** The chunk PDC key of a placed block's state text, as LiveBridge writes it ({@code bs_x_y_z}). */
    private static final java.util.regex.Pattern STATE_KEY = java.util.regex.Pattern.compile("bs_(-?\\d+)_(-?\\d+)_(-?\\d+)");

    /** Blocks migrated per tick on a chunk load ({@code -Dcim.hud.migrate.perTick}, default 32). */
    private static final int MIGRATE_PER_TICK = Math.max(1, Integer.getInteger("cim.hud.migrate.perTick", 32));
    /** Soft time cap per tick for the migration batch, in nanoseconds (at least one block always runs). */
    private static final long MIGRATE_TICK_NANOS = 1_000_000L;
    /** The running migration task per chunk ({@link #chunkKey}); cancelled when the chunk unloads. */
    private final Map<String, org.bukkit.scheduler.BukkitTask> migrations = new HashMap<>();

    /** One placed-state key of a chunk, read when the chunk loads; the block is looked at when it is processed. */
    private record MigrateEntry(int x, int y, int z, String state) {
    }

    private static String migrateKey(org.bukkit.Chunk chunk) {
        return chunk.getWorld().getName() + ":" + chunk.getX() + ":" + chunk.getZ();
    }

    /** Stops a chunk's pending migration (the chunk unloaded or a newer load replaced it). */
    private void cancelMigration(org.bukkit.Chunk chunk) {
        org.bukkit.scheduler.BukkitTask task = migrations.remove(migrateKey(chunk));
        if (task != null) {
            task.cancel();
        }
    }

    /**
     * S3b: a chunk's placed blocks that moved to the display family convert on load. A note carrier standing where
     * a display block was placed becomes a barrier with its per-state display (state from the placed-state key);
     * a barrier whose placed state is known but whose display key is gone gets its display back. Only the chunk's
     * {@code bs_} keys are read (no block scan); the pass is idempotent (a converted block is no longer a note).
     *
     * <p>The work is spread over ticks: the keys are collected now and processed in batches of at most
     * {@link #MIGRATE_PER_TICK} blocks (or {@link #MIGRATE_TICK_NANOS}) per tick. {@code then} runs once the list is
     * drained, and not at all if the chunk unloads first. Without a plugin (no scheduler) it runs at once.
     */
    private void migrateChunk(org.bukkit.Chunk chunk, Runnable then) {
        org.bukkit.persistence.PersistentDataContainer pdc = chunk.getPersistentDataContainer();
        List<MigrateEntry> work = new ArrayList<>();
        for (org.bukkit.NamespacedKey k : new ArrayList<>(pdc.getKeys())) {
            if (!k.getKey().startsWith("bs_")) {
                continue;
            }
            java.util.regex.Matcher m = STATE_KEY.matcher(k.getKey());
            if (!m.matches()) {
                continue;
            }
            work.add(new MigrateEntry(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                    Integer.parseInt(m.group(3)), pdc.get(k, org.bukkit.persistence.PersistentDataType.STRING)));
        }
        if (work.isEmpty()) {
            then.run();
            return;
        }
        if (plugin == null) {
            int[] counts = new int[2];
            for (MigrateEntry e : work) {
                count(counts, migrateOne(chunk, e));
            }
            logMigration(chunk, counts);
            then.run();
            return;
        }
        cancelMigration(chunk);
        String key = migrateKey(chunk);
        final int[] counts = new int[2];
        final int[] next = new int[1];
        org.bukkit.scheduler.BukkitTask task = new org.bukkit.scheduler.BukkitRunnable() {
            @Override
            public void run() {
                if (!chunk.isLoaded()) {
                    cancel();
                    migrations.remove(key);
                    return;
                }
                long start = System.nanoTime();
                int done = 0;
                while (next[0] < work.size()) {
                    if (migrateBatchFull(done, System.nanoTime() - start, MIGRATE_PER_TICK, MIGRATE_TICK_NANOS)) {
                        return;
                    }
                    count(counts, migrateOne(chunk, work.get(next[0]++)));
                    done++;
                }
                cancel();
                migrations.remove(key);
                logMigration(chunk, counts);
                then.run();
            }
        }.runTaskTimer(plugin, 1L, 1L);
        migrations.put(key, task);
    }

    /**
     * Whether a tick's migration batch is full: {@code done} blocks ran this tick, {@code elapsedNanos} have passed.
     * The count cap is hard; the time cap applies only after one block, so a batch always makes progress.
     */
    static boolean migrateBatchFull(int done, long elapsedNanos, int perTick, long tickNanos) {
        return done >= perTick || (done > 0 && elapsedNanos > tickNanos);
    }

    private static void count(int[] counts, int action) {
        if (action == 1) {
            counts[0]++;
        } else if (action == 2) {
            counts[1]++;
        }
    }

    /** Processes one key against the live block: 1 = note converted, 2 = display respawned, 0 = nothing to do. */
    private int migrateOne(org.bukkit.Chunk chunk, MigrateEntry e) {
        Block at = chunk.getWorld().getBlockAt(e.x(), e.y(), e.z());
        StateMigration.Action action = StateMigration.decide(at.getType() == Material.NOTE_BLOCK,
                DisplayCarriers.isDisplayCarrier(at.getType()), DisplayCarriers.hasKey(at), e.state(), this::knownDisplay);
        if (action == StateMigration.Action.NONE) {
            return 0;
        }
        String id = StateMigration.stateId(e.state());
        int result;
        if (action == StateMigration.Action.NOTE_TO_DISPLAY) {
            CarrierGuard.forget(at); // the note record dies where the note carrier does
            at.setType(Material.BARRIER, false);
            result = 1;
        } else {
            result = 2;
        }
        DisplayCarriers.place(at, id, e.state());
        return result;
    }

    private void logMigration(org.bukkit.Chunk chunk, int[] counts) {
        if (counts[0] + counts[1] > 0) {
            log.info("[c-imagine] live: chunk " + chunk.getX() + "," + chunk.getZ() + " migrated " + counts[0]
                    + " note carrier(s) to the display family, respawned " + counts[1] + " display(s)");
        }
    }

    /** The worldgen debug switch (the same {@code -Dcim.worldgen.debug} flag). */
    private static boolean ModWorldgenDebug() {
        return Boolean.getBoolean("cim.worldgen.debug");
    }

    /** True when {@code moddedId} is a display-family block in this build's rows. */
    private boolean knownDisplay(String moddedId) {
        F2vPack.VisualBlock row = blockCarrierRows.get(moddedId);
        return row != null && (row.isDisplay()
                || (plugin instanceof dev.cim.paper.CimPlugin cim && cim.usesBlockDisplay(moddedId)));
    }

    /**
     * Boot: the loaded chunks' display-family blocks are reconciled once the plugin listens (the
     * chunks loaded before it did not fire a load event for it).
     */
    public void adoptLoadedDisplays() {
        for (org.bukkit.World world : org.bukkit.Bukkit.getWorlds()) {
            for (org.bukkit.Chunk chunk : world.getLoadedChunks()) {
                adoptDisplays(chunk);
                migrateLegacyDoors(chunk);
                restoreDoorAnchors(chunk);
            }
        }
    }

    /** Explosions do not take a display block: the barrier host and its display stay where they are. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDisplayBlast(org.bukkit.event.entity.EntityExplodeEvent event) {
        event.blockList().removeIf(DisplayCarriers::displayed);
    }

    /** Explosions of blocks (beds, anchors) keep the display family too. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDisplayBlockBlast(org.bukkit.event.block.BlockExplodeEvent event) {
        event.blockList().removeIf(DisplayCarriers::displayed);
    }

    /** A piston moving a display block stops: the display would be left behind at its old position. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDisplayPush(org.bukkit.event.block.BlockPistonExtendEvent event) {
        for (Block moved : event.getBlocks()) {
            if (DisplayCarriers.displayed(moved)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    /** A piston pulling a display block stops, as the push does. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDisplayPull(org.bukkit.event.block.BlockPistonRetractEvent event) {
        for (Block moved : event.getBlocks()) {
            if (DisplayCarriers.displayed(moved)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    /** A chunk unloads: its placed mod blocks stop ticking and keep their data in the chunk. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(org.bukkit.event.world.ChunkUnloadEvent event) {
        var chunk = event.getChunk();
        cancelMigration(chunk);
        DisplayCarriers.chunkUnloaded(chunk);
        CarrierCollision.chunkUnloaded(chunk);
        CarrierInteractions.chunkUnloaded(chunk);
        for (Block block : List.copyOf(doorCollision.keySet())) {
            if (block.getWorld().equals(chunk.getWorld()) && block.getX() >> 4 == chunk.getX()
                    && block.getZ() >> 4 == chunk.getZ()) {
                removeDoorCollision(block);
            }
        }
        if (live != null && live.releaseChunk(event.getChunk())) {
            logTicking();
        }
    }

    /** The world saves: the ticking blocks' data goes into their chunks first. */
    @EventHandler
    public void onWorldSave(org.bukkit.event.world.WorldSaveEvent event) {
        if (live != null && live.saveAll(this::carried)) {
            logTicking();
        }
    }

    /** The plugin disables: the ticking blocks' data is kept before the server stops. */
    @EventHandler
    public void onPluginDisable(org.bukkit.event.server.PluginDisableEvent event) {
        if (event.getPlugin() == plugin) {
            for (var view : doorOutlineViews.values()) {
                view.remove();
            }
            doorOutlineViews.clear();
            List.copyOf(doorCollision.keySet()).forEach(this::removeDoorCollision);
            CarrierCollision.removeAll();
            CarrierInteractions.removeAll();
            if (live != null) {
                live.saveAll(this::carried);
            }
        }
    }

    private boolean ticking;
    private long liveTicks;

    /** Paper's tick drives the open live menus' block entities; refreshes the screens that moved. */
    private void startLiveTick() {
        if (ticking || plugin == null) {
            return;
        }
        ticking = true;
        org.bukkit.Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (live == null) {
                return;
            }
            if (org.bukkit.Bukkit.getCurrentTick() % 5 == 0) {
                refreshDoorCollision();
                for (Player player : org.bukkit.Bukkit.getOnlinePlayers()) {
                    DoorTarget target = busy.test(player) || open.containsKey(player.getUniqueId())
                            ? null : doorTarget(player);
                    updateDoorOutline(player, target);
                }
            }
            boolean any = false;
            for (Session s : open.values()) {
                any |= s.live;
            }
            // Placed block entities of loaded chunks tick with or without a menu open.
            if (!any && !live.hasTicking()) {
                return;
            }
            // S3c: the cells the layer's own ticks changed near tracked blocks go into Paper's world (empty list: no work)
            List<LiveBridge.Placement> changed = live.tick();
            if (!changed.isEmpty()) {
                applyTickChanges(live, changed);
            }
            // Every 200 ticks the placed block entities' data is kept in their chunks; a block whose carrier is gone stops.
            if (++liveTicks % 200 == 0 && live.saveAll(this::carried)) {
                logTicking();
            }
            // Every 4 ticks the screens show what the ticks did (a machine's slots, its output).
            if (any && liveTicks % 4 == 0) {
                for (Map.Entry<UUID, Session> e : new ArrayList<>(open.entrySet())) {
                    Player p = org.bukkit.Bukkit.getPlayer(e.getKey());
                    if (p != null && e.getValue().live) {
                        LiveBridge.State state = live.state(p);
                        if (state.error() == null && state.open()) {
                            applyLive(p, e.getValue(), state);
                        }
                    }
                }
            }
        }, 1L, 1L);
    }

    public void useCamera(CameraLock lock, org.bukkit.plugin.Plugin owner) {
        camera = lock;
        plugin = owner;
    }

    public void busyWhen(java.util.function.Predicate<Player> test) {
        busy = test;
    }

    /** Every scene and the first on-screen slot, one per line, for the sweep test. */
    public List<String> listForHarness() {
        List<String> out = new ArrayList<>();
        for (ScreenPack.Scene scene : scenes) {
            GuiCaptures.Capture c = scene.captured() != null
                    ? new GuiCaptures.Capture(null, null, null, List.of(), scene.captured().slots()) : captureOf(scene);
            int first = -1;
            if (c != null) {
                for (int i = 0; i < c.slots().size() && first < 0; i++) {
                    if (c.slots().get(i).x() > -1000) {
                        first = i;
                    }
                }
            }
            out.add(scene.className() + "\t" + first + "\t" + scene.widgets().size());
        }
        return out;
    }

    /** Opens a scene by its name, for the sweep test. */
    public boolean openNamed(Player player, String name) {
        ScreenPack.Scene scene = scenes.stream().filter(s -> s.className().equals(name)).findFirst().orElse(null);
        if (scene != null) {
            open(player, scene);
        }
        return scene != null;
    }

    /** True when the id is in the allocated set read at boot (the ids {@link #allocatedCarrier} serves). */
    public boolean isAllocatedItem(String moddedId) {
        return moddedId != null && allocatedItems.contains(moddedId);
    }

    /** A fresh stack of a mod item from the layer (its prototype data), or null when the layer cannot answer. */
    public ItemStack freshCarrier(String moddedId) {
        LiveBridge bridge = liveReady();
        return bridge == null ? null : bridge.fresh(moddedId);
    }

    /**
     * The vanilla host of a modded ITEM. A block carrier (note block, mushroom, barrier) is a block's stand-in
     * in the world, not an item: a mod block's item used to carry as a note block, so breaking it dropped
     * minecraft:note_block. Such a host carries the item as paper, with the item_model naming the mod id.
     */
    static Material itemCarrierHost(Material host) {
        return isCarrierType(host) ? Material.PAPER : host;
    }

    /**
     * Whether breaking a mod block spawns its drops for this game mode: a creative player breaks it for nothing
     * (vanilla's rule for every block).
     */
    static boolean breakDrops(org.bukkit.GameMode mode) {
        return mode != org.bukkit.GameMode.CREATIVE;
    }

    /** The real stack that shows as a modded item, or air when there is none. */
    ItemStack carrier(String moddedId) {
        if (moddedId != null && plugin instanceof dev.cim.paper.CimPlugin cim) {
            Material host = Material.matchMaterial(cim.commandItems().getOrDefault(moddedId, "minecraft:air"));
            if (host != null && !host.isAir()) {
                return allocatedCarrier(moddedId, itemCarrierHost(host));
            }
        }
        F2vPack.VisualItem row = moddedId == null ? null : carrierRows.get(moddedId);
        if (row == null && moddedId != null && allocatedItems.contains(moddedId)) {
            return allocatedCarrier(moddedId, Material.PAPER);
        }
        Material host = row == null ? null : Material.matchMaterial(row.hostItem());
        if (host == null) {
            return new ItemStack(Material.AIR);
        }
        host = itemCarrierHost(host);
        ItemStack stack = new ItemStack(host);
        org.bukkit.inventory.meta.ItemMeta meta = stack.getItemMeta();
        org.bukkit.inventory.meta.components.CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
        cmd.setFloats(List.of(row.cmd()));
        meta.setCustomModelDataComponent(cmd);
        stack.setItemMeta(meta);
        return stack;
    }

    /**
     * A stack of an allocated mod item: a vanilla host, named by item_model (its own items/ definition in
     * the pack) and by the leaf name of its id. The id reads back through {@link #itemId}.
     */
    private ItemStack allocatedCarrier(String moddedId, Material host) {
        ItemStack stack = new ItemStack(host);
        org.bukkit.inventory.meta.ItemMeta meta = stack.getItemMeta();
        org.bukkit.NamespacedKey model = org.bukkit.NamespacedKey.fromString(F2vPack.allocatedItemModel(moddedId));
        if (model != null) {
            meta.setItemModel(model);
        }
        meta.itemName(net.kyori.adventure.text.Component.text(itemText.name(moddedId)));
        var lore = itemText.lore(moddedId);
        if (!lore.isEmpty()) {
            meta.lore(lore.stream().<net.kyori.adventure.text.Component>map(line ->
                    net.kyori.adventure.text.Component.text(line).decoration(
                            net.kyori.adventure.text.format.TextDecoration.ITALIC, false)).toList());
        }
        stack.setItemMeta(meta);
        return stack;
    }

    /** The screen for a menu: its own capture first, then a scan of its class. */
    private ScreenPack.Scene sceneFor(String menuId, String menuClass) {
        return sceneOf(scenes, menuId, menuClass);
    }

    private GuiCaptures.Capture captureOf(ScreenPack.Scene scene) {
        GuiCaptures.Capture own = captures.get(scene.className());
        if (own != null || scene.menu() == null) {
            return own;
        }
        return captures.values().stream().filter(c -> scene.menu().equals(c.menuClass())).findFirst().orElse(null);
    }

    public void open(Player player, ScreenPack.Scene scene) {
        open(player, scene, captureOf(scene));
    }

    /** Opens a scene with the slots it draws: its capture's, or the live menu's own for a scanned scene. */
    private void open(Player player, ScreenPack.Scene scene, GuiCaptures.Capture capture) {
        log.info("[cim-screen] " + player.getName() + " opened " + scene.shortName());
        Session session = new Session(scene, capture,
                new Pointer(POINTER_X, POINTER_Y, player.getYaw(), player.getPitch()));
        session.opener = pendingOpeners.remove(player.getUniqueId());
        open.put(player.getUniqueId(), session);
        if (camera != null && !harnessFrame) {
            // Not during the click that opened it: a mount from inside that event is lost.
            org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
                if (open.containsKey(player.getUniqueId())) {
                    camera.engage(player, "screen", () -> close(player));
                }
            });
        }
    }

    /**
     * Honest pointer arrival (agent-78 F1/F2): syncs the player's rotation to the look
     * that lands the pointer on ({@code tx}, {@code ty}), then integrates that same look
     * synchronously, so the next draw tick sees a zero delta instead of reversing the aim.
     * Replaces teleporting the pointer with {@code moveTo} at the harness aim/press/move
     * sites and in {@code VirtualKeyboard.aim}.
     *
     * @return 0 on an exact landing, the residual Manhattan distance in px after up to two
     *         fix-ups, or -1 when the target is outside pointer space (nothing moved;
     *         callers must not click)
     */
    static int aimPointerAt(Pointer pointer, Player player, int tx, int ty) {
        if (!pointer.reachable(tx, ty)) {
            return -1;
        }
        for (int fixup = 0; fixup < 3; fixup++) {
            float[] angles = pointer.anglesTo(tx, ty);
            Location at = player.getLocation();
            at.setYaw(angles[0]);
            at.setPitch(angles[1]);
            if (!player.teleport(at)) {
                return Math.abs(pointer.x() - tx) + Math.abs(pointer.y() - ty);
            }
            pointer.look(angles[0], angles[1]);
            if (pointer.x() == tx && pointer.y() == ty) {
                return 0;
            }
        }
        return Math.abs(pointer.x() - tx) + Math.abs(pointer.y() - ty);
    }

    /**
     * Test harness: turns the player's look so the pointer lands on a target, the
     * way moving the mouse does. {@code s<n>} is a slot, {@code w<n>} a widget,
     * {@code x,y} a point in the screen. Returns what it aimed at.
     */
    public String aim(Player player, String target) {
        Session s = open.get(player.getUniqueId());
        if (s == null) {
            return "no screen open";
        }
        int x;
        int y;
        if (target.startsWith("s")) {
            GuiCaptures.Slot slot = s.capture.slots().get(Integer.parseInt(target.substring(1)));
            x = slot.x() + 8;
            y = slot.y() + 8;
        } else if (target.startsWith("w")) {
            ScreenPack.Widget w = s.scene.widgets().get(Integer.parseInt(target.substring(1)));
            x = w.x() + w.w() / 2;
            y = w.y() + w.h() / 2;
        } else {
            String[] p = target.split(",");
            x = Integer.parseInt(p[0]);
            y = Integer.parseInt(p[1]);
        }
        int tx = x + s.originX;
        int ty = y + s.originY;
        int residual = aimPointerAt(s.pointer, player, tx, ty);
        if (residual < 0) {
            return "aim unreachable " + target + " at " + x + "," + y + " half="
                    + s.pointer.halfW() + "x" + s.pointer.halfH();
        }
        if (residual > 0) {
            return "aim missed " + target + " at " + x + "," + y + " residual=" + residual
                    + " widgets=" + s.scene.widgets().size();
        }
        return "aimed " + target + " at " + x + "," + y + " widgets=" + s.scene.widgets().size() + " residual=0";
    }

    /** Harness: presses widget {@code i} the way a click on it does. */
    public String press(Player player, int i) {
        Session s = open.get(player.getUniqueId());
        if (s == null) {
            return "no widget " + i;
        }
        // The real client's press number, not a list position: a press that left the screen
        // recorded no widget, so the list is shorter (measured: AE2's terminals and pattern
        // terminal showed the next press's state).
        ScreenPack.Widget w = null;
        for (ScreenPack.Widget each : s.scene.widgets()) {
            if (each.label() != null && (each.label().equals("press " + i) || each.label().startsWith("press " + i + " sent="))) {
                w = each;
                break;
            }
        }
        if (w == null) {
            return "no widget " + i;
        }
        int tx = s.originX + w.x() + w.w() / 2;
        int ty = s.originY + w.y() + w.h() / 2;
        int residual = aimPointerAt(s.pointer, player, tx, ty);
        if (residual != 0) {
            return "aim missed press " + i + ": " + (residual < 0
                    ? "unreachable at " + tx + "," + ty + " half=" + s.pointer.halfW() + "x" + s.pointer.halfH()
                    : "residual=" + residual + " at " + tx + "," + ty);
        }
        click(player, "left");
        return "pressed " + w.label();
    }

    /** Harness: the slot move the real client made, done the way two clicks do it. */
    public String move(Player player) {
        Session s = open.get(player.getUniqueId());
        int[] m = s == null || s.scene.captured() == null ? null : s.scene.captured().move();
        if (m == null) {
            return "no move";
        }
        // The real client counted the slots on its screen, which the capture's own list is;
        // the manifest's list is the server's, hidden slots included (Mekanism's QIO window).
        List<GuiCaptures.Slot> shown = s.scene.captured().slots().isEmpty()
                ? s.capture.slots() : s.scene.captured().slots();
        for (int slot : m) {
            if (slot < 0 || slot >= shown.size()) {
                return "no slot " + slot;
            }
            GuiCaptures.Slot at = shown.get(slot);
            int tx = s.originX + at.x() + 8;
            int ty = s.originY + at.y() + 8;
            int residual = aimPointerAt(s.pointer, player, tx, ty);
            if (residual != 0) {
                return "aim missed move slot " + slot + ": " + (residual < 0
                        ? "unreachable at " + tx + "," + ty + " half=" + s.pointer.halfW() + "x" + s.pointer.halfH()
                        : "residual=" + residual + " at " + tx + "," + ty);
            }
            click(player, "left");
        }
        // The screen as the move left it (a recording of its look; the items stay live).
        List<ScreenPack.Piece> moved = s.scene.captured().states().get(ScreenPack.MOVE_STATE);
        if (moved != null) {
            s.pieces = moved;
            s.stateIndex = ScreenPack.MOVE_STATE;
        }
        return "moved " + m[0] + " to " + m[1];
    }

    /**
     * The gallery's ours leg through the mod's own code: the opener the walk proved (a held
     * item, a block) is used for real in the layer, and the screen is drawn from the menu it
     * opened. False when the layer is absent, the opener is of another kind, or the mod's code
     * opened a different menu; the caller then shows the recorded screen.
     */
    public boolean openMenuLive(Player player, String menuId, String menuClass, String heldId, String opener) {
        LiveBridge bridge = live();
        if (bridge == null || opener == null) {
            return false;
        }
        refreshCaptures();
        close(player);
        LiveBridge.State state;
        boolean sneak = opener.startsWith("sneak+");
        if (sneak) {
            opener = opener.substring("sneak+".length());
        }
        if (opener.startsWith("item:")) {
            ItemStack hand = player.getInventory().getItemInMainHand();
            if ((hand == null || hand.getType().isAir()) && heldId != null) {
                player.getInventory().setItemInMainHand(bridge.stackOf(heldId, 1));
            }
            state = bridge.openHeld(player, sneak);
        } else if (opener.startsWith("block:")) {
            state = bridge.openBlock(player, player.getLocation().getBlock().getRelative(2, 0, 0),
                    opener.substring("block:".length()), true);
        } else if (opener.startsWith("place+item:") || opener.startsWith("use+item:")
                || opener.startsWith("settle+use+item:") || opener.startsWith("entity:")) {
            state = bridge.openUse(player, player.getLocation().getBlock().getRelative(2, 0, 0), opener);
        } else {
            return false;
        }
        if (state.error() != null || !state.open() || !menuId.equals(state.menuType())) {
            log.info("[cim-screen] live harness open of " + menuId + " by " + opener + " -> "
                    + (state.error() != null ? state.error() : state.menuType()) + "; recorded screen instead");
            if (state.error() == null) {
                bridge.keepBlockEntity(player, bridge.close(player));
            }
            return false;
        }
        ScreenPack.Scene scene = sceneFor(menuId, menuClass);
        if (scene == null) {
            bridge.keepBlockEntity(player, bridge.close(player));
            return false;
        }
        harnessFrame = true;
        open(player, scene);
        harnessFrame = false;
        Session s = open.get(player.getUniqueId());
        s.pointerShown = false;
        s.live = true;
        applyLive(player, s, state);
        log.info("[cim-screen] live harness opened " + menuId + " by " + opener + " (" + state.slots().size() + " slots)"
                + pairing(s));
        return true;
    }

    /** One slot of an inspected screen: the menu index, the modded (or vanilla) id and the count. */
    public record InspectSlot(int index, String item, int count) {
    }

    /**
     * The open screen of a player for {@code /cim inspect screen}: the menu that is OPEN (registry id and
     * class of the server's menu), not the client widget. {@code screen} is the scene class simple name,
     * lowercased, the same spelling the client side reports for its Screen.
     */
    public record InspectScreen(boolean open, String menuType, String menuClass, String screen, String title,
                                List<InspectSlot> slots) {
        static final InspectScreen CLOSED = new InspectScreen(false, null, null, "playing", null, List.of());
    }

    private static final java.util.regex.Pattern INSPECT_ID =
            java.util.regex.Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"");
    private static final java.util.regex.Pattern INSPECT_COUNT =
            java.util.regex.Pattern.compile("\"count\"\\s*:\\s*(\\d+)");

    /** The player's open screen, or {@link InspectScreen#CLOSED}. Slots come from the layer's menu when it runs the screen. */
    public InspectScreen inspectScreen(Player player, java.util.function.Function<ItemStack, String> moddedId) {
        Session s = open.get(player.getUniqueId());
        if (s == null) {
            return InspectScreen.CLOSED;
        }
        List<InspectSlot> slots = new ArrayList<>();
        if (s.live && s.liveSlots != null && !s.liveSlots.isEmpty()) {
            for (LiveBridge.Slot slot : s.liveSlots) {
                String json = slot.stack();
                if (json == null || json.equals("-")) {
                    continue;
                }
                java.util.regex.Matcher id = INSPECT_ID.matcher(json);
                if (!id.find()) {
                    continue;
                }
                java.util.regex.Matcher count = INSPECT_COUNT.matcher(json);
                slots.add(new InspectSlot(slot.menuIndex(), id.group(1),
                        count.find() ? Integer.parseInt(count.group(1)) : 1));
            }
        } else {
            for (int k = 0; k < s.held.length && k < s.capture.slots().size(); k++) {
                ItemStack stack = s.held[k];
                if (stack == null || stack.getType().isAir()) {
                    continue;
                }
                String item = moddedId.apply(stack);
                if (item == null) {
                    item = stack.getType().getKey().toString();
                }
                slots.add(new InspectSlot(s.capture.slots().get(k).index(), item, stack.getAmount()));
            }
        }
        String menuType = s.menuType != null ? s.menuType : (s.capture != null ? s.capture.menuId() : null);
        String menuClass = s.liveMenuClass != null ? s.liveMenuClass
                : s.capture != null && s.capture.menuClass() != null ? s.capture.menuClass() : s.scene.menu();
        String title = s.capture != null ? s.capture.title() : null;
        return new InspectScreen(true, menuType, menuClass,
                s.scene.shortName().toLowerCase(java.util.Locale.ROOT), title, slots);
    }

    /** Opens the screen of one menu; the gallery's ours leg uses this. */
    public boolean openMenu(Player player, String menuId, String menuClass) {
        refreshCaptures();
        // A menu with no scene must show nothing, not the previous page's screen.
        close(player);
        ScreenPack.Scene scene = sceneFor(menuId, menuClass);
        if (scene != null) {
            // A gallery frame is compared with a real screen, which keeps the hotbar.
            harnessFrame = true;
            open(player, scene);
            harnessFrame = false;
            // The real screen has no pointer in the frame either.
            open.get(player.getUniqueId()).pointerShown = false;
        }
        return scene != null;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        CommandSender target = sender instanceof ProxiedCommandSender proxy ? proxy.getCallee() : sender;
        ScreenPack.Scene scene = args.length >= 1 ? scenes.stream()
                .filter(s -> s.shortName().equalsIgnoreCase(args[0])).findFirst().orElse(null) : null;
        if (!(target instanceof Player player) || scene == null) {
            sender.sendMessage("Usage: /modscreen <" + String.join("|",
                    scenes.stream().map(ScreenPack.Scene::shortName).limit(12).toList()) + "...>");
            return true;
        }
        open(player, scene);
        open.get(player.getUniqueId()).pointerShown = !(args.length > 1);
        return true;
    }

    private String itemId(ItemStack stack) {
        if (stack.hasItemMeta()) {
            org.bukkit.inventory.meta.ItemMeta meta = stack.getItemMeta();
            // an allocated item names itself through item_model (stable across pack rebuilds)
            String allocated = meta.hasItemModel() ? F2vPack.moddedIdOfItemModel(meta.getItemModel().toString()) : null;
            if (allocated != null) {
                return allocated;
            }
            if (meta.hasCustomModelDataComponent()) {
                List<Float> floats = meta.getCustomModelDataComponent().getFloats();
                String modded = floats.isEmpty() ? null : itemCarriers.get(floats.get(0));
                if (modded != null) {
                    return modded;
                }
            }
        }
        return stack.getType().getKey().toString();
    }

    private void drawItem(HudFrame frame, int x, int y, ItemStack stack) {
        if (stack == null || stack.getType().isAir() || glyphs == null) {
            return;
        }
        String id = itemId(stack);
        String glyph = glyphs.glyph(id);
        if (glyph != null) {
            frame.free(x, y, glyph, glyphs.advance(id));
        }
        if (stack.getAmount() > 1) {
            String n = String.valueOf(stack.getAmount());
            frame.freeShadowed(x + 17 - HudText.width(n), y + 9, n);
        }
    }

    /** An item under a state's wash: icon and count through the wash, as the real screen draws them. */
    private void drawItemWashed(HudFrame frame, int x, int y, ItemStack stack, int wash) {
        if (stack == null || stack.getType().isAir() || glyphs == null) {
            return;
        }
        String id = itemId(stack);
        String glyph = glyphs.glyph(id);
        if (glyph != null) {
            frame.freeWashed(x, y, glyph, glyphs.advance(id), wash);
        }
        if (stack.getAmount() > 1) {
            String n = String.valueOf(stack.getAmount());
            frame.freeShadowedWashed(x + 17 - HudText.width(n), y + 9, n, wash);
        }
    }

    /** Player slots run main inventory then hotbar, as vanilla menus add them. */
    private static int playerIndex(int nth) {
        return nth < 27 ? nth + 9 : nth - 27;
    }

    /** The real inventory index when the capture has it: mods add player slots in any order. */
    private static int playerSlot(Session s, int index) {
        int recorded = s.capture.slots().get(index).index();
        return recorded >= 0 ? recorded : playerIndex(nthPlayer(s, index));
    }

    private ItemStack slotItem(Player player, Session s, int index) {
        if (s.live && s.liveHeld != null && index < s.liveHeld.length) {
            if (s.liveHeld[index]) {
                return s.held[index];
            }
            if (s.desynced.contains(index)) {
                return null;
            }
            GuiCaptures.Slot c = s.capture.slots().get(index);
            if (c.player() && clientEmptied.getOrDefault(player.getUniqueId(), java.util.Set.of())
                    .contains(playerSlot(s, index))) {
                return null;
            }
        }
        return s.capture.slots().get(index).player()
                ? player.getInventory().getItem(playerSlot(s, index)) : s.held[index];
    }

    private static int nthPlayer(Session s, int index) {
        int n = 0;
        for (int i = 0; i < index; i++) {
            n += s.capture.slots().get(i).player() ? 1 : 0;
        }
        return n;
    }

    @Override
    public void draw(Player player, HudFrame frame) {
        Session s = open.get(player.getUniqueId());
        if (s == null) {
            return;
        }
        s.pointer.look(player.getYaw(), player.getPitch());
        if (Boolean.getBoolean("cim.hud.pointerTrace")) {
            log.info("[cim-pointer] yaw=" + player.getYaw() + " pitch=" + player.getPitch()
                    + " px=" + s.pointer.x() + " py=" + s.pointer.y());
        }
        frame.free(-HudPack.BACKDROP_W / 2, -HudPack.BACKDROP_H / 2, String.valueOf(HudPack.BACKDROP),
                HudPack.BACKDROP_W + 1);
        boolean panel = false;
        for (ScreenPack.Piece piece : s.pieces != null ? s.pieces : s.scene.pieces()) {
            int[] at = s.panelAt();
            if (piece.floating() && at == null) {
                continue;
            }
            panel |= piece.floating();
            int x = s.originX + piece.x() + (piece.floating() ? at[0] : 0);
            int y = s.originY + piece.y() + (piece.floating() ? at[1] : 0);
            frame.free(x, y, String.valueOf(piece.glyph()), piece.w() + 1);
        }
        if (s.capture != null) {
            if (s.capture.title() != null) {
                // A centring screen uses Create's convention: on (width - 8) / 2, near the top.
                int w = HudText.width(s.capture.title());
                boolean centered = s.scene.titleCentered();
                frame.freeLabel(s.originX + (centered ? (s.scene.width() - 8) / 2 - w / 2 : TITLE_X),
                        s.originY + (centered ? TITLE_Y - 2 : TITLE_Y), s.capture.title());
            }
            int[] at = s.scene.captured() != null ? null : s.panelAt();
            if (at != null) {
                frame.freeLabel(s.originX + at[0] + TITLE_X, s.originY + at[1] + TITLE_Y, "Inventory");
            }
            // The gallery's real mouse is parked off the menu, so nothing is hovered there.
            int hover = s.pointerShown ? s.hover() : -1;
            int[] shift = s.slotShift();
            for (int i = 0; i < s.capture.slots().size(); i++) {
                GuiCaptures.Slot slot = s.capture.slots().get(i);
                int[] moved = s.slotAt(slot);
                int x = s.originX + moved[0] + shift[0];
                int y = s.originY + moved[1] + shift[1];
                // A slot the real screen never draws shows nothing here either.
                boolean drawn = s.scene.captured() == null || !s.scene.captured().hidden().contains(slot.menuIndex());
                if (slot.x() > -1000 && drawn) {
                    if (slot.player() && !panel && s.scene.captured() == null) {
                        frame.free(x - 1, y - 1, String.valueOf(HudPack.SLOT), 19);
                    }
                    ItemStack item = slotItem(player, s, i);
                    if (item != null && !item.getType().isAir() && s.scene.captured() != null) {
                        // The slot's own background when it holds something (no placeholder icon).
                        List<ScreenPack.Piece> fill = s.scene.captured().fill(s.stateIndex, slot.menuIndex());
                        if (fill == null && s.stateIndex >= 0) {
                            fill = s.scene.captured().fill(-1, slot.menuIndex());
                        }
                        if (fill != null) {
                            for (ScreenPack.Piece piece : fill) {
                                frame.free(s.originX + piece.x(), s.originY + piece.y(), String.valueOf(piece.glyph()),
                                        piece.w() + 1);
                            }
                        }
                    }
                    int wash = s.scene.captured() == null || s.stateIndex < 0 ? -1
                            : s.scene.captured().wash(s.stateIndex);
                    if (wash >= 0) {
                        drawItemWashed(frame, x, y, item, wash);
                    } else {
                        drawItem(frame, x, y, item);
                    }
                    if (i == hover) {
                        frame.free(x, y, String.valueOf(HudPack.SLOT_HOVER), 17);
                    }
                }
            }
        }
        // 3D element icons (GuiGameElement): the item's flat icon at the recorded place. A dynamic
        // subject is the opener's block or item.
        for (ScreenPack.Icon icon : s.scene.icons()) {
            String id = icon.item() != null ? icon.item() : s.openerItem();
            int bucket = ItemGlyphs.bucket(icon.scale());
            String glyph = id == null || glyphs == null ? null : glyphs.glyph(id, bucket);
            if (glyph != null) {
                frame.free(s.originX + icon.x(), s.originY + icon.y(), glyph, glyphs.advance(id, bucket));
            }
        }
        // What a press state (a window) draws over the slots goes over their items, as it does
        // on the real screen.
        if (s.stateIndex >= 0 && s.scene.captured() != null) {
            for (ScreenPack.Piece piece : s.scene.captured().covers().getOrDefault(s.stateIndex, List.of())) {
                frame.free(s.originX + piece.x(), s.originY + piece.y(), String.valueOf(piece.glyph()), piece.w() + 1);
            }
        }
        if (s.pointerShown) {
            // The carried stack is part of the cursor: where vanilla draws it, at the mouse.
            drawItem(frame, s.pointer.x() - 8, s.pointer.y() - 8, s.cursor);
            frame.free(s.pointer.x(), s.pointer.y(), String.valueOf(HudPack.CURSOR), 9);
        }
    }

    private void click(Player player, String button) {
        Session s = open.get(player.getUniqueId());
        if (s == null) {
            return;
        }
        // Integrate the latest look first: a click landing before the next draw tick must
        // test the pointer the player is actually over, not last tick's (agent-78 F7).
        s.pointer.look(player.getYaw(), player.getPitch());
        int px = s.pointer.x() - s.originX;
        int py = s.pointer.y() - s.originY;
        for (int wi = 0; wi < s.scene.widgets().size(); wi++) {
            ScreenPack.Widget w = s.scene.widgets().get(wi);
            boolean[] liveState = s.liveWidgets.get(wi);
            if (liveState != null && (!liveState[0] || !liveState[1])) {
                // The real screen ignores a click on an inactive or hidden button, so does this one.
                continue;
            }
            if (px >= w.x() && px < w.x() + w.w() && py >= w.y() && py < w.y() + w.h()) {
                // A recording of the screen the real mod showed after this press. The press
                // itself only reaches the mod once the layer hosts players.
                if (s.scene.captured() != null && s.scene.captured().states().containsKey(wi)) {
                    s.pieces = s.scene.captured().states().get(wi);
                    s.stateIndex = wi;
                }
                int vanillaAt = w.label() == null ? -1 : w.label().indexOf(" sent=vanilla:");
                if (s.live && live != null && vanillaAt >= 0) {
                    // A vanilla menu packet (a menu button id, a merchant offer): what the real
                    // client's press of this control sends, through the server's own handler.
                    String[] kind = w.label().substring(vanillaAt + " sent=vanilla:".length()).split("#", 2);
                    LiveBridge.State state = live.vanilla(player, kind[0], Integer.parseInt(kind[1].trim()));
                    if (state.error() != null) {
                        log.warning("[cim-screen] live vanilla press failed: " + state.error());
                    } else {
                        applyLive(player, s, state);
                        log.info("[cim-screen] live " + player.getName() + " pressed '" + w.label() + "': " + state.pressed());
                    }
                } else if (s.live && live != null) {
                    LiveButtons.Button b = buttonFor(s.liveMenuClass, wi, w.label());
                    int recAt = w.label() == null ? -1 : w.label().indexOf("|rec:");
                    if (b == null && recAt >= 0) {
                        // No scanned button sends it, but the real press's message is plain values:
                        // the same record payload, to the mod's own handler.
                        String cls = w.label().substring(w.label().indexOf(" sent=") + " sent=".length(), recAt);
                        int hash = cls.indexOf('#');
                        if (hash >= 0) {
                            cls = cls.substring(0, hash);
                        }
                        LiveBridge.State state = live.payload(player, cls, w.label().substring(recAt + "|rec:".length()));
                        if (state.error() != null) {
                            log.warning("[cim-screen] live payload failed: " + state.error());
                        } else {
                            applyLive(player, s, state);
                            log.info("[cim-screen] live " + player.getName() + " pressed '" + w.label() + "': "
                                    + state.pressed());
                        }
                    }
                    if (b != null) {
                        LiveBridge.State state = live.press(player, b);
                        if (state.error() != null) {
                            log.warning("[cim-screen] live button failed: " + state.error());
                        } else {
                            applyLive(player, s, state);
                            log.info("[cim-screen] live " + player.getName() + " pressed '" + w.label() + "': "
                                    + state.pressed());
                        }
                    }
                }
                org.bukkit.Bukkit.getPluginManager().callEvent(new ScreenWidgetEvent(player, s.scene.className(), w.label()));
                log.info("[cim-screen] " + player.getName() + " " + button + " widget '" + w.label()
                        + "' in " + s.scene.shortName());
                return;
            }
        }
        int index = s.hover();
        log.info("[cim-screen] " + player.getName() + " " + button + " click slot=" + index + " at "
                + (s.pointer.x() - s.originX) + "," + (s.pointer.y() - s.originY) + " in " + s.scene.shortName());
        if (index < 0) {
            return;
        }
        LiveBridge.Slot target = s.live && live != null ? liveSlotFor(s, index) : null;
        if (target == null && s.live && live != null && s.capture.slots().get(index).menuIndex() >= 0) {
            // A slot the client has and the server's menu does not (a block-placed backpack's
            // storage on a server that gave it none): the click reaches nothing on the server.
            s.desynced.add(index);
            if (s.capture.slots().get(index).player()) {
                // The client's own inventory slot stays empty until the server sends it again,
                // which a menu without that slot never does (also after the page is reopened).
                clientEmptied.computeIfAbsent(player.getUniqueId(), k -> new java.util.HashSet<>())
                        .add(playerSlot(s, index));
            }
            return;
        }
        if (target != null) {
            LiveBridge.State state = live.click(player, target.menuIndex(),
                    button.equals("right") ? 1 : 0, "PICKUP");
            if (state.error() != null) {
                log.warning("[cim-screen] live click failed: " + state.error());
                return;
            }
            applyLive(player, s, state);
            return;
        }
        if (s.live && live != null) {
            // A live menu is the layer's: its cursor and inventory are the layer's, and every reply
            // overwrites Paper's copy with them. A swap made here on Paper would leave the layer's
            // copy of the stack in place, so the next reply restores it beside the cursor's (a duplicate).
            log.info("[cim-screen] " + player.getName() + " " + button + " click slot=" + index
                    + " has no layer slot: no change (the layer owns the live menu)");
            return;
        }
        // Left swaps whole stacks, as a vanilla slot does. Nothing here is the mod's menu.
        ItemStack carried = s.cursor;
        if (s.capture.slots().get(index).player()) {
            int slot = playerSlot(s, index);
            ItemStack there = player.getInventory().getItem(slot);
            s.cursor = there == null || there.getType().isAir() ? null : there;
            player.getInventory().setItem(slot, carried);
        } else {
            s.cursor = s.held[index];
            s.held[index] = carried;
        }
    }

    /**
     * End-to-end check of live menus on Paper (integration): the item is put in the player's
     * hand and 5 diamonds in the inventory, the held item's own use() runs through the bridge,
     * two clicks move the diamonds onto the menu's first own slot, and the close's inventory is
     * applied to the Paper player. Every step is logged with what Paper ends up holding.
     */
    public List<String> liveSelfTest(Player player, String itemId) {
        List<String> out = new ArrayList<>();
        LiveBridge bridge = live();
        if (bridge == null) {
            out.add("no layer: live menus unavailable");
            return out;
        }
        player.getInventory().clear();
        ItemStack held = bridge.stackOf(itemId, 1);
        player.getInventory().setItem(player.getInventory().getHeldItemSlot(), held);
        player.getInventory().setItem(9, new ItemStack(org.bukkit.Material.DIAMOND, 5));
        LiveBridge.State state = bridge.openHeld(player);
        out.add("open " + itemId + " held " + paperName(held) + " -> " + (state.error() != null ? state.error()
                : state.open() ? state.menuType() + " slots=" + state.slots().size() : "no menu"));
        if (!state.open()) {
            return out;
        }
        int from = -1;
        int to = -1;
        for (LiveBridge.Slot slot : state.slots()) {
            if (slot.player() && slot.containerSlot() == 9 && from < 0) {
                from = slot.menuIndex();
            }
            if (!slot.player() && to < 0) {
                to = slot.menuIndex();
            }
        }
        if (from >= 0 && to >= 0) {
            bridge.click(player, from, 0, "PICKUP");
            state = bridge.click(player, to, 0, "PICKUP");
            String own = state.slots().stream().filter(sl -> !sl.player()).findFirst()
                    .map(sl -> paperName(bridge.toPaper(sl.stack()))).orElse("none");
            out.add("move: first own slot " + own + ", carried " + paperName(bridge.toPaper(state.carried())));
        }
        String pressLabel = System.getenv("CIM_LIVETEST_BUTTON");
        if (pressLabel != null && !pressLabel.isBlank()) {
            LiveButtons.Button b = buttonFor(state.menuClass(), -1, pressLabel.trim());
            if (b == null) {
                out.add("button '" + pressLabel + "': no scanned button of " + state.menuClass());
            } else {
                LiveBridge.State pressed = bridge.press(player, b);
                out.add("button '" + pressLabel + "': " + (pressed.error() != null ? pressed.error() : pressed.pressed()));
            }
        }
        state = bridge.close(player);
        bridge.applyInventory(player, state);
        StringBuilder inv = new StringBuilder();
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length; i++) {
            if (contents[i] != null && !contents[i].getType().isAir()) {
                inv.append(i).append('=').append(paperName(contents[i])).append(' ');
            }
        }
        ItemStack after = player.getInventory().getItem(player.getInventory().getHeldItemSlot());
        String data = after == null || !after.hasItemMeta() ? null : after.getItemMeta().getPersistentDataContainer()
                .get(new org.bukkit.NamespacedKey(plugin, "live_stack"), org.bukkit.persistence.PersistentDataType.STRING);
        out.add("held data: " + (data == null ? "none" : data));
        out.add("close: paper inventory " + inv.toString().trim()
                + (state.dropped().isEmpty() ? "" : ", dropped " + state.dropped().size()));
        return out;
    }

    /**
     * Block menus on Paper end to end: the mod block's own use opens its menu on a block
     * entity, 5 diamonds go into its first own slot, the close stores the block entity's data
     * in the Paper chunk, and a second opening must show the diamonds still there.
     */
    public List<String> liveBlockTest(Player player, String blockId) {
        List<String> out = new ArrayList<>();
        LiveBridge bridge = live();
        if (bridge == null) {
            out.add("no layer: live menus unavailable");
            return out;
        }
        org.bukkit.block.Block block = player.getLocation().getBlock().getRelative(2, 0, 0);
        player.getInventory().clear();
        player.getInventory().setItem(9, new ItemStack(org.bukkit.Material.DIAMOND, 5));
        LiveBridge.State state = bridge.openBlock(player, block, blockId);
        out.add("block open " + blockId + " -> " + (state.error() != null ? state.error()
                : state.open() ? state.menuType() + " slots=" + state.slots().size() : "no menu"));
        if (!state.open()) {
            bridge.keepBlockEntity(player, bridge.close(player));
            return out;
        }
        int from = -1;
        int to = -1;
        for (LiveBridge.Slot slot : state.slots()) {
            if (slot.player() && slot.containerSlot() == 9 && from < 0) {
                from = slot.menuIndex();
            }
            if (!slot.player() && to < 0) {
                to = slot.menuIndex();
            }
        }
        if (from >= 0 && to >= 0) {
            bridge.click(player, from, 0, "PICKUP");
            state = bridge.click(player, to, 0, "PICKUP");
            out.add("block move: first own slot " + firstOwn(bridge, state) + ", carried "
                    + paperName(bridge.toPaper(state.carried())));
        }
        state = bridge.close(player);
        bridge.applyInventory(player, state);
        bridge.keepBlockEntity(player, state);
        out.add("block close: kept " + (state.blockEntity() == null ? "nothing" : state.blockEntity().length() + " chars"));
        LiveBridge.State again = bridge.openBlock(player, block, blockId);
        out.add("block reopen: first own slot " + firstOwn(bridge, again));
        bridge.keepBlockEntity(player, bridge.close(player));
        return out;
    }

    /**
     * Integration: a mod item set down in Paper's world by its own code (a sneaking click on
     * the block below), then opened as the block it became, with the data it was placed with.
     */
    public List<String> livePlaceTest(Player player, String itemId) {
        List<String> out = new ArrayList<>();
        LiveBridge bridge = live();
        if (bridge == null) {
            out.add("no layer: live menus unavailable");
            return out;
        }
        org.bukkit.block.Block ground = player.getLocation().getBlock().getRelative(3, -1, 0);
        ground.setType(Material.STONE, false);
        ground.getRelative(org.bukkit.block.BlockFace.UP).setType(Material.AIR, false);
        player.getInventory().clear();
        player.getInventory().setItemInMainHand(bridge.stackOf(itemId, 1));
        LiveBridge.UseOn result = bridge.useOn(player, ground, org.bukkit.block.BlockFace.UP, null, true, null, this::carried);
        out.add("place " + itemId + " -> " + (result.state().error() != null ? result.state().error()
                : result.placedId() == null ? "nothing placed" : "placed " + result.placedId() + " with "
                + (result.placedBlockEntity() == null ? "no" : "its") + " block entity data"));
        if (result.placedId() == null) {
            return out;
        }
        org.bukkit.block.Block at = ground.getWorld().getBlockAt(result.x(), result.y(), result.z());
        bridge.applyInventory(player, result.state());
        bridge.keepPlaced(at, result.placedId(), result.placedBlockEntity());
        out.add("place held after: " + paperName(player.getInventory().getItemInMainHand()));
        player.getInventory().setItem(9, new ItemStack(org.bukkit.Material.DIAMOND, 5));
        LiveBridge.State state = bridge.openBlock(player, at, result.placedId());
        long own = state.slots().stream().filter(sl -> !sl.player()).count();
        out.add("placed block open -> " + (state.error() != null ? state.error()
                : state.open() ? state.menuType() + " own=" + own : "no menu"));
        // The diamonds go into the backpack's storage: they must survive the break.
        int from = -1;
        int to = -1;
        for (LiveBridge.Slot slot : state.slots()) {
            if (slot.player() && slot.containerSlot() == 9 && from < 0) {
                from = slot.menuIndex();
            }
            if (!slot.player() && to < 0) {
                to = slot.menuIndex();
            }
        }
        if (from >= 0 && to >= 0) {
            bridge.click(player, from, 0, "PICKUP");
            state = bridge.click(player, to, 0, "PICKUP");
            out.add("placed block move: first own slot " + firstOwn(bridge, state));
        }
        state = bridge.close(player);
        bridge.applyInventory(player, state);
        bridge.keepBlockEntity(player, state);
        // Broken by hand, by the block's own code: it drops the backpack, with its contents.
        player.getInventory().setItemInMainHand(null);
        LiveBridge.Broken broken = bridge.breakBlock(player, at, result.placedId(), this::carried);
        applyNeighbourStates(bridge, broken, at.getWorld());
        out.add("placed block broken -> " + (broken.state().error() != null ? broken.state().error()
                : "removed=" + broken.removed() + " drops " + broken.spilled().stream()
                .map(st -> bridge.toLayer(st).replaceAll(".*\"id\":\"([^\"]+)\".*", "$1") + " x" + st.getAmount()).toList()));
        if (!broken.spilled().isEmpty()) {
            // The dropped backpack, opened from the hand: its storage still holds the diamonds.
            player.getInventory().setItemInMainHand(broken.spilled().get(0));
            LiveBridge.State held = bridge.openHeld(player);
            out.add("dropped item open -> " + (held.error() != null ? held.error()
                    : held.open() ? held.menuType() + " first own slot " + firstOwn(bridge, held) : "no menu"));
            bridge.applyInventory(player, bridge.close(player));
        }
        return out;
    }

    /** Survival smoke ground: a stone block 5 west and 5 north of the spawn, the carrier stands above it. */
    private static Block survivalGround() {
        return org.bukkit.Bukkit.getWorlds().get(0).getSpawnLocation().getBlock().getRelative(-5, -1, -5);
    }

    /**
     * Survival smoke (CIM_SURVIVAL_ITEM, first boot): a carrier item clicked onto a stone block
     * through {@link #placeOrUse}, the call onUse makes for a mod item on a block. The smoke calls it
     * directly, not through a PlayerInteractEvent, so onUse's own item-id gate is not exercised.
     * Then a redstone block beside it. Lines are asserted by survival.yml.
     */
    public List<String> survivalPlace(Player player, String itemId) {
        List<String> out = new ArrayList<>();
        LiveBridge bridge = live();
        if (bridge == null) {
            out.add("no layer: survival unavailable");
            return out;
        }
        Block ground = survivalGround();
        ground.setType(Material.STONE, false);
        Block at = ground.getRelative(org.bukkit.block.BlockFace.UP);
        at.setType(Material.AIR, false);
        player.teleport(at.getLocation().add(2.5, 0, 0.5));
        player.getInventory().clear();
        player.getInventory().setItemInMainHand(bridge.stackOf(itemId, 1));
        boolean did = placeOrUse(player, bridge, ground, org.bukkit.block.BlockFace.UP, null, null);
        if (!did || carried(at) == null) {
            out.add("place " + itemId + " -> refused (carried " + carried(at) + ", block "
                    + at.getBlockData().getAsString() + ")");
            return out;
        }
        String placed = at.getBlockData().getAsString();
        out.add("place " + itemId + " -> carrier key " + carrierKey(placed) + " state " + placed
                + " at " + at.getX() + "," + at.getY() + "," + at.getZ());
        out.add("ticking after place: " + bridge.tickingCount());
        Block beside = at.getRelative(org.bukkit.block.BlockFace.EAST);
        beside.setType(Material.AIR, false);
        beside.setType(Material.REDSTONE_BLOCK, true);
        String pulsed = at.getBlockData().getAsString();
        out.add("redstone beside -> carried " + carried(at) + " key " + carrierKey(pulsed) + " state " + pulsed);
        beside.setType(Material.AIR, true);
        return out;
    }

    /** Survival smoke, first boot, after 40 server ticks with no menu open: still ticking, world saved. */
    public List<String> survivalKeep(Player player, String itemId) {
        List<String> out = new ArrayList<>();
        LiveBridge bridge = live();
        Block at = survivalGround().getRelative(org.bukkit.block.BlockFace.UP);
        if (bridge == null) {
            out.add("no layer: survival unavailable");
            return out;
        }
        out.add("ticking after 40 ticks: " + bridge.tickingCount() + " carried " + carried(at));
        // The same write onWorldSave makes: the ticking data goes into the chunk before the world saves.
        if (bridge.saveAll(this::carried)) {
            logTicking();
        }
        at.getWorld().save();
        out.add("saved: world written with the placed block entity kept, ticking " + bridge.tickingCount());
        return out;
    }

    /** Survival smoke, second boot: the chunk loads, the layer adopts the kept block entity again. */
    public List<String> survivalResume(Player player, String itemId) {
        List<String> out = new ArrayList<>();
        Block at = survivalGround().getRelative(org.bukkit.block.BlockFace.UP);
        // Loading the chunk (if it is not loaded yet) fires ChunkLoadEvent; live() adopts every loaded chunk.
        at.getChunk();
        LiveBridge bridge = live();
        if (bridge == null) {
            out.add("no layer: survival unavailable");
            return out;
        }
        String state = at.getBlockData().getAsString();
        out.add("resume: carried " + carried(at) + " key " + carrierKey(state) + " state " + state);
        out.add("resume: ticking " + bridge.tickingCount());
        return out;
    }

    /** Survival smoke, second boot: broken by a survival player through Bukkit's own break, the mod's drop. */
    public List<String> survivalBreak(Player player, String itemId) {
        List<String> out = new ArrayList<>();
        LiveBridge bridge = live();
        Block at = survivalGround().getRelative(org.bukkit.block.BlockFace.UP);
        player.teleport(at.getLocation().add(2.5, 0, 0.5));
        player.getInventory().clear();
        // A survival player mines with the right tool: blocks that require one (Create's
        // depot is stone-like) drop nothing to a bare hand, on NeoForge as here.
        player.getInventory().setItemInMainHand(new ItemStack(Material.IRON_PICKAXE));
        out.add("ticking before break: " + (bridge == null ? -1 : bridge.tickingCount()));
        boolean broke = player.breakBlock(at);
        out.add("break " + itemId + " -> broke " + broke + " block now " + at.getType());
        out.add("ticking after break: " + (bridge == null ? -1 : bridge.tickingCount()));
        for (org.bukkit.entity.Entity e : at.getWorld().getNearbyEntities(at.getLocation().add(0.5, 0.5, 0.5), 2, 2, 2)) {
            if (e instanceof org.bukkit.entity.Item item) {
                out.add("dropped " + itemId(item.getItemStack()) + " x" + item.getItemStack().getAmount());
            }
        }
        return out;
    }

    // The docs/bugs.md #9 legs (CIM_SURVIVAL_COLLISION, first boot): the placedbox collision, the
    // full-cell law and the seat route measured on the live server. The carriers are picked from
    // THIS build's own rows (knownDisplay — no hand-guessed ids), the physics read is a vanilla
    // cow (the server's own entity physics: the protocol bot's position is client-authoritative,
    // a teleport to it never settles — the cow does), and the control cow over the full-cell
    // carrier discriminates a dead physics from a wrong shape.
    private Block collisionSlab;
    private Block collisionCube;
    private org.bukkit.entity.Cow collisionSlabCow;
    private org.bukkit.entity.Cow collisionCubeCow;
    private int tries;
    private boolean collisionStandable;

    /** First display-family row whose id matches {@code pattern}, or null (the receipt names it). */
    private String displayBlockMatching(java.util.regex.Pattern pattern) {
        return blockCarrierRows.values().stream()
                .filter(r -> r.isDisplay() && pattern.matcher(r.moddedBlockId()).find())
                .map(F2vPack.VisualBlock::moddedBlockId)
                .sorted()
                .findFirst().orElse(null);
    }

    private static String num3(double v) {
        return String.format(java.util.Locale.ROOT, "%.3f", v);
    }

    /** The stored collision boxes' highest cell-relative top at {@code at} (1.0 when none stored: the barrier's own). */
    private static double shapeTop(Block at) {
        List<org.bukkit.util.BoundingBox> boxes = CarrierCollision.stored(at);
        if (boxes == null || boxes.isEmpty()) {
            return 1.0;
        }
        double top = 0;
        for (org.bukkit.util.BoundingBox box : boxes) {
            top = Math.max(top, box.getMaxY());
        }
        return top;
    }

    /**
     * Survival smoke, the docs/bugs.md #9 legs (first boot): places a display-family slab and a
     * display-family full block from this build's own rows through {@link #placeOrUse} (the layer's
     * own placedbox spans ride the answer), receipts the carriers, the stored boxes and the live
     * proxies, drops a vanilla cow onto each shape, and clicks the slab for the seat route (the
     * table ships empty — the pre-fix silence is the expected answer). The stand read and the
     * cleanup follow as their own steps, after the physics settle.
     */
    public List<String> survivalCollisionPlace(Player player) {
        List<String> out = new ArrayList<>();
        LiveBridge bridge = live();
        if (bridge == null) {
            out.add("collision: no layer, the legs unavailable");
            return out;
        }
        tries = 0;
        collisionStandable = false;
        String slabId = displayBlockMatching(java.util.regex.Pattern.compile("(?:^|_)slab(?:_|$)"));
        if (slabId == null) {
            out.add("collision: no display-family slab in this build's rows (the falsifier is named, not guessed)");
        }
        // The SHAPE leg: the STANDABLE PARTIAL-HEIGHT display shape when this build carries one —
        // the falsifier's teeth (a wide top, below the cell ceiling: the half-height claim needs a
        // top a physics body can rest on). The candidates ride this build's own rows sorted, every
        // try receipted, a miss names itself; the first row is the deterministic fallback.
        String shapeId = null;
        boolean standable = false;
        // The shape cell: a fresh stone ground three cells south of the survival ground.
        Block cground = org.bukkit.Bukkit.getWorlds().get(0).getSpawnLocation().getBlock()
                .getRelative(-3, -1, -3);
        cground.setType(Material.STONE, false);
        Block cat = cground.getRelative(org.bukkit.block.BlockFace.UP);
        cat.setType(Material.AIR, false);
        collisionCube = cat;
        List<F2vPack.VisualBlock> displayRows = blockCarrierRows.values().stream()
                .filter(F2vPack.VisualBlock::isDisplay)
                .sorted(java.util.Comparator.comparing(F2vPack.VisualBlock::moddedBlockId))
                .toList();
        for (F2vPack.VisualBlock cand : displayRows) {
            if (tries >= 10) {
                break;
            }
            tries++;
            if (collisionCube != null && carried(collisionCube) != null) {
                player.getInventory().clear();
                player.getInventory().setItemInMainHand(new ItemStack(Material.IRON_PICKAXE));
                player.breakBlock(collisionCube);
            }
            cat.setType(Material.AIR, false);
            player.getInventory().clear();
            player.getInventory().setItemInMainHand(bridge.stackOf(cand.moddedBlockId(), 1));
            boolean did = placeOrUse(player, bridge, cground, org.bukkit.block.BlockFace.UP, null, null);
            List<org.bukkit.util.BoundingBox> boxes = CarrierCollision.stored(cat);
            double wide = 0;
            double top = 1.0;
            if (boxes != null) {
                for (org.bukkit.util.BoundingBox box : boxes) {
                    wide = Math.max(wide, Math.min(box.getWidthX(), box.getWidthZ()));
                    top = Math.max(top, box.getMaxY());
                }
            }
            boolean full = boxes == null;
            boolean candStandable = !full && wide >= 0.8 && top < 1.0;
            out.add("collision: shape try " + tries + " " + cand.moddedBlockId() + " -> placed " + did
                    + " carrier=" + cat.getType() + " boxes="
                    + (boxes == null ? "none" : boxes.size() + " " + boxes)
                    + " proxies=" + CarrierCollision.proxyCount(cat)
                    + " wide=" + num3(wide) + " top=" + num3(top)
                    + " standable=" + candStandable);
            if (candStandable || (shapeId == null)) {
                shapeId = cand.moddedBlockId();
                standable = candStandable;
                if (candStandable) {
                    break;
                }
            }
        }
        collisionStandable = standable;
        // The slab leg: a fresh stone ground two cells south of the survival ground.
        Block sground = org.bukkit.Bukkit.getWorlds().get(0).getSpawnLocation().getBlock()
                .getRelative(-5, -1, -3);
        sground.setType(Material.STONE, false);
        Block sat = sground.getRelative(org.bukkit.block.BlockFace.UP);
        sat.setType(Material.AIR, false);
        collisionSlab = sat;
        if (slabId != null) {
            player.getInventory().clear();
            player.getInventory().setItemInMainHand(bridge.stackOf(slabId, 1));
            boolean did = placeOrUse(player, bridge, sground, org.bukkit.block.BlockFace.UP, null, null);
            List<org.bukkit.util.BoundingBox> boxes = CarrierCollision.stored(sat);
            out.add("collision: slab " + slabId + " -> placed " + did + " carrier=" + sat.getType()
                    + " carried=" + carried(sat) + " boxes="
                    + (boxes == null ? "none" : boxes.size() + " " + boxes)
                    + " proxies=" + CarrierCollision.proxyCount(sat)
                    + " at " + sat.getX() + "," + sat.getY() + "," + sat.getZ());
            collisionSlabCow = sat.getWorld().spawn(sat.getLocation().add(0.5, 0.51, 0.5),
                    org.bukkit.entity.Cow.class, cow -> { cow.setInvulnerable(true); cow.setPersistent(false); });
        }
        // The control cow over the chosen shape (a full cell holds it at the ceiling — the
        // barrier's own collision IS the shape there; a partial shape reads its own top).
        if (shapeId != null) {
            // The chosen shape stands already (the loop's last try left it placed): the cow goes on top.
            collisionCubeCow = cat.getWorld().spawn(cat.getLocation().add(0.5, 0.51, 0.5),
                    org.bukkit.entity.Cow.class, cow -> { cow.setInvulnerable(true); cow.setPersistent(false); });
        }
        // The seat route (docs/bugs.md #10): the table ships empty — the click answers nothing.
        // It rides whichever carrier landed (the shape's, when the ladder has no display slab).
        Block seatAt = collisionSlab != null && carried(collisionSlab) != null ? collisionSlab
                : collisionCube != null && carried(collisionCube) != null ? collisionCube : null;
        if (seatAt != null) {
            boolean sat2 = CarrierInteractions.sit(player, seatAt, carried(seatAt));
            out.add("collision: seat click -> "
                    + (sat2 ? "MOUNTED (unexpected: the table ships empty)" : "no tabled action (the pre-fix silence)"));
            if (sat2) {
                player.leaveVehicle();
            }
        }
        return out;
    }

    /** Survival smoke, the #9 legs, after the physics settle: the cows' feet Y against the shapes. */
    public List<String> survivalCollisionStand(Player player) {
        List<String> out = new ArrayList<>();
        if (collisionSlab != null && collisionSlabCow != null && collisionSlabCow.isValid()) {
            double feet = collisionSlabCow.getLocation().getY();
            double expected = collisionSlab.getY() + 0.5;
            out.add("collision: slab stand feet=" + num3(feet) + " expected=" + num3(expected)
                    + " held=" + (Math.abs(feet - expected) < 0.2) + " (the cow: "
                    + collisionSlabCow.getLocation().getBlockX() + "," + collisionSlabCow.getLocation().getBlockY()
                    + "," + collisionSlabCow.getLocation().getBlockZ() + ")");
        } else {
            out.add("collision: slab stand INCONCLUSIVE (no cow: "
                    + (collisionSlabCow == null ? "never spawned" : "gone by the read") + ")");
        }
        if (collisionCube != null && collisionCubeCow != null && collisionCubeCow.isValid()) {
            double feet = collisionCubeCow.getLocation().getY();
            // THE SHAPE-TOP falsifier (the 14-e348 finding rides it): the cow at the SHAPE's own
            // top — a slab's half height, a pane's full height. The receipt records the shape's
            // maxY it read, so a mismatch names the barrier law (the full-cell collision still
            // stands) rather than a dead physics: the control holds at the shape's top only when
            // the shape reaches the cell's ceiling; the triage owns the gap otherwise.
            double top = collisionCube.getY() + shapeTop(collisionCube);
            out.add("collision: shape control feet=" + num3(feet) + " shapeTop=" + num3(top)
                    + " standable=" + collisionStandable
                    + " held=" + (Math.abs(feet - top) < 0.2));
        } else {
            out.add("collision: shape control INCONCLUSIVE (no cow: "
                    + (collisionCubeCow == null ? "never spawned" : "gone by the read") + ")");
        }
        return out;
    }

    /** Survival smoke, the #9 legs, the cleanup: the carriers break, the proxies and the keys go. */
    public List<String> survivalCollisionCleanup(Player player) {
        List<String> out = new ArrayList<>();
        player.getInventory().clear();
        player.getInventory().setItemInMainHand(new ItemStack(Material.IRON_PICKAXE));
        for (Block at : new Block[] {collisionSlab, collisionCube}) {
            if (at == null) {
                continue;
            }
            String kind = carried(at) == null ? "block" : "carrier";
            boolean broke = player.breakBlock(at);
            out.add("collision: cleanup " + kind + " at " + at.getX() + "," + at.getY() + "," + at.getZ()
                    + " broke=" + broke + " now=" + at.getType()
                    + " proxies=" + CarrierCollision.proxyCount(at)
                    + " stored=" + (CarrierCollision.stored(at) == null ? "none" : "KEY"));
        }
        collisionSlab = null;
        collisionCube = null;
        collisionSlabCow = null;
        collisionCubeCow = null;
        out.add("collision: done");
        return out;
    }

    /**
     * Survival smoke, the docs/bugs.md #17 leg (first boot, rides CIM_SURVIVAL_COLLISION): a
     * multipart block placed whole, the lower half broken by the survival route — the
     * whole-footprint law must carry the OTHER half's Paper carrier away (the barrier, its
     * display, its collision and its seat). The id is picked from this build's own part table.
     */
    public List<String> survivalMultipart(Player player) {
        List<String> out = new ArrayList<>();
        LiveBridge bridge = live();
        if (bridge == null) {
            out.add("multipart: no layer, the leg unavailable");
            return out;
        }
        // The two-cell falsifier wants a DOOR (the other half is another CELL). The part table
        // carries the single-cell families (a fence's or pane's arms — trivially true there), so
        // the door rows are read from the display rows directly; a part-table-only block is the
        // honest fallback and its receipt says the law is trivially true on it.
        String id = displayBlockMatching(java.util.regex.Pattern.compile("(?:^|_)door(?:_|$)"));
        if (id == null) {
            id = DisplayCarriers.multipartIds().stream()
                    .filter(blockCarrierRows::containsKey).sorted().findFirst().orElse(null);
        }
        if (id == null) {
            out.add("multipart: no multipart block in this build's part table (the leg names it, not guesses)");
            out.add("multipart: done");
            return out;
        }
        Block ground = org.bukkit.Bukkit.getWorlds().get(0).getSpawnLocation().getBlock()
                .getRelative(-7, -1, -3);
        ground.setType(Material.STONE, false);
        Block lower = ground.getRelative(org.bukkit.block.BlockFace.UP);
        lower.setType(Material.AIR, false);
        Block upper = lower.getRelative(org.bukkit.block.BlockFace.UP);
        upper.setType(Material.AIR, false);
        player.getInventory().clear();
        player.getInventory().setItemInMainHand(bridge.stackOf(id, 1));
        boolean did = placeOrUse(player, bridge, ground, org.bukkit.block.BlockFace.UP, null, null);
        boolean upperHadCarrier = carried(upper) != null;
        out.add("multipart: place " + id + " -> placed " + did
                + " lower carrier=" + lower.getType() + " carried=" + carried(lower)
                + " | upper carrier=" + upper.getType() + " carried=" + carried(upper)
                + " at " + lower.getX() + "," + lower.getY() + "," + lower.getZ());
        if (carried(lower) == null) {
            out.add("multipart: INCONCLUSIVE (no carrier at the lower half: " + lower.getType()
                    + " — the block rides the note family, #17's falsifier has no teeth here)");
            out.add("multipart: done");
            return out;
        }
        // The survival route breaks the LOWER half: the layer's break recomputes the cells the
        // removal changed (the other half) and the whole-footprint law carries the upper carrier away.
        player.getInventory().clear();
        player.getInventory().setItemInMainHand(new ItemStack(Material.IRON_PICKAXE));
        boolean broke = player.breakBlock(lower);
        boolean whole = (!upperHadCarrier && upper.getType() == Material.AIR)
                || (upperHadCarrier && upper.getType() == Material.AIR && carried(upper) == null);
        out.add("multipart: break the lower half -> broke=" + broke
                + " lower now=" + lower.getType() + " carried=" + carried(lower)
                + " | upper now=" + upper.getType() + " carried=" + carried(upper)
                + " upperHadCarrier=" + upperHadCarrier);
        out.add("multipart: whole-footprint " + (whole ? "HELD (the upper half went with it)" : "FAILED (the upper half floated)")
                + (upperHadCarrier ? "" : " (the upper half never carried — single-cell block, the law is trivially true)"));
        out.add("multipart: done");
        return out;
    }

    /**
     * Survival smoke, the docs/bugs.md #8 leg (15-e4): the position-keyed guard on the live
     * server. A note-family carrier is placed (the placement writes the position's record),
     * its state is FORCE-DRIFTED (the boot-remap class: the instruments are walked until the
     * live state leaves the map — a map-covered drift heals the same way and names itself),
     * a neighbour update fires the physics guard, and the drift heals from the record. The
     * falsifiers: the record written at placement, the drift named, the heal landed.
     */
    public List<String> survivalGuard(Player player) {
        List<String> out = new ArrayList<>();
        LiveBridge bridge = live();
        if (bridge == null) {
            out.add("guard: no layer, the leg unavailable");
            return out;
        }
        String id = blockCarrierRows.values().stream()
                .filter(r -> !r.isDisplay())
                .sorted(java.util.Comparator.comparing(F2vPack.VisualBlock::moddedBlockId))
                .map(F2vPack.VisualBlock::moddedBlockId)
                .findFirst().orElse(null);
        if (id == null) {
            out.add("guard: no note-family row in this build's rows (the falsifier is named, not guessed)");
            out.add("guard: done");
            return out;
        }
        Block gground = org.bukkit.Bukkit.getWorlds().get(0).getSpawnLocation().getBlock()
                .getRelative(-9, -1, -3);
        gground.setType(Material.STONE, false);
        Block gat = gground.getRelative(org.bukkit.block.BlockFace.UP);
        gat.setType(Material.AIR, false);
        player.getInventory().clear();
        player.getInventory().setItemInMainHand(bridge.stackOf(id, 1));
        boolean did = placeOrUse(player, bridge, gground, org.bukkit.block.BlockFace.UP, null, null);
        String record = CarrierGuard.placedState(gat);
        if (!did || !CarrierGuard.isCarrierMaterial(gat.getType())) {
            out.add("guard: " + id + " -> placed " + did + " carrier=" + gat.getBlockData().getAsString()
                    + " (the block rides another family here — the leg is named, not guessed)");
            out.add("guard: done");
            return out;
        }
        out.add("guard: placed " + id + " carrier=" + gat.getBlockData().getAsString()
                + " at " + gat.getX() + "," + gat.getY() + "," + gat.getZ());
        if (record == null) {
            out.add("guard: FAIL — the placement wrote no record (the placement path must record)");
            out.add("guard: done");
            return out;
        }
        out.add("guard: record written state=" + record);
        // THE DRIFT: the boot-remap class. The instruments are walked until the live state
        // leaves the map (the honest out-of-map receipt); when the map covers the whole grid
        // (every neighbour state is itself a carrier), the note steps instead and the
        // map-covered class names itself — the record wins over the map in both.
        String driftedState = null;
        String driftClass = null;
        if (gat.getBlockData() instanceof org.bukkit.block.data.type.NoteBlock nb) {
            for (org.bukkit.Instrument inst : org.bukkit.Instrument.values()) {
                try {
                    nb.setInstrument(inst);
                    gat.setBlockData(nb, false);
                } catch (IllegalArgumentException e) {
                    continue; // this instrument does not ride this build's data version
                }
                String live = gat.getBlockData().getAsString();
                String key = carrierKey(live);
                if (key == null || !blockCarriers.containsKey(key)) {
                    driftedState = live;
                    driftClass = "out-of-map";
                    break;
                }
            }
            if (driftedState == null) {
                int next = (nb.getNote().getId() + 1) % (NOTE_MAX + 1);
                nb.setNote(new org.bukkit.Note(next));
                gat.setBlockData(nb, false);
                driftedState = gat.getBlockData().getAsString();
                driftClass = "map-covered";
            }
        }
        if (driftedState == null) {
            out.add("guard: the carrier is not a note block (the drift route is named, not guessed)");
            out.add("guard: done");
            return out;
        }
        out.add("guard: drift " + driftClass + " -> " + driftedState
                + " carried=" + carried(gat) + " record=" + record);
        // THE SNOW CLASS: a neighbour update fires the physics guard at the carrier.
        Block beside = gat.getRelative(org.bukkit.block.BlockFace.EAST);
        beside.setType(Material.STONE, true);
        String after = gat.getBlockData().getAsString();
        out.add("guard: after the neighbour update -> " + after + " carried=" + carried(gat));
        // THE IDENTITY LAW: the carrier's own key (carrierKey) is what carried() matches on —
        // the heal lands when the state's key equals the record's key (the property-spelling
        // drift between the pack's carrierState text and Paper's getAsString is not a drift:
        // the 15-e6 receipt learned this the honest way — the heal WORKED, the leg's raw
        // string compare failed it).
        String afterKey = carrierKey(after);
        String recordKey = carrierKey(record);
        if (after.equals(record) || (afterKey != null && afterKey.equals(recordKey))) {
            out.add("guard: healed (the record wins, the vanilla re-derive never landed)");
        } else {
            out.add("guard: FAIL — the drift stood (the guard did not heal): " + after);
        }
        beside.setType(Material.AIR, false);
        player.getInventory().clear();
        player.getInventory().setItemInMainHand(new ItemStack(Material.IRON_PICKAXE));
        player.breakBlock(gat);
        out.add("guard: done");
        return out;
    }

    private String firstOwn(LiveBridge bridge, LiveBridge.State state) {
        return state.slots().stream().filter(sl -> !sl.player()).findFirst()
                .map(sl -> paperName(bridge.toPaper(sl.stack()))).orElse("none");
    }

    private String paperName(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return "empty";
        }
        return itemId(stack) + " x" + stack.getAmount();
    }

    /**
     * Shows what the mod's own code opened, on the screen drawn for that menu type. False when
     * it opened nothing (the click is then the player's to keep) or there is no screen for it.
     */
    private boolean openLive(Player player, LiveBridge.State state, String opener) {
        if (state.error() != null) {
            log.warning("[cim-screen] live open failed for " + player.getName() + ": " + state.error());
            return false;
        }
        if (!state.open()) {
            live.keepBlockEntity(player, live.close(player));
            return false;
        }
        ScreenPack.Scene scene = resolveLiveScene(state.menuType(), state.menuClass(), opener, scenes, captures);
        if (scene == null) {
            live.keepBlockEntity(player, live.close(player));
            log.warning("[cim-screen] live menu " + state.menuType() + " has no screen to draw");
            return false;
        }
        boolean captured = isCaptured(scene, captures);
        if (sourceLogged.add(state.menuType())) {
            log.info("[cim-screen] live menu " + state.menuType() + " -> " + (captured ? "captured" : "scanned")
                    + " scene " + scene.shortName());
        }
        // A scanned scene has no capture: the layer's own slots (its positions, owners and
        // indices) stand in for it, so the menu's slots are drawn and clicked as a capture's are.
        if (opener != null) {
            pendingOpeners.put(player.getUniqueId(), opener.startsWith("sneak+") ? opener.substring(6) : opener);
        }
        open(player, scene, captured ? captureOf(scene) : liveCapture(state));
        Session s = open.get(player.getUniqueId());
        s.live = true;
        applyLive(player, s, state);
        log.info("[cim-screen] live " + player.getName() + " opened " + state.menuType()
                + " (" + state.slots().size() + " slots) through the mod's own code");
        return true;
    }

    private List<LiveButtons.Stateful> statefulWidgets;

    /**
     * The open menu's stateful widgets, evaluated by the layer on the menu's real objects, and
     * keyed by the scene's widget index (matched by label, else by place in construction order).
     */
    private java.util.Map<Integer, boolean[]> widgetStates(Player player, Session s) {
        if (s.liveMenuClass == null || s.scene == null) {
            return java.util.Map.of();
        }
        if (statefulWidgets == null) {
            Object[] done = liveScan.getNow(null);
            if (done == null) {
                return java.util.Map.of();   // still scanning: the widgets keep their drawn look
            }
            @SuppressWarnings("unchecked")
            List<LiveButtons.Stateful> w = (List<LiveButtons.Stateful>) done[1];
            statefulWidgets = w;
        }
        String menu = s.liveMenuClass.replace('.', '/');
        List<LiveButtons.Stateful> mine = new ArrayList<>();
        for (LiveButtons.Stateful w : statefulWidgets) {
            // A constant says nothing about the live look (measured: Mekanism's side tabs
            // carry active=false and the real screen shows them on); only real conditions count.
            if (w.menuClass().equals(menu) && w.label() != null && (live(w.active()) || live(w.visible()))) {
                mine.add(w);
            }
        }
        if (mine.isEmpty()) {
            return java.util.Map.of();
        }
        mine.sort(java.util.Comparator.comparingInt(LiveButtons.Stateful::ordinal));
        java.util.Map<Integer, boolean[]> byOrdinal = live.widgets(player, mine);
        java.util.Map<Integer, boolean[]> byWidget = new java.util.HashMap<>();
        List<ScreenPack.Widget> shown = s.scene.widgets();
        for (int k = 0; k < mine.size(); k++) {
            LiveButtons.Stateful w = mine.get(k);
            int index = -1;
            for (int wi = 0; wi < shown.size() && index < 0; wi++) {
                if (w.label() != null && w.label().equalsIgnoreCase(shown.get(wi).label())) {
                    index = wi;
                }
            }
            boolean[] state = byOrdinal.get(w.ordinal());
            if (index >= 0 && state != null) {
                byWidget.put(index, state);
            }
        }
        return byWidget;
    }

    /** Whether the background button and widget scan has finished. */
    public boolean liveScanDone() {
        return liveScan.isDone();
    }

    private static boolean live(String expr) {
        return expr != null && !expr.isEmpty() && !expr.equals("true") && !expr.equals("false") && !expr.equals("null");
    }

    private List<LiveButtons.Button> buttons;

    /** F2V's proof of every mod screen's payload buttons, scanned once on first use. */
    private List<LiveButtons.Button> buttons() {
        if (buttons == null) {
            Object[] done = liveScan.getNow(null);
            if (done == null) {
                return List.of();   // still scanning: no button reaches a mod yet
            }
            @SuppressWarnings("unchecked")
            List<LiveButtons.Button> b = (List<LiveButtons.Button>) done[0];
            buttons = b;
        }
        return buttons;
    }

    /**
     * The scanned button behind a widget of the open live menu: the one with the widget's
     * label, else the widget's place among the menu's buttons in construction order.
     */
    LiveButtons.Button buttonFor(String menuClass, int widgetIndex, String label) {
        if (menuClass == null) {
            return null;
        }
        String menu = menuClass.replace('.', '/');
        List<LiveButtons.Button> mine = new ArrayList<>();
        for (LiveButtons.Button b : buttons()) {
            if (b.menuClass().equals(menu)) {
                mine.add(b);
            }
        }
        // A crawl press names what the real client sent: the button that sends the same payload
        // (and the same enum constant, when the payload carries one).
        int at = label == null ? -1 : label.indexOf(" sent=");
        if (at >= 0) {
            String described = label.substring(at + " sent=".length());
            int rec = described.indexOf("|rec:");
            if (rec >= 0) {
                described = described.substring(0, rec);
            }
            String[] sent = described.split("#", 2);
            String payload = sent[0].replace('.', '/');
            for (LiveButtons.Button b : mine) {
                if (!b.payload().equals(payload)) {
                    continue;
                }
                if (sent.length == 1 || b.args().stream().anyMatch(arg -> arg.endsWith("." + sent[1]))) {
                    return b;
                }
            }
            return null;
        }
        if (label != null) {
            for (LiveButtons.Button b : mine) {
                if (label.equalsIgnoreCase(b.label())) {
                    return b;
                }
            }
        }
        mine.sort(java.util.Comparator.comparingInt(LiveButtons.Button::ordinal));
        return widgetIndex >= 0 && widgetIndex < mine.size() ? mine.get(widgetIndex) : null;
    }

    /** The layer menu's state on the screen: its own slots, the cursor, the player's inventory. */
    /**
     * The live menu's slot behind a captured slot, by where both are drawn: the capture lists
     * the slots active on the client, the server may count more (Mekanism's hidden crafting
     * window), so a list position is not a slot (measured: the QIO dashboard's move landed in
     * the hidden window's first slot).
     */
    private static LiveBridge.Slot liveSlotFor(Session s, int index) {
        if (index < 0 || index >= s.capture.slots().size()) {
            return null;
        }
        GuiCaptures.Slot c = s.capture.slots().get(index);
        // 0) The menu's own index: the number the server's content packet carries, which the
        // real client puts in ITS slot of that index whatever either side thinks the slot is
        // (measured: a block-placed Sophisticated Backpack has no storage on the server, 36
        // slots, while its client screen has 27 more; the server's slot 26, the player's
        // last inventory slot, shows in the client's backpack slot 26).
        if (c.menuIndex() >= 0) {
            for (LiveBridge.Slot l : s.liveSlots) {
                if (l.menuIndex() == c.menuIndex()) {
                    return l;
                }
            }
            // An index the server's menu does not have: no slot there, whatever is drawn here.
            if (!s.liveSlots.isEmpty()) {
                return null;
            }
        }
        // 1) Where both are drawn, when the server's positions are real ones.
        LiveBridge.Slot byPosition = null;
        int at = 0;
        for (LiveBridge.Slot l : s.liveSlots) {
            if (l.x() == c.x() && l.y() == c.y() && l.player() == c.player()) {
                byPosition = l;
                at++;
            }
        }
        if (at == 1) {
            return byPosition;
        }
        // 2) Some mods create slots at 0,0 on the server and place them in the screen (AE2):
        // the same owner and container slot, the n-th such capture slot to the n-th live one.
        int nth = 0;
        for (int k = 0; k < index; k++) {
            GuiCaptures.Slot o = s.capture.slots().get(k);
            if (o.player() == c.player() && o.index() == c.index()) {
                nth++;
            }
        }
        if (c.index() >= 0) {
            for (LiveBridge.Slot l : s.liveSlots) {
                if (l.player() == c.player() && l.containerSlot() == c.index() && nth-- == 0) {
                    return l;
                }
            }
        }
        // 3) An answer that says neither: the list position.
        return index < s.liveSlots.size() ? s.liveSlots.get(index) : null;
    }

    /** Where each filled live slot is drawn: the evidence when a gallery page shows an item elsewhere. */
    private static String pairing(Session s) {
        StringBuilder out = new StringBuilder();
        java.util.Set<LiveBridge.Slot> drawn = new java.util.HashSet<>();
        for (int k = 0; k < s.capture.slots().size(); k++) {
            LiveBridge.Slot l = liveSlotFor(s, k);
            if (l != null) {
                drawn.add(l);
                if (!l.stack().equals("-")) {
                    out.append(' ').append(k).append("->").append(l.menuIndex());
                }
            }
        }
        for (LiveBridge.Slot l : s.liveSlots) {
            if (!drawn.contains(l) && !l.stack().equals("-")) {
                out.append(" undrawn:").append(l.menuIndex());
            }
        }
        return out.length() == 0 ? "" : "; filled" + out;
    }

    private void applyLive(Player player, Session s, LiveBridge.State state) {
        s.liveSlots = state.slots();
        if (state.menuClass() != null) {
            s.liveMenuClass = state.menuClass();
        }
        if (state.menuType() != null) {
            s.menuType = state.menuType();
        }
        s.liveWidgets = widgetStates(player, s);
        if (s.liveHeld == null || s.liveHeld.length != s.held.length) {
            s.liveHeld = new boolean[s.held.length];
        }
        for (int k = 0; k < s.held.length; k++) {
            LiveBridge.Slot slot = liveSlotFor(s, k);
            // Every client slot shows what the server sent for its index, as the real client's
            // content packet fills it; a slot past the server's menu keeps the client's own.
            // A display slot is in the art, drawn by the mod's screen with its own decorations.
            // A player slot both sides agree on is the player's inventory, which Paper holds
            // (the carried item as itself, not rebuilt from the layer's stack).
            boolean bothPlayer = slot != null && slot.player() && s.capture.slots().get(k).player();
            if (bothPlayer && slot.containerSlot() == s.capture.slots().get(k).index()) {
                // This menu sends that inventory slot to the client: what it shows is real again.
                java.util.Set<Integer> emptied = clientEmptied.get(player.getUniqueId());
                if (emptied != null) {
                    emptied.remove(slot.containerSlot());
                }
            }
            s.liveHeld[k] = slot != null && !bothPlayer;
            s.held[k] = slot == null || bothPlayer || !slot.pickable() ? null : live.toPaper(slot.stack());
        }
        s.cursor = live.toPaper(state.carried());
        live.applyInventory(player, state);
    }

    /** Whatever the player left in the screen goes back, so closing never eats items. */
    void close(Player player) {
        Session s = open.remove(player.getUniqueId());
        if (s == null) {
            return;
        }
        if (camera != null) {
            camera.release(player, "screen");
        }
        if (s.live && live != null) {
            // The mod's menu closes the way it does on a server (removed(), its own give-back);
            // the inventory it leaves is the player's.
            LiveBridge.State state = live.close(player);
            if (state.error() == null) {
                live.applyInventory(player, state);
                live.keepBlockEntity(player, state);
            } else {
                log.warning("[cim-screen] live close failed: " + state.error());
            }
            return;
        }
        List<ItemStack> back = new ArrayList<>();
        if (s.cursor != null) {
            back.add(s.cursor);
        }
        for (ItemStack stack : s.held) {
            if (stack != null) {
                back.add(stack);
            }
        }
        for (ItemStack stack : back) {
            player.getInventory().addItem(stack).values()
                    .forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
        }
    }

    /**
     * A mod block broken in Paper's world: the block's own code decides what it drops (a
     * Sophisticated Backpack drops itself with its contents), not the note block that stands
     * for it.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(org.bukkit.event.block.BlockBreakEvent event) {
        Block block = event.getBlock();
        String modded = carried(block);
        if (modded == null) {
            return;
        }
        if (modded.equals(projectedDoor(block))) {
            ProjectedDoorOutline outline = doorOutline(block);
            if (outline != null && outline.trace(block, event.getPlayer().getEyeLocation(),
                    blockReach(event.getPlayer())) == null) {
                event.setCancelled(true);
                return;
            }
            var door = doorData(block);
            Block other = otherDoorHalf(block, door);
            removeDoorCollision(block);
            removeDoorCollision(other);
            removeDoorPanels(door.getHalf() == org.bukkit.block.data.Bisected.Half.BOTTOM ? block : other);
            forgetDoor(block);
            if (modded.equals(projectedDoor(other))) {
                forgetDoor(other);
                other.setType(Material.AIR, false);
            }
            if (event.isDropItems() && event.getPlayer().getGameMode() == org.bukkit.GameMode.SURVIVAL) {
                block.getWorld().dropItemNaturally(block.getLocation(), carrier(modded));
            }
            event.setDropItems(false);
            return;
        }
        // the carrier goes with the break (the event is not cancelled): its display goes too
        boolean display = DisplayCarriers.isDisplayCarrier(block.getType());
        LiveBridge bridge = live();
        if (bridge != null && !LiveBridge.ready()) {
            // the mod's own drop needs the layer's real server: keep the block until it is up
            event.setCancelled(true);
            event.getPlayer().sendActionBar(net.kyori.adventure.text.Component.text("Mods are still starting"));
            return;
        }
        // The carrier's own vanilla drop (a note block) never spawns: the mod block's drop is the item below.
        event.setDropItems(false);
        if (bridge == null) {
            if (display) {
                DisplayCarriers.remove(block);
            }
            CarrierGuard.forget(block); // the record goes where the carrier goes
            log.info("[cim-screen] break " + modded + " carrier=" + block.getType() + " layer=none: the mod item drops itself");
            // No layer to run the mod's loot table (no loot data exists on Paper): the carrier stands for the block's
            // drop, as the door break does. A guess, kept deliberately: dropping nothing would silently eat the block.
            if (breakDrops(event.getPlayer().getGameMode())) {
                block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), carrier(modded));
            }
            return;
        }
        ItemStack heldBefore = event.getPlayer().getInventory().getItemInMainHand().clone();
        LiveBridge.Broken broken = bridge.breakBlock(event.getPlayer(), block, modded, this::carried);
        if (broken.state().error() != null) {
            // The layer still holds the block: Paper keeps it too (no drop, no display removal), so the two agree.
            event.setCancelled(true);
            log.warning("[cim-screen] live break failed, block kept: " + broken.state().error());
            log.info("[cim-screen] break " + modded + " carrier=" + block.getType() + " layer=error spilled=0");
            return;
        }
        if (display) {
            DisplayCarriers.remove(block);
        }
        CarrierGuard.forget(block); // the record goes where the carrier goes
        if (bridge.release(block, null, "break")) {
            logTicking();
        }
        applyNeighbourStates(bridge, broken, block.getWorld());
        org.bukkit.Location at = block.getLocation().add(0.5, 0.5, 0.5);
        // The layer's loot table decided what spilled (tool, silk touch, harvest); a creative break gives nothing.
        for (ItemStack stack : broken.spilled()) {
            if (breakDrops(event.getPlayer().getGameMode())) {
                block.getWorld().dropItemNaturally(at, stack);
            }
        }
        bridge.applyInventory(event.getPlayer(), broken.state());
        Player breaker = event.getPlayer();
        if (!heldBefore.getType().isAir() && "-".equals(broken.state().inventory()[0])) {
            // The tool wore out in the layer: the item is gone, and it breaks as a vanilla tool does.
            breaker.getWorld().playSound(breaker.getLocation(), org.bukkit.Sound.ENTITY_ITEM_BREAK, 0.8f, 1f);
        }
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> bridge.resyncHeld(breaker, broken.state()));
        log.info("[cim-screen] " + event.getPlayer().getName() + " broke " + modded + ": " + broken.spilled().size()
                + " stack(s) dropped, layer removed=" + broken.removed());
        // one line per break, whatever the carrier: the live run reads the drop decision from here
        log.info("[cim-screen] break " + modded + " carrier=" + block.getType() + " display=" + display
                + " removed=" + broken.removed() + " spilled=" + broken.spilled().size()
                + " mode=" + event.getPlayer().getGameMode());
    }

    /**
     * S5: the mod blocks next to a broken one whose shapes the layer recomputed (fence and wall connections). A
     * display-family neighbour is shown in its new state; a note carrier keeps the new state text. Vanilla
     * neighbours are Paper's own neighbour updates and are not touched here.
     */
    private void applyNeighbourStates(LiveBridge bridge, LiveBridge.Broken broken, org.bukkit.World world) {
        for (LiveBridge.Placement p : broken.changed()) {
            F2vPack.VisualBlock row = blockCarrierRows.get(p.id());
            if (broken.state().error() != null) {
                continue;
            }
            Block at = world.getBlockAt(p.x(), p.y(), p.z());
            if (row == null || !knownDisplay(row.moddedBlockId())) {
                // docs/bugs.md #17 THE WHOLE-FOOTPRINT LAW: the layer's break recomputed the cells
                // the block's removal changed (the door's other half, a machine's output, a
                // connection arm) — a cell that went vanilla or AIR carries its Paper carrier with
                // it: the barrier, its displays, its collision and its seat go, the vanilla state
                // lands. The pre-fix law skipped these cells (row == null -> continue), so a modded
                // door broke ONE barrier and the other half's carrier floated.
                String kind = placementKind(p.id());
                if (DisplayCarriers.idAt(at) != null) {
                    DisplayCarriers.remove(at);
                }
                CarrierCollision.remove(at);
                CarrierInteractions.remove(at);
                CarrierGuard.forget(at); // the record goes where the carrier goes
                bridge.forgetPlacedState(at);
                bridge.release(at, null);
                if (kind.equals("air")) {
                    at.setType(Material.AIR, false);
                } else if (kind.equals("vanilla") && readableState(p.state())) {
                    at.setBlockData(org.bukkit.Bukkit.createBlockData(p.state()), false);
                }
                continue;
            }
            if (knownDisplay(row.moddedBlockId()) && DisplayCarriers.idAt(at) != null) {
                DisplayCarriers.place(at, row.moddedBlockId(), p.state());
            }
            bridge.keepPlacedState(at, p.state());
        }
    }

    /**
     * The block types a carrier can stand in: the note block (the note family), the mushroom hosts
     * (the mushroom family), the barrier (the display family, see {@link DisplayCarriers}) and the
     * level-0 light (the display family's yielded holder — the 14-e350 yield law).
     */
    static boolean isCarrierType(Material type) {
        return type == Material.NOTE_BLOCK || type == Material.BROWN_MUSHROOM_BLOCK
                || type == Material.RED_MUSHROOM_BLOCK || type == Material.MUSHROOM_STEM
                || type == Material.BARRIER || type == Material.LIGHT;
    }

    /**
     * The transient BLOCK_BREAK_SPEED modifier a carrier's dig carries. Transient: a crash mid-dig
     * leaves nothing in the player's saved data.
     */
    private static final org.bukkit.NamespacedKey BREAK_SPEED = new org.bukkit.NamespacedKey("cim", "carrier_break_speed");

    /** Per player: the carrier being dug, while its break speed is the mod block's. */
    private final Map<UUID, Digging> digging = new HashMap<>();

    /** The carrier being dug, with its host block (the note block or the mushroom host Paper breaks). */
    private record Digging(String blockId, String host) {
    }

    /**
     * A carrier's break time is the mod block's, not the note block's: Paper scales the player's
     * break progress by the time ratio (see {@link BreakSpeed}) while the carrier is dug. Survival
     * and adventure only: creative breaks at once, as the game does. A mod block the game never
     * breaks (-1) is not dug at all; a hardness of 0 breaks at once.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onCarrierDamage(org.bukkit.event.block.BlockDamageEvent event) {
        Player player = event.getPlayer();
        endDigging(player);
        if (event.isCancelled()) {
            return; // no dig starts, so no modifier is kept
        }
        String modded = carried(event.getBlock());
        LiveBridge bridge = modded == null ? null : live();
        org.bukkit.GameMode mode = player.getGameMode();
        if (bridge == null || (mode != org.bukkit.GameMode.SURVIVAL && mode != org.bukkit.GameMode.ADVENTURE)) {
            return;
        }
        LiveBridge.BlockInfo info = bridge.blockInfo(modded);
        if (info == null) {
            return; // the layer cannot say: the note block's own time stands
        }
        if (info.hardness() < 0) {
            event.setCancelled(true);
            return;
        }
        // A display block's host is a barrier, which a survival dig never progresses: it breaks at
        // once, and the mod's own hardness is not mirrored (the note block's break-speed path cannot apply).
        if (info.hardness() == 0 || DisplayCarriers.isDisplayCarrier(event.getBlock().getType())) {
            event.setInstaBreak(true);
            return;
        }
        String host = event.getBlock().getType().getKey().toString();
        digging.put(player.getUniqueId(), new Digging(modded, host));
        applyBreakSpeed(player, bridge, modded, info, host);
    }

    /**
     * Sets the carrier's break speed for the player's held item: the multiplier that turns the note
     * block's progress per tick into the mod block's. Leaves the player's own speed when the layer
     * or the multiplier cannot be had.
     */
    private void applyBreakSpeed(Player player, LiveBridge bridge, String modded, LiveBridge.BlockInfo info,
                                 String host) {
        org.bukkit.attribute.AttributeInstance speed = player.getAttribute(org.bukkit.attribute.Attribute.BLOCK_BREAK_SPEED);
        if (speed == null) {
            return;
        }
        // The previous tool's multiplier goes first: a re-measure that cannot answer leaves the player's own speed.
        speed.removeModifier(BREAK_SPEED);
        LiveBridge.BlockInfo note = bridge.blockInfo(host);
        LiveBridge.Dig dig = bridge.digSpeed(player.getInventory().getItemInMainHand(), modded, host);
        org.bukkit.attribute.AttributeInstance efficiency = player.getAttribute(org.bukkit.attribute.Attribute.MINING_EFFICIENCY);
        if (note == null || note.hardness() <= 0 || dig == null || dig.refSpeed() <= 0 || efficiency == null) {
            return;
        }
        double m = BreakSpeed.multiplier(info.hardness(), info.requiresTool(), dig.correct(), dig.speed(),
                note.hardness(), dig.refSpeed(), efficiency.getValue());
        if (!Double.isFinite(m) || m <= 0) {
            return;
        }
        speed.addTransientModifier(new org.bukkit.attribute.AttributeModifier(BREAK_SPEED,
                BreakSpeed.modifierAmount(m), org.bukkit.attribute.AttributeModifier.Operation.MULTIPLY_SCALAR_1));
    }

    /** A dig ends (a break, an abort, the quit, or the next dig): the player's own break speed comes back. */
    private void endDigging(Player player) {
        digging.remove(player.getUniqueId());
        org.bukkit.attribute.AttributeInstance speed = player.getAttribute(org.bukkit.attribute.Attribute.BLOCK_BREAK_SPEED);
        if (speed != null) {
            speed.removeModifier(BREAK_SPEED);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCarrierDigEnd(org.bukkit.event.block.BlockDamageAbortEvent event) {
        endDigging(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCarrierBroken(org.bukkit.event.block.BlockBreakEvent event) {
        endDigging(event.getPlayer());
    }

    /**
     * 14-e338 THE BREAK-PARTICLE ART (docs/bugs.md #12): the display family's carrier is a barrier —
     * a position with no client-side model generates no break burst, so breaking a mod block looked
     * dead. The display's own item stack (the CMD model the client already bakes for the display)
     * rides the item particle: the burst renders the modded block's own art. MONITOR: read-only, the
     * removal handlers stay the only writers.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDisplayBreakParticles(org.bukkit.event.block.BlockBreakEvent event) {
        org.bukkit.block.Block block = event.getBlock();
        if (!DisplayCarriers.isDisplayCarrier(block.getType())) {
            return;
        }
        org.bukkit.inventory.ItemStack art = DisplayCarriers.particleStack(block);
        if (art == null) {
            return;
        }
        block.getWorld().spawnParticle(org.bukkit.Particle.ITEM,
                block.getLocation().add(0.5, 0.5, 0.5), 24, 0.25, 0.25, 0.25, 0.08, art);
    }

    /**
     * The held item changes a dig's tool mid-dig: the break speed is measured again on the next tick,
     * when the new item is in hand and its attributes have applied.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onCarrierHeld(org.bukkit.event.player.PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        Digging dig = digging.get(player.getUniqueId());
        if (dig == null || plugin == null) {
            return;
        }
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
            LiveBridge bridge = live();
            if (bridge != null && digging.get(player.getUniqueId()) == dig) {
                LiveBridge.BlockInfo info = bridge.blockInfo(dig.blockId());
                if (info != null) {
                    applyBreakSpeed(player, bridge, dig.blockId(), info, dig.host());
                }
            }
        });
    }

    /** The layer's state at a block (its full state text), or null: for /cim inspect. Needs the layer's real server up. */
    String layerStateAt(Block block) {
        LiveBridge bridge = liveReady();
        return bridge == null ? null : bridge.blockAt(block);
    }

    /** The layer's block entity JSON at a block, or null (no layer, or it holds none there). For /cim inspect be. */
    String layerBlockEntityAt(Block block) {
        LiveBridge bridge = liveReady();
        return bridge == null ? null : bridge.blockEntityAt(block);
    }

    /** The live bridge, only once the layer's real server is up (else null). */
    private LiveBridge liveReady() {
        LiveBridge bridge = live();
        return bridge != null && LiveBridge.ready() ? bridge : null;
    }

    /**
     * The mod block id a carrier stands for: a note block or mushroom host by its state, a display
     * block by its barrier's chunk key (O(1)). Null for anything else.
     */
    private String carried(Block block) {
        if (block == null || blockCarriers.isEmpty()) {
            return null;
        }
        String door = projectedDoor(block);
        if (door != null) {
            return door;
        }
        if (DisplayCarriers.isDisplayCarrier(block.getType())) {
            String id = DisplayCarriers.idAt(block);
            return id != null && knownDisplay(id) ? id : null;
        }
        if (!isCarrierType(block.getType())) {
            return null;
        }
        return blockCarriers.get(carrierKey(block.getBlockData().getAsString()));
    }

    /**
     * Survival guard: a carrier is a note-block state the pack draws as a mod block, so a
     * vanilla note change would silently turn it into a different mod block. A carrier
     * never plays a note and never takes vanilla's right-click note cycling. The position
     * record (docs/bugs.md #8, 15-e4) extends both denials to the drifted class.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCarrierNote(org.bukkit.event.block.NotePlayEvent event) {
        if (carried(event.getBlock()) != null || CarrierGuard.placedState(event.getBlock()) != null) {
            event.setCancelled(true);
        }
    }

    /** Neighbor updates (redstone, a block set below) must not re-tune a carrier. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCarrierPhysics(org.bukkit.event.block.BlockPhysicsEvent event) {
        if (projectedDoor(event.getBlock()) != null) {
            event.setCancelled(true);
            return;
        }
        if (!isCarrierType(event.getChangedType())) {
            return;
        }
        // docs/bugs.md #8 THE POSITION-KEYED GUARD (15-e4): the matrix rides
        // CarrierGuard.decision — a carrier position cancels its physics; a drifted one
        // HEALS from the record (the record wins over the map: a boot remap can make the
        // map lie, and a drifted state that became ANOTHER mod block's carrier heals too).
        // The lazy record: an old placement joins the law where no record exists — the
        // authoritative record is never overwritten with the live state.
        Block block = event.getBlock();
        String placed = CarrierGuard.placedState(block);
        String live = block.getBlockData().getAsString();
        boolean mapMatch = carried(block) != null;
        boolean drifted = CarrierGuard.drifted(placed, live);
        CarrierGuard.Decision d = CarrierGuard.decision(mapMatch, placed != null, drifted);
        if (d == CarrierGuard.Decision.IGNORE) {
            return;
        }
        if (d == CarrierGuard.Decision.CANCEL) {
            if (mapMatch && placed == null) {
                CarrierGuard.record(block, live);
            }
            event.setCancelled(true);
            return;
        }
        try {
            block.setBlockData(org.bukkit.Bukkit.createBlockData(placed), false);
            log.info("[cim-screen] carrier healed at " + block.getX() + "," + block.getY() + ","
                    + block.getZ() + ": " + live + " -> " + placed + " (the placed state re-applied)");
        } catch (IllegalArgumentException e) {
            CarrierGuard.forget(block);
            log.info("[cim-screen] carrier record at " + block.getX() + "," + block.getY() + ","
                    + block.getZ() + " dropped (the recorded state is unreadable here)");
        }
        event.setCancelled(true);
    }

    /**
     * Either hand's right-click on a carrier: the item may still be used, the note block may
     * not. A vanilla note block one step below a carrier must not be tuned onto it either:
     * the right-click would turn it into a mod block's look.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onCarrierUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = event.getClickedBlock();
        if (carried(block) != null || tunesOntoCarrier(block) || CarrierGuard.placedState(block) != null) {
            event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        }
    }

    /** True when one vanilla right-click (note + 1, wrapping at 24 to 0) would land a plain note block on a carrier. */
    private boolean tunesOntoCarrier(Block block) {
        if (block == null || block.getType() != Material.NOTE_BLOCK || blockCarriers.isEmpty()) {
            return false;
        }
        String next = steppedKey(block.getBlockData().getAsString());
        return next != null && blockCarriers.containsKey(next);
    }

    /** {@code harp:5} of a note-block state, with the note one vanilla step up; null when unreadable. */
    static String steppedKey(String state) {
        String key = carrierKey(state);
        if (key == null || !state.contains("note_block")) {
            return null; // only the note family steps: a mushroom face key is not a note
        }
        int colon = key.lastIndexOf(':');
        try {
            int note = Integer.parseInt(key.substring(colon + 1));
            return key.substring(0, colon + 1) + ((note + 1) % (NOTE_MAX + 1));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @EventHandler
    public void onSwing(PlayerAnimationEvent event) {
        if (!busy.test(event.getPlayer()) && open.containsKey(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
            click(event.getPlayer(), "left");
        }
    }

    /**
     * The follow-up guard. A vanilla client sends ServerboundUseItemOnPacket first; when its own
     * prediction passes (a carrier, which the client does not know) it also sends
     * ServerboundUseItemPacket in the same call. On a real server that second use ray-traces onto
     * the block the first use just placed and fires a new RIGHT_CLICK_BLOCK. The client also never
     * sends a use sooner than 4 ticks after the last one (rightClickDelay), so a modded use within
     * {@link #RIGHT_CLICK_DELAY_TICKS} of the player's last modded use is that follow-up and is denied.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent event) {
        Action action = event.getAction();
        boolean carrierClick = action == Action.RIGHT_CLICK_BLOCK && carried(event.getClickedBlock()) != null;
        if ((action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) && (moddedHeld(event) || carrierClick)) {
            Player player = event.getPlayer();
            long now = org.bukkit.Bukkit.getCurrentTick();
            Long last = moddedUseTick.get(player.getUniqueId());
            if (last != null && now - last < RIGHT_CLICK_DELAY_TICKS) {
                event.setCancelled(true);
                event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
                event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
                return;
            }
            moddedUseTick.put(player.getUniqueId(), now);
        }
        handleUse(event);
    }

    /** True when the event's item is a mod item (not a minecraft: one), as the handlers below read it. */
    private boolean moddedHeld(PlayerInteractEvent event) {
        ItemStack item = event.getItem();
        return item != null && !item.getType().isAir() && !itemId(item).startsWith("minecraft:");
    }

    /** What the layer did with a click on a block with a mod item (or a mod block) in hand. */
    enum Use {
        /** The layer placed, removed, opened or otherwise acted. */
        ACTED,
        /** The layer answered and did nothing (or failed): the click is still the layer's, vanilla must not run it. */
        IDLE,
        /** No layer to ask (not live, or not a right click on a block): the click falls through as before. */
        NO_LAYER
    }

    /**
     * Cancels the vanilla interaction of this click: the item use and the block use are both denied, so Paper
     * does not place a carrier item (a BlockItem's vanilla placement onto a half slab makes a double slab).
     */
    private static void cancelVanillaUse(PlayerInteractEvent event) {
        event.setCancelled(true);
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
    }

    /**
     * Whether a click on a vanilla block the layer left alone is a stand-in placement Paper would make. Decision
     * table (the layer answered IDLE or failed for a vanilla target with a modded item in hand):
     *
     * <pre>
     * held item               target                         sneaking  result
     * ----------------------  -----------------------------  --------  ------------------------------------------
     * modded BlockItem        non-interactive (stone, dirt)  any       cancel: the stand-in must not be placed
     * modded BlockItem        interactive (chest, door...)   no        vanilla: the block takes the click, no place
     * modded BlockItem        interactive                    yes       cancel: sneaking places, as vanilla does
     * modded non-block item   any                            any       vanilla: wrench on a chest opens it
     * </pre>
     *
     * When the layer ACTED the use is cancelled regardless (see the caller). A mod BLOCK target is handled by the
     * caller too: its carrier is cancelled on IDLE as well, because the carrier's own vanilla use does nothing useful.
     */
    static boolean standsIn(ItemStack held, Block target, boolean sneaking) {
        if (held == null || held.getType().isAir() || !held.getType().isBlock()) {
            return false;
        }
        return standsInRule(sneaking, target.getType().isInteractable());
    }

    /** The decision table's last column for a block item in hand: sneaking places, a non-interactive target takes it. */
    static boolean standsInRule(boolean sneaking, boolean targetInteractable) {
        return sneaking || !targetInteractable;
    }

    /** Opens the screen the walk saw this block or item open, or passes the click to it. */
    private void handleUse(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (busy.test(player)) {
            return;
        }
        if (open.containsKey(player.getUniqueId())) {
            // A click while a screen is open is taken by that screen: say so, so a use that never
            // reaches its block is visible in the log rather than silent.
            log.info("[cim-screen] " + player.getName() + " " + event.getAction() + " taken by the open screen");
            event.setCancelled(true);
            if (event.getHand() == EquipmentSlot.HAND
                    && (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK)) {
                click(player, "right");
            }
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND
                || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        String opener = null;
        // The layer answered this click (idle or failed): a walk scene may still open; otherwise vanilla must not run it.
        boolean layerOwned = false;
        Block block = event.getClickedBlock();
        var face = event.getBlockFace();
        if (!player.isSneaking()) {
            DoorTarget target = doorTarget(player);
            if (target != null) {
                block = target.block();
                face = target.face();
            } else if (projectedDoor(block) != null && doorOutline(block) != null) {
                event.setCancelled(true);
                return;
            }
        }
        String modded = carried(block);
        if (modded != null && modded.equals(projectedDoor(block)) && !player.isSneaking()) {
            if (useProjectedDoor(player, block, modded, face)) {
                event.setCancelled(true);
                return;
            }
        }
        ItemStack item = event.getItem();
        if (modded != null) {
            // docs/bugs.md #10: the interaction table's own actions run here — a seat mounts the
            // player and the click is consumed (the layer's own seat logic has no Paper-visible
            // half; one action per click, the vanilla use stays dead as onCarrierUse denies it).
            if (CarrierInteractions.sit(player, block, modded)) {
                event.setCancelled(true);
                event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
                return;
            }
            opener = "block:" + modded;
            // A right click on a mod block with ANY held stack (vanilla or none too): the layer runs
            // NeoForge's useItemOn order on it (the block's own interaction, then the item's use). Its
            // menus open inside that use; a click it did nothing with falls through to the walk's scene.
            LiveBridge bridge = liveReady();
            if (bridge != null && event.getAction() == Action.RIGHT_CLICK_BLOCK) {
                org.bukkit.util.Vector clickedAt = null;
                if (event.getClickedPosition() != null && block.equals(event.getClickedBlock())) {
                    clickedAt = block.getLocation().toVector().add(event.getClickedPosition());
                }
                Use used = layerUse(player, bridge, block, event.getBlockFace(), modded, clickedAt, player.isSneaking());
                if (used == Use.ACTED) {
                    cancelVanillaUse(event);
                    return;
                }
                layerOwned = used != Use.NO_LAYER;
            }
        }
        // A mod item on a block that is not a mod block: its own useOn decides, as on a real server (a block
        // it places, a backpack set down by a sneaking click, a menu it opens).
        if (modded == null && block != null && event.getAction() == Action.RIGHT_CLICK_BLOCK && item != null
                && !item.getType().isAir() && !itemId(item).startsWith("minecraft:")) {
            LiveBridge bridge = liveReady();
            // The exact point the click landed on, when it is on the block the event named.
            org.bukkit.util.Vector clickedAt = null;
            if (event.getClickedPosition() != null && block.equals(event.getClickedBlock())) {
                clickedAt = block.getLocation().toVector().add(event.getClickedPosition());
            }
            if (bridge != null) {
                Use used = layerUse(player, bridge, block, event.getBlockFace(), null, clickedAt, player.isSneaking());
                if (used == Use.ACTED) {
                    cancelVanillaUse(event);
                    return;
                }
                // IDLE (or a layer error): vanilla keeps its click unless the held item would be placed as a stand-in.
                layerOwned = used == Use.IDLE && standsIn(item, block, player.isSneaking());
            }
        }
        if (opener == null && item != null && !item.getType().isAir()) {
            opener = "item:" + itemId(item);
            // The mod's own use() decides, when the layer is there: what opens is its menu.
            LiveBridge bridge = liveReady();
            if (bridge != null && !player.isSneaking()) {
                LiveBridge.State state = bridge.openHeld(player);
                if (openLive(player, state, opener)) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
        // The walk recorded whether the mod wants a sneaking click, as Create's controller does.
        ScreenPack.Scene scene = opener == null ? null
                : sceneForOpener((player.isSneaking() ? "sneak+" : "") + opener);
        if (scene != null) {
            event.setCancelled(true);
            pendingOpeners.put(player.getUniqueId(), opener);
            open(player, scene);
        } else if (layerOwned) {
            cancelVanillaUse(event);
        }
    }

    /**
     * Puts every block the layer's use placed, or removed (minecraft:air), into Paper's world. Checked
     * first, then applied, so a refusal changes nothing. A cell inside the neighbourhood the layer was sent
     * is the layer's to set (whatever Paper holds there, a vanilla block included); a cell outside it must
     * be free for the placement (air, replaceable, a carrier, or the clicked carrier itself). A projected
     * door cell is always refused. Also refused: a mod block with no carrier row, or a vanilla state Paper
     * cannot read. A mod block is its carrier (a display family block gets its barrier and look); a vanilla
     * block is its exact state and no mod tracking; air clears the cell.
     */
    private boolean applyPlacements(Player player, LiveBridge bridge, Block clicked, LiveBridge.UseOn result) {
        var world = clicked.getWorld();
        for (LiveBridge.Placement p : result.placements()) {
            Block at = world.getBlockAt(p.x(), p.y(), p.z());
            boolean inPlace = at.equals(clicked) && carried(clicked) != null;
            boolean free = at.getType().isAir() || at.isReplaceable() || inPlace || carrierCell(at);
            if (!placementAllowed(result.covers(p.x(), p.y(), p.z()), free, projectedDoor(at) != null)) {
                log.info("[cim-screen] " + p.id() + " at " + p.x() + "," + p.y() + "," + p.z()
                        + " lands on " + at.getBlockData().getAsString() + ", not a free cell: refused");
                return false;
            }
            switch (placementKind(p.id())) {
                case "mod" -> {
                    if (blockCarrierRows.get(p.id()) == null) {
                        log.info("[cim-screen] " + p.id() + " placed in the layer has no carrier here");
                        return false;
                    }
                }
                case "vanilla" -> {
                    if (!readableState(p.state())) {
                        log.info("[cim-screen] " + p.state() + " placed in the layer is not a Paper state: refused");
                        return false;
                    }
                }
                default -> { }
            }
        }
        StringBuilder placed = new StringBuilder();
        for (LiveBridge.Placement p : result.placements()) {
            Block at = world.getBlockAt(p.x(), p.y(), p.z());
            String kind = placementKind(p.id());
            if (kind.equals("mod")) {
                F2vPack.VisualBlock row = blockCarrierRows.get(p.id());
                if (knownDisplay(row.moddedBlockId())) {
                    CarrierGuard.forget(at); // the note record dies where the note carrier does
                    at.setType(Material.BARRIER, false);
                    DisplayCarriers.place(at, row.moddedBlockId(), p.state());
                    // docs/bugs.md #9: the layer's placedbox spans ride the placement — the
                    // DoorCollision proxies carry the block's own shape (empty = keep-existing);
                    // the yield law swaps a non-full-cell shape's holder (14-e350)
                    CarrierCollision.place(at, p.collision());
                } else {
                    if (DisplayCarriers.isDisplayCarrier(at.getType())) {
                        DisplayCarriers.remove(at);
                    }
                    CarrierGuard.forget(at); // the note record dies where the note carrier does
                    at.setBlockData(org.bukkit.Bukkit.createBlockData(F2vPack.carrierState(row)), false);
                    CarrierGuard.record(at, at.getBlockData().getAsString()); // the FULL state text: the drift law compares live strings
                }
                bridge.keepPlaced(at, p.id(), p.blockEntity());
                bridge.keepPlacedState(at, p.state());
                if (bridge.track(at, p.id(), p.blockEntity())) {
                    logTicking();
                }
            } else {
                // A vanilla block or air is not a mod block: whatever carrier and tracking the cell had go
                // (a display, a note carrier, the kept state, the ticking block), whether or not it was a carrier.
                if (DisplayCarriers.idAt(at) != null) {
                    DisplayCarriers.remove(at);
                }
                CarrierCollision.remove(at);
                CarrierInteractions.remove(at);
                CarrierGuard.forget(at); // the record goes where the carrier goes
                bridge.forgetPlacedState(at);
                bridge.release(at, null);
                at.setBlockData(org.bukkit.Bukkit.createBlockData(kind.equals("air") ? "minecraft:air" : p.state()), false);
            }
            placed.append(p.id()).append(" at ").append(at.getX()).append(',').append(at.getY()).append(',')
                    .append(at.getZ()).append("; ");
        }
        log.info("[cim-screen] " + player.getName() + " placed " + placed.toString().trim());
        return true;
    }

    /** A carrier Paper holds in this cell: a note block, or a barrier with its item display. */
    private boolean carrierCell(Block at) {
        return DisplayCarriers.idAt(at) != null || carried(at) != null;
    }

    /**
     * Whether a placement the layer made is applied. Inside the neighbourhood it was sent it always is (a change
     * there is authoritative); outside it only into a free cell. A projected door cell never is.
     */
    static boolean placementAllowed(boolean sent, boolean freeCell, boolean projectedDoor) {
        return !projectedDoor && (sent || freeCell);
    }

    /** "air" for a removed cell, "vanilla" for a minecraft: block, else "mod" (the id a mod block carries). */
    static String placementKind(String id) {
        if (id.equals("minecraft:air") || id.equals("minecraft:cave_air") || id.equals("minecraft:void_air")) {
            return "air";
        }
        return id.startsWith("minecraft:") ? "vanilla" : "mod";
    }

    /** True when Paper reads this state text (a vanilla state from the layer, in Paper's format). */
    private static boolean readableState(String state) {
        if (state == null) {
            return false;
        }
        try {
            org.bukkit.Bukkit.createBlockData(state);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * The held mod item used on a block by its own code. A block it placed is put down in
     * Paper's world as its note-block carrier, with its block entity's data kept for the
     * first opening; a menu it opened is shown. True when the click did something.
     */
    private boolean placeOrUse(Player player, LiveBridge bridge, Block clicked, org.bukkit.block.BlockFace face,
                               String clickedId, org.bukkit.util.Vector hit) {
        return placeOrUse(player, bridge, clicked, face, clickedId, hit, player.isSneaking());
    }

    private boolean placeOrUse(Player player, LiveBridge bridge, Block clicked, org.bukkit.block.BlockFace face,
                               String clickedId, org.bukkit.util.Vector hit, boolean sneaking) {
        return layerUse(player, bridge, clicked, face, clickedId, hit, sneaking) == Use.ACTED;
    }

    private Use layerUse(Player player, LiveBridge bridge, Block clicked, org.bukkit.block.BlockFace face,
                         String clickedId, org.bukkit.util.Vector hit, boolean sneaking) {
        // Paper's storage as the layer saw it at the click: the diff base for the layer's changes.
        ItemStack[] before = player.getInventory().getStorageContents();
        LiveBridge.UseOn result = bridge.useOn(player, clicked, face, clickedId, sneaking, hit, this::carried);
        // One line per mod use, so a click that does nothing is visible in the log.
        org.bukkit.inventory.ItemStack held = player.getInventory().getItemInMainHand();
        String heldId = held.getType().isAir() ? "air" : held.getType().getKey().toString();
        boolean acted = result.blockActed() || !result.placements().isEmpty();
        log.info("[cim-screen] " + player.getName() + " use-on " + heldId + " at " + clicked.getX() + ","
                + clicked.getY() + "," + clicked.getZ() + " face " + face.name().toLowerCase(java.util.Locale.ROOT)
                + " -> " + result.placements().size() + " placements, acted=" + acted
                + ", open=" + result.state().open());
        if (result.state().error() != null) {
            log.warning("[cim-screen] live use-on failed: " + result.state().error());
            return Use.IDLE;
        }
        // S3a: a display block the use changed (the placement carries its new state) shows that state's look
        for (LiveBridge.Placement changed : result.placements()) {
            Block at = clicked.getWorld().getBlockAt(changed.x(), changed.y(), changed.z());
            String id = DisplayCarriers.idAt(at);
            // A carrier the use replaces with another block (a strip) is re-placed below, not re-looked.
            if (id != null && knownDisplay(id) && (!at.equals(clicked) || changed.id().equals(id))) {
                DisplayCarriers.updateState(at, id, changed.state());
                bridge.keepPlacedState(at, changed.state());
            }
        }
        if (result.placements().size() == 2 && placeProjectedDoor(clicked.getWorld(), result.placements())) {
            for (LiveBridge.Placement half : result.placements()) {
                bridge.keepPlacedState(clicked.getWorld().getBlockAt(half.x(), half.y(), half.z()), half.state());
            }
            applyLayerInventoryLater(player, bridge, result.state(), before);
            log.info("[cim-screen] " + player.getName() + " placed both halves of " + result.placements().getFirst().id());
            return Use.ACTED;
        }
        // Every block the layer's use placed or removed goes into Paper's world (the layer is the authority for the
        // whole click); a refused plan leaves the world as it was and the click falls through as before.
        boolean did = !result.placements().isEmpty() && applyPlacements(player, bridge, clicked, result);
        if (result.state().open()) {
            // A menu the clicked carrier's own use opened is the block's (its capture is keyed by block:);
            // any other menu is the held item's.
            String opener = clickedId != null ? "block:" + clickedId
                    : "item:" + itemId(player.getInventory().getItemInMainHand());
            did |= openLive(player, result.state(), opener);
        } else {
            // What the layer's use consumed or put down is the truth: the inventory follows it, after this event.
            // A use that placed nothing and was not the block's own (hand crank on a plain block, bone meal on a
            // sapling) still spends the held item in the layer; without this resync Paper kept the stack (hand-triage 32/38).
            applyLayerInventoryLater(player, bridge, result.state(), before);
        }
        // A click the clicked mod block's own code took (a depot's item, a strip) is this click's
        // use: the vanilla use of the same click is not run on top of it.
        if (did || result.blockActed()) {
            return Use.ACTED;
        }
        return Use.IDLE;
    }

    /**
     * The layer's inventory lands on the next tick, after the interact event that caused it has finished, then the
     * client gets a container resync so its view of the stack is the server's (a survival client predicts the
     * placement and the decrement; a cancelled use sends no slot update of its own).
     */
    private void applyLayerInventoryLater(Player player, LiveBridge bridge, LiveBridge.State state,
                                          ItemStack[] before) {
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            // Only the slots the layer changed are written: a vanilla pickup made this tick is not overwritten.
            bridge.applyInventoryChanged(player, state, before);
            player.updateInventory();
        });
    }

    private final Map<Block, List<DoorCollision.Proxy>> doorCollision = new HashMap<>();
    private final Map<UUID, Block> doorShells = new HashMap<>();

    private void removeDoorCollision(Block block) {
        var proxies = doorCollision.remove(block);
        if (proxies != null) {
            for (var proxy : proxies) {
                doorShells.remove(proxy.shell().getUniqueId());
                proxy.remove();
            }
        }
    }

    private boolean updateDoorCollision(Block block) {
        var shape = doorOutline(block);
        if (shape == null) {
            return false;
        }
        try {
            var replacement = DoorCollision.spawn(block, shape.collision());
            removeDoorCollision(block);
            doorCollision.put(block, replacement);
            for (var proxy : replacement) {
                doorShells.put(proxy.shell().getUniqueId(), block);
            }
            return true;
        } catch (RuntimeException failure) {
            log.warning("[cim-screen] Door collision at " + block.getLocation() + ": " + failure.getMessage());
            return false;
        }
    }

    private void refreshDoorCollision() {
        for (Block block : List.copyOf(doorCollision.keySet())) {
            if (!isDoorTargetChunkLoaded(block) || block.getType() != Material.LIGHT || projectedDoor(block) == null) {
                removeDoorCollision(block);
            } else if (doorCollision.get(block).stream().anyMatch(proxy -> !proxy.shell().isValid()
                    || proxy.shell().getVehicle() != proxy.mount())) {
                updateDoorCollision(block);
            }
        }
    }

    private boolean useProjectedDoor(Player player, Block block, String id, org.bukkit.block.BlockFace face) {
        var door = doorData(block);
        Block bottom = door.getHalf() == org.bukkit.block.data.Bisected.Half.BOTTOM
                ? block : otherDoorHalf(block, door);
        Block top = bottom.getRelative(org.bukkit.block.BlockFace.UP);
        LiveBridge bridge = liveReady();
        if (bridge == null || !id.equals(projectedDoor(bottom)) || !id.equals(projectedDoor(top))) {
            return false;
        }
        if (!movingDoors.contains(bottom.getLocation())) {
            Boolean open = bridge.useDoor(player, bottom, nativeDoorState(bottom), nativeDoorState(top), face);
            if (open != null && open != door.isOpen()) {
                animateProjectedDoor(bottom, top, id, open);
            }
        }
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDoorShellUse(org.bukkit.event.player.PlayerInteractEntityEvent event) {
        if (!doorShells.containsKey(event.getRightClicked().getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (event.getHand() != EquipmentSlot.HAND || player.isSneaking() || busy.test(player)) {
            return;
        }
        DoorTarget target = doorTarget(player);
        if (target != null) {
            useProjectedDoor(player, target.block(), projectedDoor(target.block()), target.face());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDoorShellAttack(io.papermc.paper.event.player.PrePlayerAttackEntityEvent event) {
        if (!doorShells.containsKey(event.getAttacked().getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (busy.test(player) || player.getGameMode() == org.bukkit.GameMode.ADVENTURE
                || player.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
            return;
        }
        DoorTarget target = doorTarget(player);
        if (target != null && target.block().getType() == Material.LIGHT
                && target.block().equals(doorShells.get(event.getAttacked().getUniqueId()))) {
            var block = target.block();
            var breaking = new org.bukkit.event.block.BlockBreakEvent(block, player);
            if (breaking.callEvent()) {
                block.setType(Material.AIR, false);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDoorAnchorPlace(org.bukkit.event.block.BlockPlaceEvent event) {
        var replaced = event.getBlockReplacedState();
        if (replaced.getType() == Material.LIGHT && storedDoorState(replaced.getBlock()) != null) {
            event.setCancelled(true);
        }
    }

    private final Map<String, ProjectedDoorOutline> doorOutlines = new java.util.HashMap<>();
    private final java.util.Set<String> missingDoorShapes = new java.util.HashSet<>();

    private record DoorTarget(Block block, org.bukkit.block.BlockFace face, ProjectedDoorOutline outline) {
    }

    private final Map<UUID, DoorOutlineView> doorOutlineViews = new java.util.HashMap<>();

    private record DoorOutlineView(Block block, ProjectedDoorOutline outline,
                                   List<org.bukkit.entity.ItemDisplay> displays) {
        void remove() {
            displays.forEach(org.bukkit.entity.Entity::remove);
        }
    }

    private void updateDoorOutline(Player player, DoorTarget target) {
        UUID id = player.getUniqueId();
        DoorOutlineView view = doorOutlineViews.get(id);
        if (view != null) {
            if (target != null && view.block().equals(target.block()) && view.outline() == target.outline()) {
                return;
            }
            doorOutlineViews.remove(id);
            view.remove();
        }
        if (target != null) {
            doorOutlineViews.put(id, new DoorOutlineView(target.block(), target.outline(),
                    target.outline().show(plugin, player, target.block())));
        }
    }

    private ProjectedDoorOutline doorOutline(Block block) {
        LiveBridge bridge = live;
        if (bridge == null) {
            return null;
        }
        return doorOutlines.computeIfAbsent(nativeDoorState(block), state -> {
            if (!LiveBridge.ready()) {
                return null;
            }
            String reply = bridge.doorOutline(state);
            ProjectedDoorOutline outline = ProjectedDoorOutline.parse(reply);
            if (outline == null && missingDoorShapes.add(state)) {
                log.warning("[cim-screen] Could not load native door shape for " + state + ": " + reply);
            }
            return outline;
        });
    }

    private static double blockReach(Player player) {
        var attribute = player.getAttribute(org.bukkit.attribute.Attribute.BLOCK_INTERACTION_RANGE);
        return attribute == null ? 4.5 : attribute.getValue();
    }

    private DoorTarget doorTarget(Player player) {
        double reach = blockReach(player);
        if (reach <= 0) {
            return null;
        }
        var eye = player.getEyeLocation();
        var origin = eye.toVector();
        var direction = eye.getDirection();
        var blocks = new org.bukkit.util.BlockIterator(eye, 0, (int) Math.ceil(reach));
        var checked = new java.util.HashSet<Block>();
        DoorTarget target = null;
        double bestDistanceSquared = reach * reach;
        double obstructionSquared = Double.POSITIVE_INFINITY;
        while (blocks.hasNext()) {
            Block block = blocks.next();
            if (!isDoorTargetChunkLoaded(block)) {
                break;
            }
            if (projectedDoor(block) == null && !block.getType().isAir()) {
                var hit = block.rayTrace(eye, direction, reach, org.bukkit.FluidCollisionMode.NEVER);
                if (hit != null) {
                    obstructionSquared = Math.min(obstructionSquared, hit.getHitPosition().distanceSquared(origin));
                }
            }
            // A native open door can extend from its anchor into an adjacent horizontal cell.
            for (org.bukkit.block.BlockFace offset : DOOR_TARGET_OFFSETS) {
                Block candidate = block.getRelative(offset);
                if (!isDoorTargetChunkLoaded(candidate) || !checked.add(candidate) || projectedDoor(candidate) == null) {
                    continue;
                }
                ProjectedDoorOutline outline = doorOutline(candidate);
                var hit = outline == null ? null : outline.trace(candidate, eye, reach);
                if (hit != null) {
                    double distanceSquared = hit.getHitPosition().add(candidate.getLocation().toVector())
                            .distanceSquared(origin);
                    if (distanceSquared <= bestDistanceSquared) {
                        bestDistanceSquared = distanceSquared;
                        target = new DoorTarget(candidate, hit.getHitBlockFace(), outline);
                    }
                }
            }
        }
        return bestDistanceSquared < obstructionSquared ? target : null;
    }

    private static final List<org.bukkit.block.BlockFace> DOOR_TARGET_OFFSETS = List.of(
            org.bukkit.block.BlockFace.SELF, org.bukkit.block.BlockFace.NORTH, org.bukkit.block.BlockFace.SOUTH,
            org.bukkit.block.BlockFace.WEST, org.bukkit.block.BlockFace.EAST);

    private static boolean isDoorTargetChunkLoaded(Block block) {
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4);
    }

    private final java.util.Set<org.bukkit.Location> movingDoors = new java.util.HashSet<>();

    private List<org.bukkit.entity.ItemDisplay> spawnDoorPanels(Block bottom, String id, float progress) {
        var door = doorData(bottom);
        var location = bottom.getLocation();
        removeDoorPanels(bottom);
        var panels = new ArrayList<org.bukkit.entity.ItemDisplay>(2);
        boolean right = door.getHinge() == org.bukkit.block.data.type.Door.Hinge.RIGHT;
        for (boolean first : List.of(true, false)) {
            String side = usesSlidingDoor(id) ? (first ? "lower" : "upper")
                    : (first ^ right ? "left" : "right");
            var stack = new ItemStack(Material.PAPER);
            stack.editMeta(meta -> meta.setItemModel(new org.bukkit.NamespacedKey(
                    "c-imagine", "_door/" + id.replace(':', '/') + "/" + side)));
            panels.add(bottom.getWorld().spawn(location.clone().add(0.5, 0.5, 0.5),
                    org.bukkit.entity.ItemDisplay.class, panel -> {
                        panel.setItemStack(stack);
                        panel.setItemDisplayTransform(org.bukkit.entity.ItemDisplay.ItemDisplayTransform.NONE);
                        panel.setInterpolationDuration(1);
                        panel.addScoreboardTag(doorPanelTag(bottom));
                        panel.setTransformationMatrix(doorPanelTransform(id, door, first, progress));
                    }));
        }
        return panels;
    }

    private void animateProjectedDoor(Block bottom, Block top, String id, boolean open) {
        var door = doorData(bottom);
        var location = bottom.getLocation();
        movingDoors.add(location);
        var panels = spawnDoorPanels(bottom, id, open ? 0 : 1);
        if (open) {
            setProjectedDoorOpen(bottom, top, true);
        }
        new org.bukkit.scheduler.BukkitRunnable() {
            private int tick;

            @Override
            public void run() {
                if (!id.equals(projectedDoor(bottom)) || !id.equals(projectedDoor(top))) {
                    panels.forEach(org.bukkit.entity.Entity::remove);
                    movingDoors.remove(location);
                    cancel();
                    return;
                }
                float step = Math.min(1, ++tick * 0.15f);
                float progress = open ? step : 1 - step;
                for (int i = 0; i < panels.size(); i++) {
                    var panel = panels.get(i);
                    panel.setInterpolationDelay(0);
                    panel.setTransformationMatrix(doorPanelTransform(id, door, i == 0, progress));
                }
                if (step == 1) {
                    if (!open) {
                        setProjectedDoorOpen(bottom, top, false);
                    }
                    movingDoors.remove(location);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 1, 1);
    }

    private static String doorPanelTag(Block bottom) {
        return "cim-door:" + bottom.getX() + ":" + bottom.getY() + ":" + bottom.getZ();
    }

    private static void removeDoorPanels(Block bottom) {
        String tag = doorPanelTag(bottom);
        for (var entity : bottom.getChunk().getEntities()) {
            if (entity.getScoreboardTags().contains(tag)) {
                entity.remove();
            }
        }
    }

    private void setProjectedDoorOpen(Block bottom, Block top, boolean open) {
        for (Block half : List.of(bottom, top)) {
            String state = nativeDoorState(half)
                    .replaceFirst("open=(true|false)", "open=" + open)
                    .replaceFirst("visible=(true|false)", "visible=" + !open);
            rememberDoor(half, state);
            if (half.getType() == Material.LIGHT) {
                updateDoorCollision(half);
            } else {
                half.setBlockData(projectedDoorData(projectedDoor(half), state), false);
            }
        }
    }

    private boolean usesSlidingDoor(String id) {
        return plugin instanceof dev.cim.paper.CimPlugin cim && cim.isSlidingDoorProjection(id);
    }

    private org.joml.Matrix4f doorPanelTransform(String id, org.bukkit.block.data.type.Door door,
                                                boolean first, float progress) {
        boolean rightHinge = door.getHinge() == org.bukkit.block.data.type.Door.Hinge.RIGHT;
        return usesSlidingDoor(id)
                ? DoorPanelTransform.sliding(door.getFacing(), rightHinge, first, progress)
                : DoorPanelTransform.matrix(door.getFacing(), rightHinge, first, progress);
    }

    private static final org.bukkit.NamespacedKey DOOR_MIGRATION_KEY =
            new org.bukkit.NamespacedKey("cim", "door_projection_migrated");
    private final String legacyDoorId = System.getProperty("cim.f2v.legacyDoorId", "");

    private void migrateLegacyDoors(org.bukkit.Chunk chunk) {
        if (legacyDoorId.isEmpty() || !(plugin instanceof dev.cim.paper.CimPlugin cim)
                || !cim.hasDoorProjection(legacyDoorId)
                || chunk.getPersistentDataContainer().has(DOOR_MIGRATION_KEY)) {
            return;
        }
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
            if (!chunk.isLoaded() || chunk.getPersistentDataContainer().has(DOOR_MIGRATION_KEY)) {
                return;
            }
            if (containsLegacyDoorCarrier(chunk)) {
                var world = chunk.getWorld();
                var snapshot = chunk.getChunkSnapshot(false, false, false);
                for (int y = world.getMinHeight(); y < world.getMaxHeight() - 1; y++) {
                    for (int x = 0; x < 16; x++) {
                        for (int z = 0; z < 16; z++) {
                            if (snapshot.getBlockData(x, y, z) instanceof org.bukkit.block.data.type.Door door
                                    && door.getMaterial() == Material.IRON_DOOR
                                    && door.getHalf() == org.bukkit.block.data.Bisected.Half.BOTTOM
                                    && door.isOpen() != door.isPowered()) {
                                migrateLegacyDoor(chunk.getBlock(x, y, z), door);
                            }
                        }
                    }
                }
            }
            chunk.getPersistentDataContainer().set(DOOR_MIGRATION_KEY,
                    org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
            restoreDoorAnchors(chunk);
        });
    }

    private static boolean containsLegacyDoorCarrier(org.bukkit.Chunk chunk) {
        var door = (org.bukkit.block.data.type.Door) Material.IRON_DOOR.createBlockData();
        for (var facing : door.getFaces()) {
            door.setFacing(facing);
            for (var hinge : org.bukkit.block.data.type.Door.Hinge.values()) {
                door.setHinge(hinge);
                for (boolean open : List.of(false, true)) {
                    door.setOpen(open);
                    door.setPowered(!open);
                    if (chunk.contains(door)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private void migrateLegacyDoor(Block bottom, org.bukkit.block.data.type.Door data) {
        Block top = otherDoorHalf(bottom, data);
        if (projectedDoor(bottom) == null && projectedDoor(top) == null
                && top.getBlockData() instanceof org.bukkit.block.data.type.Door upper
                && upper.getMaterial() == Material.IRON_DOOR
                && upper.getHalf() == org.bukkit.block.data.Bisected.Half.TOP
                && upper.getFacing() == data.getFacing() && upper.getHinge() == data.getHinge()
                && upper.isOpen() == data.isOpen() && upper.isPowered() == data.isPowered()) {
            rememberDoor(bottom, legacyDoorState(bottom));
            rememberDoor(top, legacyDoorState(top));
            spawnDoorPanels(bottom, legacyDoorId, data.isOpen() ? 1 : 0);
        }
    }

    private void restoreDoorAnchors(org.bukkit.Chunk chunk) {
        if (chunk.getPersistentDataContainer().getKeys().stream().noneMatch(ScreenHud::isDoorStateKey)) {
            return;
        }
        org.bukkit.Bukkit.getScheduler().runTask(plugin, new Runnable() {
            @Override
            public void run() {
                if (!chunk.isLoaded()) {
                    return;
                }
                if (liveReady() == null) {
                    org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, this, 20);
                    return;
                }
                for (var key : chunk.getPersistentDataContainer().getKeys()) {
                    if (!isDoorStateKey(key)) {
                        continue;
                    }
                    String[] coordinates = key.getKey().substring("door_".length()).split("_");
                    Block block = chunk.getWorld().getBlockAt(Integer.parseInt(coordinates[0]),
                            Integer.parseInt(coordinates[1]), Integer.parseInt(coordinates[2]));
                    if (projectedDoor(block) != null && !doorCollision.containsKey(block) && updateDoorCollision(block)) {
                        block.setBlockData(doorAnchor(), false);
                    }
                }
            }
        });
    }

    private static boolean isDoorStateKey(org.bukkit.NamespacedKey key) {
        return key.getNamespace().equals("cim") && key.getKey().matches("door_-?\\d+_-?\\d+_-?\\d+");
    }

    private static org.bukkit.block.data.BlockData doorAnchor() {
        return org.bukkit.Bukkit.createBlockData("minecraft:light[level=0]");
    }

    private String projectedDoor(Block block) {
        if (block == null || (block.getType() != Material.LIGHT && block.getType() != Material.IRON_DOOR)) {
            return null;
        }
        String state = storedDoorState(block);
        return state == null ? null : state.substring(0, state.indexOf('['));
    }

    private org.bukkit.block.data.type.Door doorData(Block block) {
        return projectedDoorData(projectedDoor(block), nativeDoorState(block));
    }

    private String legacyDoorState(Block block) {
        var door = (org.bukkit.block.data.type.Door) block.getBlockData();
        return door.getAsString().replace("minecraft:iron_door", legacyDoorId)
                .replaceFirst("powered=(true|false)", "powered=false")
                .replace("]", ",visible=" + !door.isOpen() + "]");
    }

    private static String nativeDoorState(Block block) {
        String stored = storedDoorState(block);
        if (block.getBlockData() instanceof org.bukkit.block.data.type.Door door) {
            return stored.replaceFirst("open=(true|false)", "open=" + door.isOpen())
                    .replaceFirst("visible=(true|false)", "visible=" + !door.isOpen());
        }
        return stored;
    }

    private static String storedDoorState(Block block) {
        return block.getChunk().getPersistentDataContainer().get(doorKey(block),
                org.bukkit.persistence.PersistentDataType.STRING);
    }

    private static org.bukkit.NamespacedKey doorKey(Block block) {
        return new org.bukkit.NamespacedKey("cim", "door_" + block.getX() + "_" + block.getY() + "_" + block.getZ());
    }

    private static void rememberDoor(Block block, String state) {
        block.getChunk().getPersistentDataContainer().set(doorKey(block),
                org.bukkit.persistence.PersistentDataType.STRING, state);
    }

    private static void forgetDoor(Block block) {
        block.getChunk().getPersistentDataContainer().remove(doorKey(block));
    }

    private boolean placeProjectedDoor(org.bukkit.World world, List<LiveBridge.Placement> placements) {
        String id = placements.getFirst().id();
        if (!(plugin instanceof dev.cim.paper.CimPlugin cim) || !cim.hasDoorProjection(id)
                || placements.stream().anyMatch(p -> !id.equals(p.id()))) {
            return false;
        }
        var lower = placements.stream().filter(p -> p.state().contains("half=lower")).findFirst().orElse(null);
        var upper = placements.stream().filter(p -> p.state().contains("half=upper")).findFirst().orElse(null);
        if (lower == null || upper == null || lower.x() != upper.x() || lower.y() + 1 != upper.y()
                || lower.z() != upper.z() || lower.y() < world.getMinHeight() || upper.y() >= world.getMaxHeight()) {
            return false;
        }
        Block bottom = world.getBlockAt(lower.x(), lower.y(), lower.z());
        Block top = world.getBlockAt(upper.x(), upper.y(), upper.z());
        if (!bottom.isReplaceable() || !top.isReplaceable()
                || projectedDoor(bottom) != null || projectedDoor(top) != null) {
            return false;
        }
        var bottomData = projectedDoorData(id, lower.state());
        var topData = projectedDoorData(id, upper.state());
        if (bottomData == null || topData == null) {
            return false;
        }
        var previousBottom = bottom.getBlockData();
        var previousTop = top.getBlockData();
        bottom.setBlockData(doorAnchor(), false);
        top.setBlockData(doorAnchor(), false);
        rememberDoor(bottom, lower.state());
        rememberDoor(top, upper.state());
        if (!updateDoorCollision(bottom) || !updateDoorCollision(top)) {
            removeDoorCollision(bottom);
            removeDoorCollision(top);
            forgetDoor(bottom);
            forgetDoor(top);
            bottom.setBlockData(previousBottom, false);
            top.setBlockData(previousTop, false);
            return false;
        }
        spawnDoorPanels(bottom, id, bottomData.isOpen() ? 1 : 0);
        return true;
    }

    private static org.bukkit.block.data.type.Door projectedDoorData(String id, String state) {
        try {
            return (org.bukkit.block.data.type.Door) org.bukkit.Bukkit.createBlockData(
                    "minecraft:iron_door" + state.substring(id.length())
                            .replaceFirst(",?visible=(true|false)", "")
                            .replaceFirst("powered=(true|false)", "powered=" + !state.contains("open=true")));
        } catch (IllegalArgumentException invalidState) {
            return null;
        }
    }

    private static Block otherDoorHalf(Block block, org.bukkit.block.data.type.Door door) {
        return block.getRelative(door.getHalf() == org.bukkit.block.data.Bisected.Half.BOTTOM
                ? org.bukkit.block.BlockFace.UP : org.bukkit.block.BlockFace.DOWN);
    }

    private ScreenPack.Scene sceneForOpener(String opener) {
        for (GuiCaptures.Capture c : captures.values()) {
            if (c.openers().contains(opener)) {
                return sceneFor(c.menuId(), c.menuClass());
            }
        }
        return null;
    }

    /** Live menus already logged their screen source (once per menu id). */
    private final java.util.Set<String> sourceLogged = new java.util.HashSet<>();

    /**
     * The screen of a live menu, in this order: a capture by the registry id; a capture whose
     * openers name the click; then a scene by the menu CLASS the layer reports (the scan rows
     * carry it), a capture of that class before a scanned guess. Null when none matches.
     * Pure: the selftest holds the order.
     */
    static ScreenPack.Scene resolveLiveScene(String menuType, String menuClass, String opener,
            List<ScreenPack.Scene> scenes, Map<String, GuiCaptures.Capture> captures) {
        ScreenPack.Scene own = scenes.stream().filter(s -> s.className().equals(menuType)).findFirst().orElse(null);
        if (own != null && isCaptured(own, captures)) {
            return own;
        }
        if (opener != null) {
            for (GuiCaptures.Capture c : captures.values()) {
                if (c.openers().contains(opener)) {
                    ScreenPack.Scene s = sceneOf(scenes, c.menuId(), c.menuClass());
                    if (s != null) {
                        return s;
                    }
                }
            }
        }
        if (menuClass == null) {
            return null;
        }
        String wanted = menuClass.replace('.', '/');
        ScreenPack.Scene scanned = null;
        for (ScreenPack.Scene s : scenes) {
            if (!wanted.equals(s.menu())) {
                continue;
            }
            if (isCaptured(s, captures)) {
                return s;
            }
            if (scanned == null) {
                scanned = s;
            }
        }
        return scanned;
    }

    /** True when the scene has a capture: the pack's captured art, or a GUI capture of it. */
    static boolean isCaptured(ScreenPack.Scene scene, Map<String, GuiCaptures.Capture> captures) {
        return scene.captured() != null || captures.containsKey(scene.className())
                || (scene.menu() != null && captures.values().stream().anyMatch(c -> scene.menu().equals(c.menuClass())));
    }

    /** A scene by its own id, else by its menu class (the slash form the scan uses). */
    static ScreenPack.Scene sceneOf(List<ScreenPack.Scene> scenes, String menuId, String menuClass) {
        ScreenPack.Scene own = scenes.stream().filter(s -> s.className().equals(menuId)).findFirst().orElse(null);
        if (own != null || menuClass == null) {
            return own;
        }
        String wanted = menuClass.replace('.', '/');
        return scenes.stream().filter(s -> wanted.equals(s.menu())).findFirst().orElse(null);
    }

    /** The layer's slots of a live menu as a capture: the slots a scanned scene draws and clicks. */
    static GuiCaptures.Capture liveCapture(LiveBridge.State state) {
        List<GuiCaptures.Slot> slots = new ArrayList<>();
        for (LiveBridge.Slot l : state.slots()) {
            slots.add(new GuiCaptures.Slot(l.x(), l.y(), l.player(), l.containerSlot(), l.menuIndex()));
        }
        return new GuiCaptures.Capture(state.menuType(), state.menuClass(), null, List.of(), slots);
    }

    /** {@code minecraft:note_block[instrument=harp,note=5,...]} to {@code harp:5}; a mushroom host to {@code host:111111}. */
    static String carrierKey(String state) {
        return F2vPack.carrierKeyOf(state);
    }

    @EventHandler
    public void onSneak(PlayerToggleSneakEvent event) {
        if (event.isSneaking()) {
            close(event.getPlayer());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        updateDoorOutline(event.getPlayer(), null);
        close(event.getPlayer());
        endDigging(event.getPlayer());
        moddedUseTick.remove(event.getPlayer().getUniqueId());
    }

    /**
     * Ways a session ends when the server's own view ends. A live menu's container closed by the client
     * (ESC, the inventory key) has already run its removed() and its give-back, so the session is only
     * dropped; anything else is closed as a sneak or a quit closes it, which gives the held items back.
     */
    enum EndWay { NONE, DROP, CLOSE }

    static EndWay endWay(boolean hasSession, boolean live, boolean vanillaClosed) {
        if (!hasSession) {
            return EndWay.NONE;
        }
        return vanillaClosed && live ? EndWay.DROP : EndWay.CLOSE;
    }

    /**
     * A vanilla container close (ESC, the inventory key, a teleport) never reaches this class otherwise. A session
     * left behind keeps the camera seated and the view frozen and swallows every right click and swing until a
     * sneak, so the server's close ends it here.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        Session s = open.get(player.getUniqueId());
        switch (endWay(s != null, s != null && s.live, true)) {
            case DROP -> {
                open.remove(player.getUniqueId());
                if (camera != null) {
                    camera.release(player, "screen");
                }
                log.info("[cim-screen] " + player.getName() + " closed the live menu on the server; session ended");
            }
            case CLOSE -> close(player);
            case NONE -> { }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        close(event.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        close(event.getPlayer());
    }

    private static int check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        return ok ? 0 : 1;
    }

    /** {@code ScreenHud --selftest}. */
    public static void main(String[] args) {
        int bad = 0;
        Pointer p = new Pointer(300, 170, 179f, 0f);
        bad += check(p.x() == 0 && p.y() == 0, "the pointer starts centred");
        p.look(-179f, 0f);
        bad += check(p.x() == 12, "crossing the yaw seam is a 2 degree move: " + p.x());
        p.look(-179f, 10f);
        bad += check(p.y() == 60, "looking down moves the pointer down: " + p.y());
        p.look(-179f, 90f);
        bad += check(p.y() == 170, "the pointer stops at the edge: " + p.y());
        p.look(-179f, 60f);
        bad += check(p.y() == -10, "it leaves the edge as soon as the look reverses: " + p.y());
        // Honest arrival (agent-78 L0): seam crossing plus a mid-flight pitch reversal ends in a given rect.
        Pointer seam = new Pointer(210, 118, 175f, 0f);
        seam.look(-175f, 5f);
        seam.look(-170f, -5f);
        bad += check(seam.x() == 90 && seam.y() == -30,
                "seam cross + pitch reversal lands at 90,-30: " + seam.x() + "," + seam.y());
        // anglesTo round-trip: fractional-px deltas and a sub-pixel start land exactly after one look.
        Pointer frac = new Pointer(210, 118, 0f, 0f);
        float[] fa = frac.anglesTo(61, 37);
        frac.look(fa[0], fa[1]);
        bad += check(frac.x() == 61 && frac.y() == 37, "anglesTo lands 61,37 in one look: " + frac.x() + "," + frac.y());
        Pointer sub = new Pointer(210, 118, 0f, 0f);
        sub.look(0.1f, 0.1f);
        float[] sa = sub.anglesTo(-45, -30);
        sub.look(sa[0], sa[1]);
        bad += check(sub.x() == -45 && sub.y() == -30,
                "anglesTo from a sub-pixel start lands -45,-30: " + sub.x() + "," + sub.y());
        Pointer edge = new Pointer(210, 118, 179f, 0f);
        float[] ea = edge.anglesTo(210, -118);
        edge.look(ea[0], ea[1]);
        bad += check(edge.x() == 210 && edge.y() == -118,
                "anglesTo lands the ±edge target 210,-118: " + edge.x() + "," + edge.y());
        bad += check(edge.reachable(210, 118) && !edge.reachable(211, 0) && !edge.reachable(0, 119)
                && !edge.reachable(-211, 0),
                "targets past ±half are reported unreachable, not clamped silently");
        Pointer clamped = new Pointer(210, 118, 0f, 80f);
        float[] ca = clamped.anglesTo(0, 118);
        bad += check(ca[1] == 90f, "anglesTo clamps pitch at 90 instead of overshooting: " + ca[1]);
        Pointer sync = new Pointer(210, 118, 10f, 5f);
        float[] ya = sync.anglesTo(-77, 44);
        sync.look(ya[0], ya[1]);
        int syncX = sync.x();
        int syncY = sync.y();
        sync.look(ya[0], ya[1]);
        bad += check(syncX == -77 && syncY == 44 && sync.x() == syncX && sync.y() == syncY,
                "after the synced look, re-integrating the player look is a no-op: " + sync.x() + "," + sync.y());
        bad += check(carrierKey("minecraft:note_block[instrument=trumpet_exposed,note=12,powered=false]")
                .equals("trumpet_exposed:12"), "carrier key reads a real state string");
        bad += check("harp:6".equals(steppedKey("minecraft:note_block[instrument=harp,note=5,powered=true]")),
                "a right-click steps the note up by one");
        bad += check("harp:0".equals(steppedKey("minecraft:note_block[instrument=harp,note=24,powered=false]")),
                "the note wraps from 24 to 0 as vanilla does");
        bad += check(steppedKey("minecraft:note_block") == null, "an unreadable state steps to nothing");
        bad += check("brown_mushroom_block:100000".equals(carrierKey(
                "minecraft:brown_mushroom_block[north=true,east=false,south=false,west=false,up=false,down=false]")),
                "a mushroom host's state reads its face key");
        bad += check(steppedKey("minecraft:brown_mushroom_block[north=true,east=true,south=true,west=true,up=true,down=false]") == null,
                "a mushroom carrier never steps as a note block");
        bad += check(isCarrierType(Material.MUSHROOM_STEM) && !isCarrierType(Material.STONE),
                "the mushroom hosts are carrier types, stone is not");
        bad += check(isCarrierType(Material.LIGHT) && DisplayCarriers.isDisplayCarrier(Material.LIGHT)
                && !DisplayCarriers.isDisplayCarrier(Material.MUSHROOM_STEM),
                "the yielded light holder is a carrier and a display carrier, a mushroom host is not (14-e350)");
        // A mod block's item never carries as its block stand-in: breaking create:andesite_casing dropped note_block.
        bad += check(itemCarrierHost(Material.NOTE_BLOCK) == Material.PAPER
                && itemCarrierHost(Material.BROWN_MUSHROOM_BLOCK) == Material.PAPER
                && itemCarrierHost(Material.BARRIER) == Material.PAPER
                && itemCarrierHost(Material.LIGHT) == Material.PAPER
                && itemCarrierHost(Material.PAPER) == Material.PAPER
                && itemCarrierHost(Material.IRON_PICKAXE) == Material.IRON_PICKAXE,
                "a block carrier carries a mod item as paper; a vanilla item host stays");
        // Breaking a mod block: a creative player gets nothing; survival and adventure get the layer's loot.
        bad += check(!breakDrops(org.bukkit.GameMode.CREATIVE) && breakDrops(org.bukkit.GameMode.SURVIVAL)
                && breakDrops(org.bukkit.GameMode.ADVENTURE), "a creative break spawns no drops");
        GuiCaptures.Capture c = GuiCaptures.parse(List.of(
                "cell\tx\ty\tz\tmenu\tnote",
                "cell\t1\t2\t3\tcreate:filter\topened-by:item:create:filter\tcom.simibubi.FilterMenu",
                "title\t-\t-\t-\tcreate:filter\tList Filter",
                "opener\t-\t-\t-\tcreate:filter\titem:create:filter",
                "opener\t-\t-\t-\tcreate:filter\titem:create:other",
                "slot\t0\t23\t25\tcreate:filter\tmenu",
                "slot\t1\t38\t121\tcreate:filter\tplayer"));
        bad += check(c != null && c.menuClass().equals("com/simibubi/FilterMenu"), "capture keeps the menu class");
        bad += check(c != null && "List Filter".equals(c.title()), "capture keeps the title");
        bad += check(c != null && c.openers().size() == 2, "openers are collected once each");
        bad += check(c != null && c.slots().size() == 2 && c.slots().get(1).player(), "slots keep their owner");
        bad += check(playerIndex(0) == 9 && playerIndex(26) == 35 && playerIndex(27) == 0,
                "player slots map main inventory then hotbar");
        bad += liveResolutionSelftest();
        bad += check("air".equals(placementKind("minecraft:air")) && "air".equals(placementKind("minecraft:cave_air"))
                && "vanilla".equals(placementKind("minecraft:stone")) && "mod".equals(placementKind("create:shaft"))
                && "mod".equals(placementKind("dynamictrees:branch")),
                "a placed id is air, vanilla or mod, so the multi-placement apply knows which carrier to put");
        // A placement inside the sent neighbourhood is applied over any block (the dynamic trees rooty dirt on a
        // vanilla dirt); outside it only into a free cell; a projected door never.
        bad += check(placementAllowed(true, false, false), "a placement inside the sent neighbourhood over dirt applies");
        bad += check(placementAllowed(true, true, false), "a placement inside the neighbourhood into air applies");
        bad += check(!placementAllowed(false, false, false), "a placement outside the neighbourhood over dirt is refused");
        bad += check(placementAllowed(false, true, false), "a placement outside the neighbourhood into air applies");
        bad += check(endWay(false, false, true) == EndWay.NONE && endWay(false, true, true) == EndWay.NONE,
                "no session, nothing to end, whatever the close");
        bad += check(endWay(true, true, true) == EndWay.DROP,
                "a live menu the client closed is dropped, its own removed() already gave items back");
        bad += check(endWay(true, false, true) == EndWay.CLOSE && endWay(true, true, false) == EndWay.CLOSE,
                "a non-live session, or a close not from the server's container, closes as a sneak does");
        bad += check(!placementAllowed(true, true, true) && !placementAllowed(false, true, true),
                "a projected door cell is refused either way");
        // A ticking entry whose carrier Paper no longer holds is stale (a fill, a piston, a plugin); a carrier that
        // still stands is not. The layer's facade drops the stale cell (release gone), so the next use sees air.
        bad += check(LiveBridge.staleCarrier("dynamictrees:oak_branch", null), "a ticking block gone from Paper is stale");
        bad += check(LiveBridge.staleCarrier("dynamictrees:oak_branch", "dynamictrees:oak_sapling"),
                "a ticking block replaced by another carrier is stale");
        bad += check(!LiveBridge.staleCarrier("dynamictrees:oak_branch", "dynamictrees:oak_branch"),
                "a ticking block whose carrier still stands is kept");
        // A 3D icon's dynamic subject is the opener's block or item; a sneak prefix never reaches here.
        ScreenPack.Scene bare = new ScreenPack.Scene("com/simibubi/create/content/equipment/toolbox/ToolboxScreen",
                null, 176, 166, false, List.of(), List.of(), null);
        Session fromBlock = new Session(bare, null, new Pointer(0, 0, 0, 0));
        fromBlock.opener = "block:create:brown_toolbox";
        Session fromItem = new Session(bare, null, new Pointer(0, 0, 0, 0));
        fromItem.opener = "item:create:wrench";
        Session fromOther = new Session(bare, null, new Pointer(0, 0, 0, 0));
        fromOther.opener = "place+item:create:wrench";
        bad += check("create:brown_toolbox".equals(fromBlock.openerItem())
                && "create:wrench".equals(fromItem.openerItem()) && fromOther.openerItem() == null
                && new Session(bare, null, new Pointer(0, 0, 0, 0)).openerItem() == null,
                "a dynamic 3D icon draws its opener's block or item, and nothing else");
        // The stand-in decision table (standsIn's rule, a modded BlockItem in hand on a vanilla target).
        bad += check(standsInRule(false, false), "stand-in: a non-interactive target, not sneaking: the stand-in is cancelled");
        bad += check(!standsInRule(false, true), "stand-in: an interactive target, not sneaking: vanilla takes the click");
        bad += check(standsInRule(true, true), "stand-in: sneaking places even on an interactive target");
        bad += check(standsInRule(true, false), "stand-in: sneaking on a non-interactive target places");
        // migrate batch budget: the count cap is hard, the time cap waits for one block.
        bad += check(!migrateBatchFull(0, 5_000_000L, 32, 1_000_000L), "migrate batch: an empty tick always takes one block");
        bad += check(!migrateBatchFull(31, 0, 32, 1_000_000L), "migrate batch: 31 of 32 with time to spare keeps going");
        bad += check(migrateBatchFull(32, 0, 32, 1_000_000L), "migrate batch: 32 blocks fill the tick");
        bad += check(migrateBatchFull(3, 1_000_001L, 32, 1_000_000L), "migrate batch: past the time cap after one block stops");
        bad += check(!migrateBatchFull(3, 1_000_000L, 32, 1_000_000L), "migrate batch: exactly at the time cap keeps going");
        System.out.println(bad == 0 ? "ScreenHud selftest: ALL PASS" : "ScreenHud selftest: " + bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }

    /** The live menu screen order, on synthetic scan rows, captures and layer replies. */
    private static int liveResolutionSelftest() {
        int bad = 0;
        String toolboxMenu = "com/simibubi/create/content/equipment/toolbox/ToolboxMenu";
        String toolboxClass = "com.simibubi.create.content.equipment.toolbox.ToolboxMenu";
        ScreenPack.Scene toolbox = new ScreenPack.Scene("com/simibubi/create/content/equipment/toolbox/ToolboxScreen",
                toolboxMenu, 188, 171, false, List.of(), List.of(), null);
        ScreenPack.Scene toolboxSmall = new ScreenPack.Scene("com/simibubi/create/content/equipment/toolbox/ToolboxScreen",
                toolboxMenu, 176, 108, false, List.of(), List.of(), null);
        ScreenPack.Scene table = new ScreenPack.Scene("com/simibubi/create/content/schematics/table/SchematicTableScreen",
                "com/simibubi/create/content/schematics/table/SchematicTableMenu", 214, 85, true, List.of(), List.of(), null);
        String filterMenu = "com/simibubi/create/content/logistics/filter/FilterMenu";
        ScreenPack.Scene filterScanned = new ScreenPack.Scene(
                "com/simibubi/create/content/logistics/filter/FilterScreen", filterMenu, 214, 99, true,
                List.of(), List.of(), null);
        ScreenPack.Scene filterCaptured = new ScreenPack.Scene(
                "com/simibubi/create/content/logistics/filter/FilterScreen", filterMenu, 214, 99, true,
                List.of(), List.of(), new ScreenPack.Captured(-107, -49, List.of(), Map.of(), null));
        List<ScreenPack.Scene> scanOnly = List.of(toolbox, toolboxSmall, table, filterScanned);
        Map<String, GuiCaptures.Capture> none = Map.of();

        ScreenPack.Scene r = resolveLiveScene("create:toolbox", toolboxClass, null, scanOnly, none);
        bad += check(r == toolbox, "a scanned menu resolves by its class, the first scan row");
        bad += check(!isCaptured(r, none), "a scanned scene is not a capture");
        bad += check(resolveLiveScene("create:toolbox", null, null, scanOnly, none) == null,
                "no menu class and no capture: no screen");
        bad += check(resolveLiveScene("create:nothing", "com.example.NoMenu", null, scanOnly, none) == null,
                "an unknown class has no screen");
        bad += check(resolveLiveScene("create:schematic_table",
                "com.simibubi.create.content.schematics.table.SchematicTableMenu", null, scanOnly, none) == table,
                "the schematic table resolves by its class");

        List<ScreenPack.Scene> withCapture = List.of(toolbox, filterScanned, filterCaptured);
        bad += check(resolveLiveScene("create:filter", filterClass(), null, withCapture, none) == filterCaptured,
                "a captured scene of the class wins over the scanned guess");
        bad += check(resolveLiveScene("create:filter", filterClass(), null,
                List.of(filterScanned, filterCaptured), none) == filterCaptured,
                "the order of the scene list does not change the capture-first rule");

        GuiCaptures.Capture byOpener = new GuiCaptures.Capture("create:filter", filterMenu, "List Filter",
                List.of("item:create:filter"), List.of());
        Map<String, GuiCaptures.Capture> opened = Map.of("filter", byOpener);
        bad += check(resolveLiveScene("create:other", null, "item:create:filter", List.of(filterScanned), opened)
                == filterScanned, "an opener's capture resolves its scene (here the scanned guess by class)");
        bad += check(resolveLiveScene("create:other", null, "item:create:other", List.of(filterScanned), opened) == null,
                "an opener no capture names resolves nothing without a class");

        bad += check(resolveLiveScene("create:toolbox", toolboxClass, null, List.of(toolboxSmall, toolbox), none)
                == toolboxSmall, "several scan rows of a class: the first one, as the scan lists them");

        LiveBridge.State state = new LiveBridge.State("create:toolbox", toolboxClass, List.of(
                new LiveBridge.Slot(0, false, 0, "-", 8, 20, true),
                new LiveBridge.Slot(1, true, 9, "-", 8, 97, true)), "-", new String[41], List.of(), null, null, null);
        GuiCaptures.Capture live = liveCapture(state);
        bad += check(live.slots().size() == 2 && live.slots().get(0).menuIndex() == 0
                && live.slots().get(0).x() == 8 && live.slots().get(0).y() == 20 && !live.slots().get(0).player(),
                "a live slot keeps its menu index and place");
        bad += check(live.slots().get(1).player() && live.slots().get(1).index() == 9,
                "a player slot keeps its owner and container slot");
        bad += check(toolboxMenu.equals(live.menuClass()) || toolboxClass.equals(live.menuClass()),
                "the live capture keeps the menu class");
        return bad;
    }

    private static String filterClass() {
        return "com.simibubi.create.content.logistics.filter.FilterMenu";
    }
}
