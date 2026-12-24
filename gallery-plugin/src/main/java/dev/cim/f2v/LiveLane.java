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

/**
 * The live lane (roadmap M6.3): a mod menu's clicks run in the mod's own
 * code in the c-imagine layer, and what comes back lands on Paper. The
 * drivers ride the layer's cimlive Function (the {@link LiveBridge}
 * protocol); the carrier maps stay empty packless and the flights ride
 * the stand-in path of {@link LiveBridge#toPaper}.
 */
public final class LiveLane {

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
    private LiveBridge live() {
        if (live == null && plugin != null && LiveBridge.available()) {
            live = new LiveBridge(plugin, this::carrier, this::itemId);
            log.info("[cim-screen] live menus: the layer's cimlive answers, mod menus run their own code");
        }
        return live;
    }

    private boolean knownDisplay(String moddedId) {
        F2vPack.VisualBlock row = blockCarrierRows.get(moddedId);
        return row != null && (row.isDisplay()
                || dev.cim.f2v.PaperBridge.usesBlockDisplay(plugin, moddedId));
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
            if (knownDisplay(row.moddedBlockId()) && DisplayCarriers.idAt(at) != null) {
                DisplayCarriers.place(at, row.moddedBlockId(), p.state());
            }
            bridge.keepPlacedState(at, p.state());
        }
    }

    static boolean isCarrierType(Material type) {
        return type == Material.NOTE_BLOCK || type == Material.BROWN_MUSHROOM_BLOCK
                || type == Material.RED_MUSHROOM_BLOCK || type == Material.MUSHROOM_STEM
                || type == Material.BARRIER || type == Material.LIGHT;
    }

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
}
