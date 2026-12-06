package dev.cim.hud;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/** Wires the player-facing translation channels into the plugin. */
public final class HudBootstrap {

    private static ScreenHud screens;
    private static HudService hud;
    private static VirtualKeyboard keyboard;
    private static CameraLock camera;

    /** Nobody may stay on a seat that outlives the plugin. */
    public static void disable() {
        if (camera != null) {
            camera.releaseAll();
        }
    }

    private HudBootstrap() {
    }

    public static String aimForHarness(org.bukkit.entity.Player player, String target) {
        if (screens == null || player == null) {
            return "no hud";
        }
        return target.startsWith("k") ? keyboard.aim(player, Integer.parseInt(target.substring(1)))
                : screens.aim(player, target);
    }

    public static String pressForHarness(org.bukkit.entity.Player player, String what) {
        if (screens == null || player == null) {
            return "no hud";
        }
        return what.equals("move") ? screens.move(player) : screens.press(player, Integer.parseInt(what));
    }

    /** The open screen of a player for /cim inspect screen (the menu that is open, see ScreenHud). */
    public static ScreenHud.InspectScreen inspectScreenForHarness(org.bukkit.entity.Player player,
            java.util.function.Function<org.bukkit.inventory.ItemStack, String> moddedId) {
        if (screens == null || player == null) {
            return ScreenHud.InspectScreen.CLOSED;
        }
        return screens.inspectScreen(player, moddedId);
    }

    /** The display-family mod block id a barrier stands for (its chunk key), or null. For /cim inspect. */
    public static String displayIdAt(org.bukkit.block.Block block) {
        return DisplayCarriers.idAt(block);
    }

    /** True when the block is a display family's carrier (the barrier, or the yielded level-0 light — 14-e350). */
    public static boolean isDisplayCarrier(org.bukkit.Material type) {
        return DisplayCarriers.isDisplayCarrier(type);
    }

    /** The state text Paper keeps for a placed mod block (its chunk's PDC), or null. For /cim inspect. */
    public static String placedStateAt(org.bukkit.plugin.Plugin plugin, org.bukkit.block.Block block) {
        return LiveBridge.placedState(plugin, block);
    }

    /** The layer's state text at a block, or null (no layer, or it holds none there). For /cim inspect. */
    public static String layerStateAt(org.bukkit.block.Block block) {
        return screens == null ? null : screens.layerStateAt(block);
    }

    /** The layer's block entity JSON at a block, or null (no layer, or none there). For /cim inspect be. */
    public static String layerBlockEntityAt(org.bukkit.block.Block block) {
        return screens == null ? null : screens.layerBlockEntityAt(block);
    }

    /** True when the id is an allocated mod item (false while the HUD layer is not up). */
    public static boolean hasAllocatedItem(String moddedId) {
        return screens != null && screens.isAllocatedItem(moddedId);
    }

    /**
     * The stack that shows as the modded item {@code moddedId} (its real host and item_model, name and
     * lore), or null while the HUD layer is down. Used by {@code /cim give}.
     */
    public static org.bukkit.inventory.ItemStack freshStack(String moddedId) {
        return screens == null ? null : screens.freshCarrier(moddedId);
    }

    public static org.bukkit.inventory.ItemStack carrierStack(String moddedId) {
        return screens == null ? null : screens.carrier(moddedId);
    }

    public static java.util.List<String> listForHarness() {
        return screens == null ? java.util.List.of() : screens.listForHarness();
    }

    public static boolean openNamedForHarness(org.bukkit.entity.Player player, String name) {
        return screens != null && player != null && screens.openNamed(player, name);
    }

    /** Integration: live menus on Paper end to end, see {@link ScreenHud#liveSelfTest}. */
    public static java.util.List<String> liveSelfTest(org.bukkit.entity.Player player, String itemId) {
        return screens == null ? java.util.List.of("no screens") : screens.liveSelfTest(player, itemId);
    }

    /** Whether the live button scan has finished (integration waits for it off the server thread). */
    public static boolean liveScanDone() {
        return screens == null || screens.liveScanDone();
    }

    /** Integration: a mod item placed by its own code, then opened as a block, see {@link ScreenHud#livePlaceTest}. */
    public static java.util.List<String> livePlaceTest(org.bukkit.entity.Player player, String itemId) {
        return screens == null ? java.util.List.of("no screens") : screens.livePlaceTest(player, itemId);
    }

    /** Integration: block menus on Paper end to end, see {@link ScreenHud#liveBlockTest}. */
    public static java.util.List<String> liveBlockTest(org.bukkit.entity.Player player, String blockId) {
        return screens == null ? java.util.List.of("no screens") : screens.liveBlockTest(player, blockId);
    }

    /** Whether the layer's real server is up, so a mod interaction can run (see {@link LiveBridge#ready}). */
    public static boolean liveReady() {
        return LiveBridge.ready();
    }

    /** Survival smoke (survival.yml): the four steps, see {@link ScreenHud#survivalPlace}. */
    public static java.util.List<String> survivalPlace(org.bukkit.entity.Player player, String itemId) {
        return screens == null ? java.util.List.of("no screens") : screens.survivalPlace(player, itemId);
    }

    public static java.util.List<String> survivalKeep(org.bukkit.entity.Player player, String itemId) {
        return screens == null ? java.util.List.of("no screens") : screens.survivalKeep(player, itemId);
    }

    public static java.util.List<String> survivalResume(org.bukkit.entity.Player player, String itemId) {
        return screens == null ? java.util.List.of("no screens") : screens.survivalResume(player, itemId);
    }

    public static java.util.List<String> survivalBreak(org.bukkit.entity.Player player, String itemId) {
        return screens == null ? java.util.List.of("no screens") : screens.survivalBreak(player, itemId);
    }

    /** Survival smoke, the docs/bugs.md #9 legs (see {@link ScreenHud#survivalCollisionPlace}). */
    public static java.util.List<String> survivalCollisionPlace(org.bukkit.entity.Player player) {
        return screens == null ? java.util.List.of("no screens") : screens.survivalCollisionPlace(player);
    }

    /** Survival smoke, the #9 legs' stand read (see {@link ScreenHud#survivalCollisionStand}). */
    public static java.util.List<String> survivalCollisionStand(org.bukkit.entity.Player player) {
        return screens == null ? java.util.List.of("no screens") : screens.survivalCollisionStand(player);
    }

    /** Survival smoke, the #9 legs' cleanup (see {@link ScreenHud#survivalCollisionCleanup}). */
    public static java.util.List<String> survivalCollisionCleanup(org.bukkit.entity.Player player) {
        return screens == null ? java.util.List.of("no screens") : screens.survivalCollisionCleanup(player);
    }

    /** Survival smoke, the docs/bugs.md #17 leg (see {@link ScreenHud#survivalMultipart}). */
    public static java.util.List<String> survivalMultipart(org.bukkit.entity.Player player) {
        return screens == null ? java.util.List.of("no screens") : screens.survivalMultipart(player);
    }

    /** Survival smoke, the docs/bugs.md #8 leg (see {@link ScreenHud#survivalGuard}). */
    public static java.util.List<String> survivalGuard(org.bukkit.entity.Player player) {
        return screens == null ? java.util.List.of("no screens") : screens.survivalGuard(player);
    }

    public static void closeForHarness(org.bukkit.entity.Player player) {
        if (screens != null && player != null) {
            screens.close(player);
        }
    }

    /** The gallery's ours leg: shows the menu it recorded, to the harness account too. */
    public static boolean openForHarness(org.bukkit.entity.Player player, String menuId, String menuClass,
                                         String heldId) {
        return openForHarness(player, menuId, menuClass, heldId, null);
    }

    /**
     * The gallery's ours leg with the opener the walk used: when the layer answers, the page's
     * menu is opened by the mod's own code (the held item's use, the block's use), so every
     * press and slot move after it runs the mod's logic; otherwise the recorded screen.
     */
    public static boolean openForHarness(org.bukkit.entity.Player player, String menuId, String menuClass,
                                         String heldId, String opener) {
        if (screens == null) {
            return false;
        }
        hud.show(player);
        player.getInventory().setItemInMainHand(screens.carrier(heldId));
        return screens.openMenuLive(player, menuId, menuClass, heldId, opener) || screens.openMenu(player, menuId, menuClass);
    }

    public static void enable(JavaPlugin plugin) {
        List<KeyCensus.ModKey> keys;
        try {
            keys = KeyCensus.scan(Path.of(System.getProperty("user.dir"), "mods"));
        } catch (IOException e) {
            plugin.getLogger().warning("[cim-key] key census failed, keyboard shows no mod keys: " + e);
            keys = List.of();
        }
        plugin.getLogger().info("[cim-key] census: " + keys.size() + " mod key(s)");
        camera = new CameraLock(plugin);
        VirtualKeyboard keyboard = new VirtualKeyboard(plugin.getLogger(), keys, camera);
        plugin.getServer().getPluginManager().registerEvents(keyboard, plugin);
        dev.cim.keys.ModKeyBridge.enable(plugin, Path.of(System.getProperty("user.dir"), "mods"));
        PluginCommand command = plugin.getCommand("keyboard");
        if (command != null) {
            command.setExecutor(keyboard);
        }
        HudService hud = new HudService();
        hud.register(keyboard);
        HudBootstrap.keyboard = keyboard;
        screens = new ScreenHud(plugin.getLogger(), Path.of(System.getProperty("user.dir"), "mods"));
        plugin.getServer().getPluginManager().registerEvents(screens, plugin);
        // 14-e253: the worldgen backfill keeps a chunk's ticket while a tracked ticking
        // carrier lives in it (the ticket drop let Paper's chunk GC unload the chunk under
        // the carrier mid-smoke — the ticking flap the survival smoke caught).
        dev.cim.worldgen.ModWorldgen.setTickingCheck((world, chunkX, chunkZ) -> {
            LiveBridge bridge = screens.liveBridge();
            return bridge != null && bridge.hasTickingIn(world, chunkX, chunkZ);
        });
        hud.register(screens);
        screens.busyWhen(keyboard::isOpen);
        screens.useCamera(camera, plugin);
        screens.adoptLoadedDisplays();
        // docs/bugs.md #5 THE LIVE BRIGHTNESS: the display family's Brightness override
        // carries the live world light (the world-lit display composites ride no
        // light_emission floor) — the loop re-samples every 10 ticks.
        DisplayCarriers.startBrightnessLoop(plugin);
        LiveRecipes.start(plugin, screens::liveBridge, screens::carrier);
        HudBootstrap.hud = hud;
        PluginCommand screen = plugin.getCommand("modscreen");
        if (screen != null) {
            screen.setExecutor(screens);
        }
        if (Boolean.getBoolean("cim.hud.probe")) {
            hud.register(HudService.anchorProbe());
        }
        if (Boolean.getBoolean("cim.hud.debug")) {
            plugin.getServer().getScheduler().runTaskTimer(plugin, () -> plugin.getLogger().info(
                    "[cim-hud] frames=" + hud.sentFrames()), 200L, 200L);
        }
        hud.start(plugin);
    }
}
