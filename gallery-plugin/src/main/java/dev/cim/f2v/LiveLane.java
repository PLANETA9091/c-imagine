package dev.cim.f2v;

// 15-e81 THE LIVE-LANE PORT — extracted line-exact from
// c-neopaper 43ca41b^ (ScreenHud's live* drivers + the CimPlugin
// runNetLeg live blocks) by scripts/f2v/port-live-lane-e81.py after
// the owner's engine refactor deleted the lane's home. The deviation
// ledger (D0-D6) is in the port script header; the audit below prints
// every applied deviation — anything outside the ledger fails the port.

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.nio.file.Path;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import java.io.IOException;
import java.nio.file.Files;

/**
 * The live lane (roadmap M6.3): a mod menu's clicks run in the mod's own
 * code in the c-imagine layer, and what comes back lands on Paper. The
 * drivers ride the layer's cimlive Function (the {@link LiveBridge}
 * protocol); the carrier maps stay empty packless and the flights ride
 * the stand-in path of {@link LiveBridge#toPaper}.
 */
public final class LiveLane implements org.bukkit.event.Listener {

    static final String LANE_PREFIX = "[c-imagine] ";

    private final Logger log;
    private org.bukkit.plugin.Plugin plugin;
    private final Map<Float, String> itemCarriers = new HashMap<>();
    private final Map<String, F2vPack.VisualItem> carrierRows = new HashMap<>();
    private final java.util.Set<String> allocatedItems = new java.util.HashSet<>();
    private final Map<String, String> blockCarriers = new HashMap<>();
    private boolean displayFamily;
    private final Map<String, F2vPack.VisualBlock> blockCarrierRows = new HashMap<>();
    private final Path modsDir;
    private final dev.cim.f2v.ItemText itemText;
    private LiveBridge live;
    private NativeDoorMotion doorMotion;
    private NativeContextLookIndex privateObservedContext;
    private NativeMining nativeMining;
    void bindNativeMining(NativeMining mining){this.nativeMining=mining;}

    private List<LiveButtons.Button> buttons;
    /**
     * F2V's scan of every mod screen's buttons and stateful widgets: a full jar scan of every
     * mod, which takes tens of seconds, so it runs once in the background from boot. The
     * server thread never waits for it (a scan on it once froze the server into its watchdog).
     */
    private final java.util.concurrent.CompletableFuture<Object[]> liveScan;

    LiveLane(Logger log, org.bukkit.plugin.Plugin plugin, Path modsDir) {
        this.log = log;
        this.plugin = plugin;
        this.modsDir = modsDir;
        itemText = new dev.cim.f2v.ItemText(modsDir, log);
        // D6-side: the old ctor set the plugin later (useCamera); the lane owns it from boot.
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
    }

    // D3 (audited cut): startLiveTick + the adoptChunk walk + logTicking —
    // the lane drives no layer tick loop; the CI flight's flat world carries
    // no carriers. The engage log line and the guard stay verbatim.
    LiveBridge live() {
        if (live == null && plugin != null && LiveBridge.available()) {
            live = new LiveBridge(plugin, this::carrier, this::itemId);
            log.info("[cim-screen] live menus: the layer's cimlive answers, mod menus run their own code");
        }
        return live;
    }

    void startNativeDoors(){doorMotion=new NativeDoorMotion(plugin,this);doorMotion.start();}
    void startNativeSourceLighting(){
        NativeLightCoordinator.start(plugin,()->java.util.Map.copyOf(blockCarriers));
        if(!NativeObservedMaterialVisual.enabled())return;
        // Already-loaded force-loaded chunks can precede the original layer,
        // so their existing block entities never get a ChunkLoad after it
        // becomes ready. Once ready, re-adopt only source-verified material
        // families, in bounded main-thread batches. Future loads retain the
        // ordinary chunk adoption path.
        new org.bukkit.scheduler.BukkitRunnable(){
            java.util.ArrayDeque<org.bukkit.Chunk> pending;
            int scanned;
            @Override public void run(){
                if(!NativeObservedMaterialVisual.enabled()){cancel();return;}
                if(!LiveBridge.ready())return;
                LiveBridge bridge=live();if(bridge==null)return;
                if(pending==null){
                    pending=new java.util.ArrayDeque<>();
                    for(org.bukkit.World world:org.bukkit.Bukkit.getWorlds())
                        for(var chunk:world.getLoadedChunks())pending.add(chunk);
                }
                for(int i=0;i<4&&!pending.isEmpty();i++){
                    var chunk=pending.removeFirst();if(!chunk.isLoaded())continue;
                    bridge.adoptChunk(chunk,b->{
                        String id=carried(b);
                        return id!=null&&NativeObservedMaterialVisual.wants(plugin,stateAt(b))?id:null;
                    });
                    scanned++;
                }
                if(pending.isEmpty()){
                    log.info("[cim-material] startup original context reconciliation scanned "+scanned+" loaded chunks");
                    cancel();
                }
            }
        }.runTaskTimer(plugin,20L,5L);
    }
    @EventHandler public void stopNativeDoors(org.bukkit.event.server.PluginDisableEvent e){if(e.getPlugin()==plugin&&doorMotion!=null)doorMotion.stop();}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void unloadNativeDoors(org.bukkit.event.world.ChunkUnloadEvent e){if(doorMotion!=null)doorMotion.unload(e.getChunk());}

    private boolean knownDisplay(String moddedId) {
        F2vPack.VisualBlock row = blockCarrierRows.get(moddedId);
        return row != null && (row.isDisplay()
                || dev.cim.f2v.PaperBridge.usesBlockDisplay(plugin, moddedId));
    }

    /** The old ScreenHud.stateAt: the kept state text a placed block carries ({@code bs_x_y_z}). */
    String stateAt(org.bukkit.block.Block block) {
        return plugin == null ? null : LiveBridge.placedState(plugin, block);
    }

    /** The old ModWorldgenDebug gate: the same {@code cim.worldgen.debug} property. */
    private static boolean worldgenDebug() {
        return Boolean.getBoolean("cim.worldgen.debug");
    }

    static Material itemCarrierHost(Material host) {
        return isCarrierType(host) ? Material.PAPER : host;
    }

    ItemStack carrier(String moddedId) {
        if (moddedId != null) {
            Material host = Material.matchMaterial(dev.cim.f2v.PaperBridge.commandItems(plugin)
                    .getOrDefault(moddedId, "minecraft:air"));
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

    public boolean liveScanDone() {
        return liveScan.isDone();
    }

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
            String existing=DisplayCarriers.idAt(at);
            if (knownDisplay(row.moddedBlockId()) && existing != null) {
                if(!existing.equals(row.moddedBlockId())||!DisplayCarriers.updateState(at,existing,p.state()))
                    DisplayCarriers.place(at,row.moddedBlockId(),p.state());
            }
            bridge.keepPlacedState(at, p.state());
        }
    }

    static boolean isCarrierType(Material type) {
        return type == Material.NOTE_BLOCK || type == Material.BROWN_MUSHROOM_BLOCK
                || type == Material.RED_MUSHROOM_BLOCK || type == Material.MUSHROOM_STEM
                || type == Material.BARRIER || type == Material.LIGHT;
    }

    String carried(Block block) {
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

    static String placementKind(String id) {
        if (id.equals("minecraft:air") || id.equals("minecraft:cave_air") || id.equals("minecraft:void_air")) {
            return "air";
        }
        return id.startsWith("minecraft:") ? "vanilla" : "mod";
    }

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

    private String projectedDoor(Block block) {
        if (block == null || (block.getType() != Material.LIGHT && block.getType() != Material.IRON_DOOR)) {
            return null;
        }
        String state = storedDoorState(block);
        return state == null ? null : state.substring(0, state.indexOf('['));
    }

    private static String storedDoorState(Block block) {
        return block.getChunk().getPersistentDataContainer().get(doorKey(block),
                org.bukkit.persistence.PersistentDataType.STRING);
    }

    private static org.bukkit.NamespacedKey doorKey(Block block) {
        return new org.bukkit.NamespacedKey("cim", "door_" + block.getX() + "_" + block.getY() + "_" + block.getZ());
    }

    static String carrierKey(String state) {
        return F2vPack.carrierKeyOf(state);
    }

    // D6 (audited): the CimPlugin.runNetLeg live blocks (CimPlugin 926-966),
    // line-exact with the enumerated rewrites; the worldgen probe and the
    // survival legs after them are cut (survival.yml drives those, pinned to
    // the pre-refactor plugin shape). The lane starts its own thread, the
    // old startNetLeg shape.
    private void drive() {
        try {
            log.info(LANE_PREFIX + "f2v net leg: armed (waiting for the protocol bot)");
            Player bot = null;
            for (int i = 0; i < 300 && bot == null; i++) {
                bot = callSync(() -> org.bukkit.Bukkit.getPlayerExact("cimbot"));
                if (bot == null) {
                    Thread.sleep(500);
                }
            }
            if (bot == null) {
                log.info(LANE_PREFIX + "f2v net leg: no bot joined within 150s (skip)");
                return;
            }
            log.info(LANE_PREFIX + "f2v net: bot joined name=" + bot.getName());
            // M6.3 end to end (live.yml): a mod item's menu run by the mod's own code in the
            // layer, for a real connected player, and the Paper inventory it leaves.
            String liveItem = System.getenv("CIM_LIVETEST");
            // The button scan runs in the background from boot; the test presses one, so it waits.
            for (int i = 0; i < 360 && liveItem != null && !liveScanDone(); i++) {
                Thread.sleep(500);
            }
            if (liveItem != null && !liveItem.isBlank()) {
                Player target = bot;
                for (String line : callSync(() -> liveSelfTest(target, liveItem.trim()))) {
                    log.info("[cim-live] paper " + line);
                }
            }
            String livePlace = System.getenv("CIM_LIVETEST_PLACE");
            if (livePlace != null && !livePlace.isBlank()) {
                Player target = bot;
                for (String line : callSync(() -> livePlaceTest(target, livePlace.trim()))) {
                    log.info("[cim-live] paper " + line);
                }
            }
            String liveBlock = System.getenv("CIM_LIVETEST_BLOCK");
            if (liveBlock != null && !liveBlock.isBlank()) {
                Player target = bot;
                for (String line : callSync(() -> liveBlockTest(target, liveBlock.trim()))) {
                    log.info("[cim-live] paper " + line);
                }
            }
            // Worldgen probe (survival.yml, boot 1): a far square of chunks is generated now, after the
            // layer's listing, and the carriers of the named mod block below y=70 are counted.
            // 14-e253: the probe loads its chunks ASYNC (the old callSync shape sync-loaded far
            // chunks on the main thread — the wedge class the survival smoke died of); the probe
            // logs its [cim-worldgen] lines itself once the square is loaded.
            String worldgenProbe = System.getenv("CIM_WORLDGEN_PROBE");
            if (worldgenProbe != null && !worldgenProbe.isBlank()) {
                PaperBridge.worldgenAwaitReady(120_000L);
                // The chunks generated before the layer answered (the spawn area) are decorated by the backfill
                // on the main thread; the probe reads the counters only once they are all done (pending=0).
                PaperBridge.worldgenAwaitBackfill(120_000L);
                String carrierId = worldgenProbe.trim();
                org.bukkit.World overworld = plugin.getServer().getWorlds().get(0);
                this.worldgenProbe.probe(overworld, carrierId, 100, 100, 3, 70);
            }
            // Survival smoke (survival.yml): a carrier placed by the mod item's own use, saved and
            // restarted, adopted again and broken. The first boot places it; the second one (phase
            // "resume") adopts it and breaks it. Off unless CIM_SURVIVAL_ITEM names the block.
            String survivalItem = System.getenv("CIM_SURVIVAL_ITEM");
            if (survivalItem != null && !survivalItem.isBlank()) {
                Player target = bot;
                String item = survivalItem.trim();
                // A player's first click waits for the layer's real server, as a real player's would.
                int waited = 0;
                while (waited < 300 && !callSync(this::liveReady)) {
                    Thread.sleep(1000);
                    waited++;
                }
                log.info("[cim-survival] layer ready after " + waited + " s: " + callSync(this::liveReady));
                if ("resume".equals(System.getenv("CIM_SURVIVAL_PHASE"))) {
                    for (String line : callSync(() -> this.survivalResume(target, item))) {
                        log.info("[cim-survival] " + line);
                    }
                    Thread.sleep(2000); // about 40 server ticks (2 s at 20 TPS): the adopted block entity ticks with no menu open
                    for (String line : callSync(() -> this.survivalBreak(target, item))) {
                        log.info("[cim-survival] " + line);
                    }
                } else {
                    for (String line : callSync(() -> this.survivalPlace(target, item))) {
                        log.info("[cim-survival] " + line);
                    }
                    Thread.sleep(2000); // about 40 server ticks (2 s at 20 TPS): the placed block entity ticks with no menu open
                    // The docs/bugs.md #9 legs (survival.yml): the placedbox collision, the full-cell
                    // law and the seat route on the live server — off unless CIM_SURVIVAL_COLLISION
                    // turns them on (the smoke's own receipts keep their shape).
                    if (System.getenv("CIM_SURVIVAL_COLLISION") != null) {
                        for (String line : callSync(() -> this.survivalCollisionPlace(target))) {
                            log.info("[cim-survival] " + line);
                        }
                        Thread.sleep(3000); // about 60 ticks (3 s at 20 TPS): the cows settle onto the shapes
                        for (String line : callSync(() -> this.survivalCollisionStand(target))) {
                            log.info("[cim-survival] " + line);
                        }
                        for (String line : callSync(() -> this.survivalCollisionCleanup(target))) {
                            log.info("[cim-survival] " + line);
                        }
                        // docs/bugs.md #17: the whole-footprint break (the door's other half goes with it).
                        for (String line : callSync(() -> this.survivalMultipart(target))) {
                            log.info("[cim-survival] " + line);
                        }
                        // docs/bugs.md #8 (15-e4): the position-keyed guard's live receipt —
                        // the drift lands, the record heals, the vanilla re-derive never runs.
                        for (String line : callSync(() -> this.survivalGuard(target))) {
                            log.info("[cim-survival] " + line);
                        }
                    }
                    for (String line : callSync(() -> this.survivalKeep(target, item))) {
                        log.info("[cim-survival] " + line);
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // D6-side (the 51552107491 receipt): the first flight's red hid its root
            // behind two wrapping levels; the walk below logs every cause in the chain,
            // so the next red names itself at the source.
            StringBuilder chain = new StringBuilder(String.valueOf(e));
            for (Throwable c = e.getCause(); c != null; c = c.getCause()) {
                chain.append(" <- ").append(c);
            }
            log.warning(LANE_PREFIX + "f2v net leg: failed: " + chain);
        }
    }

    /** Starts the lane's driver thread (the old startNetLeg shape). */
    void start() {
        Thread leg = new Thread(this::drive, "cim-live-lane");
        leg.setDaemon(true);
        leg.start();
    }

    /** The lane's main-thread hop — the old CimPlugin.callSync body, the
     *  lane's plugin in the scheduler seat. */
    private <T> T callSync(java.util.function.Supplier<T> op) {
        if (org.bukkit.Bukkit.isPrimaryThread()) {
            return op.get();
        }
        try {
            return org.bukkit.Bukkit.getScheduler().callSyncMethod(plugin, op::get).get();
        } catch (java.util.concurrent.CompletionException e) {
            Throwable c = e.getCause() == null ? e : e.getCause();
            throw new IllegalStateException("live lane main-thread hop failed: " + c, c);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("live lane main-thread hop interrupted", e);
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable c = e.getCause() == null ? e : e.getCause();
            throw new IllegalStateException("live lane main-thread hop failed: " + c, c);
        }
    }

// ---- 15-e85 THE SURVIVAL LANE's own fields (line-exact from ScreenHud) ----

private static final int NOTE_MAX = 24;

/** The layered-use verdict the old ScreenHud carried (the Use enum, line-exact shape). */
private enum Use { IDLE, ACTED }

/** The worldgen probe the lane boots (the ported ModWorldgen.probe, D12). */
private WorldgenProbe worldgenProbe;

/** The carrier rows load: once, from the walk's f2v files (the old constructor's call). */
private boolean carriersRead;
private boolean integrateWorldgen;

void readCarriersOnce() { readCarriersOnce(true); }
void readCarriersOnce(boolean worldgen) {
    if (carriersRead) {
        return;
    }
    carriersRead = true;
    try {
        readCarriers(java.nio.file.Path.of(System.getProperty("user.dir"), "c-imagine", "f2v"));
    } catch (Exception e) {
        log.warning(LANE_PREFIX + "carrier read failed: " + e);
    }
    integrateWorldgen=worldgen;
    if(!worldgen){
        log.info(LANE_PREFIX+"live gameplay carrier ledger loaded; worldgen/recipe integration remains a separate gate");
        return;
    }
    worldgenProbe = new WorldgenProbe(plugin, blockCarrierRows::get);
    // 15-e86 THE WORLDGEN CARRIER TABLE: the populator's carrier translation rides
    // the lab's ledger across the boundary (the engine's own data() reads what this
    // lane hands over) — the non-display rows only (a populator cannot spawn
    // entities; the display families reach the world through the lab's surfaces).
    java.util.Map<String, String> carrierStates = new HashMap<>();
    for (Map.Entry<String, F2vPack.VisualBlock> e : blockCarrierRows.entrySet()) {
        if (!e.getValue().isDisplay()) {
            carrierStates.put(e.getKey(), F2vPack.carrierState(e.getValue()));
        }
    }
    PaperBridge.worldgenSetCarrierStates(carrierStates);
    // 15-e87 THE DISPLAY-FAMILY WORLDGEN ROUTE: the populator records a display-family set
    // (this build's display rows — the same count the pack line names) for its chunk's load
    // instead of writing a carrier (a populator cannot spawn entities); the chunk-load adopt
    // below flushes the queue and spawns the displays. The old recordDisplay/flushDisplays
    // surface, restored across the bridge (the D-ledger's named cut closes).
    java.util.List<String> displayIds = new java.util.ArrayList<>();
    for (F2vPack.VisualBlock row : blockCarrierRows.values()) {
        if (row.isDisplay()) {
            displayIds.add(row.moddedBlockId());
        }
    }
    PaperBridge.worldgenSetDisplayIds(displayIds);
    // D11: the old HudBootstrap.enable started the recipe export at boot
    // (LiveRecipes.start(plugin, screens::liveBridge, screens::carrier)) —
    // the same call, the lane's own suppliers.
    LiveRecipes.start(plugin, this::liveBridge, this::carrier);
}

/** The old ScreenHud 350-352 supplier shape, for LiveRecipes (D11). */
LiveBridge liveBridge() {
    return live();
}

/** The old HudBootstrap.liveReady (LiveBridge.ready(), the smoke's wait). */
boolean liveReady() {
    return LiveBridge.ready();
}

    // ---- 15-e85 THE SURVIVAL LANE: survivalGround, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

    /** Survival smoke ground: a stone block 5 west and 5 north of the spawn, the carrier stands above it. */
    private static Block survivalGround() {
        return org.bukkit.Bukkit.getWorlds().get(0).getSpawnLocation().getBlock().getRelative(-5, -1, -5);
    }

    // ---- 15-e85 THE SURVIVAL LANE: survivalPlace, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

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

    // ---- 15-e85 THE SURVIVAL LANE: survivalKeep, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----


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

    // ---- 15-e85 THE SURVIVAL LANE: survivalResume, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----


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

    // ---- 15-e85 THE SURVIVAL LANE: survivalBreak, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----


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

    // ---- 15-e85 THE SURVIVAL LANE: collisionFields, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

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

    // ---- 15-e85 THE SURVIVAL LANE: displayBlockMatching, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

    /** First display-family row whose id matches {@code pattern}, or null (the receipt names it). */
    private String displayBlockMatching(java.util.regex.Pattern pattern) {
        return blockCarrierRows.values().stream()
                .filter(r -> r.isDisplay() && pattern.matcher(r.moddedBlockId()).find())
                .map(F2vPack.VisualBlock::moddedBlockId)
                .sorted()
                .findFirst().orElse(null);
    }

    // ---- 15-e85 THE SURVIVAL LANE: num3, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

    private static String num3(double v) {
        return String.format(java.util.Locale.ROOT, "%.3f", v);
    }

    // ---- 15-e85 THE SURVIVAL LANE: shapeTop, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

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

    // ---- 15-e85 THE SURVIVAL LANE: survivalCollisionPlace, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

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

    // ---- 15-e85 THE SURVIVAL LANE: survivalCollisionStand, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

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

    // ---- 15-e85 THE SURVIVAL LANE: survivalCollisionCleanup, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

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

    // ---- 15-e85 THE SURVIVAL LANE: survivalMultipart, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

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

    // ---- 15-e85 THE SURVIVAL LANE: survivalGuard, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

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

    // ---- 15-e85 THE SURVIVAL LANE: breakDrops, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

    /**
     * Whether breaking a mod block spawns its drops for this game mode: a creative player breaks it for nothing
     * (vanilla's rule for every block).
     */
    static boolean breakDrops(org.bukkit.GameMode mode) {
        return mode != org.bukkit.GameMode.CREATIVE;
    }

    // ---- 15-e85 THE SURVIVAL LANE: readCarriers, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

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
        // A deliberately isolated server port/explicit opt-in; production
        // cannot use finite source observations as a placement certificate.
        if(Boolean.getBoolean("cim.f2v.privateObservedContextTrial")){
            if(plugin==null||plugin.getServer().getPort()!=25587)
                throw new IOException("native observed context trial requires private fixture port 25587");
            try{
                privateObservedContext=NativeContextLookIndex.load(f2v.resolve("native-context-proof.json"),
                    f2v.resolve("native-context-pack-report.json"));
                log.info("[cim-context-trial] isolated observed source lookup loaded; no production certificate");
            }catch(Exception e){throw new IOException("private native context proof invalid",e);}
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

    // ---- 15-e85 THE SURVIVAL LANE: logTicking, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

    private void logTicking() {
        log.info("[c-imagine] live: ticking " + live.tickingCount() + " placed block entities");
    }

    // ---- 15-e85 THE SURVIVAL LANE: onCarrierNote, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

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

    // ---- 15-e85 THE SURVIVAL LANE: onCarrierPhysics, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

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

    // ---- 15-e85 THE SURVIVAL LANE: onCarrierUse, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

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
        // Let the actual gameplay event handler decide the native use once.
        if(Boolean.getBoolean("cim.f2v.liveGameplay")&&carried(block)!=null)return;
        if (carried(block) != null || tunesOntoCarrier(block) || CarrierGuard.placedState(block) != null) {
            event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        }
    }

    /** Gameplay events, independent of the automated survival driver.
     * Only exact served block carriers enter this route. Ordinary vanilla
     * interactions and cancelled/protected interactions keep their behavior. */
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void onGameplayUse(PlayerInteractEvent event){
        if(!Boolean.getBoolean("cim.f2v.liveGameplay")||event.getAction()!=Action.RIGHT_CLICK_BLOCK
            ||event.getHand()!=org.bukkit.inventory.EquipmentSlot.HAND)return;
        Player player=event.getPlayer();
        if(plugin instanceof GalleryPlugin gallery&&gallery.widgetOpen(player))return;
        if(player.getGameMode()!=org.bukkit.GameMode.CREATIVE&&player.getGameMode()!=org.bukkit.GameMode.SURVIVAL)return;
        Block clicked=event.getClickedBlock();
        if(clicked==null||event.useItemInHand()==org.bukkit.event.Event.Result.DENY)return;
        // A stock client may report the vanilla block behind an invisible
        // partial input holder. Re-evaluate the authoritative source shape
        // using the current ray, not the last rendered outline or a cube.
        Block reported=clicked;
        var sourceTarget=NativeSelectionOutline.currentSourceSelection(player);
        org.bukkit.util.RayTraceResult authoritativeHit=null;
        if(sourceTarget!=null&&carried(sourceTarget)!=null){
            var exact=sourceShapeHit(player,sourceTarget);
            var reportedRelative=event.getClickedPosition();
            var reportedHit=reportedRelative==null?null:reportedRelative.clone().add(reported.getLocation().toVector());
            double reportedDistance=reportedHit==null?Double.POSITIVE_INFINITY:
                    reportedHit.distanceSquared(player.getEyeLocation().toVector());
            if(exact!=null&&(sourceTarget.equals(reported)||exact.getHitPosition().distanceSquared(player.getEyeLocation().toVector())+1e-6<reportedDistance)){
                clicked=sourceTarget;authoritativeHit=exact;
            }
        }
        String clickedId=carried(clicked);
        ItemStack held=player.getInventory().getItemInMainHand();
        String id=itemId(held);
        boolean mapped=blockCarrierRows.containsKey(id);
        if(clickedId==null&&!mapped)return;
        // Refuse vanilla use on the carrier before the real layer transaction.
        event.setCancelled(true);
        var bridge=live();
        if(bridge==null||!LiveBridge.ready()){
            player.sendActionBar(net.kyori.adventure.text.Component.text("Mods are still starting"));
            return;
        }
        try{
            var relative=event.getClickedPosition(); var at=relative==null?null:relative.add(clicked.getLocation().toVector());
            var face=event.getBlockFace();
            if(authoritativeHit!=null){
                at=authoritativeHit.getHitPosition();face=authoritativeHit.getHitBlockFace();
                if(!clicked.equals(reported))log.info("[cim-native-source-ray] retargeted actual click from "+reported.getLocation()+" to "+clicked.getLocation()+" face="+face);
            }else if(clickedId!=null&&clicked.getType()==Material.LIGHT){
                var actual=sourceShapeHit(player,clicked);if(actual==null)return;
                at=actual.getHitPosition();face=actual.getHitBlockFace();
            }
            if(layerUse(player,bridge,clicked,face,clickedId,at,player.isSneaking(),true)!=Use.ACTED){
                player.sendActionBar(net.kyori.adventure.text.Component.text("This native interaction is not supported yet"));
            }
        }catch(RuntimeException failure){
            log.warning("[cim-gameplay] native interaction failed "+failure);
        }
    }

    /** Partial collision uses non-targetable vanilla light holders; actual
     * source shape boxes own private interaction targets instead. */
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void onCarrierTargetUse(org.bukkit.event.player.PlayerInteractEntityEvent event){
        if(!Boolean.getBoolean("cim.f2v.liveGameplay")||event.getHand()!=org.bukkit.inventory.EquipmentSlot.HAND)return;
        Block at=CarrierCollision.ownerOf(event.getRightClicked());if(at==null)return;
        event.setCancelled(true);Player player=event.getPlayer();
        if(plugin instanceof GalleryPlugin gallery&&gallery.widgetOpen(player))return;
        var hit=sourceShapeHit(player,at);if(hit==null)return;
        var bridge=live();if(bridge==null||!LiveBridge.ready())return;
        placeOrUse(player,bridge,at,hit.getHitBlockFace(),carried(at),hit.getHitPosition());
    }
    org.bukkit.util.RayTraceResult sourceShapeHit(Player player,Block at){
        var eye=player.getEyeLocation();var origin=eye.toVector();var dir=eye.getDirection();
        var boxes=NativeSelectionOutline.boxes(at);if(boxes.isEmpty())boxes=CarrierCollision.stored(at);if(boxes==null)return null;
        org.bukkit.util.RayTraceResult best=null;double dist=Double.POSITIVE_INFINITY;
        for(var box:boxes){
            var hit=box.clone().shift(at.getLocation()).rayTrace(origin,dir,player.getGameMode()==org.bukkit.GameMode.CREATIVE?5.0:4.5);
            if(hit==null)continue;double d=hit.getHitPosition().distanceSquared(origin);
            if(d<dist){dist=d;best=hit;}
        }
        if(best==null)return null;
        // Never select through an unrelated actual block.
        var blockHit=player.getWorld().rayTraceBlocks(eye,dir,Math.sqrt(dist==Double.POSITIVE_INFINITY?0:dist),org.bukkit.FluidCollisionMode.NEVER,true);
        if(blockHit!=null&&blockHit.getHitPosition().distanceSquared(origin)+1e-6<dist)return null;
        return best;
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void onCarrierTargetAttack(org.bukkit.event.player.PlayerAnimationEvent event){
        if(!Boolean.getBoolean("cim.f2v.liveGameplay"))return;
        Player player=event.getPlayer();
        if(player.getGameMode()!=org.bukkit.GameMode.CREATIVE||plugin instanceof GalleryPlugin gallery&&gallery.widgetOpen(player))return;
        var eye=player.getEyeLocation();
        var hit=player.getWorld().rayTraceEntities(eye,eye.getDirection(),5.0,0,e->CarrierCollision.ownerOf(e)!=null);
        if(hit==null||hit.getHitEntity()==null)return;
        Block at=CarrierCollision.ownerOf(hit.getHitEntity());if(at==null||sourceShapeHit(player,at)==null)return;
        event.setCancelled(true);player.breakBlock(at);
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

    // ---- 15-e85 THE SURVIVAL LANE: neighbourListeners, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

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

    // ---- 15-e85 THE SURVIVAL LANE: neighbourEvent, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

    private void neighbourEvent(org.bukkit.block.Block block) {
        LiveBridge bridge = this.live;
        if (bridge == null) {
            return;
        }
        bridge.neighbourChanged(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(),
                block.getType().getKey().toString());
    }

    // ---- 15-e85 THE SURVIVAL LANE: onWorldSave, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

    /** The world saves: the ticking blocks' data goes into their chunks first. */
    @EventHandler
    public void onWorldSave(org.bukkit.event.world.WorldSaveEvent event) {
        if (live != null && live.saveAll(this::carried)) {
            logTicking();
        }
    }

    // ---- 15-e85 THE SURVIVAL LANE: onBreak, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void onBreak(org.bukkit.event.block.BlockBreakEvent event) {
        Block block = event.getBlock();
        String modded = carried(block);
        if (modded == null) {
            return;
        }
        if(Boolean.getBoolean("cim.f2v.liveGameplay")&&event.getPlayer().getGameMode()==org.bukkit.GameMode.SURVIVAL
                &&DisplayCarriers.isDisplayCarrier(block.getType())
                &&!NativeMiningPermit.claim(NativeMining.permit(event.getPlayer(),block,stateAt(block)))){
            event.setCancelled(true);
            log.info("[cim-mining] rejected unvalidated survival break "+modded+" at "+block.getLocation());
            return;
        }
        if (modded.equals(projectedDoor(block))) {
            namedVisualCut("a projected door broke — the outline trace and the panels"
                    + " are the cut surface; the carrier path takes the break");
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
        if (broken.state().error() != null || !broken.removed()) {
            // The layer still holds the block: Paper keeps it too (no drop, no display removal), so the two agree.
            event.setCancelled(true);
            log.warning("[cim-screen] live break failed, block kept: " + broken.state().error());
            log.info("[cim-screen] break " + modded + " carrier=" + block.getType() + " layer=error spilled=0");
            return;
        }
        NativeFeedback.emit(event.getPlayer(),broken.state(),log);
        NativeSelectionOutline.remove(block);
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

    // ---- 15-e85 THE SURVIVAL LANE: applyPlacements, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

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
            // The original useOn's checked shape guards standard placement.
            // Additionally preflight every proposed multipart/overridden
            // placement against the actual Paper hulls BEFORE any mutation.
            // Native existing-block interactions (e.g. toggling a door) are
            // not reclassified as new item placement.
            if(Boolean.getBoolean("cim.f2v.liveGameplay")&&!result.blockActed()&&!p.id().equals("minecraft:air")){
                boolean same=p.id().equals(carried(at))&&p.state().equals(stateAt(at))
                        ||p.id().equals(at.getType().getKey().toString())&&p.state().equals(at.getBlockData().getAsString());
                if(!same){
                    var boxes=p.collision();
                    // Current display transport has no explicit empty-shape
                    // holder contract; prevent clipping through its barrier.
                    if(boxes.isEmpty()&&placementKind(p.id()).equals("mod"))
                        boxes=java.util.List.of(new org.bukkit.util.BoundingBox(0,0,0,1,1,1));
                    var blocker=PlacementObstruction.blocker(at,boxes);
                    if(blocker!=null){
                        log.info("[cim-placement-obstruction] rejected "+p.id()+" at "+at.getLocation()+" hull="+blocker.getType());
                        return false;
                    }
                }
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
        NativeContextVisualTransaction.Plan trialPlan=null;
        if(Boolean.getBoolean("cim.f2v.privateObservedContextTrial")&&privateObservedContext==null){
            log.warning("[cim-context-trial] source proof unavailable; refusing placement");
            return false;
        }
        if(privateObservedContext!=null){
            Map<NativeContextVisualTransaction.Cell,String> overlay=new HashMap<>();
            for(var p:result.placements())overlay.put(new NativeContextVisualTransaction.Cell(p.x(),p.y(),p.z()),p.state());
            String dimension=world.getEnvironment()==org.bukkit.World.Environment.NORMAL?"minecraft:overworld":null;
            if(dimension!=null){
                trialPlan=NativeContextVisualTransaction.preflight(privateObservedContext,dimension,cell->{
                    if(!world.isChunkLoaded(cell.x()>>4,cell.z()>>4)||cell.y()<world.getMinHeight()||cell.y()>=world.getMaxHeight())return null;
                    Block b=world.getBlockAt(cell.x(),cell.y(),cell.z());
                    if(carried(b)!=null)return stateAt(b);
                    return b.getBlockData().getAsString();
                },overlay);
            }
            if(trialPlan==null||!trialPlan.accepted()){
                log.info("[cim-context-trial] refused preflight: "+(trialPlan==null?"unsupported dimension":trialPlan.reason()));
                return false;
            }
        }
        StringBuilder placed = new StringBuilder();
        Map<Block,String> doorPrevious=new HashMap<>();
        java.util.Set<NativeContextVisualTransaction.Cell> appliedContextCells=new java.util.HashSet<>();
        for (LiveBridge.Placement p : result.placements()) {
            Block at = world.getBlockAt(p.x(), p.y(), p.z());
            String kind = placementKind(p.id());
            if (kind.equals("mod")) {
                if(doorMotion!=null&&NativeDoorMotion.lower(p.state())&&p.id().equals(carried(at))){
                    String old=stateAt(at);
                    if(old!=null&&NativeDoorMotion.open(old)!=NativeDoorMotion.open(p.state()))doorPrevious.put(at,old);
                }
                F2vPack.VisualBlock row = blockCarrierRows.get(p.id());
                if (knownDisplay(row.moddedBlockId())) {
                    var contextCell=new NativeContextVisualTransaction.Cell(p.x(),p.y(),p.z());
                    var originalLook=trialPlan==null?null:trialPlan.desired().get(contextCell);
                    BlockLooks.Look prepared=originalLook==null?null:new BlockLooks.Look("native_context_trial",1,originalLook.model(),0,0,false);
                    if(prepared!=null)appliedContextCells.add(contextCell);
                    CarrierGuard.forget(at); // the note record dies where the note carrier does
                    String existing=DisplayCarriers.idAt(at);
                    boolean same=DisplayCarriers.isDisplayCarrier(at.getType())&&row.moddedBlockId().equals(existing);
                    if(!same){
                        CarrierCollision.remove(at);
                        NativeSelectionOutline.remove(at);
                        at.setType(Material.BARRIER,false);
                        DisplayCarriers.place(at,row.moddedBlockId(),p.state(),prepared);
                    }else if(!DisplayCarriers.updateState(at,existing,p.state(),prepared)){
                        // Heal a genuinely missing display, not a normal neighbor state change.
                        DisplayCarriers.place(at,existing,p.state(),prepared);
                    }
                    // docs/bugs.md #9: the layer's placedbox spans ride the placement — the
                    // DoorCollision proxies carry the block's own shape (empty = keep-existing);
                    // the yield law swaps a non-full-cell shape's holder (14-e350)
                    boolean selectionChanged=!p.selection().isEmpty()&&!NativeSelectionOutline.boxes(at).equals(p.selection());
                    NativeSelectionOutline.put(at,p.selection(),p.edges());
                    CarrierCollision.place(at,p.collision(),selectionChanged);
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
        // Includes same-state neighbor geometry changes omitted by the
        // source block mutation list. Do not remove/recreate an existing display.
        if(trialPlan!=null)for(var e:trialPlan.retune().entrySet()){
            if(appliedContextCells.contains(e.getKey()))continue;
            var cell=e.getKey();Block at=world.getBlockAt(cell.x(),cell.y(),cell.z());
            String id=DisplayCarriers.idAt(at);
            if(id!=null)DisplayCarriers.updateState(at,id,stateAt(at),
                new BlockLooks.Look("native_context_trial",1,e.getValue().model(),0,0,false));
        }
        if(trialPlan!=null&&!trialPlan.desired().isEmpty())
            log.info("[cim-context-trial] applied "+trialPlan.desired().size()+" observed look(s), changed="+trialPlan.retune().size());
        if(doorMotion!=null)for(var d:doorPrevious.entrySet())doorMotion.changed(d.getKey(),carried(d.getKey()),d.getValue(),stateAt(d.getKey()),player);
        log.info("[cim-screen] " + player.getName() + " placed " + placed.toString().trim());
        return true;
    }

    // ---- 15-e85 THE SURVIVAL LANE: carrierCell, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

    /** A carrier Paper holds in this cell: a note block, or a barrier with its item display. */
    private boolean carrierCell(Block at) {
        return DisplayCarriers.idAt(at) != null || carried(at) != null;
    }

    // ---- 15-e85 THE SURVIVAL LANE: placementAllowed, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

    /**
     * Whether a placement the layer made is applied. Inside the neighbourhood it was sent it always is (a change
     * there is authoritative); outside it only into a free cell. A projected door cell never is.
     */
    static boolean placementAllowed(boolean sent, boolean freeCell, boolean projectedDoor) {
        return !projectedDoor && (sent || freeCell);
    }

    // ---- 15-e85 THE SURVIVAL LANE: placeOrUse, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

    private boolean placeOrUse(Player player, LiveBridge bridge, Block clicked, org.bukkit.block.BlockFace face,
                               String clickedId, org.bukkit.util.Vector hit) {
        return placeOrUse(player, bridge, clicked, face, clickedId, hit, player.isSneaking());
    }

    private boolean placeOrUse(Player player, LiveBridge bridge, Block clicked, org.bukkit.block.BlockFace face,
                               String clickedId, org.bukkit.util.Vector hit, boolean sneaking) {
        return layerUse(player, bridge, clicked, face, clickedId, hit, sneaking,false) == Use.ACTED;
    }

    // ---- 15-e85 THE SURVIVAL LANE: layerUse, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

    private Use layerUse(Player player, LiveBridge bridge, Block clicked, org.bukkit.block.BlockFace face,
                         String clickedId, org.bukkit.util.Vector hit, boolean sneaking,boolean blockInput) {
        // Capture the pre-transaction actual target, not a replaced cell.
        var inputBlock=clicked.getBlockData();
        if(blockInput&&clicked.getType()==Material.LIGHT&&nativeMining!=null&&nativeMining.partialInputShown(player,clicked)){
            inputBlock=org.bukkit.Bukkit.createBlockData(
                    "minecraft:sculk_vein[down=false,east=false,north=false,south=false,up=false,west=false,waterlogged=false]");
        }
        // Paper's storage as the layer saw it at the click: the diff base for the layer's changes.
        ItemStack[] before = player.getInventory().getStorageContents();
        if(doorMotion!=null)doorMotion.ensureBeforeUse(clicked,clickedId);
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
        // A state changes only after the whole authoritative placement plan is
        // accepted; the visual/collision lifecycle is handled once below.
        if (result.placements().size() == 2) {
            namedVisualCut("a two-placement (multipart/door) use — the projected outline "
                    + "is the cut surface; the placements apply through the normal path");
        }
        // Every block the layer's use placed or removed goes into Paper's world (the layer is the authority for the
        // whole click); a refused plan leaves the world as it was and the click falls through as before.
        boolean did = !result.placements().isEmpty() && applyPlacements(player, bridge, clicked, result);
        if(Boolean.getBoolean("cim.f2v.liveGameplay")&&!result.placements().isEmpty()&&!did){
            log.warning("[cim-gameplay] refused placement plan; preserving actual player inventory");
            return Use.IDLE;
        }
        if(did||result.blockActed())bridge.commitDynamicAction(clicked,result,did,this::carried);
        if(did||result.blockActed()||result.state().open())NativeFeedback.emit(player,result.state(),log);
        if(result.useResult()!=null)log.info("[cim-use-result] "+result.useResult()+" accepted="+did);
        if(blockInput)NativePlacementSwing.recover(player,inputBlock,held,result,did,log);

        if (result.state().open()) {
            // A menu the clicked carrier's own use opened is the block's (its capture is keyed by block:);
            // any other menu is the held item's.
            String opener = clickedId != null ? "block:" + clickedId
                    : "item:" + itemId(player.getInventory().getItemInMainHand());
            did |= openLiveLaneVariant(player, result.state(), opener,before);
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

    // ---- 15-e85 THE SURVIVAL LANE: applyLayerInventoryLater, line-exact from ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----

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

    // ---- 15-e85 THE LANE VARIANTS (the named cuts D7/D8/D9/D10) ----

    /** One named log for the deleted visual-surface branches (never silent). */
    private void namedVisualCut(String what) {
        if (!visualCutNamed) {
            visualCutNamed = true;
            log.warning(LANE_PREFIX + "the visual screen surface is the owner's deleted stack "
                    + "(43ca41b); the survival lane keeps the interaction surface: " + what);
        }
    }
    private volatile boolean visualCutNamed;

    /**
     * D7: the old layerUse's openLive branch — a use that opened a menu gets the old
     * no-screen behavior byte-for-byte (the old openLive's scene-less path:
     * keepBlockEntity + close + its warning line).
     */
    private boolean openLiveLaneVariant(Player player, LiveBridge.State state, String opener,ItemStack[] before) {
        if (state.error() != null) {
            log.warning("[cim-screen] live open failed for " + player.getName() + ": " + state.error());
            return false;
        }
        if (!state.open()) {
            live().keepBlockEntity(player, live().close(player));
            return false;
        }
        if(Boolean.getBoolean("cim.f2v.widgetHost")&&NativeContainerBridge.open(live(),player,state,before))return true;
        namedVisualCut("a live menu opened (" + state.menuType()
                + ") — the lab lane keeps its data (kept on close) and draws no screen");
        live().keepBlockEntity(player, live().close(player));
        log.warning("[cim-screen] live menu " + state.menuType() + " has no screen to draw");
        return false;
    }

    /** D8: the door-collision runtime maps (the ported DoorCollision class stays; the maps stay cut). */
    private void removeDoorCollision(Block block) {
        namedVisualCut("door collision proxies teardown skipped for " + block.getLocation());
    }

    /**
     * A loaded chunk's display-family blocks get their displays reconciled. A chunk whose entities
     * are not in yet is reconciled on the next tick. (15-e87: the old ScreenHud.adoptDisplays,
     * line-exact — the flush rides the engine across the PaperBridge boundary; the door
     * migrations stay cut with the owner's refactor (the D-ledger's named surfaces), and the
     * old migrateChunk per-tick throttle stays cut with them — the adopt runs inline, the
     * chunk's own scan is one PDC pass.)
     */
    private void adoptDisplays(org.bukkit.Chunk chunk) {
        if (!displayFamily) {
            return; // no display rows in this build: no chunk PDC to read
        }
        // Worldgen just placed display-family blocks (BOP leaves and friends):
        // the populator cannot spawn entities, so it queued them by position.
        // Writing the chunk PDC first lets the adopt below create the displays.
        if(integrateWorldgen)try {
            int queued = PaperBridge.worldgenFlushDisplays(chunk);
            if (queued > 0 && worldgenDebug()) {
                log.info(LANE_PREFIX + "live: chunk " + chunk.getX() + "," + chunk.getZ()
                        + " carried " + queued + " display(s) from worldgen");
            }
        } catch (RuntimeException e) {
            log.warning(LANE_PREFIX + "live: display flush failed: " + e);
        }
        if (chunk.isEntitiesLoaded() || plugin == null) {
            DisplayCarriers.adopt(chunk, this::knownDisplay, this::stateAt);
            CarrierCollision.adopt(chunk); // docs/bugs.md #9: the stored collision re-adopts
            if(doorMotion!=null)doorMotion.adopt(chunk);
            return;
        }
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
            if (chunk.isLoaded()) {
                DisplayCarriers.adopt(chunk, this::knownDisplay, this::stateAt);
                CarrierCollision.adopt(chunk);
                if(doorMotion!=null)doorMotion.adopt(chunk);
            }
        });
    }

    /**
     * Boot: the loaded chunks' display-family blocks are reconciled once the lane listens (the
     * chunks loaded before it did not fire a load event for it). (The old adoptLoadedDisplays;
     * the door migrations stay cut with the owner's refactor — the D-ledger's named surfaces;
     * the D3 audited cut's tick-loop walk stays cut — this walks nothing but the chunk list.)
     */
    public void adoptLoadedDisplays() {
        for (org.bukkit.World world : org.bukkit.Bukkit.getWorlds()) {
            for (org.bukkit.Chunk chunk : world.getLoadedChunks()) {
                NativeSelectionOutline.adopt(chunk);
                adoptDisplays(chunk);
            }
        }
    }

    /**
     * 15-e87: the chunk-load display reconciliation rides again (the old ScreenHud tail — the
     * flush + the adopt above; the door migrations stay cut with the owner's refactor, the
     * D-ledger's named surfaces); the carrier adoption through the bridge stays verbatim.
     */
    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void onChunkLoad(org.bukkit.event.world.ChunkLoadEvent event) {
        adoptDisplays(event.getChunk());
        NativeSelectionOutline.adopt(event.getChunk());
        if (!LiveBridge.available()) {
            return;
        }
        LiveBridge bridge = live();
        if (bridge != null && bridge.adoptChunk(event.getChunk(), this::carried)) {
            logTicking();
        }
    }
}
