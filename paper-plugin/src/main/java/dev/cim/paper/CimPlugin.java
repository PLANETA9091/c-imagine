package dev.cim.paper;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;
import dev.cim.f2v.F2vPack;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Paper-side companion of the c-imagine CRUSSTY module.
 *
 * <p>The native module (pre-kernel) owns the heavy lifting; this plugin owns
 * the Paper-visible lifecycle: bridge health reporting, the /cim command, and
 * the M3.1 kernel state bridge surface.
 *
 * <p>Bridge contract (values, never types — the module's class space is
 * hermetic and the two worlds must not share a classloader):
 * <ul>
 *   <li>{@link #isWorldReady()} — polled by the module (native side) until
 *       the Paper world accepts block operations;</li>
 *   <li>{@link #worldName()}, {@link #layerGetBlock}, {@link #layerSetBlock},
 *       {@link #paperSetAir()} — invoked by {@code dev.cim.bridge.KernelBridge}
 *       through reflection on the plugin instance the module passes over;</li>
 *   <li>every Bukkit call hops to the main thread (bridge callers run on
 *       module threads; Paper API is main-thread-only).</li>
 * </ul>
 *
 * <p>Deliberately minimal API usage (plain Bukkit surface) so it compiles
 * against every 26.3 API build.
 */
public final class CimPlugin extends JavaPlugin implements Listener {

    public static final String LOG_PREFIX = "[c-imagine] ";

    /** The dialog custom-click id the HUD leg registers (namespaced, paper only allows plugin-owned ids). */
    static final net.kyori.adventure.key.Key HUD_CLICK_ID =
            net.kyori.adventure.key.Key.key("c-imagine", "hud_dialog_click");

    private volatile boolean worldReady;
    private NetWatch netWatch;
    /** M4 net leg state (single fire per boot). */
    private volatile boolean netLegStarted;
    /** F2V 2.0 visual pipeline state (M5.2). */
    private F2vState f2v;
    private dev.cim.f2v.PackHttp visualPack;
    /** cim.f2v.autoOffer resolved AND server.properties does not pin a resource-pack. */
    private Map<String, String> commandItems = Map.of();
    private java.util.Set<String> blockDisplays = java.util.Set.of();
    private Map<String, Boolean> projectedDoors = Map.of();

    public boolean hasDoorProjection(String id) {
        return id != null && projectedDoors.containsKey(id);
    }

    public boolean isSlidingDoorProjection(String id) {
        return projectedDoors.getOrDefault(id, false);
    }

    public Map<String, String> commandItems() {
        return commandItems;
    }

    public boolean usesBlockDisplay(String id) {
        return blockDisplays.contains(id);
    }

    private void loadCommandItems(Path pack) throws IOException {
        Map<String, String> hosts = new java.util.HashMap<>();
        for (var row : f2v.items()) {
            hosts.put(row.moddedId(), row.hostItem());
        }
        Map<String, String> items = new java.util.TreeMap<>();
        String prefix = "assets/c-imagine/items/";
        try (var zip = new java.util.zip.ZipFile(pack.toFile())) {
            var doors = zip.getEntry("c-imagine/door-projections.tsv");
            var doorTypes = new java.util.HashMap<String, Boolean>();
            if (doors != null) {
                try (var input = zip.getInputStream(doors)) {
                    new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().forEach(line -> {
                        String[] fields = line.split("\t", 2);
                        doorTypes.put(fields[0], fields.length == 2 && fields[1].equals("sliding"));
                    });
                }
            }
            projectedDoors = Map.copyOf(doorTypes);
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                String path = entries.nextElement().getName();
                if (!path.startsWith(prefix) || !path.endsWith(".json") || path.startsWith(prefix + "_door/")) {
                    continue;
                }
                String model = "c-imagine:" + path.substring(prefix.length(), path.length() - 5);
                String id = dev.cim.f2v.F2vPack.moddedIdOfItemModel(model);
                if (id != null) {
                    items.put(id, hosts.getOrDefault(id, "minecraft:paper"));
                }
            }
        }
        // 14-e253 THE DISPLAY SET IS THE ROWS' TRUTH: the pack also carries
        // _display/ item defs for NON-SOLID note-carrier blocks (the
        // renderType branch of the block channel — create:depot's cutout
        // model), and the old zip-side parse flipped every such block to
        // barrier placement while its resolved row said a note slot: the
        // survival smoke placed "carrier key null state barrier" against the
        // ledger's xylophone:15 (run 45484928686). The display family is
        // what visual-blocks.resolved.tsv says, nothing else.
        var displays = new java.util.HashSet<String>();
        for (dev.cim.f2v.F2vPack.VisualBlock row : f2v.blocks()) {
            if (row.isDisplay()) {
                displays.add(row.moddedBlockId());
            }
        }
        commandItems = java.util.Collections.unmodifiableMap(items);
        blockDisplays = java.util.Set.copyOf(displays);
    }

    private boolean packAutoOffer;
    private boolean packAutoOfferRequired = true;

    private Logger log() {
        return getLogger();
    }

    @Override
    public void onEnable() {
        log().info(LOG_PREFIX + "paper plugin enabled (bridge lifecycle owner)");
        log().info(LOG_PREFIX + "status: module=native (CRUSSTY), layer=mini NeoForge 1.21.1");
        getServer().getPluginManager().registerEvents(this, this);
        netWatch = new NetWatch(this);
        // Modded biomes as REAL server registry entries (definitions built by
        // the Rust module). Runs before the world loads, so chunks can carry
        // the modded biome ids and the client gets them through the normal
        // configuration sync.
        dev.cim.paper.BiomeRegistry.install(getServer().getWorldContainer().toPath().toAbsolutePath(), log());
        // Modded enchantments as REAL entries of the server enchantment registry
        // (definitions from the Rust module, crates/cim-enchant).
        dev.cim.paper.EnchantRegistry.install(getServer().getWorldContainer().toPath().toAbsolutePath(), log());
        // Modded damage types (crates/cim-damage): death messages and mod-caused damage.
        dev.cim.paper.DamageTypeRegistry.install(getServer().getWorldContainer().toPath().toAbsolutePath(), log());
        // One-time fetch of the vanilla 1.21.1 client jar for the server-side screen scanner (off-thread).
        dev.f2v.vm.discovery.VanillaClientJar.startAsync(Path.of(System.getProperty("user.dir", ".")));
        f2vInit();
        getServer().getPluginManager().registerEvents(new NativeModCommands(this), this);
        // Modded enchantments only on the modded items they belong to (see EnchantGate).
        getServer().getPluginManager().registerEvents(new EnchantGate(), this);
        f2vAutoOfferInit();
        // Slice 1 of mod world generation: new overworld chunks get the mods' biome-modifier features.
        dev.cim.worldgen.ModWorldgen.start(this, f2v == null ? List.of() : f2v.blocks());
        dev.cim.hud.HudBootstrap.enable(this);
    }

    // ---- F2V 2.0 visual pipeline (M5.2) ---------------------------------------

    /** Immutable F2V state resolved at enable time. */
    private record F2vState(List<dev.cim.f2v.F2vPack.VisualItem> items,
                            List<dev.cim.f2v.F2vPack.VisualBlock> blocks,
                            List<dev.cim.f2v.GalleryPack.Resolved> gallery,
                            java.util.Map<String, Float> fluids,
                            java.util.Map<String, Float> fluidCubes,
                            String sha1) {
    }

    /**
     * 14-e61: one page-composite display row — the Resolved (cmd + model ref
     * + the group's light pin), the page anchor cell (the display's spawn
     * position = the anchor's center), the represented cell count and the
     * merged element count (the 14-e60b budget receipt).
     * 14-e71: the composite-of-nodes page = ONE entry per page (the models
     * = the translated per-cell nodes); the row's ref = the page key
     * ("page:<base>"), the excluded (ineligible-node) cells ride
     * perCellKeys for the hybrid spawn.
     */
    private record PageRow(dev.cim.f2v.GalleryPack.Resolved row,
                           int ax, int ay, int az,
                           int cells, int elements,
                           java.util.Set<String> perCellKeys) {
    }

    /**
     * The fluid-texture manifest (round 2): fluidId -> pack CMD, written by
     * the F2vPack build (visual-gallery-fluids.tsv). Read from the f2v dir
     * in BOTH resolution paths (fast boot and full rebuild write the same
     * deterministic scan). Missing file = an empty map (the fluid walk's
     * texture-model rows then replay as nochannel — the honest backlog).
     */
    private java.util.Map<String, Float> readFluidTextureMap(Path base) {
        Path f = base.resolve("visual-gallery-fluids.tsv");
        if (!Files.isRegularFile(f)) {
            return java.util.Map.of();
        }
        try {
            return dev.cim.f2v.F2vPack.readFluidManifest(f);
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v fluid manifest read failed " + f + ": " + ioe);
            return java.util.Map.of();
        }
    }

    /**
     * 14-di: the served pack's entries for the run-capture overlay builder.
     * Sorted by name — the overlay's zip must be deterministic (F2vPack.zip
     * writes sorted entries at a fixed epoch).
     */
    private static java.util.TreeMap<String, byte[]> readZipEntries(Path zip) throws IOException {
        java.util.TreeMap<String, byte[]> out = new java.util.TreeMap<>();
        try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(
                Files.newInputStream(zip), StandardCharsets.UTF_8)) {
            java.util.zip.ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (e.isDirectory()) {
                    continue;
                }
                out.put(e.getName(), zis.readAllBytes());
            }
        }
        return out;
    }

    /**
     * 14-e325 THE ITEM BAR TABLE ({@code visual-bars-items.tsv}): the modded
     * items whose truth inventory render carries the vanilla durability-bar
     * BACKGROUND sprite with no fill (the uncharged energy-item law — the
     * #676 run's slot crops measured ~190 dark px at gui y 13-15 across
     * mekanism/ae2/create). The inv/held fill gives the carrier
     * {@code max_damage == damage} ({@link #ITEM_BAR_DAMAGE}) so the vanilla
     * bar law renders the same background sprite at width 0 — pixel-exact,
     * zero pack bytes. Read from the f2v dir (the seed-pack layout); a
     * missing file = no bars (the fill stays byte-identical).
     */
    private static final int ITEM_BAR_DAMAGE = 100;

    private volatile java.util.Set<String> itemBars;

    private java.util.Set<String> itemBars() {
        java.util.Set<String> bars = itemBars;
        if (bars == null) {
            Path f = Path.of(System.getProperty("user.dir"), "c-imagine", "f2v",
                    "visual-bars-items.tsv");
            java.util.Set<String> parsed = java.util.Set.of();
            if (Files.isRegularFile(f)) {
                try {
                    parsed = dev.cim.f2v.F2vPack.readBarManifest(f);
                } catch (IOException ioe) {
                    log().warning(LOG_PREFIX + "f2v item bar manifest read failed "
                            + f + ": " + ioe + " — no bars (the honest absent contract)");
                }
            }
            bars = parsed;
            itemBars = bars;
        }
        return bars;
    }

    /**
     * The fluid-CUBE manifest (14-cd): fluidId -> pack CMD, written by the
     * F2vPack build (visual-fluid-cubes.tsv, the 410000+i space). Read from
     * the f2v dir in BOTH resolution paths (fast boot and full rebuild). A
     * missing file = an empty map (the fluid walk's modded block rows then
     * replay as case-only — the honest surface the truth's decayed flowing
     * rows render anyway).
     */
    private java.util.Map<String, Float> readFluidCubeMap(Path base) {
        Path f = base.resolve("visual-fluid-cubes.tsv");
        if (!Files.isRegularFile(f)) {
            return java.util.Map.of();
        }
        try {
            return dev.cim.f2v.F2vPack.readFluidManifest(f);
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v fluid cube manifest read failed " + f + ": " + ioe);
            return java.util.Map.of();
        }
    }

    /**
     * Resolve the visual pack: reuse a pre-boot build when present
     * (integrity-first — the sha1 in server.properties must keep matching
     * what is served), otherwise build from {@code mods/} + the local
     * manifest. Then serve it on loopback for vanilla clients. Non-fatal:
     * visual parity degrades, the server still boots.
     */
    private void f2vInit() {
        try {
            Path base = Path.of(System.getProperty("user.dir"), "c-imagine", "f2v");
            Path packZip = base.resolve("pack.zip");
            Path modsDir = Path.of(System.getProperty("user.dir"), "mods");
            Path manifest = base.resolve("visual-items.tsv");
            dev.cim.f2v.F2vPack.Result result;
            // THE FAST BOOT PATH (gallery CI shards, 13-b): the pack + sha1 +
            // fully-resolved rows were produced by a pre-boot build THIS RUN
            // (the seeded F2vPack run) — the boot-time rebuild would
            // re-execute the same pure function over the same jars for
            // minutes of CPU (measured 4.8 min at 21939 gallery states,
            // boot step #35). Integrity is NOT weakened: the served zip is
            // the stored one, the sha1 is pinned in server.properties (the
            // client verifies the pack hash at download), and the resolved
            // rows load from the SAME build that wrote that zip. Default is
            // unchanged: without -Dcim.f2v.fastBoot=true every boot still
            // rebuilds + compares (drift detection for non-CI boots).
            if ((Boolean.getBoolean("cim.f2v.fastBoot") || "true".equals(System.getenv("CIM_F2V_FASTBOOT")))
                    && Files.isRegularFile(packZip)
                    && Files.isRegularFile(base.resolve("pack.sha1"))) {
                String cachedSha1 = Files.readString(base.resolve("pack.sha1")).trim();
                List<dev.cim.f2v.F2vPack.VisualItem> fastItems =
                        Files.isRegularFile(base.resolve("visual-items.resolved.tsv"))
                                ? dev.cim.f2v.F2vPack.readManifest(
                                        base.resolve("visual-items.resolved.tsv"))
                                : List.of();
                List<dev.cim.f2v.F2vPack.VisualBlock> fastBlocks =
                        dev.cim.f2v.F2vPack.readEffectiveBlocks(base);
                List<dev.cim.f2v.GalleryPack.Resolved> fastGallery =
                        Files.isRegularFile(base.resolve("visual-gallery.resolved.tsv"))
                                ? dev.cim.f2v.GalleryPack.readResolvedManifest(
                                        base.resolve("visual-gallery.resolved.tsv"))
                                : List.of();
                f2v = new F2vState(fastItems, fastBlocks, fastGallery,
                        readFluidTextureMap(base), readFluidCubeMap(base), cachedSha1);
                dev.cim.f2v.PackHttp fastHttp = null;
                // 14-di THE RUN-CAPTURE OVERLAY: the captures dir carries the truth
                // client's ScreenArt dump for THIS run's menus; scenes the seed's
                // walk never captured (the generic-screen class ceiling, the opener
                // asymmetry) get real art here. One pass allocates the glyph numbers
                // the pack and the replay agree on. Any failure falls back to
                // the plain seed pack — the named scene-gap reds stay, nothing crashes.
                // 14-e61: the PackHttp.start moved BELOW the page-composite overlay
                // so both overlays compose onto ONE served zip (servedZip/servedSha1).
                Path servedZip = packZip;
                String servedSha1 = cachedSha1;
                if (Boolean.getBoolean("cim.f2v.screenOverlay")) {
                    try {
                        dev.cim.hud.ScreenPack.RunOverlay ov = dev.cim.hud.ScreenPack.mergeRunCaptures(
                                modsDir, readZipEntries(packZip));
                        if (ov != null && ov.newGlyphs() > 0) {
                            byte[] zipBytes = dev.cim.f2v.F2vPack.zip(ov.entries());
                            dev.cim.f2v.F2vPack.validateDownloadSize(zipBytes.length);
                            Path overlayZip = base.resolve("pack-overlay.zip");
                            Files.write(overlayZip, zipBytes);
                            servedZip = overlayZip;
                            servedSha1 = dev.cim.f2v.F2vPack.sha1Hex(zipBytes);
                            log().info(LOG_PREFIX + "f2v pack: FAST BOOT + 14-di RUN-CAPTURE OVERLAY — "
                                    + ov.newGlyphs() + " new glyph(s) over " + ov.seedGlyphs()
                                    + " seed glyph(s), scenes=" + ov.scenes().size()
                                    + ", font=" + ov.fontEntry()
                                    + ", overlay staged sha1=" + servedSha1);
                        } else {
                            log().info(LOG_PREFIX + "f2v pack: 14-di overlay: no new run captures to serve");
                        }
                    } catch (Throwable t) {
                        log().warning(LOG_PREFIX + "f2v pack: 14-di overlay FAILED (serving the plain seed pack): " + t);
                        servedZip = packZip;
                        servedSha1 = cachedSha1;
                    }
                }
                // 14-e61 THE PAGE-COMPOSITE OVERLAY: the context-bleed repair's boot
                // half. The seeded zip gains ONE page model per (flagged page, light
                // group) — the union of the per-cell composites at their real wall
                // offsets — plus the page CMD rows in paper.json. The replay then
                // spawns ONE display per group instead of one per cell, so every
                // crop's background is the page's own context (the truth's full-page
                // render law) instead of the flat sky backdrop. Default OFF: without
                // CIM_GALLERY_PAGE_COMPOSITE nothing changes (the per-cell path, the
                // 614/614 frame contract). Any failure = the plain pack, per-cell rides.
                // 14-e67 THE FIELD ASSIGNMENT FIX: the 499 run receipted the
                // overlay building + serving pack-page.zip while the replay
                // spawned the PER-CELL path (zero PAGE-LANE lines in s0's
                // boot.log, the p16 crops pixel-identical to 498) — the
                // overlay result sat in a LOCAL while galleryPage reads THIS
                // volatile field. The field is the single source of truth.
                pageRows = java.util.Map.of();
                String pageSpec = pageCompositeSpec();
                if (pageSpec != null) {
                    try {
                        java.util.TreeMap<String, byte[]> pageEntries = readZipEntries(servedZip);
                        java.util.List<String> pageLog = new java.util.ArrayList<>();
                        java.util.Map<String, String> pageNodes = new java.util.LinkedHashMap<>();
                        java.util.Map<String, java.util.Set<String>> hybridKeys =
                                new java.util.LinkedHashMap<>();
                        java.util.Map<String, java.util.List<PageRow>> built =
                                buildPageCompositeRows(pageEntries, fastGallery, pageSpec, pageLog,
                                        pageNodes, hybridKeys);
                        for (String line : pageLog) {
                            log().info(LOG_PREFIX + "f2v pack: gallerypage " + line);
                        }
                        if (!built.isEmpty()) {
                            java.util.List<java.util.Map.Entry<Float, String>> additions =
                                    new java.util.ArrayList<>();
                            int groupCount = 0;
                            for (java.util.List<PageRow> l : built.values()) {
                                groupCount += l.size();
                                for (PageRow pr : l) {
                                    String node = pageNodes.get(pr.row().modelRef());
                                    if (node == null) {
                                        pageLog.add("page node missing for " + pr.row().modelRef());
                                        continue;
                                    }
                                    additions.add(java.util.Map.entry(pr.row().cmd(), node));
                                }
                            }
                            dev.cim.f2v.F2vPack.mergeItemDefNodes(pageEntries, additions, pageLog);
                            byte[] zipBytes = dev.cim.f2v.F2vPack.zip(pageEntries);
                            dev.cim.f2v.F2vPack.validateDownloadSize(zipBytes.length);
                            Path pageZip = base.resolve("pack-page.zip");
                            Files.write(pageZip, zipBytes);
                            servedZip = pageZip;
                            servedSha1 = dev.cim.f2v.F2vPack.sha1Hex(zipBytes);
                            pageRows = built;
                            pagePerCellKeys = hybridKeys;
                            log().info(LOG_PREFIX + "f2v pack: FAST BOOT + 14-e61 PAGE-COMPOSITE OVERLAY — "
                                    + built.size() + " page(s), " + groupCount
                                    + " light-group display(s), " + additions.size()
                                    + " page CMD row(s), serving pack-page.zip sha1=" + servedSha1);
                        } else {
                            log().info(LOG_PREFIX + "f2v pack: 14-e61 page overlay: no flagged page built ("
                                    + pageSpec + ") — the per-cell path rides");
                        }
                    } catch (Throwable t) {
                        log().warning(LOG_PREFIX + "f2v pack: 14-e61 page-composite overlay FAILED"
                                + " (serving the plain pack, the per-cell path rides): " + t);
                    }
                }
                fastHttp = startPackServer(servedZip, servedSha1);
                visualPack = fastHttp;
                loadCommandItems(servedZip);
                log().info(LOG_PREFIX + "f2v pack: FAST BOOT (cim.f2v.fastBoot) — "
                        + "serving " + servedZip.getFileName() + ", sha1=" + visualPack.sha1()
                        + ", " + fastGallery.size() + " gallery row(s), "
                        + fastItems.size() + " item row(s); rebuild-verification "
                        + "skipped (integrity = the server.properties sha1 pin "
                        + "+ the client's pack hash check)");
                log().info(LOG_PREFIX + "f2v pack: serving " + fastHttp.localUrl()
                        + " bind=" + fastHttp.bindHost() + " public=" + fastHttp.url()
                        + " sha1=" + visualPack.sha1());
                return;
            }
            if (!serverProperties().getProperty("resource-pack", "").isBlank()
                    && Files.isRegularFile(packZip) && Files.isRegularFile(base.resolve("pack.sha1"))) {
                String preSha1 = Files.readString(base.resolve("pack.sha1")).trim();
                result = dev.cim.f2v.F2vPack.rebuildForVerification(modsDir, base);
                boolean match = result.sha1().equals(preSha1);
                log().info(LOG_PREFIX + "f2v pack: built (" + result.items().size()
                        + " item(s), sha1=" + result.sha1() + ") integrity="
                        + (match ? "ok (matches pre-boot build)" : "MISMATCH — serving stored zip"));
            } else {
                List<dev.cim.f2v.F2vPack.VisualItem> rows = Files.isRegularFile(manifest)
                        ? dev.cim.f2v.F2vPack.readManifest(manifest) : List.of();
                result = dev.cim.f2v.F2vPack.build(modsDir, base, rows);
                log().info(LOG_PREFIX + "f2v pack: built (" + result.items().size()
                        + " item(s), sha1=" + result.sha1() + ")");
            }
            // the item channel's tally (manifest rows + allocated mod items), one line per build
            dev.cim.f2v.F2vPack.ItemTally tally = result.tally();
            log().info(LOG_PREFIX + "f2v items: " + tally.resolved() + " mod items resolved ("
                    + tally.manifest() + " from manifest, " + tally.allocated() + " allocated, "
                    + tally.failed() + " failed)");
            if (!result.warnings().isEmpty()) {
                for (String w : result.warnings()) {
                    log().warning(LOG_PREFIX + "f2v pack: warn " + w);
                }
            }
            // the display family: the blocks the note and mushroom slots could not hold (barrier + ItemDisplay)
            long displayed = result.blocks().stream().filter(dev.cim.f2v.F2vPack.VisualBlock::isDisplay).count();
            if (displayed > 0) {
                log().info(LOG_PREFIX + "f2v pack: " + displayed + " mod block(s) on the display family"
                        + " (note and mushroom slots full; barrier + ItemDisplay carriers)");
            }
            f2v = new F2vState(result.items(), result.blocks(), result.gallery(),
                    readFluidTextureMap(base), readFluidCubeMap(base), result.sha1());
            dev.cim.f2v.PackHttp http = startPackServer(packZip, Files.readString(base.resolve("pack.sha1")).trim());
            visualPack = http;
            loadCommandItems(packZip);
            log().info(LOG_PREFIX + "f2v pack: serving " + http.localUrl()
                    + " bind=" + http.bindHost() + " public=" + http.url()
                    + " sha1=" + result.sha1());
        } catch (Throwable t) {
            log().warning(LOG_PREFIX + "f2v pack: init FAILED (visual parity degraded): " + t);
        }
    }

    /**
     * Bind the pack server (cim.f2v.bind / CIM_F2V_BIND, default 0.0.0.0) and
     * resolve the URL players are offered (cim.f2v.publicUrl /
     * CIM_F2V_PUBLIC_URL; fallback server-ip, host address, loopback).
     */
    private dev.cim.f2v.PackHttp startPackServer(Path zip, String sha1) throws IOException {
        String bind = dev.cim.f2v.PackOffer.text("cim.f2v.bind", System.getenv("CIM_F2V_BIND"),
                dev.cim.f2v.PackOffer.DEFAULT_BIND);
        int port = Integer.getInteger("cim.f2v.port", envInt("CIM_F2V_PORT", 25580));
        String explicit = dev.cim.f2v.PackOffer.text("cim.f2v.publicUrl",
                System.getenv("CIM_F2V_PUBLIC_URL"), null);
        String serverIp = serverProperties().getProperty("server-ip");
        String publicUrl = dev.cim.f2v.PackOffer.publicUrl(explicit, serverIp,
                explicit == null && dev.cim.f2v.PackOffer.isAnyLocal(serverIp)
                        ? dev.cim.f2v.PackOffer.guessHostAddress() : null,
                port);
        return dev.cim.f2v.PackHttp.start(zip, bind, port, sha1, publicUrl);
    }

    /**
     * Resolve the join-offer policy once at enable: cim.f2v.autoOffer (default
     * on) is skipped when server.properties already sets resource-pack.
     */
    private void f2vAutoOfferInit() {
        boolean knob = dev.cim.f2v.PackOffer.flag("cim.f2v.autoOffer",
                System.getenv("CIM_F2V_AUTO_OFFER"), true);
        // Required only when the operator named a reachable address: a guessed host
        // address that a remote client cannot reach would kick every player.
        boolean named = dev.cim.f2v.PackOffer.text("cim.f2v.publicUrl",
                System.getenv("CIM_F2V_PUBLIC_URL"), null) != null
                || !dev.cim.f2v.PackOffer.isAnyLocal(serverProperties().getProperty("server-ip"));
        packAutoOfferRequired = dev.cim.f2v.PackOffer.flag("cim.f2v.autoOfferRequired",
                System.getenv("CIM_F2V_AUTO_OFFER_REQUIRED"), named);
        String skip = dev.cim.f2v.PackOffer.autoOfferSkipReason(knob, serverProperties());
        packAutoOffer = skip == null;
        log().info(LOG_PREFIX + (packAutoOffer
                ? "f2v pack: auto-offer on join (required=" + packAutoOfferRequired + ")"
                : "f2v pack: auto-offer off (" + skip + ")"));
    }

    private java.util.Properties serverProperties() {
        return dev.cim.f2v.PackOffer.readServerProperties(
                Path.of(System.getProperty("user.dir"), "server.properties"));
    }

    /** Offer the served pack to one player; logs the deterministic offer marker. */
    private void offerVisualPack(Player player, boolean required) {
        String url = visualPack.url();
        if (player.getAddress() != null && player.getAddress().getAddress() != null
                && player.getAddress().getAddress().isLoopbackAddress()) {
            url = url.replaceFirst("://[^:/]+", "://127.0.0.1");
        }
        player.setResourcePack(url,
                java.util.HexFormat.of().parseHex(visualPack.sha1()), required);
        log().info(LOG_PREFIX + "f2v pack: offered " + player.getName() + " url=" + url);
    }

    /**
     * Client-side pack lifecycle — the vanilla download/apply state machine
     * reported back by every real client (and by cimbot on the wire). The
     * SUCCESSFULLY_LOADED marker is the CI assertion anchor for a pack
     * offered in play. Paper does not emit this event for the configuration
     * phase's server.properties pack.
     */
    @EventHandler
    public void onResourcePackStatus(org.bukkit.event.player.PlayerResourcePackStatusEvent event) {
        log().info(LOG_PREFIX + "f2v pack: status " + event.getPlayer().getName()
                + "=" + event.getStatus());
    }

    /**
     * The HUD channel response leg (dialog-hud-26-3.md §5): the vanilla
     * client hit-tests its own dialog buttons and answers a
     * {@code dynamic/custom} action with
     * {@code ServerboundCustomClickActionPacket}; Paper funnels it into this
     * event — the semantic, coordinate-free replacement for F2F v1's
     * server-side cursor hit-testing. Only our namespaced id logs (the
     * marker the CI asserts).
     */
    @EventHandler
    public void onCustomClick(io.papermc.paper.event.player.PlayerCustomClickEvent event) {
        if (HUD_CLICK_ID.equals(event.getIdentifier())) {
            String payload = event.getTag() != null ? event.getTag().string() : "none";
            log().info(LOG_PREFIX + "[cim-hud] custom click received id="
                    + event.getIdentifier() + " payload=" + payload);
        }
    }

    // ---- M4: player lifecycle -> net watch ----------------------------------

    @EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent event) {
        netWatch.attach(event.getPlayer());
        dev.cim.hud.LiveRecipes.discover(event.getPlayer());
        if (packAutoOffer && visualPack != null) {
            try {
                offerVisualPack(event.getPlayer(), packAutoOfferRequired);
            } catch (RuntimeException e) {
                log().warning(LOG_PREFIX + "f2v pack: join offer FAILED for "
                        + event.getPlayer().getName() + ": " + e);
            }
        }
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        netWatch.detach(event.getPlayer());
    }

    @EventHandler
    public void onServerLoad(ServerLoadEvent event) {
        worldReady = true;
        log().info(LOG_PREFIX + "world ready (ServerLoadEvent " + event.getType()
                + ") — bridge open");
    }

    @Override
    public void onDisable() {
        dev.cim.hud.HudBootstrap.disable();
        log().info(LOG_PREFIX + "paper plugin disabled");
    }

    // ---- module-polled state ------------------------------------------------

    /** Polled by the native module before opening the bridge. */
    public boolean isWorldReady() {
        return worldReady && !getServer().getWorlds().isEmpty();
    }

    /** Default (over)world name for bridge coordinates. */
    public String worldName() {
        World w = getServer().getWorlds().get(0);
        return w.getName();
    }

    /** A launcher without JVM arguments (CRUSSTY) passes the same settings as environment. */
    private static int envInt(String name, int fallback) {
        try {
            String v = System.getenv(name);
            return v == null || v.isBlank() ? fallback : Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    // ---- bridge surface (KernelBridge reflection targets) --------------------

    /** Kernel block read, serialized as a 26.3 blockstate string. */
    public String layerGetBlock(String world, int x, int y, int z) {
        return callSync(() -> {
            Block b = world(world).getBlockAt(x, y, z);
            return b.getBlockData().getAsString();
        });
    }

    /** Kernel block write from a (possibly 1.21.1) blockstate string. */
    public boolean layerSetBlock(String world, int x, int y, int z, String state) {
        return callSync(() -> {
            try {
                org.bukkit.block.data.BlockData data = Bukkit.createBlockData(state);
                world(world).getBlockAt(x, y, z).setBlockData(data);
                return true;
            } catch (Exception e) {
                log().warning(LOG_PREFIX + "layerSetBlock(" + state + ") failed: " + e);
                return false;
            }
        });
    }

    /** Paper-side break (drives the layer→observes-air smoke leg). */
    public boolean paperSetAir(String world, int x, int y, int z) {
        // paper-api 26.3: Block#setAir(boolean) is gone — setType(Material) is
        // the supported surface (verified against the 26.3 build in CI).
        return callSync(() -> {
            world(world).getBlockAt(x, y, z).setType(org.bukkit.Material.AIR);
            return true;
        });
    }

    // ---- entity projection surface (M3.4, KernelBridge reflection targets) ----

    /**
     * Spawn a kernel entity from a 26.3 entity-type key string
     * ("minecraft:oak_boat" — ALREADY remapped by the caller). Coordinates are
     * ABSOLUTE world coordinates, same convention as the block bridge surface
     * (getBlockAt/layerSetBlock). Returns the spawned entity's UUID string,
     * or null on failure.
     */
    public String paperSpawnEntity(String world, double x, double y, double z, String typeKey) {
        return callSync(() -> {
            try {
                String bare = typeKey.contains(":")
                        ? typeKey.substring(typeKey.indexOf(':') + 1) : typeKey;
                org.bukkit.entity.EntityType type =
                        org.bukkit.entity.EntityType.valueOf(bare.toUpperCase(java.util.Locale.ROOT));
                org.bukkit.entity.Entity e = world(world).spawnEntity(
                        new org.bukkit.Location(world(world), x, y, z), type);
                return e.getUniqueId().toString();
            } catch (Exception ex) {
                log().warning(LOG_PREFIX + "paperSpawnEntity(" + typeKey + ") failed: " + ex);
                return null;
            }
        });
    }

    /**
     * List entities in a cube around a point. Each row is
     * {@code uuid|type-key|x|y|z} with 26.3 keys (the caller translates).
     */
    public String[] paperListEntities(String world, double x, double y, double z, double radius) {
        return callSync(() -> {
            org.bukkit.util.BoundingBox box = org.bukkit.util.BoundingBox.of(
                    new org.bukkit.Location(world(world), x - radius, y - radius, z - radius),
                    new org.bukkit.Location(world(world), x + radius, y + radius, z + radius));
            java.util.List<String> rows = new java.util.ArrayList<>();
            for (org.bukkit.entity.Entity e : world(world).getNearbyEntities(box)) {
                org.bukkit.Location l = e.getLocation();
                rows.add(e.getUniqueId() + "|" + e.getType().getKey()
                        + "|" + l.getX() + "|" + l.getY() + "|" + l.getZ());
            }
            return rows.toArray(new String[0]);
        });
    }

    /**
     * Force-load the chunk containing (x, z) so it ENTITY-TICKS without
     * players. Spawn chunks without players are block-ticking only (Minecraft
     * 1.20.5+ semantics): entities spawned there stay untracked and invisible
     * to getEntity/getNearbyEntities. The facade owns a force ticket around
     * entity-projection operations. Returns the previous force state.
     */
    public boolean paperForceChunk(String world, double x, double z, boolean on) {
        return callSync(() -> {
            org.bukkit.World w = world(world);
            int cx = (int) Math.floor(x) >> 4;
            int cz = (int) Math.floor(z) >> 4;
            boolean was = w.isChunkForceLoaded(cx, cz);
            // paper-api 26.3: World#setForceLoaded was renamed —
            // setChunkForceLoaded is the supported surface (javap-verified
            // against the 26.3 build).
            w.setChunkForceLoaded(cx, cz, on);
            return was;
        });
    }

    /**
     * Resolve an entity by UUID and return its 26.3 type key
     * ("minecraft:oak_boat"), or null when absent. UUID lookup is the
     * registration-authoritative channel (box scans can lag a tick behind
     * section indexing).
     */
    public String paperGetEntityType(String world, String uuid) {
        return callSync(() -> {
            try {
                org.bukkit.entity.Entity e =
                        world(world).getEntity(java.util.UUID.fromString(uuid));
                return e == null ? null : e.getType().getKey().toString();
            } catch (IllegalArgumentException badUuid) {
                return null;
            }
        });
    }

    /** Remove a kernel entity by UUID (Paper side). True when it existed. */
    public boolean paperRemoveEntity(String world, String uuid) {
        return callSync(() -> {
            try {
                java.util.UUID id = java.util.UUID.fromString(uuid);
                org.bukkit.entity.Entity e = world(world).getEntity(id);
                if (e == null) {
                    return false;
                }
                e.remove();
                return true;
            } catch (IllegalArgumentException badUuid) {
                return false;
            }
        });
    }

    /**
     * Toggle the glowing shared flag on an entity (M4 metadata leg):
     * a data-flag change is what actually makes the server emit a
     * ClientboundSetEntityDataPacket — spawning with default data does not.
     * paper-api 26.3 surface verified by javap (Entity#setGlowing(boolean)).
     */
    public boolean paperSetEntityGlowing(String world, String uuid, boolean on) {
        return callSync(() -> {
            try {
                org.bukkit.entity.Entity e =
                        world(world).getEntity(java.util.UUID.fromString(uuid));
                if (e == null) {
                    return false;
                }
                e.setGlowing(on);
                return true;
            } catch (IllegalArgumentException badUuid) {
                return false;
            }
        });
    }

    // ---- M4: post-effect control surface + net leg (KernelBridge targets) ----

    /**
     * Send a 26.3 post-effect request to one player by name:
     * {@code sendPostEffects("cimbot", ["minecraft:creeper"])} applies the
     * chain, an EMPTY list clears all. Reflective packet construction (the
     * packet class is NMS, not paper-api). Returns a diagnostics string.
     */
    public String sendPostEffects(String playerName, java.util.List<String> effectIds) {
        return callSync(() -> {
            try {
                Player p = org.bukkit.Bukkit.getPlayerExact(playerName);
                if (p == null) {
                    return "player-not-online";
                }
                Class<?> rl = Class.forName("net.minecraft.resources.Identifier");
                java.util.List<Object> ids = new java.util.ArrayList<>();
                for (String raw : effectIds) {
                    ids.add(makeIdentifier(rl, raw));
                }
                Class<?> pkt = Class.forName(
                        "net.minecraft.network.protocol.common.ClientboundPostEffectsPacket");
                Object packet = pkt.getConstructor(java.util.List.class).newInstance(ids);
                Object handle = p.getClass().getMethod("getHandle").invoke(p);
                Object listener = NetWatch.connectionField(handle.getClass(), "connection").get(handle);
                for (Method m : listener.getClass().getMethods()) {
                    if (m.getName().equals("send") && m.getParameterCount() == 1
                            && m.getParameterTypes()[0].isAssignableFrom(pkt)) {
                        m.invoke(listener, packet);
                        return "sent " + effectIds;
                    }
                }
                return "no-send-method";
            } catch (Throwable t) {
                return "failed: " + t;
            }
        });
    }

    /** Identifier factory across the renamed factory surface. */
    private static Object makeIdentifier(Class<?> rl, String raw) throws Exception {
        String ns = raw.contains(":") ? raw.substring(0, raw.indexOf(':')) : "minecraft";
        String path = raw.contains(":") ? raw.substring(raw.indexOf(':') + 1) : raw;
        for (java.lang.reflect.Method m : rl.getMethods()) {
            if (!java.lang.reflect.Modifier.isStatic(m.getModifiers())) {
                continue;
            }
            Class<?>[] p = m.getParameterTypes();
            if (m.getReturnType() != rl) {
                continue;
            }
            if (p.length == 2 && p[0] == String.class && p[1] == String.class
                    && (m.getName().equals("fromNamespaceAndPath") || m.getName().equals("of"))) {
                return m.invoke(null, ns, path);
            }
            if (p.length == 1 && p[0] == String.class
                    && (m.getName().equals("of") || m.getName().equals("parse")
                        || m.getName().equals("withDefaultNamespace"))) {
                return m.invoke(null, (Object) raw);
            }
        }
        throw new NoSuchMethodException("no Identifier factory for " + raw);
    }

    /** Net watch census (KernelBridge leg diagnostics). */
    public String netWatchCensus() {
        return netWatch.census();
    }

    /**
     * M4 net leg (async — must NOT block the boot smoke): wait for the
     * protocol bot to join, then drive the full wire contract against it:
     * spawn a projected boat, apply + clear a post effect, replay the drift
     * block (block_update on the wire), remove the boat. Completion markers
     * are asserted by the integration job AFTER the bot exits.
     */
    public String startNetLeg() {
        if (netLegStarted) {
            return "already-running";
        }
        netLegStarted = true;
        Thread leg = new Thread(this::runNetLeg, "cim-m4-net-leg");
        leg.setDaemon(true);
        leg.start();
        return "started";
    }

    private void runNetLeg() {
        try {
            log().info(LOG_PREFIX + "f2v net leg: armed (waiting for the protocol bot)");
            Player bot = null;
            for (int i = 0; i < 300 && bot == null; i++) {
                bot = callSync(() -> org.bukkit.Bukkit.getPlayerExact("cimbot"));
                if (bot == null) {
                    Thread.sleep(500);
                }
            }
            if (bot == null) {
                log().info(LOG_PREFIX + "f2v net leg: no bot joined within 150s (skip)");
                return;
            }
            log().info(LOG_PREFIX + "f2v net: bot joined name=" + bot.getName());
            // M6.3 end to end (live.yml): a mod item's menu run by the mod's own code in the
            // layer, for a real connected player, and the Paper inventory it leaves.
            String liveItem = System.getenv("CIM_LIVETEST");
            // The button scan runs in the background from boot; the test presses one, so it waits.
            for (int i = 0; i < 360 && liveItem != null && !dev.cim.hud.HudBootstrap.liveScanDone(); i++) {
                Thread.sleep(500);
            }
            if (liveItem != null && !liveItem.isBlank()) {
                Player target = bot;
                for (String line : callSync(() -> dev.cim.hud.HudBootstrap.liveSelfTest(target, liveItem.trim()))) {
                    log().info("[cim-live] paper " + line);
                }
            }
            String livePlace = System.getenv("CIM_LIVETEST_PLACE");
            if (livePlace != null && !livePlace.isBlank()) {
                Player target = bot;
                for (String line : callSync(() -> dev.cim.hud.HudBootstrap.livePlaceTest(target, livePlace.trim()))) {
                    log().info("[cim-live] paper " + line);
                }
            }
            String liveBlock = System.getenv("CIM_LIVETEST_BLOCK");
            if (liveBlock != null && !liveBlock.isBlank()) {
                Player target = bot;
                for (String line : callSync(() -> dev.cim.hud.HudBootstrap.liveBlockTest(target, liveBlock.trim()))) {
                    log().info("[cim-live] paper " + line);
                }
            }
            // Worldgen probe (survival.yml, boot 1): a far square of chunks is generated now, after the
            // layer's listing, and the carriers of the named mod block below y=70 are counted.
            // 14-e253: the probe loads its chunks ASYNC (the old callSync shape sync-loaded far
            // chunks on the main thread — the wedge class the survival smoke died of); the probe
            // logs its [cim-worldgen] lines itself once the square is loaded.
            String worldgenProbe = System.getenv("CIM_WORLDGEN_PROBE");
            if (worldgenProbe != null && !worldgenProbe.isBlank()) {
                dev.cim.worldgen.ModWorldgen.awaitReady(120_000L);
                // The chunks generated before the layer answered (the spawn area) are decorated by the backfill
                // on the main thread; the probe reads the counters only once they are all done (pending=0).
                dev.cim.worldgen.ModWorldgen.awaitBackfill(120_000L);
                String carrierId = worldgenProbe.trim();
                World overworld = getServer().getWorlds().get(0);
                dev.cim.worldgen.ModWorldgen.probe(overworld, carrierId, 100, 100, 3, 70);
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
                while (waited < 300 && !callSync(dev.cim.hud.HudBootstrap::liveReady)) {
                    Thread.sleep(1000);
                    waited++;
                }
                log().info("[cim-survival] layer ready after " + waited + " s: " + callSync(dev.cim.hud.HudBootstrap::liveReady));
                if ("resume".equals(System.getenv("CIM_SURVIVAL_PHASE"))) {
                    for (String line : callSync(() -> dev.cim.hud.HudBootstrap.survivalResume(target, item))) {
                        log().info("[cim-survival] " + line);
                    }
                    Thread.sleep(2000); // about 40 server ticks (2 s at 20 TPS): the adopted block entity ticks with no menu open
                    for (String line : callSync(() -> dev.cim.hud.HudBootstrap.survivalBreak(target, item))) {
                        log().info("[cim-survival] " + line);
                    }
                } else {
                    for (String line : callSync(() -> dev.cim.hud.HudBootstrap.survivalPlace(target, item))) {
                        log().info("[cim-survival] " + line);
                    }
                    Thread.sleep(2000); // about 40 server ticks (2 s at 20 TPS): the placed block entity ticks with no menu open
                    // The docs/bugs.md #9 legs (survival.yml): the placedbox collision, the full-cell
                    // law and the seat route on the live server — off unless CIM_SURVIVAL_COLLISION
                    // turns them on (the smoke's own receipts keep their shape).
                    if (System.getenv("CIM_SURVIVAL_COLLISION") != null) {
                        for (String line : callSync(() -> dev.cim.hud.HudBootstrap.survivalCollisionPlace(target))) {
                            log().info("[cim-survival] " + line);
                        }
                        Thread.sleep(3000); // about 60 ticks (3 s at 20 TPS): the cows settle onto the shapes
                        for (String line : callSync(() -> dev.cim.hud.HudBootstrap.survivalCollisionStand(target))) {
                            log().info("[cim-survival] " + line);
                        }
                        for (String line : callSync(() -> dev.cim.hud.HudBootstrap.survivalCollisionCleanup(target))) {
                            log().info("[cim-survival] " + line);
                        }
                        // docs/bugs.md #17: the whole-footprint break (the door's other half goes with it).
                        for (String line : callSync(() -> dev.cim.hud.HudBootstrap.survivalMultipart(target))) {
                            log().info("[cim-survival] " + line);
                        }
                        // docs/bugs.md #8 (15-e4): the position-keyed guard's live receipt —
                        // the drift lands, the record heals, the vanilla re-derive never runs.
                        for (String line : callSync(() -> dev.cim.hud.HudBootstrap.survivalGuard(target))) {
                            log().info("[cim-survival] " + line);
                        }
                    }
                    for (String line : callSync(() -> dev.cim.hud.HudBootstrap.survivalKeep(target, item))) {
                        log().info("[cim-survival] " + line);
                    }
                }
            }
            // Attach the outbound net watch HERE, not via PlayerJoinEvent: the
            // join event did not fire on the CI wire order (measured — census
            // stayed empty), and a missed attach silently blinds the watch.
            netWatch.attach(bot);
            String world = worldName();
            boolean deepScan = Boolean.parseBoolean(
                    System.getProperty("cim.netwatch.deep", "true"));
            netWatch.setDeep(deepScan);

            // 0) F2V 2.0 visual item FIRST (measured on 3cab5d8: the bot exits
            //    as soon as its own contract completes — later legs ran after
            //    the bot was gone). The give + its container_set_content
            //    wire proof ride the vanilla codec while the bot is live.
            giveVisualItem("cimbot", "cimtest:test_block");
            Thread.sleep(1500); // inventory sync reaches the bot

            // 0.2) the SELECT row (v2 surface): CMD strings ride the same
            //    vanilla component codec — proves the second ItemsAdder/
            //    Oraxen dispatch family on the wire
            giveVisualItem("cimbot", "cimtest:test_wand");
            Thread.sleep(1500);

            // 0.3) the EQUIPMENT row (M6 pull-forward): an equippable helmet
            //    whose asset_id points at the pack's cimtest:test_armor —
            //    the legacy 1.21.1 armor textures mapped to the 26.3
            //    equipment surface ride the vanilla component codec
            equipVisualArmor("cimbot");
            Thread.sleep(1500);

            // 0.5) M5.4 groundwork: the parity matrix "entities" channel —
            //    item_display rig carrying the modded model's CMD stack. The
            //    bot observes add_entity(minecraft:item_display) on the wire;
            //    the pixel proof is the M5 harness's job once the pack reload
            //    works. Spawned here while the bot is live.
            String dispUuid = spawnVisualDisplay(world, 5, 100, 0, "cimtest:test_block");
            log().info(LOG_PREFIX + "f2v net: display leg uuid=" + dispUuid);
            Thread.sleep(1500); // add_entity reaches the bot

            // 1) projected entity: 1.21.1 boat -> 26.3 oak_boat on the wire
            paperForceChunk(world, 3, 0, true);
            String boatUuid = paperSpawnEntity(world, 3, 100, 0, "minecraft:oak_boat");
            log().info(LOG_PREFIX + "f2v net: boat spawned uuid=" + boatUuid);
            // glowing flag change -> SynchedEntityData delta -> SetEntityData
            // on the wire (a fresh boat with default data sends NO metadata —
            // measured on CI: the metadata leg needs an actual change).
            // paper-api 26.3 surface verified by javap (Entity#setGlowing).
            boolean glow = boatUuid != null
                    && paperSetEntityGlowing(world, boatUuid, true);
            log().info(LOG_PREFIX + "f2v net: boat glowing=" + glow);
            Thread.sleep(2500); // add_entity + set_entity_data reach the bot

            // 2) post effects: apply the vanilla creeper chain, then the
            //    MODDED chain contributed by the F2V pack (c-imagine:cimsepia,
            //    composed from vanilla programs), then clear. The bot parses
            //    the ids on the wire; whether the client RESOLVES the modded
            //    chain from the pack is measured by the M5 xvfb harness (the
            //    registry_names census decides the delivery channel).
            String apply = sendPostEffects("cimbot", java.util.List.of("minecraft:creeper"));
            log().info(LOG_PREFIX + "f2v net: postfx apply -> " + apply);
            Thread.sleep(1500);
            String chain = sendPostEffects("cimbot",
                    java.util.List.of(dev.cim.f2v.F2vPack.MODDED_CHAIN_ID));
            log().info(LOG_PREFIX + "f2v net: postfx modded chain "
                    + dev.cim.f2v.F2vPack.MODDED_CHAIN_ID + " requested -> " + chain);
            Thread.sleep(1500);
            String clear = sendPostEffects("cimbot", java.util.List.of());
            log().info(LOG_PREFIX + "f2v net: postfx clear -> " + clear);
            Thread.sleep(1000);

            // 3) replay the M3.2 drift block — block_update on the wire must
            //    carry the translated 26.3 state (chain -> iron_chain[axis=y]).
            //    TWICE: a change sent before the client finished chunk loading
            //    can be dropped by the client-side tracker (measured on CI).
            paperSetAir(world, 0, 100, 2);
            Thread.sleep(500);
            boolean set = layerSetBlock(world, 0, 100, 2, "minecraft:iron_chain[axis=y]");
            log().info(LOG_PREFIX + "f2v net: drift block replay set=" + set);
            Thread.sleep(1500);
            layerSetBlock(world, 0, 100, 2, "minecraft:air");
            Thread.sleep(500);
            boolean set2 = layerSetBlock(world, 0, 100, 2, "minecraft:iron_chain[axis=y]");
            log().info(LOG_PREFIX + "f2v net: drift block replay-2 set=" + set2);
            Thread.sleep(1500);

            // 3.6) BLOCK channel (parity matrix "blocks",
            //      block-channel-26-3.md): the note_block stand-in placed for
            //      the bot — the wire sees a block update carrying
            //      note_block[instrument=creeper,note=13]; the pack's merged
            //      blockstates override renders it as the modded cube on
            //      stock clients (pixel proof = the visual harness 09/10 leg).
            placeVisualBlock("cimbot", "cimtest:test_block");
            Thread.sleep(1500);

            // 3.7) HUD channel (parity matrix "hud", dialog-hud-26-3.md): a
            //    server-authored screen through the 26.3 dialog registry —
            //    Paper's Dialog.create() inlined builder (no data pack file),
            //    Audience.showDialog (CraftPlayer override sends the
            //    COMMON-phase ClientboundShowDialogPacket), ItemDialogBody
            //    rendering the modded cube stack (the items-channel graphics
            //    INLINE in a form), and a dynamic/custom action — the F2F v1
            //    cursor-hit-testing replacement. The bot observes show_dialog
            //    on the wire and answers with serverbound custom_click; the
            //    plugin logs the PaperPlayerCustomClickEvent marker.
            String dlg = showHudDialog("cimbot", "cimtest:test_block");
            log().info(LOG_PREFIX + "f2v net: hud dialog requested -> " + dlg);
            Thread.sleep(2000); // show_dialog + the bot's custom_click round-trip

            // 4) despawn through the facade -> remove_entities on the wire
            boolean removed = boatUuid != null && paperRemoveEntity(world, boatUuid);
            paperForceChunk(world, 3, 0, false);
            log().info(LOG_PREFIX + "f2v net: boat removed=" + removed);
            Thread.sleep(1500);

            log().info(LOG_PREFIX + "f2v net: leg complete boat=" + boatUuid
                    + " postfx=apply+clear block=iron_chain[axis=y] census="
                    + netWatch.census());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Throwable t) {
            log().warning(LOG_PREFIX + "f2v net leg FAILED: " + t);
        }
    }

    /**
     * Show a server-authored HUD dialog to a player (the parity matrix "hud"
     * channel — dialog-hud-26-3.md).
     *
     * <p>The 26.3 native replacement for F2F v1's ClientOnlyHudSimulator:
     * the dialog registry is a data-driven, server-authored screen system with
     * NATIVE widgets (inputs/bodies/buttons). Paper's {@code Dialog.create()}
     * registers an INLINED entry (no data pack file needed) and
     * {@code Audience.showDialog} (adventure 5.2.0 no-op overridden by
     * CraftPlayer) sends the COMMON-phase {@code ClientboundShowDialogPacket}
     * with the full dialog object inline ({@code ByteBufCodecs.holder(...,
     * fromCodecWithRegistriesTrusted)}). The body renders the modded cube
     * stack ({@code ItemDialogBody} — the items-channel graphics INSIDE a
     * form), and the button carries a {@code dynamic/custom} action whose
     * click comes back as {@code ServerboundCustomClickActionPacket} and
     * surfaces as {@code PaperPlayerCustomClickEvent} — vanilla does the
     * hit-testing, the server gets a semantic event (v1 did the opposite).
     *
     * <p>Main-thread ops are wrapped via the scheduler (the net leg runs
     * async). Logs the [cim-hud] markers the CI asserts.
     */
    private String showHudDialog(String playerName, String moddedItemId) {
        try {
            Player p = Bukkit.getPlayerExact(playerName);
            if (p == null) {
                log().warning(LOG_PREFIX + "f2v hud: player not online: " + playerName);
                return "player-offline";
            }
            final java.util.concurrent.CompletableFuture<String> done =
                    new java.util.concurrent.CompletableFuture<>();
            Bukkit.getScheduler().runTask(this, () -> {
                try {
                    final Player pl = Bukkit.getPlayerExact(playerName);
                    if (pl == null) {
                        done.complete("player-gone");
                        return;
                    }
                    // the modded stack: the host paper item + the manifest CMD
                    // floats (the SAME stack the items channel gives out —
                    // identical pixels, now inside a native form)
                    ItemStack stack = null;
                    if (f2v != null) {
                        for (dev.cim.f2v.F2vPack.VisualItem r : f2v.items()) {
                            if (r.moddedId().equals(moddedItemId)) {
                                String host = r.hostItem();
                                String bare = host.substring(host.indexOf(':') + 1);
                                org.bukkit.Material m = org.bukkit.Material.matchMaterial(bare);
                                if (m != null) {
                                    stack = new ItemStack(m);
                                    org.bukkit.inventory.meta.ItemMeta meta = stack.getItemMeta();
                                    if (meta != null) {
                                        meta.displayName(net.kyori.adventure.text.Component.text(
                                                moddedItemId));
                                        org.bukkit.inventory.meta.components.CustomModelDataComponent cmd =
                                                meta.getCustomModelDataComponent();
                                        cmd.setFloats(java.util.List.of(r.cmd()));
                                        meta.setCustomModelDataComponent(cmd);
                                        stack.setItemMeta(meta);
                                    }
                                }
                                break;
                            }
                        }
                    }
                    if (stack == null) {
                        stack = new ItemStack(org.bukkit.Material.PAPER); // degraded but valid
                    }
                    final ItemStack bodyStack = stack;
                    io.papermc.paper.dialog.Dialog dialog = io.papermc.paper.dialog.Dialog.create(b -> b.empty()
                            .base(io.papermc.paper.registry.data.dialog.DialogBase.builder(
                                            net.kyori.adventure.text.Component.text("c-imagine HUD"))
                                    .canCloseWithEscape(true)
                                    // HUD overlays must NOT pause: the pause+
                                    // after_action validation rejects it
                                    .pause(false)
                                    .afterAction(io.papermc.paper.registry.data.dialog.DialogBase.DialogAfterAction.CLOSE)
                                    .body(java.util.List.of(
                                            io.papermc.paper.registry.data.dialog.body.DialogBody.plainMessage(
                                                    net.kyori.adventure.text.Component.text(
                                                            "The modded cube, rendered by the vanilla client inside a server-authored form:"),
                                                    250),
                                            io.papermc.paper.registry.data.dialog.body.DialogBody.item(
                                                    bodyStack)
                                                    .showDecorations(true)
                                                    .showTooltip(false)
                                                    .width(64)
                                                    .height(64)
                                                    .build()))
                                    .inputs(java.util.List.of())
                                    .build())
                            .type(io.papermc.paper.registry.data.dialog.type.DialogType.multiAction(
                                    java.util.List.of(
                                            io.papermc.paper.registry.data.dialog.ActionButton.create(
                                                    net.kyori.adventure.text.Component.text("Click me (custom)"),
                                                    net.kyori.adventure.text.Component.text(
                                                            "fires the serverbound custom_click — the v1 hit-testing replacement"),
                                                    150,
                                                    io.papermc.paper.registry.data.dialog.action.DialogAction.customClick(
                                                            HUD_CLICK_ID,
                                                            net.kyori.adventure.nbt.api.BinaryTagHolder.binaryTagHolder(
                                                                    "{\"from\":\"c-imagine\",\"leg\":\"hud-dialog\"}"))),
                                            io.papermc.paper.registry.data.dialog.ActionButton.create(
                                                    net.kyori.adventure.text.Component.text("Close"),
                                                    null,
                                                    150,
                                                    null)),
                                    null,
                                    2)));
                    pl.showDialog(dialog);
                    log().info(LOG_PREFIX + "[cim-hud] dialog shown to " + playerName
                            + " click-id=" + HUD_CLICK_ID);
                    done.complete("shown");
                } catch (Throwable t) {
                    log().warning(LOG_PREFIX + "[cim-hud] show FAILED: " + t);
                    done.complete("show-failed: " + t);
                }
            });
            return done.get(10, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Throwable t) {
            log().warning(LOG_PREFIX + "f2v hud: FAILED: " + t);
            return "failed: " + t;
        }
    }

    /**
     * Give one manifest-mapped visual item to a player (M5.2 item leg).
     *
     * <p>The F2F v1 mechanism on the 26.3 surface: the item handed out is
     * the HOST vanilla item carrying a {@code custom_model_data} component;
     * the generated pack's {@code items/<host>.json} range_dispatch turns
     * that CMD into the modded item model, so a stock client shows exactly
     * what a modded client would. paper-api 26.3 surface javap-verified
     * (ItemMeta#getCustomModelDataComponent + CustomModelDataComponent
     * floats). Logs the inventory-verified marker the CI asserts.
     */
    List<String> f2vItemIds() {
        F2vState state = f2v;
        if (state == null || state.items() == null) {
            return List.of();
        }
        return state.items().stream()
                .map(dev.cim.f2v.F2vPack.VisualItem::moddedId)
                .toList();
    }

    void giveVisualItem(String playerName, String moddedItemId) {
        try {
            if (f2v == null) {
                log().warning(LOG_PREFIX + "f2v item: give skipped (pipeline not ready)");
                return;
            }
            dev.cim.f2v.F2vPack.VisualItem row = null;
            for (dev.cim.f2v.F2vPack.VisualItem r : f2v.items()) {
                if (r.moddedId().equals(moddedItemId)) {
                    row = r;
                    break;
                }
            }
            if (row == null) {
                log().warning(LOG_PREFIX + "f2v item: no manifest row for "
                        + moddedItemId + " (give skipped)");
                return;
            }
            final dev.cim.f2v.F2vPack.VisualItem visual = row;
            Player p = Bukkit.getPlayerExact(playerName);
            if (p == null) {
                log().warning(LOG_PREFIX + "f2v item: player not online: " + playerName);
                return;
            }
            // inventory ops are main-thread-only (the net leg runs async)
            boolean selectRow = !visual.isFloatDispatch();
            String verifiedLine = callSync(() -> {
                ItemStack stack = manifestStack(visual);
                if (stack == null) {
                    return "unknown host material " + visual.hostItem();
                }
                Material material = stack.getType();
                var leftover = p.getInventory().addItem(stack);
                // verify: the inventory must hold the host item with the exact CMD
                boolean verified = false;
                for (ItemStack inv : p.getInventory().getContents()) {
                    if (inv == null || inv.getType() != material || !inv.hasItemMeta()) {
                        continue;
                    }
                    var meta = inv.getItemMeta();
                    if (!meta.hasCustomModelDataComponent()) {
                        continue;
                    }
                    if (selectRow) {
                        if (meta.getCustomModelDataComponent().getStrings()
                                .contains(visual.selectValue())) {
                            verified = true;
                            break;
                        }
                    } else if (meta.getCustomModelDataComponent().getFloats()
                            .contains(visual.cmd())) {
                        verified = true;
                        break;
                    }
                }
                return (verified ? "verified" : "NOT verified")
                        + (leftover.isEmpty() ? "" : ", leftover=" + leftover.size());
            });
            log().info(LOG_PREFIX + "f2v item: gave " + moddedItemId + " as "
                    + row.hostItem() + " "
                    + (selectRow ? "strings=[" + row.selectValue() + "]" : "cmd=" + row.cmd())
                    + " (inventory " + verifiedLine + ")");
        } catch (Throwable t) {
            log().warning(LOG_PREFIX + "f2v item: give FAILED: " + t);
        }
    }

    /**
     * The manifest carrier of one visual item: the host vanilla item with its
     * custom_model_data component (strings for a select row, floats otherwise).
     * Null when the host material is unknown. Shared by giveVisualItem and
     * {@code /cim give}.
     */
    private static ItemStack manifestStack(dev.cim.f2v.F2vPack.VisualItem visual) {
        String bare = visual.hostItem().substring(visual.hostItem().indexOf(':') + 1);
        Material material = Material.matchMaterial(bare);
        if (material == null) {
            return null;
        }
        boolean selectRow = !visual.isFloatDispatch();
        ItemStack stack = new ItemStack(material);
        stack.editMeta(meta -> {
            CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
            if (selectRow) {
                cmd.setStrings(List.of(visual.selectValue()));
            } else {
                cmd.setFloats(List.of(visual.cmd()));
            }
            meta.setCustomModelDataComponent(cmd);
        });
        return stack;
    }

    /**
     * {@code /cim give <player> <moddedItemId> [count]} — operator hand-out of a
     * modded item. The id resolves through the manifest first (the stack
     * giveVisualItem builds), then the allocated set (the stack ScreenHud's
     * carrier builds). The count is split into stacks of the item's max stack
     * size; anything the inventory cannot hold is reported as leftover.
     * Runs on the server thread (command dispatch), so inventory ops are direct.
     */
    private void giveModdedItem(CommandSender sender, String playerName, String moddedId, String countArg) {
        int count;
        try {
            count = Integer.parseInt(countArg);
        } catch (NumberFormatException nfe) {
            count = 0;
        }
        if (count < 1 || count > 4096) {
            sender.sendMessage(LOG_PREFIX + "give: count must be 1..4096, got " + countArg);
            return;
        }
        Player target = Bukkit.getPlayerExact(playerName);
        if (target == null) {
            sender.sendMessage(LOG_PREFIX + "give: unknown player (not online): " + playerName);
            return;
        }
        dev.cim.f2v.F2vPack.VisualItem row = null;
        if (f2v != null) {
            for (dev.cim.f2v.F2vPack.VisualItem r : f2v.items()) {
                if (r.moddedId().equals(moddedId)) {
                    row = r;
                    break;
                }
            }
        }
        ItemStack template;
        if (row != null) {
            template = manifestStack(row);
            if (template == null) {
                sender.sendMessage(LOG_PREFIX + "give: unknown host material " + row.hostItem()
                        + " for " + moddedId);
                return;
            }
        } else if (dev.cim.hud.HudBootstrap.hasAllocatedItem(moddedId)) {
            template = dev.cim.hud.HudBootstrap.carrierStack(moddedId);
            if (template == null || template.getType().isAir()) {
                sender.sendMessage(LOG_PREFIX + "give: the HUD layer is not ready; try again in a moment");
                return;
            }
        } else {
            sender.sendMessage(LOG_PREFIX + "give: unknown modded item id: " + moddedId
                    + " (not in the manifest or the allocated set)");
            return;
        }
        // The layer's own data for the item (its max damage, enchantability) when it answers.
        ItemStack fresh = dev.cim.hud.HudBootstrap.freshStack(moddedId);
        if (fresh != null && !fresh.getType().isAir()) {
            template = fresh;
        }
        int max = Math.max(1, template.getMaxStackSize());
        java.util.List<ItemStack> stacks = new java.util.ArrayList<>();
        for (int remaining = count; remaining > 0; remaining -= max) {
            ItemStack s = template.clone();
            s.setAmount(Math.min(max, remaining));
            stacks.add(s);
        }
        int left = 0;
        for (ItemStack rest : target.getInventory().addItem(stacks.toArray(new ItemStack[0])).values()) {
            left += rest.getAmount();
        }
        sender.sendMessage(LOG_PREFIX + "give: " + (count - left) + " x " + moddedId
                + " -> " + target.getName() + (left > 0 ? " (" + left + " did not fit)" : ""));
        log().info(LOG_PREFIX + "give: " + moddedId + " x" + (count - left) + " to " + target.getName()
                + " by " + sender.getName());
    }

    // ---- /cim inspect: the server's own view, for the parity harness (OURS observations) ----

    /** The Gson the inspect lines are written with (Paper ships Gson, as the JSON readers above use it). */
    private static final com.google.gson.Gson INSPECT_GSON = new com.google.gson.GsonBuilder().disableHtmlEscaping().create();
    /** The layer's stack JSON carries its own id ({@code {"id":"create:x",...}}). */
    /** The most cells one {@code inspect blocks} box may name. */
    static final int INSPECT_BLOCKS_CAP = 4096;
    private static final java.util.regex.Pattern INSPECT_LIVE_ID =
            java.util.regex.Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"");

    /**
     * {@code /cim inspect block|inv|entities} — prints one {@code CIM-INSPECT} JSON line to the sender
     * and the server log. Runs on the server thread (command dispatch).
     */
    private void inspect(CommandSender sender, String[] args) {
        String usage = LOG_PREFIX + "inspect: /cim inspect block <x> <y> <z> | blocks <x1> <y1> <z1> <x2> <y2> <z2> | be <x> <y> <z> | inv <player> | entities <x> <y> <z> <r> | screen <player>";
        try {
            switch (args[1].toLowerCase(Locale.ROOT)) {
                case "block" -> {
                    if (args.length != 5) {
                        sender.sendMessage(usage);
                        return;
                    }
                    inspectBlock(sender, inspectWorld(sender), Integer.parseInt(args[2]),
                            Integer.parseInt(args[3]), Integer.parseInt(args[4]));
                }
                case "blocks" -> {
                    if (args.length != 8) {
                        sender.sendMessage(usage);
                        return;
                    }
                    inspectBlocks(sender, inspectWorld(sender), Integer.parseInt(args[2]), Integer.parseInt(args[3]),
                            Integer.parseInt(args[4]), Integer.parseInt(args[5]), Integer.parseInt(args[6]),
                            Integer.parseInt(args[7]));
                }
                case "be" -> {
                    if (args.length != 5) {
                        sender.sendMessage(usage);
                        return;
                    }
                    inspectBlockEntity(sender, Integer.parseInt(args[2]), Integer.parseInt(args[3]),
                            Integer.parseInt(args[4]));
                }
                case "inv" -> {
                    if (args.length != 3) {
                        sender.sendMessage(usage);
                        return;
                    }
                    inspectInventory(sender, args[2]);
                }
                case "screen" -> {
                    if (args.length != 3) {
                        sender.sendMessage(usage);
                        return;
                    }
                    inspectScreen(sender, args[2]);
                }
                case "entities" -> {
                    if (args.length != 6) {
                        sender.sendMessage(usage);
                        return;
                    }
                    double r = Double.parseDouble(args[5]);
                    if (!(r >= 0 && r <= 128)) {
                        sender.sendMessage(LOG_PREFIX + "inspect: radius must be 0..128, got " + args[5]);
                        return;
                    }
                    inspectEntities(sender, inspectWorld(sender), Double.parseDouble(args[2]),
                            Double.parseDouble(args[3]), Double.parseDouble(args[4]), r);
                }
                default -> sender.sendMessage(usage);
            }
        } catch (NumberFormatException nfe) {
            sender.sendMessage(LOG_PREFIX + "inspect: bad number in: " + String.join(" ", args));
        }
    }

    /** The sender's world when it stands in one, else the main world. */
    private static World inspectWorld(CommandSender sender) {
        return sender instanceof Player p ? p.getWorld() : Bukkit.getWorlds().get(0);
    }

    /**
     * Logs one {@code CIM-INSPECT} line at INFO. A player sender gets it in chat only when
     * {@code -Dcim.inspect.echo=true} is set (the harness reads the server log and the JSON
     * covers the screenshots); a console sender always gets it.
     */
    private void emitInspect(CommandSender sender, com.google.gson.JsonObject obj) {
        String line = "CIM-INSPECT " + INSPECT_GSON.toJson(obj);
        if (!(sender instanceof Player) || Boolean.getBoolean("cim.inspect.echo")) {
            sender.sendMessage(line);
        }
        log().info(line);
    }

    /**
     * The modded id a Paper stack carries, or null for a vanilla stack. Order: the layer's own JSON
     * kept in the stack's PDC (LiveBridge {@code live_stack}), the allocated item_model, the display
     * item_model, then the manifest row whose host item and custom_model_data match the stack.
     */
    private String moddedIdOfStack(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return null;
        }
        org.bukkit.inventory.meta.ItemMeta meta = stack.getItemMeta();
        String json = liveStackOf(stack);
        if (json != null) {
            java.util.regex.Matcher m = INSPECT_LIVE_ID.matcher(json);
            if (m.find()) {
                return m.group(1);
            }
        }
        if (meta.hasItemModel()) {
            String key = meta.getItemModel().toString();
            String allocated = F2vPack.moddedIdOfItemModel(key);
            if (allocated != null && dev.cim.hud.HudBootstrap.hasAllocatedItem(allocated)) {
                return allocated;
            }
            String display = F2vPack.moddedIdOfDisplayItemModel(key);
            if (display != null) {
                return display;
            }
        }
        if (f2v != null && meta.hasCustomModelDataComponent()) {
            CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
            for (dev.cim.f2v.F2vPack.VisualItem row : f2v.items()) {
                String bare = row.hostItem().substring(row.hostItem().indexOf(':') + 1);
                if (Material.matchMaterial(bare) != stack.getType()) {
                    continue;
                }
                if (row.isFloatDispatch()) {
                    List<Float> floats = cmd.getFloats();
                    if (!floats.isEmpty() && floats.get(0) == row.cmd()) {
                        return row.moddedId();
                    }
                } else {
                    List<String> strings = cmd.getStrings();
                    if (!strings.isEmpty() && strings.get(0).equals(row.selectValue())) {
                        return row.moddedId();
                    }
                }
            }
        }
        return null;
    }

    /**
     * The layer's own stack JSON a Paper stack carries in its PDC ({@code live_stack}; LiveBridge keeps it for
     * a stand-in or a stack with components), or null when the stack has none (a bare stack: no damage, no
     * components, its id alone rebuilds it).
     */
    private String liveStackOf(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return null;
        }
        return stack.getItemMeta().getPersistentDataContainer().get(new org.bukkit.NamespacedKey(this, "live_stack"),
                org.bukkit.persistence.PersistentDataType.STRING);
    }

    /** The modded block a note or mushroom carrier state stands for (its carrier key), or null. */
    private String moddedBlockOfState(String state) {
        String key = F2vPack.carrierKeyOf(state);
        if (key == null || f2v == null) {
            return null;
        }
        for (dev.cim.f2v.F2vPack.VisualBlock row : f2v.blocks()) {
            if (!row.isDisplay() && row.key().equals(key)) {
                return row.moddedBlockId();
            }
        }
        return null;
    }

    /**
     * A Bukkit block-data string in vanilla's form: the id, then its properties sorted by name
     * ({@code minecraft:oak_stairs[facing=north,half=bottom]}). A property-less state is the bare id.
     */
    static String normalizeBlockState(String data) {
        int open = data.indexOf('[');
        if (open < 0) {
            return data;
        }
        String name = data.substring(0, open);
        int close = data.lastIndexOf(']');
        String body = close > open ? data.substring(open + 1, close) : "";
        java.util.TreeMap<String, String> props = new java.util.TreeMap<>();
        for (String pair : body.split(",")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                props.put(pair.substring(0, eq), pair.substring(eq + 1));
            }
        }
        if (props.isEmpty()) {
            return name;
        }
        java.util.StringJoiner sj = new java.util.StringJoiner(",", name + "[", "]");
        props.forEach((k, v) -> sj.add(k + "=" + v));
        return sj.toString();
    }

    /**
     * The modded id a block stands for when it is a carrier (a display barrier's chunk key, else a note or
     * mushroom state's carrier key), or null for anything else.
     */
    private String moddedBlockIdAt(Block block) {
        String modded = null;
        if (dev.cim.hud.HudBootstrap.isDisplayCarrier(block.getType())) {
            modded = dev.cim.hud.HudBootstrap.displayIdAt(block);
        }
        if (modded == null) {
            modded = moddedBlockOfState(block.getBlockData().getAsString());
        }
        return modded;
    }

    /**
     * {@code /cim inspect blocks x1 y1 z1 x2 y2 z2}: the count of each block id in the box (inclusive corners,
     * any order), capped at {@link #INSPECT_BLOCKS_CAP} cells. Each cell names itself as {@code inspect block}
     * does (a carrier as its modded id, anything else as its vanilla id); air is omitted.
     */
    private void inspectBlocks(CommandSender sender, World world, int x1, int y1, int z1, int x2, int y2, int z2) {
        int minX = Math.min(x1, x2), maxX = Math.max(x1, x2);
        int minY = Math.min(y1, y2), maxY = Math.max(y1, y2);
        int minZ = Math.min(z1, z2), maxZ = Math.max(z1, z2);
        long cells = (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        if (cells > INSPECT_BLOCKS_CAP) {
            sender.sendMessage(LOG_PREFIX + "inspect: blocks box has " + cells + " cells; the cap is "
                    + INSPECT_BLOCKS_CAP);
            return;
        }
        java.util.TreeMap<String, Integer> counts = new java.util.TreeMap<>();
        // Non-carrier cells with the same block data share one carrier lookup (the lookup scans the pack rows).
        java.util.HashMap<String, String> vanillaByData = new java.util.HashMap<>();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    Block block = world.getBlockAt(x, y, z);
                    if (block.getType().isAir()) {
                        continue;
                    }
                    String id;
                    if (dev.cim.hud.HudBootstrap.isDisplayCarrier(block.getType())) {
                        id = moddedBlockIdAt(block);
                        if (id == null) {
                            id = block.getType().getKey().toString();
                        }
                    } else {
                        String data = block.getBlockData().getAsString();
                        id = vanillaByData.get(data);
                        if (id == null) {
                            id = moddedBlockOfState(data);
                            if (id == null) {
                                id = block.getType().getKey().toString();
                            }
                            vanillaByData.put(data, id);
                        }
                    }
                    counts.merge(id, 1, Integer::sum);
                }
            }
        }
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.addProperty("kind", "blocks");
        o.add("from", vec3i(minX, minY, minZ));
        o.add("to", vec3i(maxX, maxY, maxZ));
        o.addProperty("cells", cells);
        com.google.gson.JsonObject byId = new com.google.gson.JsonObject();
        counts.forEach(byId::addProperty);
        o.add("counts", byId);
        emitInspect(sender, o);
    }

    private static com.google.gson.JsonArray vec3i(int x, int y, int z) {
        com.google.gson.JsonArray a = new com.google.gson.JsonArray();
        a.add(x);
        a.add(y);
        a.add(z);
        return a;
    }

    /**
     * {@code inspect block}: the block at a position. The layer has no "state at x y z" request (its
     * blockinfo takes an id; save/open-block answer block entities only), so the answer comes from
     * the carriers: a display barrier's chunk key, then the note or mushroom state's carrier key. The
     * carrier states do not hold the mod's properties, so a carrier answer is the id with
     * {@code partial:true}. Anything else is Paper's own block state, normalized.
     */
    private void inspectBlock(CommandSender sender, World world, int x, int y, int z) {
        Block block = world.getBlockAt(x, y, z);
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.addProperty("kind", "block");
        com.google.gson.JsonArray pos = new com.google.gson.JsonArray();
        pos.add(x);
        pos.add(y);
        pos.add(z);
        o.add("pos", pos);
        String modded = moddedBlockIdAt(block);
        if (modded != null) {
            // The real state, when Paper kept it (a placed block) or the layer holds it (a ticking one).
            String placed = dev.cim.hud.HudBootstrap.placedStateAt(this, block);
            String layer = placed == null ? dev.cim.hud.HudBootstrap.layerStateAt(block) : null;
            String real = placed != null && stateIdOf(placed).equals(modded) ? placed
                    : layer != null && stateIdOf(layer).equals(modded) ? layer : null;
            o.addProperty("id", modded);
            o.addProperty("state", real != null ? real : modded);
            o.addProperty("source", real == null ? "carrier" : real == placed ? "placed" : "layer");
            if (real == null) {
                o.addProperty("partial", true);
            }
        } else {
            String state = normalizeBlockState(block.getBlockData().getAsString());
            o.addProperty("id", block.getType().getKey().toString());
            o.addProperty("state", state);
            o.addProperty("source", "paper");
        }
        emitInspect(sender, o);
    }

    /**
     * {@code /cim inspect be x y z}: the layer's real block entity there, as its saveWithFullMetadata JSON
     * under {@code nbt} ({@code id} is the BE type id; both null when the layer holds none).
     */
    private void inspectBlockEntity(CommandSender sender, int x, int y, int z) {
        World world = inspectWorld(sender);
        Block block = world.getBlockAt(x, y, z);
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.addProperty("kind", "be");
        com.google.gson.JsonArray pos = new com.google.gson.JsonArray();
        pos.add(x);
        pos.add(y);
        pos.add(z);
        o.add("pos", pos);
        String json = dev.cim.hud.HudBootstrap.layerBlockEntityAt(block);
        com.google.gson.JsonElement nbt = json == null ? null : com.google.gson.JsonParser.parseString(json);
        String type = nbt != null && nbt.isJsonObject() && nbt.getAsJsonObject().has("id")
                ? nbt.getAsJsonObject().get("id").getAsString() : null;
        o.addProperty("id", type);
        o.add("nbt", nbt == null ? com.google.gson.JsonNull.INSTANCE : nbt);
        emitInspect(sender, o);
    }

    /** The block id of a state text ({@code ns:id[k=v]} gives {@code ns:id}). */
    private static String stateIdOf(String state) {
        int open = state.indexOf('[');
        return open < 0 ? state : state.substring(0, open);
    }

    /** One stack as an inspect object: the modded id when it is a carrier, else the vanilla id; plus its count. */
    private com.google.gson.JsonObject stackJson(ItemStack stack) {
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        String modded = moddedIdOfStack(stack);
        boolean empty = stack == null || stack.getType().isAir();
        o.addProperty("id", modded != null ? modded : empty ? "minecraft:air" : stack.getType().getKey().toString());
        o.addProperty("count", empty ? 0 : stack.getAmount());
        o.addProperty("modded", modded != null);
        return o;
    }

    /** An entity transformation as its translation, left/right rotation quaternions (x,y,z,w) and scale. */
    private static com.google.gson.JsonObject transformationJson(org.bukkit.util.Transformation t) {
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.add("translation", vec3(t.getTranslation().x, t.getTranslation().y, t.getTranslation().z));
        o.add("left_rotation", quat(t.getLeftRotation()));
        o.add("scale", vec3(t.getScale().x, t.getScale().y, t.getScale().z));
        o.add("right_rotation", quat(t.getRightRotation()));
        return o;
    }

    private static com.google.gson.JsonArray vec3(float x, float y, float z) {
        com.google.gson.JsonArray a = new com.google.gson.JsonArray();
        a.add(x);
        a.add(y);
        a.add(z);
        return a;
    }

    private static com.google.gson.JsonArray quat(org.joml.Quaternionf q) {
        com.google.gson.JsonArray a = new com.google.gson.JsonArray();
        a.add(q.x);
        a.add(q.y);
        a.add(q.z);
        a.add(q.w);
        return a;
    }

    /** {@code inspect inv <player>}: every slot — hotbar, main, armor, offhand, cursor — as one line. */
    private void inspectInventory(CommandSender sender, String playerName) {
        Player p = Bukkit.getPlayerExact(playerName);
        if (p == null) {
            sender.sendMessage(LOG_PREFIX + "inspect: unknown player (not online): " + playerName);
            return;
        }
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        com.google.gson.JsonArray slots = new com.google.gson.JsonArray();
        for (int i = 0; i < 9; i++) {
            slots.add(inspectSlot("hotbar", i, inv.getItem(i)));
        }
        for (int i = 9; i < 36; i++) {
            slots.add(inspectSlot("main", i, inv.getItem(i)));
        }
        String[] armor = {"boots", "leggings", "chestplate", "helmet"};
        ItemStack[] worn = inv.getArmorContents();
        for (int k = 0; k < armor.length; k++) {
            slots.add(inspectSlot("armor." + armor[k], 36 + k, k < worn.length ? worn[k] : null));
        }
        slots.add(inspectSlot("offhand", 40, inv.getItemInOffHand()));
        slots.add(inspectSlot("cursor", -1, p.getItemOnCursor()));
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.addProperty("kind", "inv");
        o.addProperty("player", p.getName());
        o.add("slots", slots);
        emitInspect(sender, o);
    }

    /**
     * {@code inspect screen <player>}: the menu that is OPEN on the server (a mod menu the HUD draws counts
     * too), by registry id and class, with its scene name and the slots as the menu holds them.
     */
    private void inspectScreen(CommandSender sender, String playerName) {
        Player p = Bukkit.getPlayerExact(playerName);
        if (p == null) {
            sender.sendMessage(LOG_PREFIX + "inspect: unknown player (not online): " + playerName);
            return;
        }
        dev.cim.hud.ScreenHud.InspectScreen v = dev.cim.hud.HudBootstrap.inspectScreenForHarness(p,
                this::moddedIdOfStack);
        // A vanilla-container-backed menu (schematic table, furnace) has no HUD session: its top slots are
        // the container's own, mapped back to modded ids the same way as inspect inv.
        org.bukkit.inventory.InventoryView view = p.getOpenInventory();
        org.bukkit.inventory.Inventory top = view == null ? null : view.getTopInventory();
        // The player's own 2x2 crafting view is CRAFTING with 5 slots; a furnace (3 slots) or a bigger
        // grid is a container.
        boolean container = top != null && (top.getSize() > 5
                || top.getType() != org.bukkit.event.inventory.InventoryType.CRAFTING)
                && (!v.open() || v.slots().isEmpty());
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.addProperty("kind", "screen");
        o.addProperty("player", p.getName());
        o.addProperty("open", v.open() || container);
        String menuType = v.menuType();
        if (container && menuType == null) {
            menuType = top.getType().name().toLowerCase(java.util.Locale.ROOT);
        }
        o.add("menu_type", menuType == null ? com.google.gson.JsonNull.INSTANCE
                : new com.google.gson.JsonPrimitive(menuType));
        // The simple class name (ToolboxMenu), as the spec and the runner's notes use it.
        String cls = v.menuClass() == null ? null
                : v.menuClass().substring(Math.max(v.menuClass().lastIndexOf('.'), v.menuClass().lastIndexOf('$')) + 1);
        o.add("menu_class", cls == null ? com.google.gson.JsonNull.INSTANCE : new com.google.gson.JsonPrimitive(cls));
        o.addProperty("screen", container && !v.open() ? "container" : v.screen());
        String title = v.title();
        if (container && title == null && view != null) {
            title = view.getTitle();
        }
        o.add("title", title == null ? com.google.gson.JsonNull.INSTANCE
                : new com.google.gson.JsonPrimitive(title));
        com.google.gson.JsonArray slots = new com.google.gson.JsonArray();
        if (container) {
            for (int i = 0; i < top.getSize(); i++) {
                ItemStack stack = top.getItem(i);
                if (stack == null || stack.getType().isAir()) {
                    continue;
                }
                String item = moddedIdOfStack(stack);
                if (item == null) {
                    item = stack.getType().getKey().toString();
                }
                com.google.gson.JsonObject so = new com.google.gson.JsonObject();
                so.addProperty("index", i);
                so.addProperty("item", item);
                so.addProperty("count", stack.getAmount());
                slots.add(so);
            }
        } else {
            for (dev.cim.hud.ScreenHud.InspectSlot s : v.slots()) {
                com.google.gson.JsonObject so = new com.google.gson.JsonObject();
                so.addProperty("index", s.index());
                so.addProperty("item", s.item());
                so.addProperty("count", s.count());
                slots.add(so);
            }
        }
        o.add("slots", slots);
        emitInspect(sender, o);
    }

    private com.google.gson.JsonObject inspectSlot(String group, int index, ItemStack stack) {
        com.google.gson.JsonObject o = stackJson(stack);
        o.addProperty("slot", group);
        o.addProperty("index", index);
        putDurability(o, stack);
        return o;
    }

    /**
     * The durability fields of one slot: {@code damage}, {@code max_damage} (null when the item has none) and
     * {@code damage_source}. A modded stack with the layer's JSON in its PDC answers from the layer
     * ({@code "layer"}: the {@code minecraft:damage} component, 0 when absent; {@code minecraft:max_damage} when
     * the layer's patch names one, else null, since the layer's JSON omits the item prototype's max). A modded
     * stack without that JSON, and any other stack, answers from the Paper item: {@code "carrier"} for a
     * modded id, {@code "paper"} for a vanilla one. Empty slots carry damage 0, max_damage null, source null.
     */
    private void putDurability(com.google.gson.JsonObject o, ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            o.addProperty("damage", 0);
            o.add("max_damage", com.google.gson.JsonNull.INSTANCE);
            o.add("damage_source", com.google.gson.JsonNull.INSTANCE);
            return;
        }
        String live = moddedIdOfStack(stack) != null ? liveStackOf(stack) : null;
        com.google.gson.JsonObject layer = null;
        if (live != null) {
            try {
                com.google.gson.JsonElement parsed = com.google.gson.JsonParser.parseString(live);
                layer = parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
            } catch (RuntimeException badJson) {
                layer = null;
            }
        }
        if (layer != null) {
            com.google.gson.JsonObject comps = layer.has("components") && layer.get("components").isJsonObject()
                    ? layer.getAsJsonObject("components") : new com.google.gson.JsonObject();
            int damage = comps.has("minecraft:damage") ? comps.get("minecraft:damage").getAsInt() : 0;
            o.addProperty("damage", damage);
            if (comps.has("minecraft:max_damage")) {
                o.addProperty("max_damage", comps.get("minecraft:max_damage").getAsInt());
            } else {
                o.add("max_damage", com.google.gson.JsonNull.INSTANCE);
            }
            o.addProperty("damage_source", "layer");
            return;
        }
        org.bukkit.inventory.meta.ItemMeta meta = stack.getItemMeta();
        int damage = meta instanceof org.bukkit.inventory.meta.Damageable d ? d.getDamage() : 0;
        int max = stack.getType().getMaxDurability();
        o.addProperty("damage", damage);
        if (max > 0) {
            o.addProperty("max_damage", max);
        } else {
            o.add("max_damage", com.google.gson.JsonNull.INSTANCE);
        }
        o.addProperty("damage_source", moddedIdOfStack(stack) != null ? "carrier" : "paper");
    }

    /**
     * {@code inspect entities <x> <y> <z> <r>}: the entities within r of a point. A display carrier of a
     * mod block (chunk-keyed, PDC {@code cim:display_id}) reports the modded block id as its type;
     * everything else reports its vanilla type. Item entities and item displays carry their stack
     * mapped like an inventory slot. Layer-only mod entities have no Paper entity, so none show here.
     */
    private void inspectEntities(CommandSender sender, World world, double x, double y, double z, double r) {
        org.bukkit.Location centre = new org.bukkit.Location(world, x, y, z);
        com.google.gson.JsonArray out = new com.google.gson.JsonArray();
        org.bukkit.NamespacedKey displayId = new org.bukkit.NamespacedKey("cim", "display_id");
        for (org.bukkit.entity.Entity e : world.getNearbyEntities(centre, r, r, r)) {
            if (e.getLocation().distanceSquared(centre) > r * r) {
                continue;
            }
            com.google.gson.JsonObject o = new com.google.gson.JsonObject();
            String vanilla = e.getType().getKey().toString();
            o.addProperty("uuid", e.getUniqueId().toString());
            o.addProperty("vanilla", vanilla);
            o.addProperty("type", vanilla);
            o.addProperty("modded", false);
            com.google.gson.JsonArray at = new com.google.gson.JsonArray();
            at.add(e.getLocation().getX());
            at.add(e.getLocation().getY());
            at.add(e.getLocation().getZ());
            o.add("pos", at);
            if (e instanceof org.bukkit.entity.ItemDisplay d) {
                String block = d.getPersistentDataContainer().get(displayId,
                        org.bukkit.persistence.PersistentDataType.STRING);
                if (block != null) {
                    o.addProperty("type", block);
                    o.addProperty("modded", true);
                }
                o.add("item", stackJson(d.getItemStack()));
                ItemStack shown = d.getItemStack();
                String model = shown != null && shown.hasItemMeta() && shown.getItemMeta().hasItemModel()
                        ? shown.getItemMeta().getItemModel().toString() : null;
                o.addProperty("item_model", model);
                o.addProperty("display_transform", d.getItemDisplayTransform().name());
                o.add("transformation", transformationJson(d.getTransformation()));
            } else if (e instanceof org.bukkit.entity.Item item) {
                o.add("item", stackJson(item.getItemStack()));
            }
            out.add(o);
        }
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.addProperty("kind", "entities");
        com.google.gson.JsonArray pos = new com.google.gson.JsonArray();
        pos.add(x);
        pos.add(y);
        pos.add(z);
        o.add("pos", pos);
        o.addProperty("r", r);
        o.add("entities", out);
        emitInspect(sender, o);
    }

    /**
     * Wear one manifest-mapped armor asset on a player's head (M6
     * pull-forward — the parity matrix "armor" channel). The helmet is the
     * HOST armor item with its {@code equippable} component pointing at the
     * pack's equipment asset (paper-api 26.3 javap-verified:
     * {@code EquippableComponent#setModel(NamespacedKey)} — Bukkit's name
     * for the codec's {@code asset_id}). The pack's equipment/<ns>/<name>.json
     * (mapped from the legacy 1.21.1 armor textures) renders the layer on
     * ANY stock client. Logs the armor marker the CI asserts.
     */
    private void equipVisualArmor(String playerName) {
        try {
            Player p = Bukkit.getPlayerExact(playerName);
            if (p == null) {
                log().warning(LOG_PREFIX + "f2v armor: player not online: " + playerName);
                return;
            }
            String verified = callSync(() -> {
                ItemStack helmet = new ItemStack(Material.LEATHER_HELMET);
                try {
                    var meta = helmet.getItemMeta();
                    // javap-proven (paper-api 26.3): the equippable accessors
                    // live on ItemMeta — getEquippable()/setEquippable()
                    org.bukkit.inventory.meta.components.EquippableComponent eq =
                            meta.getEquippable();
                    eq.setModel(new org.bukkit.NamespacedKey("cimtest", "test_armor"));
                    meta.setEquippable(eq);
                    helmet.setItemMeta(meta);
                } catch (Throwable t) {
                    return "component-failed: " + t;
                }
                p.getInventory().setHelmet(helmet);
                // verify: the worn helmet carries the asset
                ItemStack worn = p.getInventory().getHelmet();
                if (worn != null && worn.hasItemMeta()
                        && worn.getItemMeta().hasEquippable()
                        && "test_armor".equals(String.valueOf(
                                worn.getItemMeta().getEquippable().getModel().getKey()))) {
                    return "verified";
                }
                return "NOT verified";
            });
            log().info(LOG_PREFIX + "f2v armor: equipped cimtest:test_armor on "
                    + playerName + " (" + verified + ")");
        } catch (Throwable t) {
            log().warning(LOG_PREFIX + "f2v armor: equip FAILED: " + t);
        }
    }

    /**
     * Spawn one visual display entity (M5.4 groundwork — the parity matrix
     * "entities" channel): an {@code minecraft:item_display} whose item stack
     * is the HOST item carrying the modded item's {@code custom_model_data}
     * component. The pack's {@code items/<host>.json} range_dispatch renders
     * that CMD as the modded model ON ANY STOCK CLIENT, exactly like F2F v1's
     * ItemDisplay rigs (display/Rig: one display per part) — but packet-level:
     * no mod classes, the stack rides the vanilla display-entity metadata.
     *
     * <p>paper-api 26.3 surface javap-verified (ItemDisplay#setItemStack,
     * Display#setBillboard, Transformation over joml). Returns the uuid for
     * later cleanup, or a diagnostic string on failure.
     */
    public String spawnVisualDisplay(String world, double x, double y, double z,
                                     String moddedItemId) {
        return callSync(() -> {
            try {
                if (f2v == null) {
                    return "pipeline-not-ready";
                }
                dev.cim.f2v.F2vPack.VisualItem row = null;
                for (dev.cim.f2v.F2vPack.VisualItem r : f2v.items()) {
                    if (r.moddedId().equals(moddedItemId)) {
                        row = r;
                        break;
                    }
                }
                if (row == null) {
                    return "no-manifest-row-for-" + moddedItemId;
                }
                final dev.cim.f2v.F2vPack.VisualItem visual = row;
                String bare = visual.hostItem()
                        .substring(visual.hostItem().indexOf(':') + 1);
                Material material = Material.matchMaterial(bare);
                if (material == null) {
                    return "unknown-host-material-" + visual.hostItem();
                }
                ItemStack stack = new ItemStack(material);
                stack.editMeta(meta -> {
                    CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
                    cmd.setFloats(List.of(visual.cmd()));
                    meta.setCustomModelDataComponent(cmd);
                });
                org.bukkit.Location at =
                        new org.bukkit.Location(world(world), x, y, z);
                org.bukkit.entity.ItemDisplay display = world(world).spawn(
                        at, org.bukkit.entity.ItemDisplay.class, e -> {
                            e.setItemStack(stack);
                            e.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
                        });
                log().info(LOG_PREFIX + "f2v net: display spawned uuid="
                        + display.getUniqueId() + " type=minecraft:item_display"
                        + " item=" + visual.hostItem() + " cmd=" + visual.cmd());
                return display.getUniqueId().toString();
            } catch (Throwable t) {
                log().warning(LOG_PREFIX + "f2v display spawn FAILED: " + t);
                return null;
            }
        });
    }

    /**
     * Show one manifest-mapped visual BLOCK in front of a player (the parity
     * matrix "blocks" channel) — OWNER DIRECTIVE 2026-10-30: the real-block
     * note_block stand-in is DEPRECATED ("working on note blocks is shit";
     * F2V v1 confirms — its BlockDisplayManager renders virtual blocks, it
     * does not pollute the world). The carrier blockstate is still
     * {@code note_block[instrument=<I>, note=<N>]} (the measured pack
     * override surface, block-channel-26-3.md) but it is rendered by a
     * {@code BlockDisplay} ENTITY: no world block, no collision, no
     * neighbor-shape side effects — and the display's brightness is PINNED
     * to (15,15) so the pixel gate never sees world-light drift.
     * paper-api 26.3 surface: {@code RegionAccessor#spawn(Class, Consumer)},
     * {@code BlockDisplay#setBlock(BlockData)},
     * {@code Display#setBrightness(Brightness)}. Logs the verified marker
     * the CI asserts.
     */
    private void placeVisualBlock(String playerName, String moddedBlockId) {
        try {
            if (f2v == null || f2v.blocks().isEmpty()) {
                log().warning(LOG_PREFIX + "f2v block: place skipped (no block manifest rows)");
                return;
            }
            dev.cim.f2v.F2vPack.VisualBlock row = null;
            for (dev.cim.f2v.F2vPack.VisualBlock r : f2v.blocks()) {
                if (r.moddedBlockId().equals(moddedBlockId)) {
                    row = r;
                    break;
                }
            }
            if (row == null) {
                log().warning(LOG_PREFIX + "f2v block: no manifest row for "
                        + moddedBlockId + " (place skipped)");
                return;
            }
            if (row.isMushroom()) {
                // this harness places note-family carriers only (its verify leg reads note_block)
                log().warning(LOG_PREFIX + "f2v block: " + moddedBlockId
                        + " is a mushroom carrier; place skipped");
                return;
            }
            final dev.cim.f2v.F2vPack.VisualBlock visual = row;
            Player p = Bukkit.getPlayerExact(playerName);
            if (p == null) {
                log().warning(LOG_PREFIX + "f2v block: player not online: " + playerName);
                return;
            }
            String verified = callSync(() -> {
                // the vanilla serialized names (harp, trumpet_exposed, ...) parse as a
                // state string; Bukkit's Instrument enum names differ for some of them
                org.bukkit.block.data.BlockData data;
                try {
                    data = org.bukkit.Bukkit.createBlockData("minecraft:note_block[instrument="
                            + visual.instrument() + ",note=" + visual.note() + "]");
                } catch (Throwable t) {
                    return "component-failed: " + t;
                }
                org.bukkit.Location eye = p.getLocation();
                org.bukkit.util.Vector dir = eye.getDirection();
                dir = new org.bukkit.util.Vector(dir.getX(), 0, dir.getZ());
                if (dir.lengthSquared() < 1.0E-4) {
                    dir = new org.bukkit.util.Vector(0, 0, 1); // level look fallback (+Z)
                }
                dir.normalize();
                org.bukkit.Location at = eye.clone().add(dir.multiply(3.0));
                at.setY(eye.getBlockY());
                final org.bukkit.block.data.BlockData carrier = data;
                org.bukkit.entity.BlockDisplay disp = at.getWorld().spawn(at,
                        org.bukkit.entity.BlockDisplay.class, d -> {
                            d.setBlock(carrier);
                            // PIN the light: (block, sky) = (15, 15) fullbright —
                            // the pixel gate must never see world-light drift
                            d.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
                        });
                // verify: the entity exists and carries exactly that state
                String shown = disp.isValid() ? disp.getBlock().getAsString() : "";
                if (shown.contains("instrument=" + visual.instrument() + ",")
                        && shown.contains(",note=" + visual.note() + ",")) {
                    org.bukkit.Location l = disp.getLocation();
                    return "verified @" + l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ();
                }
                return "NOT verified @" + at.getBlockX() + "," + at.getBlockY() + "," + at.getBlockZ();
            });
            log().info(LOG_PREFIX + "f2v block: placed " + moddedBlockId
                    + " as block_display[note_block instrument=" + visual.instrument()
                    + ",note=" + visual.note() + "] for " + playerName
                    + " (" + verified + ")");
        } catch (Throwable t) {
            log().warning(LOG_PREFIX + "f2v block: place FAILED: " + t);
        }
    }

    /**
     * Spawn the item_display rig IN VIEW of a player (the entity pixel leg —
     * parity matrix "entities"): the packet-level v1 Rig. Stack = the HOST
     * item carrying the modded model's CMD component; the pack's
     * items/&lt;host&gt;.json renders the modded model on the stock client.
     */
    private void spawnDisplayFor(String playerName, String moddedItemId) {
        try {
            Player p = Bukkit.getPlayerExact(playerName);
            if (p == null) {
                log().warning(LOG_PREFIX + "f2v display: player not online: " + playerName);
                return;
            }
            org.bukkit.Location eye = p.getLocation();
            org.bukkit.util.Vector dir = eye.getDirection();
            dir = new org.bukkit.util.Vector(dir.getX(), 0, dir.getZ());
            if (dir.lengthSquared() < 1.0E-4) {
                dir = new org.bukkit.util.Vector(0, 0, 1);
            }
            dir.normalize();
            org.bukkit.Location at = eye.clone().add(dir.multiply(3.5));
            // MEASURED (visual run 43): at feet+0.4 the rig is visually lost
            // INSIDE the placed block's silhouette (both live 3 blocks ahead
            // on the same column); and the full-frame AE picks up CLOUD DRIFT
            // (~tens of k pixels between shots). Park the rig in the SKY 2.5
            // above feet — unmistakably in frame, clear of the block; the
            // cloud drift is then subtracted via the hold shot (12).
            at.setY(eye.getY() + 2.5);
            String uuid = spawnVisualDisplay(worldName(), at.getX(),
                    at.getY(), at.getZ(), moddedItemId);
            log().info(LOG_PREFIX + "f2v display: rig for " + playerName
                    + " @" + at.getBlockX() + "," + at.getBlockY() + ","
                    + at.getBlockZ() + " -> " + uuid);
        } catch (Throwable t) {
            log().warning(LOG_PREFIX + "f2v display: spawn FAILED: " + t);
        }
    }

    // ---- GALLERY ours-leg surface (M5.5, roadmap) ------------------------------

    /**
     * The gallery rig needs no correction: with both legs on the 70-degree
     * contract, an identity display lands exactly on the truth cell. The old
     * values (scale 1.0126, ty -0.0184, tz +0.20) were fitted while both clients
     * rendered at 1.47x; at the real camera they left every page 2.2% small and
     * 1 px low (scale 0.978 on gallery 42036584838, every page alike).
     */
    static final float GALLERY_SCALE = 1.0f;
    static final float GALLERY_TX = 0.0f;
    static final float GALLERY_TY = 0.0f;
    static final float GALLERY_TZ = 0.0f;

    /**
     * 14-e91j THE DEPTH-LAW REPAIR CONSTANT. The 509 arbiter's per-cell
     * displacement fit over the ae2-p0 pair (45 cells, scripts/
     * displacement_law.py): measured_shift ≈ 2.08 × proj(z 9.5) − proj(z 9.0)
     * − 4.2 px on BOTH axes — the display content lands ~1.04 blocks DEEPER
     * than the truth's real block face (z+0.5 net + the composite models'
     * baked forward bias ≈ +0.54). The projection is linear in the plane
     * position, so shifting the net by GALLERY_DZ lands the content exactly
     * on the truth's face plane. Applied to the wall lanes' translation z
     * only (the spawn pos = the front-air light rig — untouched).
     */
    static final float GALLERY_DZ = -1.04f;

    /**
     * 14-e278 THE ENTITY-PHASE SNAP (measured by
     * scripts/ephase/aggregate_phase.py on the 30th-flight 46 red cells;
     * numbers live in ci-logs/r626/phase/aggregate.json): the residual red
     * diff's edge stepping is the per-cell SUB-PIXEL RASTER PHASE of the
     * item_display entities. The measured ours-minus-truth phase is a
     * closed-form LINEAR law of the cell's world coordinate (no per-cell
     * table):
     *
     *   Delta(w) = PHASE_SLOPE * (w - REF) + PHASE_D0      [screen px]
     *
     * PHASE_SLOPE = -F * (1/(DIST-EPS) - 1/DIST): ours' content plane renders
     * EPS blocks IN FRONT of the truth's face plane - CLOSER to the camera
     * (z_o = 9 - EPS = 8.993; the 14-e91j GALLERY_DZ fit residual), so the
     * phase drifts linearly across the wall (+0.05 px at col 0 -> -0.44 px at
     * col 10; the measured +1 edge population falls 40.3% -> 10.3% across the
     * columns, chi2 z=143.5). PHASE_D0 = the residual axis constant.
     * Split-half validated: held-out per-edge agreement 48.1-50.9% vs 41.9%
     * for the no-phase null (aggregate.json Q2).
     *
     * SIGN LAW (the 14-t projection sx = W/2 - F*(x-0.5)/8.5): dsx/dx_world =
     * -CELL_PX, so nulling a measured Delta px needs a translation of
     * +Delta*DIST/F world units on that axis (positive world x moves the
     * content LEFT on screen). Delta > 0 = ours' edge RIGHT of truth (vx) /
     * BELOW truth (hy). The helpers below return that world-unit delta,
     * landing ours' projected origin exactly on the truth's fractional grid
     * (the V1 variant: predicted kill 28.2% of the shifted vx edge mass /
     * 40.7% of the shifted hy mass; the literal integer-grid snap only kills
     * 4.0%/20.7% and is NOT what this rides - aggregate.json Q3). The
     * in-cell residual after the origin null is <= 0.047 px (the plane's
     * texel drift), 20x below the 1 px flip quantum.
     */
    static final int GALLERY_FRAME_W = 1280;
    static final int GALLERY_FRAME_H = 720;
    static final double GALLERY_VFOV_DEG = 70.0;
    /** the locked rig camera: feet (0.5, -60, 0.5), eyes -58.38
     *  (camera-lock-26-3.md; CimSceneMod gallery doc ~505). */
    static final double GALLERY_CAM_X = 0.5;
    static final double GALLERY_EYE_Y = -58.38;
    static final double GALLERY_DIST = 8.5;  // face plane z=9.0 - cam z=0.5
    /** fitted content-plane offset in front of the truth face plane
     *  (blocks; z_o = WALL_Z - EPS = 8.993, i.e. 7 mm toward the camera). */
    static final double GALLERY_PHASE_EPS = 0.007;
    /** fitted axis constants (screen px, ours-minus-truth). */
    static final double GALLERY_PHASE_D0_X_PX = -0.22;
    static final double GALLERY_PHASE_D0_Y_PX = -0.32;

    static final double GALLERY_F_PX = (GALLERY_FRAME_H / 2.0)
            / Math.tan(Math.toRadians(GALLERY_VFOV_DEG / 2.0)); // 514.1333
    static final double GALLERY_WUPPX = GALLERY_DIST / GALLERY_F_PX; // 0.0165327
    /** -0.0499 px per world block: the fitted column-linear phase slope. */
    static final double GALLERY_PHASE_SLOPE = -GALLERY_F_PX
            * (1.0 / (GALLERY_DIST - GALLERY_PHASE_EPS) - 1.0 / GALLERY_DIST);

    /** World-unit x translation that nulls the sub-pixel phase at cell x. */
    private static double galleryPhaseDx(double cellWorldX) {
        return (GALLERY_PHASE_SLOPE * (cellWorldX - GALLERY_CAM_X)
                + GALLERY_PHASE_D0_X_PX) * GALLERY_WUPPX;
    }

    /** World-unit y translation that nulls the sub-pixel phase at cell y. */
    private static double galleryPhaseDy(double cellWorldY) {
        return (GALLERY_PHASE_SLOPE * (cellWorldY - GALLERY_EYE_Y)
                + GALLERY_PHASE_D0_Y_PX) * GALLERY_WUPPX;
    }

    /**
     * 14-du THE LIGHT-SPILL LAW: the truth's light-emitting rows light the
     * scene AROUND them (the lit candle's wall renders at block light 12-13
     * while the replay's air band sits at 0 — the crop measured the whole-cell
     * delta on every lit row: the 7 candle-holder reds, the BOP glow family,
     * the emissive table's neighbour-spill half). The seed's .light file
     * (written per page by the walk, next to the manifest) carries the truth's
     * MEASURED block light at every scanned position. A real
     * {@code minecraft:light[level=N]} at each AIR position reproduces the
     * field structurally — the vanilla propagation does the decay, zero
     * per-family code, no threshold touched. Solid positions (the floor, the
     * wall blocks) are never replaced: only AIR carries a light block, and
     * the real blocks light from their lit neighbours exactly as in the truth
     * scene. Every page clears the previous page's lights first (a lit page
     * must never leak into an unlit one); the entity/item sweeps clear the
     * band too, the tracker keeps the ledger exact.
     */
    private final java.util.List<int[]> placedLightBlocks = new java.util.ArrayList<>();

    /**
     * 14-e61: the page-composite rows built by the boot overlay, keyed by
     * the manifest base name ({@code gallery-create-p16}). Empty = the
     * per-cell path (the default). Written once at boot init, read by the
     * replay (the RCON thread) — volatile so the replay never sees a stale
     * empty map.
     */
    private volatile java.util.Map<String, java.util.List<PageRow>> pageRows = java.util.Map.of();

    /** 14-e71: the hybrid spawn's per-cell keys per page (the excluded
     *  cells whose client nodes are not page-eligible). */
    private volatile java.util.Map<String, java.util.Set<String>> pagePerCellKeys =
            java.util.Map.of();

    /** {@code x y z block sky} per scanned position; block light 1..15 kept. */
    public static java.util.List<int[]> parseLightFile(Path file) throws IOException {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] p = line.trim().split("\\s+");
            if (p.length < 5) {
                continue;
            }
            try {
                int x = Integer.parseInt(p[0]), y = Integer.parseInt(p[1]), z = Integer.parseInt(p[2]);
                int block = Integer.parseInt(p[3]);
                Integer.parseInt(p[4]); // sky must parse too — a malformed row skips whole
                if (block >= 1 && block <= 15) {
                    out.add(new int[]{x, y, z, block});
                }
            } catch (NumberFormatException malformed) {
                // the header or a partial trailing row: skip, never abort the page
            }
        }
        return out;
    }

    /**
     * 14-ea3 THE SHOT-TIME LIGHT FIELD: the whole measured field as
     * {@code "x,y,z" -> {block, sky}}, every row kept (the dark rows pin
     * too — a cell the truth held at block-light 0 must not render at the
     * walk-time capture's pair). The parseLightFile rows (block >= 1) feed
     * the placed-light engine; THIS map feeds the display pins — the shot
     * is what the gate compares, and the capture-time light tail (the
     * 14-cy pair) is the walk-time approximation: the walk captures each
     * cell in isolation while the shot happens with the whole page (and
     * its neighbours' light) in place. Measured: the same door state GREEN
     * at luma_scale 0.925 on one cell and RED at 0.6 on the next
     * (create-p16 c6r0/c7r0, run 43391147872) — the per-cell environment
     * the field records and the per-state pin cannot.
     */
    public static java.util.Map<String, int[]> parseLightField(Path file) throws IOException {
        java.util.Map<String, int[]> out = new java.util.HashMap<>();
        if (!Files.isRegularFile(file)) {
            return out;
        }
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] p = line.trim().split("\\s+");
            if (p.length < 5) {
                continue;
            }
            try {
                int x = Integer.parseInt(p[0]), y = Integer.parseInt(p[1]), z = Integer.parseInt(p[2]);
                int block = Integer.parseInt(p[3]);
                int sky = Integer.parseInt(p[4]);
                if (block >= 0 && block <= 15 && sky >= 0 && sky <= 15) {
                    out.putIfAbsent(x + "," + y + "," + z, new int[]{block, sky});
                }
            } catch (NumberFormatException malformed) {
                // the header or a partial trailing row: skip, never abort the page
            }
        }
        return out;
    }

    /** 14-ea3: the never-throwing wrapper — a missing OR unreadable field
     *  file means the 14-cy captured pairs ride (the page never aborts). */
    private static java.util.Map<String, int[]> lightFieldOrEmpty(Path file) {
        try {
            return parseLightField(file);
        } catch (IOException readFail) {
            return java.util.Map.of();
        }
    }

    /**
     * 14-e10 THE FRONT-AIR PIN: the snapshot samples the light AT the wall
     * blocks' own positions (CaptureLightData.snapshot centers each cell and
     * carries a +-2 margin), and a SOLID BLOCK holds no light inside — the
     * cell's own row reads (block=neighbors' glow, sky=0) even in a fully
     * sunlit world (measured p34: the cell (-5,-60,9) = (10, 0) while the
     * air one block toward the camera = (9, 15)). The truth leg renders the
     * REAL blocks whose faces sample THE FRONT AIR, so the display pin must
     * read the SAME sample: (x, y, z-1) — the camera side of the wall (the
     * locked camera looks +z at the wall plane z=9, so the front air = z-1;
     * the margin guarantees the row exists). Falls back to the cell's own
     * row, then to the caller's legacy chain, so partial snapshots keep
     * working.
     */
    static int[] frontAirLight(java.util.Map<String, int[]> field, String x, String y, String z) {
        int[] hit = field.get(x + "," + y + "," + z);
        try {
            int zi = Integer.parseInt(z.trim()) - 1;
            int[] front = field.get(x + "," + y + "," + zi);
            if (front != null) return front;
        } catch (NumberFormatException badFront) {
            // non-numeric z: keep the cell's own row
        }
        return hit;
    }

    private void clearPlacedLights(World w) {
        for (int[] pos : placedLightBlocks) {
            try {
                w.getBlockAt(pos[0], pos[1], pos[2]).setType(Material.AIR, false);
            } catch (Exception clearFail) {
                // unloaded corner: never abort the page
            }
        }
        placedLightBlocks.clear();
    }

    private void placeLightsFromTruth(World w, Path lightMf) {
        if (!Files.isRegularFile(lightMf)) {
            return;
        }
        try {
            int placed = 0;
            for (int[] row : parseLightFile(lightMf)) {
                try {
                    org.bukkit.block.Block b = w.getBlockAt(row[0], row[1], row[2]);
                    if (b.getType() != Material.AIR) {
                        continue;   // the floor/wall blocks stay; they light from their lit neighbours
                    }
                    // 14-dv2 THE PROPAGATION COMPENSATION (measured, run
                    // 43299753683): the file records the light the TRUTH world
                    // HELD at each position; a source placed at level L yields
                    // L-1 at its neighbours — the replayed field lands one
                    // step BELOW the measured field everywhere except the
                    // sources themselves. The mekanism glow class closed under
                    // that bias, but the supplementaries lit-candle wall rows
                    // measured ae 72195 against the gate 60000 (the crop's
                    // cool-vs-warm residual: luma_fit corrected the -3%
                    // brightness, the hue stayed). level=measured+1 makes the
                    // PLACED sources' neighbours carry the measured value —
                    // the field the client computes matches the file. The
                    // dark positions (measured 0) keep nothing: a level-1
                    // source where the truth had no block light would be a
                    // fabricated glow.
                    int level = row[3] > 0 ? Math.min(15, row[3] + 1) : 0;
                    if (level == 0) {
                        continue;
                    }
                    b.setBlockData(org.bukkit.Bukkit.createBlockData(
                            "minecraft:light[level=" + level + "]"), true);
                    placedLightBlocks.add(new int[]{row[0], row[1], row[2]});
                    placed++;
                } catch (Exception placeFail) {
                    // unloaded corner: never abort the page
                }
            }
            log().info(LOG_PREFIX + "f2v gallery: 14-du light field: " + placed
                    + " light block(s) placed from " + lightMf.getFileName()
                    + " (applyPhysics=true — the false flag suppressed the light"
                    + " engine on 26.3: run 43287562510 measured byte-identical"
                    + " crops; 14-dv2 level=measured+1 — the propagation step"
                    + " landed the field one below the truth's measured values,"
                    + " the lit-candle wall rows rode that bias over the gate)");
        } catch (IOException readFail) {
            log().warning(LOG_PREFIX + "f2v gallery: 14-du light file read failed " + lightMf + ": " + readFail);
        }
    }

    /**
     * 14-e61: the page-composite lane spec — env {@code
     * CIM_GALLERY_PAGE_COMPOSITE} or {@code -Dcim.gallery.pageComposite}.
     * Value: {@code all}, a comma list of {@code <ns>:<page>} tokens
     * ({@code create:16}), or a bare {@code <ns>} = ALL that namespace's
     * wall pages ({@code create} — the 14-e63 second-wave token). null/blank
     * = OFF (the per-cell path, the unchanged default until the arbiter
     * proves the page lane).
     */
    private static String pageCompositeSpec() {
        String v = System.getenv("CIM_GALLERY_PAGE_COMPOSITE");
        if (v == null || v.isBlank()) {
            v = System.getProperty("cim.gallery.pageComposite");
        }
        return v == null || v.isBlank() ? null : v.trim();
    }

    /**
     * 14-e61: one parsed page cell between the manifest read and the group
     * merge — the resolved pick (+ the multi-mesh extras + the fullbright
     * companion's wrapper ref) and the cell's computed light pin (the
     * verbatim galleryPage chain: the shot-time front-air field, then the
     * 14-cy captured pair, then the legacy emission pin).
     */
    private record ParsedCell(int x, int y, int z, String state, String ctKey, int emission,
                              dev.cim.f2v.GalleryPack.Resolved pick,
                              java.util.List<dev.cim.f2v.GalleryPack.Resolved> extras,
                              String fbRef,
                              int pinBlock, int pinSky) {
    }

    /** 14-e61: one page light group under synthesis; 14-e62: the group
     *  carries its raw cells and builds its specs off ITS OWN anchor. */
    private static final class PageGroup {
        final int pinBlock;
        final int pinSky;
        final java.util.List<dev.cim.f2v.GalleryPack.PageCellSpec> specs = new java.util.ArrayList<>();
        final java.util.List<ParsedCell> cellsRaw = new java.util.ArrayList<>();
        final java.util.List<ParsedCell> fbCells = new java.util.ArrayList<>();
        int cells = 0;

        PageGroup(int pinBlock, int pinSky) {
            this.pinBlock = pinBlock;
            this.pinSky = pinSky;
        }
    }

    /**
     * 14-e61 THE PAGE-COMPOSITE OVERLAY BUILDER: for every flagged page
     * manifest, resolve the cells through the ONE pick law, compute the
     * per-cell light pins, group the cells by pin, and synthesize ONE page
     * model per group (the union of the per-cell wrappers at their real wall
     * offsets, {@link dev.cim.f2v.GalleryPack#synthesizePageComposite}). The
     * CMDs ride the fresh 900000+ space; the rows return keyed by the
     * manifest base name for the replay's page lane.
     *
     * <p>The state-keyed tint/CT/emissive passes are SKIPPED by construction
     * (the e60c scope narrowing): the page merge reuses the per-cell
     * wrappers whose bakes already ran — nothing re-runs here.</p>
     *
     * @param entries  the served pack's entries (the per-cell wrapper JSONs
     *                 live here; the page models are added into it)
     * @param gallery  the seeded resolved rows (the pick maps' source)
     * @param spec     the pageCompositeSpec() value
     * @param log      the receipt lines (INFO — the caller logs them)
     */
    /**
     * 14-e71: insert a per-child translation into a single-model node's
     * JSON text (after its "model":"..." field). The transformation space =
     * the item-definition's normalized model space (16 units = 1.0 — the
     * same space the scaleField compensation rides), so the whole-block
     * cell offsets ride as the whole numbers.
     */
    /**
     * 14-e71: the page-eligibility detector — the node = a single
     * minecraft:model node OR a minecraft:composite wrapper (the gson walk
     * handles both: the plain node takes the transformation, the composite
     * hands the cell offset to every child, and the captured-quad children
     * with their own placement matrices take the affine translate-after
     * compose). The seeded entries mix the two emitter formats (the spaced
     * plain JSON and the compact node JSON), so the check = the gson type
     * read, not the text prefix. Missing node, a select/condition node =
     * the per-cell hybrid.
     */
    private static boolean isPageEligibleNode(String node) {
        if (node == null || node.isBlank()) {
            return false;
        }
        try {
            var o = com.google.gson.JsonParser.parseString(node).getAsJsonObject();
            if (!o.has("type")) {
                return false;
            }
            String t = o.get("type").getAsString();
            return "minecraft:model".equals(t) || "minecraft:composite".equals(t);
        } catch (Exception bad) {
            return false;
        }
    }

    private static String insertTransformation(String node, double dx, double dy, double dz) {
        try {
            var root = com.google.gson.JsonParser.parseString(node).getAsJsonObject();
            if (insertTransformationInto(root, dx, dy, dz, 0)) {
                return root.toString();
            }
            return node;
        } catch (Exception bad) {
            return node;
        }
    }

    /** 14-e71: walk the node — a model node takes the transformation
     *  directly, a composite node hands it to EVERY child (the group node
     *  itself has no transform field; the children = the same cell offset).
     *  Returns false when nothing accepted it (the select/condition shapes
     *  = the per-cell hybrid). */
    private static boolean insertTransformationInto(com.google.gson.JsonObject node,
                                                    double dx, double dy, double dz,
                                                    int depth) {
        if (depth > 8) {
            return false;
        }
        String type = node.has("type") ? node.get("type").getAsString() : "";
        if ("minecraft:model".equals(type)) {
            if (node.has("transformation")) {
                // 14-e71: the captured-quad nodes carry their OWN placement
                // matrices (the unlit/<hash> children measured with the
                // arbitrary rotation+translation matrices) — the cell
                // offset COMPOSES as the affine translate-after: add
                // (dx, dy, dz) to the 4th column, the linear part untouched
                com.google.gson.JsonArray m = node.getAsJsonArray("transformation");
                if (m.size() < 12) {
                    return false;
                }
                for (int i = 0; i < 3; i++) {
                    int col = 3 + i * 4;
                    double v = m.get(col).getAsDouble();
                    m.set(col, numJson(v + (i == 0 ? dx : i == 1 ? dy : dz)));
                }
                return true;
            }
            com.google.gson.JsonArray m = new com.google.gson.JsonArray();
            m.add(1.0); m.add(0.0); m.add(0.0); m.add(numJson(dx));
            m.add(0.0); m.add(1.0); m.add(0.0); m.add(numJson(dy));
            m.add(0.0); m.add(0.0); m.add(1.0); m.add(numJson(dz));
            m.add(0.0); m.add(0.0); m.add(0.0); m.add(1.0);
            node.add("transformation", m);
            return true;
        }
        if ("minecraft:composite".equals(type) && node.has("models")
                && node.get("models").isJsonArray()) {
            boolean all = true;
            for (var child : node.getAsJsonArray("models")) {
                if (!child.isJsonObject()
                        || !insertTransformationInto(child.getAsJsonObject(), dx, dy, dz, depth + 1)) {
                    all = false;
                    break;
                }
            }
            return all;
        }
        return false;
    }

    /** The translation entry: whole blocks ride as the clean integers, the
     *  fractional offsets as the doubles. */
    private static com.google.gson.JsonElement numJson(double v) {
        return v == Math.rint(v)
                ? new com.google.gson.JsonPrimitive((long) v)
                : new com.google.gson.JsonPrimitive(v);
    }

    private static String num(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    private static java.util.Map<String, java.util.List<PageRow>> buildPageCompositeRows(
            java.util.TreeMap<String, byte[]> entries,
            java.util.List<dev.cim.f2v.GalleryPack.Resolved> gallery,
            String spec, java.util.List<String> log,
            java.util.Map<String, String> pageNodes,
            java.util.Map<String, java.util.Set<String>> hybridKeys) {
        java.util.Map<String, java.util.Set<Integer>> want = new java.util.HashMap<>();
        java.util.Set<String> bareNs = new java.util.HashSet<>();
        boolean wantAll = false;
        for (String tok : spec.split(",")) {
            String t = tok.trim();
            if (t.isEmpty()) {
                continue;
            }
            if (t.equalsIgnoreCase("all")) {
                wantAll = true;
                continue;
            }
            int c = t.indexOf(':');
            if (c < 0) {
                // 14-e63 THE BARE-NS TOKEN: a namespace with no page list =
                // ALL its wall pages (the second A/B wave: create). NB:
                // computeIfAbsent records NOTHING on a null mapping — the
                // bare namespaces ride bareNs alone.
                bareNs.add(t);
                continue;
            }
            if (c == 0) {
                log.add("spec token is not <ns>, <ns>:<page> or all: " + t);
                continue;
            }
            try {
                want.computeIfAbsent(t.substring(0, c), k -> new java.util.HashSet<>())
                        .add(Integer.parseInt(t.substring(c + 1)));
            } catch (NumberFormatException bad) {
                log.add("spec page is not a number: " + t);
            }
        }
        if (!wantAll && want.isEmpty() && bareNs.isEmpty()) {
            return java.util.Map.of();
        }

        // THE PICK MAPS (verbatim from galleryPage: byState / byQuadHash /
        // byQuadState / byQuadStateAll)
        java.util.Map<String, dev.cim.f2v.GalleryPack.Resolved> byState = new java.util.HashMap<>();
        java.util.Map<String, dev.cim.f2v.GalleryPack.Resolved> byQuadHash = new java.util.HashMap<>();
        java.util.Map<String, dev.cim.f2v.GalleryPack.Resolved> byQuadState = new java.util.HashMap<>();
        java.util.Map<String, java.util.List<dev.cim.f2v.GalleryPack.Resolved>> byQuadStateAll =
                new java.util.HashMap<>();
        java.util.Map<Float, String> byCmd = new java.util.HashMap<>();
        for (dev.cim.f2v.GalleryPack.Resolved r : gallery) {
            byState.putIfAbsent(r.stateId(), r);
            byCmd.putIfAbsent(r.cmd(), r.modelRef());
            String id = r.stateId();
            int q = id.indexOf("#q");
            if (q >= 0) {
                byQuadHash.putIfAbsent(id.substring(q + 2), r);
                byQuadState.putIfAbsent(id.substring(0, q), r);
                byQuadStateAll.computeIfAbsent(id.substring(0, q),
                        ignored -> new java.util.ArrayList<>()).add(r);
            }
        }

        Path scenes = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes");
        java.util.regex.Pattern manifestName =
                java.util.regex.Pattern.compile("gallery-([a-z0-9_]+)-p(\\d+)\\.tsv");
        java.util.List<Path> manifests = new java.util.ArrayList<>();
        String[] names = scenes.toFile().list();
        if (names != null) {
            java.util.Arrays.sort(names);
            for (String n : names) {
                if (manifestName.matcher(n).matches()) {
                    manifests.add(scenes.resolve(n));
                }
            }
        } else {
            log.add("scenes dir unreadable: " + scenes);
        }

        java.util.Map<String, java.util.List<PageRow>> out = new java.util.LinkedHashMap<>();
        int modelIdx = 0;
        float nextCmd = dev.cim.f2v.GalleryPack.PAGE_CMD_BASE;
        // 14-e71: the node table = ONE pass over the seeded definition; the
        // page nodes + the hybrid keys return to the caller through these
        // caller-owned maps
        java.util.Map<Float, String> pageNodeTable =
                dev.cim.f2v.F2vPack.readEntryNodes(entries);
        log.add("node table: " + pageNodeTable.size() + " entries extracted");
        for (Path mf : manifests) {
            String name = mf.getFileName().toString();
            java.util.regex.Matcher mm = manifestName.matcher(name);
            if (!mm.matches()) {
                continue;
            }
            String ns = mm.group(1);
            int page = Integer.parseInt(mm.group(2));
            java.util.Set<Integer> pages = want.get(ns);
            if (!wantAll && !bareNs.contains(ns)
                    && (pages == null || !pages.contains(page))) {
                continue;
            }
            String base = name.substring(0, name.length() - 4);

            java.util.List<String[]> rows = new java.util.ArrayList<>();
            try {
                for (String line : dev.cim.f2v.GalleryPack.readSceneLines(mf)) {
                    if (line.startsWith("cell\t")) {
                        rows.add(line.split("\t", -1));
                    }
                }
            } catch (IOException ioe) {
                log.add(base + ": manifest read failed: " + ioe);
                continue;
            }
            if (rows.isEmpty()) {
                log.add(base + ": no cell rows — the page lane skipped");
                continue;
            }
            // the ctx tile indices (verbatim source: galleryPage's ctx read)
            java.util.Map<String, String> ctByPos = new java.util.HashMap<>();
            Path ctxMf = mf.resolveSibling(base + ".ctx.tsv");
            if (Files.isRegularFile(ctxMf)) {
                try {
                    for (String line : Files.readAllLines(ctxMf, StandardCharsets.UTF_8)) {
                        if (line.isBlank() || line.startsWith("#")) {
                            continue;
                        }
                        String[] parts = line.split("\t", -1);
                        if (parts.length >= 4) {
                            ctByPos.put(parts[0] + "," + parts[1] + "," + parts[2], parts[3]);
                        }
                    }
                } catch (IOException ioe) {
                    log.add(base + ": ctx read failed: " + ioe);
                }
            }
            // the shot-time light field (verbatim source: galleryPage's pin chain)
            java.util.Map<String, int[]> lightField = lightFieldOrEmpty(mf.resolveSibling(base + ".light"));

            // PASS 1: parse, resolve, pin
            java.util.List<ParsedCell> parsed = new java.util.ArrayList<>();
            int ax = Integer.MAX_VALUE, ay = Integer.MAX_VALUE, az = Integer.MAX_VALUE;
            for (String[] row : rows) {
                if (row.length < 5) {
                    continue;
                }
                int x, y, z;
                try {
                    x = Integer.parseInt(row[1]);
                    y = Integer.parseInt(row[2]);
                    z = Integer.parseInt(row[3]);
                } catch (NumberFormatException bad) {
                    continue;
                }
                ax = Math.min(ax, x);
                ay = Math.min(ay, y);
                az = Math.min(az, z);
                String state = row[4];
                String ctKey = ctByPos.get(row[1] + "," + row[2] + "," + row[3]);
                // 14-e167 THE PER-CELL PREFERENCE (the R-a delivery's second
                // half): the calibrator's per-cell rows key
                // state@<page>:c<col>,r<row> — the crop grid = the same law
                // the join cuts (col = (x+5)/PITCH, row = (y+60)/PITCH,
                // PITCH=1, the gallery-diff.py GALLERY_X0/Y0 mirror). The
                // per-cell wrapper = the cell's measured multiply; the plain
                // chain = the fallback (the e162 double-count law: the
                // per-cell rows REPLACE the state's plain tint for their
                // cells, never add to it).
                dev.cim.f2v.GalleryPack.Resolved pick =
                        byState.get(state + "@" + base + ":c" + (x + 5)
                                + ",r" + (y + 60));
                if (pick == null) {
                    pick = dev.cim.f2v.GalleryPack.pickResolved(
                            byState, byQuadState, byQuadHash, state, ctKey);
                }
                if (pick == null) {
                    log.add(base + ": no pack CMD for " + state + " — cell "
                            + row[1] + "," + row[2] + "," + row[3] + " rides the page as a hole");
                    continue;
                }
                int emission = 0;
                if (row.length > 6) {
                    try {
                        emission = Integer.parseInt(row[6].trim());
                    } catch (NumberFormatException bad) {
                        emission = 0;
                    }
                }
                final int fEmission = Math.min(15, Math.max(0, emission));
                final int[] fieldLight = frontAirLight(lightField, row[1], row[2], row[3]);
                final boolean captured = pick.lightBlock() >= 0 && pick.lightSky() >= 0;
                final int pinBlock = fieldLight != null ? fieldLight[0]
                        : captured ? Math.min(15, Math.max(0, pick.lightBlock())) : fEmission;
                final int pinSky = fieldLight != null ? fieldLight[1]
                        : captured ? Math.min(15, Math.max(0, pick.lightSky())) : 15;
                // THE MULTI-MESH EXTRAS (verbatim guard: only when the pick
                // rode the bare-state capture row)
                java.util.List<dev.cim.f2v.GalleryPack.Resolved> extras =
                        pick == byQuadState.get(state)
                                ? dev.cim.f2v.GalleryPack.remainingCapturedMeshes(
                                        byQuadStateAll, pick, state)
                                : java.util.List.of();
                // THE FULLBRIGHT COMPANION: the companion's wrapper resolves
                // through its cmd (the fb display rides the same model ref
                // lookup the per-cell path does via the item def)
                String fbRef = null;
                if (pick.fbCmd() != 0f) {
                    fbRef = byCmd.get(pick.fbCmd());
                    if (fbRef == null) {
                        log.add(base + ": fullbright cmd " + pick.fbCmd()
                                + " has no wrapper — the companion rides the cell hole");
                    }
                }
                parsed.add(new ParsedCell(x, y, z, state, ctKey, fEmission, pick, extras,
                        fbRef, pinBlock, pinSky));
            }
            if (parsed.isEmpty()) {
                log.add(base + ": no resolvable cell — the page lane skipped");
                continue;
            }
            // 14-e71: the page display's pin = the DOMINANT pair (the wall
            // pages = uniform (0,15); the glow minority rides the hybrid's
            // per-cell displays with their own pins)
            java.util.Map<String, Integer> pinCount = new java.util.LinkedHashMap<>();
            for (ParsedCell c : parsed) {
                pinCount.merge(c.pinBlock() + "/" + c.pinSky(), 1, Integer::sum);
            }
            String domKey = java.util.Collections.max(pinCount.entrySet(),
                    java.util.Map.Entry.comparingByValue()).getKey();
            int dominantPinB = Integer.parseInt(domKey.split("/")[0]);
            int dominantPinS = Integer.parseInt(domKey.split("/")[1]);
            java.util.Map<Float, String> nodeTable = pageNodeTable;
            java.util.List<PageRow> pageRowsBuilt = new java.util.ArrayList<>();
            int totalElements = 0;

            // 14-e71 THE COMPOSITE-OF-NODES PAGE (supersedes the element
            // merge): the page entry = ONE minecraft:composite whose
            // children = THE PER-CELL CLIENT NODES extracted verbatim from
            // the seeded paper.json, each wrapped with a per-child
            // translation into the page frame. The node structure survives
            // byte-for-byte — the 14-cz tint nodes (the captured per-mesh
            // shades the element merge could not carry: the 500's 37 door
            // reds rode that hole) and the multi-mesh composite wrappers.
            // THE ELIGIBILITY: a cell rides the page iff its node = a single
            // minecraft:model node (the translation inserts cleanly); the
            // composite/missing-node cells = THE HYBRID SET — they spawn as
            // their own per-cell displays after the page display (the
            // per-cell path = the 498-proven rendering).
            java.util.Set<String> perCellKeys = new java.util.HashSet<>();
            java.util.List<String> children = new java.util.ArrayList<>();
            int eligible = 0;
            for (ParsedCell c : parsed) {
                String key = c.x() + "," + c.y() + "," + c.z() + "," + c.state();
                String node = nodeTable.get(c.pick().cmd());
                boolean single = isPageEligibleNode(node);
                if (!single) {
                    perCellKeys.add(key);
                    continue;
                }
                // 14-e278 THE ENTITY-PHASE SNAP: the child offset rides the
                // per-cell sub-pixel correction. The page display's own
                // translation stays the anchor's - the law is per-CELL, so
                // correcting the shared translation would mis-phase every
                // non-anchor column (aggregate.json Q3 V1).
                double dx = c.x() - ax + galleryPhaseDx(c.x());
                double dy = c.y() - ay + galleryPhaseDy(c.y());
                // 14-e67: the multi-mesh extras ride their own translated
                // children at the SAME cell offset (their wrappers = the
                // cell frame too)
                int ei = 0;
                for (dev.cim.f2v.GalleryPack.Resolved extra : c.extras()) {
                    String xnode = nodeTable.get(extra.cmd());
                    if (!isPageEligibleNode(xnode)) {
                        perCellKeys.add(key + "#x" + (ei++));
                        continue;
                    }
                    children.add(insertTransformation(xnode, dx, dy, 0.0));
                    ei++;
                }
                children.add(insertTransformation(node, dx, dy, 0.0));
                eligible++;
            }
            int cellsRepresented = eligible;
            if (children.isEmpty()) {
                log.add(base + ": no page-eligible node — the page lane skipped");
                continue;
            }
            StringBuilder pageNode = new StringBuilder();
            // 14-e83 THE REVERSE CHILD ORDER: the sliding-door panels
            // OVERLAP their west/north neighbour cells' volumes (the
            // hinge-negated 13/16 slide — the c6r0 panel lands inside the
            // c7 cell), and the coincident faces resolve by DRAW ORDER.
            // The manifest order = west-to-east = the east cell drawn LAST
            // = the slid-away panel wins the depth tie = the doorway
            // renders EMPTY (the 498/502 gray) where the truth renders the
            // neighbour's slid panel. THE REVERSE = the west/north cells
            // drawn LAST = the slid panels win = the truth's own
            // visibility. The non-overlapping cells = the order-irrelevant
            // (no coincident geometry).
            pageNode.append("{\"type\":\"minecraft:composite\",\"models\":[");
            for (int i = children.size() - 1; i >= 0; i--) {
                pageNode.append(children.get(i));
                if (i > 0) {
                    pageNode.append(',');
                }
            }
            pageNode.append("]}");
            String pageRef = "page:" + base;
            dev.cim.f2v.GalleryPack.PageSynth synth =
                    new dev.cim.f2v.GalleryPack.PageSynth(pageRef, children.size());
            log.add(base + ": PAGE ASSEMBLED — children=" + children.size()
                    + " eligible=" + eligible + " hybrid(per-cell)=" + perCellKeys.size()
                    + " anchor=" + ax + "," + ay + "," + az
                    + " ref=" + pageRef + " elements~" + synth.elements());
            totalElements += synth.elements();
            pageNodes.put(synth.ref(), pageNode.toString());
            pageRowsBuilt.add(new PageRow(
                    new dev.cim.f2v.GalleryPack.Resolved("page:" + base + "#g0",
                            nextCmd, synth.ref(), 0, 0, true, dominantPinB, dominantPinS, 0f),
                    ax, ay, az, cellsRepresented, synth.elements(), perCellKeys));
            nextCmd += 1.0f;
            modelIdx++;
            hybridKeys.put(base, perCellKeys);
            if (!pageRowsBuilt.isEmpty()) {
                int totalCells = 0;
                for (PageRow pr : pageRowsBuilt) {
                    totalCells += pr.cells();
                }
                log.add(base + ": PAGE LANE READY — " + pageRowsBuilt.size() + " group(s), "
                        + totalCells + " cell(s), " + totalElements + " element(s), anchor="
                        + ax + "," + ay + "," + az);
                out.put(base, pageRowsBuilt);
            }
        }
        return out;
    }

    /**
     * Replay one truth-leg gallery page manifest as ItemDisplay rigs:
     * {@code c-imagine/scenes/gallery-<ns>-p<page>.tsv} rows
     * {@code cell<TAB>x<TAB>y<TAB>TABz<TAB>state} — one display per cell at
     * the cell CENTER (x+0.5, y+0.5, z+0.5), the actual block left AIR (the
     * note-block stand-in is rejected for the gallery). States resolve to
     * pack CMDs through the F2vState gallery rows (visual-gallery.resolved.tsv).
     * Returns the placed count.
     */
    private int galleryPage(String ns, int page) {
        return galleryPage(ns, page, "gallery-" + ns + "-p" + page + ".tsv");
    }

    /**
     * 14-e32: the manifest NAME is a parameter — the isolation lane rides
     * {@code gallery-blockiso-<ns>-p<page>.tsv} (the pitch-2 manifests the
     * truth walk writes) through the exact same replay; every sibling file
     * (.ctx.tsv, .light, .benbt) resolves off the manifest name, so the
     * pitch-2 page's light field and CT indices ride with it unchanged.
     */
    private int galleryPage(String ns, int page, String manifestName) {
        if (f2v == null || f2v.gallery().isEmpty()) {
            log().warning(LOG_PREFIX + "f2v gallery: no gallery rows in the pack "
                    + "(build the pack with visual-gallery.tsv)");
            return 0;
        }
        java.util.Map<String, dev.cim.f2v.GalleryPack.Resolved> byState = new java.util.HashMap<>();
        // 14-bt THE MESH INDEX: the pack's quad rows name ONE representative
        // state per distinct captured mesh (rows.tsv dedupes by content —
        // the #214 acacia_leaves measured it: qdc34ed7381c8e259 serves both
        // the persistent=false representative AND the persistent=true cells,
        // but the byState lookup `state#q<hash>` only ever hit the exact
        // representative string — every sibling state fell back to the plain
        // static composite and measured ae 323K-369K against the truth's own
        // captured geometry it ALREADY CARRIES). The mesh IS the content:
        // index every quad row by its bare hash and let the ctx position
        // resolve through it directly.
        java.util.Map<String, dev.cim.f2v.GalleryPack.Resolved> byQuadHash = new java.util.HashMap<>();
        // 14-dh THE CAPTURE-FIRST INDEX: every quad row indexed by its BARE
        // state prefix — when the capture names the manifest state exactly,
        // that row is the truth client's own rendering of the state and
        // outranks the static composite (the runtime-built classes' stub
        // models never reproduce the BER-painted content: measured 313 of
        // the 385 red cells on gallery 43072158799 carry an exact capture).
        // First wins: the resolved manifest is sorted, so the representative
        // capture is deterministic across builds.
        java.util.Map<String, dev.cim.f2v.GalleryPack.Resolved> byQuadState = new java.util.HashMap<>();
        // 14-dt THE MULTI-MESH INDEX: a state's truth render can be SEVERAL
        // distinct captured meshes (the sliding door's panel + window, the
        // pillar's shaft + connected caps, the cog's parts — measured 300
        // states in the seed's resolved manifest carry >1 quad row); the
        // pick serves the first and the caller spawns the rest, one display
        // per extra mesh, same cell, same transform, each with its own
        // captured light fields.
        java.util.Map<String, java.util.List<dev.cim.f2v.GalleryPack.Resolved>> byQuadStateAll = new java.util.HashMap<>();
        for (dev.cim.f2v.GalleryPack.Resolved r : f2v.gallery()) {
            byState.putIfAbsent(r.stateId(), r);
            String id = r.stateId();
            int q = id.indexOf("#q");
            if (q >= 0) {
                byQuadHash.putIfAbsent(id.substring(q + 2), r);
                byQuadState.putIfAbsent(id.substring(0, q), r);
                byQuadStateAll.computeIfAbsent(id.substring(0, q),
                        ignored -> new java.util.ArrayList<>()).add(r);
            }
        }
        Path mf = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes",
                manifestName);
        if (!Files.isRegularFile(mf)) {
            log().warning(LOG_PREFIX + "f2v gallery: manifest missing: " + mf);
            return 0;
        }
        final java.util.List<String[]> cells = new java.util.ArrayList<>();
        try {
            for (String line : dev.cim.f2v.GalleryPack.readSceneLines(mf)) {
                if (line.startsWith("cell\t")) {
                    cells.add(line.split("\t", -1));
                }
                // 14-dr THE DISSOLVED-RACE LAW (supersedes the b104a36f
                // re-placement): a "skip ... dissolved" row means the subject
                // self-removed before the settle marker — the truth leg's shot
                // is ALWAYS post-dissolution (the shot waits for the marker),
                // so the honest replay renders NOTHING at that position. The
                // old re-placement bet that the truth walk KEPT the subject
                // (the dynamictrees leaves incident); when both walks dissolve
                // it — the measured common case (rope_tomatoes, run
                // 43264497882: 8 rope cells RED at 60-105k ae) — the re-placed
                // geometry spills into the NEIGHBOURING compared cells and
                // pollutes them red. The truth-kept case is now the join's
                // DISSOLVED-RACE diagnostic (gallery-diff --replay-manifests):
                // reported with its measured ae, never a gate red, because the
                // replay's only input (the seed manifest) lawfully named the
                // subject absent.
                // header row or any other skip row — nothing to spawn
            }
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v gallery: manifest read failed " + mf + ": " + ioe);
            return 0;
        }
        // 14-ak CT: the seed's per-cell tile indices (gallery_ct.py,
        // verified against the real create classes 515/515) — the pack
        // carries one composite PER (state, ctx); the suffixed lookup
        // falls back to the plain state row.
        final java.util.Map<String, String> ctByPos = new java.util.HashMap<>();
        // the seed writes gallery-<ns>-p<page>.ctx.tsv (gallery_ct.py) —
        // strip the manifest's .tsv, don't append (the 14-ak #91 miss: the
        // appended name never matched and every cell rode the plain row)
        String mfName = mf.getFileName().toString();
        String ctxName = (mfName.endsWith(".tsv")
                ? mfName.substring(0, mfName.length() - 4) : mfName)
                + ".ctx.tsv";
        Path ctxMf = mf.resolveSibling(ctxName);
        if (Files.isRegularFile(ctxMf)) {
            try {
                for (String line : Files.readAllLines(ctxMf, StandardCharsets.UTF_8)) {
                    if (line.isBlank() || line.startsWith("#")) {
                        continue;
                    }
                    String[] parts = line.split("\t", -1);
                    if (parts.length >= 4) {
                        ctByPos.put(parts[0] + "," + parts[1] + "," + parts[2], parts[3]);
                    }
                }
            } catch (IOException ioe) {
                log().warning(LOG_PREFIX + "f2v gallery: ctx read failed " + ctxMf
                        + ": " + ioe + " — plain states ride");
            }
        }
        final java.util.Map<String, dev.cim.f2v.GalleryPack.Resolved> map = byState;
        // 14-ea3: the page's shot-time light field (the same file the placed-
        // light engine consumes) — the per-cell pin source, loaded once.
        final String lightPath = (mfName.endsWith(".tsv")
                ? mfName.substring(0, mfName.length() - 4) : mfName) + ".light";
        final java.util.Map<String, int[]> lightField = lightFieldOrEmpty(mf.resolveSibling(lightPath));
        Integer placed = callSync(() -> {
            int n = 0;
            // 14-du: the previous page's light blocks go first, then this
            // page's truth-measured light field lands before any display
            // spawns — the lit cells' surroundings render at the truth's
            // world light from the very first shot.
            World wLights = world(worldName());
            clearPlacedLights(wLights);
            String lightName = (mfName.endsWith(".tsv")
                    ? mfName.substring(0, mfName.length() - 4) : mfName) + ".light";
            placeLightsFromTruth(wLights, mf.resolveSibling(lightName));
            // 14-e87 THE PAGE-CELL REAL-STATE BUILD (supersedes the e78 air
            // clear): the walk's END world = the band 100% AIR (the NBT
            // receipt: the y=0 section's palette = [minecraft:air]) while
            // THE TRUTH'S P16 SHOT = the band WITH the real blocks — the
            // air-vs-real gap = the 505/506's whole-page displacement (the
            // ±6 capped shifts). THE FIX = the band = THE MANIFEST'S REAL
            // STATES (the walk's own build commands replayed by the
            // plugin): every cell position = setblock to its manifest
            // state — the truth's band = the real = ours' = the real = the
            // same pixels. The displays = the modded-content overlay (the
            // composite/panels) = harmless on top of the real band.
            int builtCells = 0, failedCells = 0;
            for (String[] row : cells) {
                if (row.length < 5) {
                    continue;
                }
                int cx, cy, cz;
                try {
                    cx = Integer.parseInt(row[1]);
                    cy = Integer.parseInt(row[2]);
                    cz = Integer.parseInt(row[3]);
                } catch (NumberFormatException bad) {
                    continue;
                }
                String state = row[4];
                try {
                    Block b = world(worldName()).getBlockAt(cx, cy, cz);
                    b.setBlockData(org.bukkit.Bukkit.createBlockData(state), false);
                    builtCells++;
                } catch (Throwable buildFail) {
                    failedCells++;
                    if (failedCells <= 3) {
                        log().warning(LOG_PREFIX + "f2v gallery: page " + page
                                + " real-state build failed at " + cx + "," + cy + "," + cz
                                + " state=" + state + ": " + buildFail);
                    }
                }
            }
            log().info(LOG_PREFIX + "f2v gallery: page " + page + " real-state build: "
                    + builtCells + " cell(s) built, " + failedCells + " failed");
            // 14-e61 THE PAGE-COMPOSITE LANE: one display per (page, light
            // group) carrying the page's ENTIRE cell set at the real wall
            // offsets — the context-bleed repair's replay half (the synthesis
            // half rode the boot overlay). The anchor = the page's min cell;
            // the model already carries the cell offsets, so the display
            // spawns at the anchor with the SAME measured compensation the
            // per-cell composite rows ride (the negated 0/0 rotations + the
            // PI yaw counter) and the SAME front-air rig law (the wall
            // groups pin (0,14+) -> the display spawns in the anchor's front
            // air, the model translated +1z back — the pixel-neutral trick
            // that lifts the positional light out of the solid wall). The
            // per-cell loop below is SKIPPED for a page lane page — the
            // crops' background becomes the page's own context, by
            // construction.
            java.util.Set<String> pageLaneHybridKeys = null;
            if (!pageRows.isEmpty()) {
                String pageKey = mfName.endsWith(".tsv")
                        ? mfName.substring(0, mfName.length() - 4) : mfName;
                java.util.List<PageRow> prows = pageRows.get(pageKey);
                if (prows != null && !prows.isEmpty()) {
                    pageLaneHybridKeys = pagePerCellKeys.getOrDefault(pageKey, java.util.Set.of());
                    int groups = 0, cellsRepresented = 0, elementsTotal = 0;
                    for (PageRow pr : prows) {
                        final int pb = Math.min(15, Math.max(0, pr.row().lightBlock()));
                        final int ps = Math.min(15, Math.max(0, pr.row().lightSky()));
                        final boolean pageRig = pb == 0 && ps >= 14;
                        final float pageShift = pageRig ? 1.0f : 0.0f;
                        // 14-e184 THE R-B1 INTEGER-GRID SNAP (the e183
                        // pre-registered experiment, content-invariant): the
                        // entity position rides EXACT integers — the same
                        // block as the legacy .5-center spawn (the
                        // positional-light identity lives in the block, not
                        // the fraction), the pose-stack translation absorbs
                        // the fractional remainder, the rendered net anchor
                        // (ax+0.5, ay+0.5, az-0.54) pixel-identical. The only
                        // flight variable = the integer entity pipeline (the
                        // raster-shift hypothesis isolated); scale stays 1.0,
                        // billboard FIXED; the reassociation bound = sub-ULP
                        // (~1e-8 blocks = ~1e-7 px, 6+ orders below a crop
                        // pixel); the geometry receipt logs the true chain.
                        org.bukkit.Location at = new org.bukkit.Location(world(worldName()),
                                pr.ax(), pr.ay(), pr.az() - pageShift);
                        org.bukkit.util.Transformation tr = new org.bukkit.util.Transformation(
                                new org.joml.Vector3f(GALLERY_TX + 0.5f, GALLERY_TY + 0.5f,
                                        GALLERY_TZ + pageShift + 0.5f + GALLERY_DZ),
                                new org.joml.Quaternionf().rotateY((float) Math.PI),
                                new org.joml.Vector3f(GALLERY_SCALE, GALLERY_SCALE, GALLERY_SCALE),
                                new org.joml.Quaternionf());
                        final float pageCmd = pr.row().cmd();
                        final int pageAo = cimAoPercentForKeys(world(worldName()),
                                pr.perCellKeys()); // 14-e155 the group-mean AO census
                        // 14-e155b the AO pin scale — the group's pins ride the
                        // group-mean factor (the coarse rung; the tint rows ignore
                        // the override per the 14-cz law = no regression there)
                        final float pageAoF = pageAo / 100.0f;
                        final int pbAo = Math.round(pb * pageAoF);
                        final int psAo = Math.round(ps * pageAoF);
                        ItemStack pStack = new ItemStack(Material.matchMaterial("paper"));
                        pStack.editMeta(meta -> {
                            CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
                            cmd.setFloats(List.of(pageCmd));
                            meta.setCustomModelDataComponent(cmd);
                        });
                        org.bukkit.entity.ItemDisplay display = world(worldName()).spawn(at,
                                org.bukkit.entity.ItemDisplay.class, e -> {
                                    e.setItemStack(pStack);
                                    e.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
                                    e.addScoreboardTag("cimgal"); // 15-e13 the live-pin law's scope tag (the torch leg's gallerypin live re-pins tagged displays only)
                                    e.setTransformation(tr);
                                    e.setBrightness(new org.bukkit.entity.Display.Brightness(pbAo, psAo));
                                    if (pageAo < 100) { // 14-e155 the AO side-channel
                                        e.setCustomName("cimao=" + pageAo);
                                    }
                                });
                        log().info(LOG_PREFIX + "f2v gallery: page " + page + " PAGE-LANE "
                                + pr.row().stateId() + " cmd=" + pageCmd
                                + " anchor=" + pr.ax() + "," + pr.ay() + "," + pr.az()
                                + " cells=" + pr.cells() + " elements=" + pr.elements()
                                + " pin=" + pbAo + "/" + psAo + " pin0=" + pb + "/" + ps
                                + " ao=" + pageAo
                                + " rig=" + pageRig
                                + " uuid=" + display.getUniqueId());
                        groups++;
                        cellsRepresented += pr.cells();
                        elementsTotal += pr.elements();
                    }
                    log().info(LOG_PREFIX + "f2v gallery: page " + page + " PAGE-LANE DONE — "
                            + groups + " group display(s), " + cellsRepresented
                            + " cell(s), " + elementsTotal + " element(s), "
                            + pageLaneHybridKeys.size() + " hybrid per-cell display(s) to spawn");
                }
            }
            int deltaSkipped = 0;
            for (String[] row : cells) {
                // 14-e71 THE HYBRID FILTER: on a page-lane page only the
                // excluded (ineligible-node) cells spawn per-cell
                if (pageLaneHybridKeys != null) {
                    String rk = row[1] + "," + row[2] + "," + row[3] + "," + row[4];
                    boolean isExcluded = pageLaneHybridKeys.contains(rk);
                    boolean isExtra = pageLaneHybridKeys.contains(rk + "#x0");
                    if (!isExcluded && !isExtra) {
                        continue;
                    }
                }
                // 14-e89 THE DELTA GATE: the restored world's band = the
                // real blocks (the e87 real-state build) — the cell whose
                // world block state ALREADY equals the manifest's state =
                // the truth's own render = the display = the redundant
                // overlay occluded by the real band = the crop's shift
                // class (the 505/507 receipt: 51 reds with the displays
                // invisible-inside-the-real). The spawn = DELTA-GATED: the
                // world's state != the manifest's state -> the display;
                // the equal -> the world's own block = the render.
                try {
                    Block existing = world(worldName()).getBlockAt(
                            Integer.parseInt(row[1]), Integer.parseInt(row[2]),
                            Integer.parseInt(row[3]));
                    String existingState = existing.getBlockData().getAsString();
                    if (existingState.equals(row[4])) {
                        deltaSkipped++;
                        continue;
                    }
                } catch (NumberFormatException gateBad) {
                    // the unparseable cell: the legacy spawn path rides
                }
                // cell<TAB>x<TAB>y<TAB>z<TAB>state
                if (row.length < 5) {
                    continue;
                }
                int x, y, z;
                try {
                    x = Integer.parseInt(row[1]);
                    y = Integer.parseInt(row[2]);
                    z = Integer.parseInt(row[3]);
                } catch (NumberFormatException bad) {
                    continue;
                }
                String state = row[4];
                String ctKey = ctByPos.get(row[1] + "," + row[2] + "," + row[3]);
                // 14-dh: the ONE pick law (CT ctx -> mesh hash -> the exact
                // state's captured mesh -> the plain composite) lives in
                // GalleryPack.pickResolved — the selftest holds it. 14-e167:
                // the per-cell compound row = the FIRST pick (the measured
                // per-cell multiply), the ONE pick law = the fallback.
                String manifestBase = manifestName.endsWith(".tsv")
                        ? manifestName.substring(0, manifestName.length() - 4)
                        : manifestName;
                dev.cim.f2v.GalleryPack.Resolved picked =
                        map.get(state + "@" + manifestBase + ":c" + (x + 5)
                                + ",r" + (y + 60));
                if (picked == null) {
                    picked = dev.cim.f2v.GalleryPack.pickResolved(map, byQuadState,
                            byQuadHash, state, ctKey);
                }
                if (picked == null) {
                    log().warning(LOG_PREFIX + "f2v gallery: no pack CMD for " + state
                            + " — cell " + row[1] + "," + row[2] + "," + row[3] + " skipped");
                    continue;
                }
                final dev.cim.f2v.GalleryPack.Resolved r = picked;
                String bare = "paper";
                Material material = Material.matchMaterial(bare);
                ItemStack stack = new ItemStack(material);
                stack.editMeta(meta -> {
                    CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
                    cmd.setFloats(List.of(r.cmd()));
                    meta.setCustomModelDataComponent(cmd);
                });
                // 14-bk: pin the display's light to the state's own emission —
                // the truth leg renders an emissive block at its block light
                // (the lit lumaloop, the blaze burner, the nixie tubes), while
                // the display's default local light is (sky 15, block 0) and
                // the crop measured the glow ~0.85x dimmer with the warm R/G
                // shift of the missing block-light component. The 7th manifest
                // column (the scene walk's getLightEmission) carries it; the
                // non-emissive rows pin (0, 15) = the same local light they
                // already rode, so nothing but the glow changes.
                int emission = 0;
                if (row.length > 6) {
                    try {
                        emission = Integer.parseInt(row[6].trim());
                    } catch (NumberFormatException bad) {
                        emission = 0;
                    }
                }
                final int fEmission = Math.min(15, Math.max(0, emission));
                // 14-e24 THE FRONT-AIR RIG: the display's Brightness override is
                // a MEASURED no-op on the 26.3 client for these composites (the
                // 14-cy receipt), so the render's lightmap = the display's
                // POSITIONAL light — and the spawn sat INSIDE the solid wall
                // cell (sky 0), dimming every lit-front-air row to ~0.66x (the
                // wall darks: the truth brick 64.3 luma vs ours 42.7, run
                // 43611950455's 1607-row class). Rows whose own pin IS the
                // lit front air (block 0, sky >= 14 — the whole wall class)
                // spawn ONE block into that air (z-1, toward the camera) with
                // the model translated +1z back — the pixels land exactly
                // where they did, the positional light becomes the pin's own
                // value, and the ignored override stops mattering. The glow
                // rows (block light > 0: their light lives at the cell itself)
                // and the captured walk-lit rows keep the legacy rig.
                final int[] faFieldLight = frontAirLight(lightField, row[1], row[2], row[3]); // 14-e10
                final boolean faCaptured = r.lightBlock() >= 0 && r.lightSky() >= 0;
                final int faPinBlock = faFieldLight != null ? faFieldLight[0]
                        : faCaptured ? Math.min(15, Math.max(0, r.lightBlock())) : fEmission;
                final int faPinSky = faFieldLight != null ? faFieldLight[1]
                        : faCaptured ? Math.min(15, Math.max(0, r.lightSky())) : 15;
                final boolean frontAirRig = faPinBlock == 0 && faPinSky >= 14;
                final float rigShift = frontAirRig ? 1.0f : 0.0f;
                // 14-e184 THE R-B1 INTEGER-GRID SNAP (the e183
                // pre-registered experiment, content-invariant): the entity
                // position rides EXACT integers — the same block as the
                // legacy .5-center spawn (the positional-light identity
                // lives in the block, not the fraction), the pose-stack
                // translation absorbs the fractional remainder, the rendered
                // net anchor (x+0.5, y+0.5, z-0.54) pixel-identical. The
                // only flight variable = the integer entity pipeline (the
                // raster-shift hypothesis isolated); scale stays 1.0,
                // billboard FIXED; the reassociation bound = sub-ULP
                // (~1e-8 blocks = ~1e-7 px); the rig block identity and the
                // DZ depth law untouched; the geometry receipt (14-e91g)
                // logs the true snapped chain for the arbiter's boot diff.
                org.bukkit.Location at = new org.bukkit.Location(world(worldName()),
                        x, y, z - rigShift);
                org.bukkit.util.Transformation tr = new org.bukkit.util.Transformation(
                        // 14-e278 THE ENTITY-PHASE SNAP: +Delta*WUPPX per axis
                        // nulls the fitted sub-pixel phase (the V1 truth-grid
                        // snap; the FB/X companion displays reuse this tr)
                        new org.joml.Vector3f(
                                (float) (GALLERY_TX + 0.5f + galleryPhaseDx(x)),
                                (float) (GALLERY_TY + 0.5f + galleryPhaseDy(y)),
                                GALLERY_TZ + rigShift + 0.5f + GALLERY_DZ),
                        // MEASURED (run 9 vs the truth leg): vanilla blockstate
                        // x=90 is R_x(-90) — joml rotationXYZ applies +angles,
                        // so the variant rotations ride NEGATED (a positive
                        // x=90 swung the chain-drive shaft UP out of the cell;
                        // negated, it renders the truth's vertical drive)
                        // MEASURED (14-v, local stand + client decompile): the
                        // 26.3 ItemDisplayRenderer rotates EVERY item_display
                        // pose by PI around Y before submitting the item
                        // (DisplayRenderer$ItemDisplayRenderer.submitInner:
                        // poseStack.rotate(Axis.YP, PI)). Uncompensated, every
                        // gallery composite renders 180-deg-yawed — asymmetric
                        // states (stairs/walls/panes) mirror vs the truth leg
                        // (the flip test only caught it dead-center on straight
                        // stairs: c5's 52 wins, the "x=0 axis defect" was the
                        // one configuration where yaw ~= image flip). The
                        // entity-space counter-yaw lands LEFT of the renderer's
                        // PI: L o R_y(PI) o R_van(PI) = L — variant rotations
                        // keep their measured semantics for every row.
                        new org.joml.Quaternionf().rotationXYZ(
                                -(float) Math.toRadians(r.xRot()),
                                -(float) Math.toRadians(r.yRot()), 0f)
                                .rotateY((float) Math.PI),
                        new org.joml.Vector3f(GALLERY_SCALE, GALLERY_SCALE, GALLERY_SCALE),
                        new org.joml.Quaternionf());
                // 14-cy CAPTURED LIGHT: a quad-route row carries the captured
                // scene light its scene-lit quads rendered with — the replay
                // pins the display to THAT light instead of (emission, 15),
                // so the lightmap multiply matches the truth's per-face
                // smooth-light environment (the packed-wall machines rendered
                // ~0.52 warm at the walk; the legacy pin rendered them
                // fullbright). Legacy rows (light < 0) keep the 14-bk pin.
                final boolean capturedLight = r.lightBlock() >= 0 && r.lightSky() >= 0;
                // 14-ea3 THE SHOT-TIME PIN: the field's value AT THIS CELL is
                // what the truth shot rendered with (the whole page in place);
                // the captured pair (the walk-time capture tail) is the
                // fallback, the legacy (emission, 15) pin the last resort.
                final int[] fieldLight = frontAirLight(lightField, row[1], row[2], row[3]); // 14-e10 the front-air pin
                final int pinBlock = fieldLight != null ? fieldLight[0]
                        : capturedLight ? Math.min(15, Math.max(0, r.lightBlock())) : fEmission;
                final int pinSky = fieldLight != null ? fieldLight[1]
                        : capturedLight ? Math.min(15, Math.max(0, r.lightSky())) : 15;
                final int aoPct = cimAoPercent(world(worldName()), x, y, z); // 14-e155 the per-cell AO census
                // 14-e155b THE AO PIN SCALE (the ACTIVE delivery — the e154b
                // correction: the ours leg = the VANILLA 26.3 client, "plugin.jar
                // ONLY — no mod jars, no layer, no scene-mod" per the workflow's
                // wall-ours contract — so the scene-mod mixin = DORMANT there and
                // the AO rides the pin levels: the 26.3 client consumes the
                // Brightness override end-to-end for the live-lightmap composites
                // (the measured probes), the tinted-composite rows ignore it (the
                // 14-cz law — their AO = the pack-bake increment, NOT this rung).
                // The level scale = the coarse rung (the lightmap curve is
                // non-linear; the calibration walk owns the residual). The rig
                // decision above stays on the UNSCALED pins (the spawn position
                // = the geometry, not the render).
                final float aoF = aoPct / 100.0f;
                final int pinBlockAo = Math.round(pinBlock * aoF);
                final int pinSkyAo = Math.round(pinSky * aoF);
                org.bukkit.entity.ItemDisplay display = world(worldName()).spawn(at,
                        org.bukkit.entity.ItemDisplay.class, e -> {
                            e.setItemStack(stack);
                            e.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
                            e.addScoreboardTag("cimgal"); // 15-e13 the live-pin law's scope tag (the fullbright companions stay untagged — their (15,15) pin is the law)
                            e.setTransformation(tr);
                            e.setBrightness(new org.bukkit.entity.Display.Brightness(pinBlockAo, pinSkyAo));
                            if (aoPct < 100) { // 14-e155 the AO side-channel (untagged = the exact legacy render)
                                e.setCustomName("cimao=" + aoPct);
                            }
                        });
                // 14-e30(c) THE PIN RECEIPT: the census cannot tell a broken
                // synched-data bridge from a wrong pin VALUE — the log names
                // both, per cell, with the source chain (front-air = the
                // (x,y,z-1) row of the truth's .light snapshot, cell = the
                // cell's own row, legacy = the no-snapshot fallback)
                // 14-e91g THE GEOMETRY RECEIPT: the receipt also carries the
                // FULL server-intended geometry — the spawn Location (the
                // front-air shift included) and the transformation's
                // translation / left-rotation / scale — so the arbiter can
                // split a client-side render displacement from a server-side
                // spawn displacement with one boot.log diff, no pixel
                // forensics required.
                final org.joml.Vector3f gT = tr.getTranslation();
                final org.joml.Quaternionf gR = tr.getLeftRotation();
                final org.joml.Vector3f gS = tr.getScale();
                log().info(LOG_PREFIX + "f2v gallery: page " + page + " cell "
                        + row[1] + "," + row[2] + "," + row[3] + " state=" + state
                        + " cmd=" + r.cmd() + " uuid=" + display.getUniqueId()
                        + " pin=" + pinBlockAo + "/" + pinSkyAo + " pin0=" + pinBlock + "/" + pinSky
                        + " ao=" + aoPct
                        + " src=" + (fieldLight != null ? "front-air" : capturedLight ? "captured" : "legacy")
                        + " at=" + at.getX() + "," + at.getY() + "," + at.getZ()
                        + " tr=[" + gT.x + "," + gT.y + "," + gT.z
                        + "; q=" + gR.x + "," + gR.y + "," + gR.z + "," + gR.w
                        + "; s=" + gS.x + "," + gS.y + "," + gS.z + "]");
                n++;
                // 14-cy FULLBRIGHT COMPANION: the mesh's mod light-override
                // quads (the LED/window art the truth renders fullbright)
                // split into their own composite — same transform, pinned
                // (15, 15) so the graded scene light never dims them.
                if (r.fbCmd() != 0f) {
                    final float fbCmd = r.fbCmd();
                    ItemStack fbStack = new ItemStack(material);
                    fbStack.editMeta(meta -> {
                        CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
                        cmd.setFloats(List.of(fbCmd));
                        meta.setCustomModelDataComponent(cmd);
                    });
                    org.bukkit.entity.ItemDisplay fbDisplay = world(worldName()).spawn(at,
                            org.bukkit.entity.ItemDisplay.class, e -> {
                                e.setItemStack(fbStack);
                                e.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
                                e.setTransformation(tr);
                                e.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
                            });
                    log().info(LOG_PREFIX + "f2v gallery: page " + page + " cell "
                            + row[1] + "," + row[2] + "," + row[3] + " state=" + state
                            + " fullbright cmd=" + fbCmd + " uuid=" + fbDisplay.getUniqueId());
                }
                // 14-dt THE MULTI-MESH EXTRAS: a state whose truth render is
                // several distinct captured meshes (the door's window, the
                // pillar's caps) spawns one extra display per remaining mesh
                // — same cell, same transform, the extra row's own captured
                // light fields (legacy rows keep the 14-bk pin). GUARD: only
                // when the pick rode the BARE-STATE capture row — a
                // position-calibrated 14-ak CT tile or 14-bt ctx hash row
                // already carries that position's full content, and drawing
                // the bare state's other meshes on top would double it.
                if (r == byQuadState.get(state)) {
                    java.util.List<dev.cim.f2v.GalleryPack.Resolved> extras =
                            dev.cim.f2v.GalleryPack.remainingCapturedMeshes(byQuadStateAll, r, state);
                    for (dev.cim.f2v.GalleryPack.Resolved extra : extras) {
                        final dev.cim.f2v.GalleryPack.Resolved xr = extra;
                        ItemStack xStack = new ItemStack(material);
                        xStack.editMeta(meta -> {
                            CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
                            cmd.setFloats(List.of(xr.cmd()));
                            meta.setCustomModelDataComponent(cmd);
                        });
                        final boolean xCaptured = xr.lightBlock() >= 0 && xr.lightSky() >= 0;
                        // 14-ea3: the extras ride the SAME per-cell field pin.
                        final int[] xFieldLight = frontAirLight(lightField, row[1], row[2], row[3]); // 14-e10
                        final int xPinBlock = xFieldLight != null ? xFieldLight[0]
                                : xCaptured
                                ? Math.min(15, Math.max(0, xr.lightBlock())) : fEmission;
                        final int xPinSky = xFieldLight != null ? xFieldLight[1]
                                : xCaptured
                                ? Math.min(15, Math.max(0, xr.lightSky())) : 15;
                        org.bukkit.entity.ItemDisplay xDisplay = world(worldName()).spawn(at,
                                org.bukkit.entity.ItemDisplay.class, e -> {
                                    e.setItemStack(xStack);
                                    e.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
                                    e.addScoreboardTag("cimgal"); // 15-e13 the live-pin law's scope tag
                                    e.setTransformation(tr);
                                    e.setBrightness(new org.bukkit.entity.Display.Brightness(
                                            Math.round(xPinBlock * aoF), Math.round(xPinSky * aoF)));
                                    if (aoPct < 100) { // 14-e155 the same cell = the same factor
                                        e.setCustomName("cimao=" + aoPct);
                                    }
                                });
                        log().info(LOG_PREFIX + "f2v gallery: page " + page + " cell "
                                + row[1] + "," + row[2] + "," + row[3] + " state=" + state
                                + " extra-mesh cmd=" + xr.cmd() + " uuid=" + xDisplay.getUniqueId()
                                + " ao=" + aoPct);
                    }
                }
            }
            if (deltaSkipped > 0) {
                log().info(LOG_PREFIX + "f2v gallery: page " + page + " delta gate: "
                        + deltaSkipped + " cell(s) already match the world band, no display");
            }
            return n;
        });
        return placed == null ? 0 : placed;
    }

    // 14-e155 THE AO CENSUS (the e154/e154b design) — SUPERSEDED BY THE
    // 14-e159 v2 = THE FACE-MEAN MODEL (the e158 audit's calibration): the
    // wall content = the non-full-cubes (the walls / panes / stairs / doors
    // = isOccluding == false) = the v1 occlusion census measured the weak
    // 89-98 classes (the e158 receipt: the 93-dominant tagged histogram)
    // vs the e153c measured 0.778 — the honest model = the vanilla
    // smooth-lighting's face mean: the camera-facing (-z) face = the 9
    // sample points = the 4 corner vertices (the 3 in-plane cells each:
    // the 2 side cells + the diagonal, the both-sides rule caps the
    // reachable occluders at 3) + the 4 edge midpoints (the 1 side cell
    // each) + the centre (unoccluded). THE MEASURED ANCHOR: the interior
    // wall-embedded cell = the corners (3 occluders) = 0.7, the edges (1
    // occluder) = 0.8 -> (4*0.7 + 4*0.8 + 1)/9 = 7/9 = 0.7778 = the e153c
    // luma_scale 0.778 EXACT. The table {1.0, 0.8, 0.75, 0.7} (by the
    // occluder count 0..3) = the measured-anchor calibration, NOT claimed
    // vanilla-exact (the arbiter = the truth; the calibration walk owns
    // the residual). The occluder test stays Material#isOccluding (the
    // full-cube geometry = the occluder count = honest). The factor rides
    // the display's custom name side-channel "cimao=NN" (the factor * 100;
    // the name never renders -- customNameVisible stays false) and is
    // consumed by the scene-mod's DisplayAoLightMixin (the packed-light
    // scale; dormant on the ours leg per the e155b contract) AND by the
    // ACTIVE delivery = the pin levels (the e155b: the per-cell + extras +
    // page-lane pins scaled). aoPct == 100 = untagged = the exact legacy
    // render (the honest no-op default). The fullbright companions stay
    // untagged (the truth renders them fullbright; dimming them = the
    // wrong direction).
    private static final double[] CIM_AO_TABLE = {1.0, 0.8, 0.75, 0.7}; // by occluder count 0..3

    private boolean cimIsOccluding(World w, int x, int y, int z) {
        try {
            return w.getBlockAt(x, y, z).getType().isOccluding();
        } catch (Throwable t) {
            return false;
        }
    }

    /** One corner vertex of the camera-facing face: the occluder count
     * over the 3 in-plane cells sharing the vertex (the 2 side cells + the
     * diagonal; the both-sides rule = the diagonal unreachable behind two
     * solid sides = the count capped at 3). */
    private double cimAoVertex(World w, int x, int y, int z, int dx, int dy) {
        boolean s1 = cimIsOccluding(w, x + dx, y, z);
        boolean s2 = cimIsOccluding(w, x, y + dy, z);
        boolean d = cimIsOccluding(w, x + dx, y + dy, z);
        int occ = (s1 ? 1 : 0) + (s2 ? 1 : 0) + (d ? 1 : 0);
        if (s1 && s2) {
            occ = 3;
        }
        return CIM_AO_TABLE[Math.min(occ, 3)];
    }

    /** 14-e159 the per-cell AO percent = the 9-sample face mean of the
     * camera-facing (-z) face. */
    private int cimAoPercent(World w, int x, int y, int z) {
        double sum = CIM_AO_TABLE[0]; // the face centre
        sum += cimAoVertex(w, x, y, z, -1, -1);
        sum += cimAoVertex(w, x, y, z, -1, 1);
        sum += cimAoVertex(w, x, y, z, 1, -1);
        sum += cimAoVertex(w, x, y, z, 1, 1);
        // the 4 edge midpoints: the left/right (the x sides), the top/bottom (the y sides)
        sum += CIM_AO_TABLE[cimIsOccluding(w, x - 1, y, z) ? 1 : 0];
        sum += CIM_AO_TABLE[cimIsOccluding(w, x + 1, y, z) ? 1 : 0];
        sum += CIM_AO_TABLE[cimIsOccluding(w, x, y - 1, z) ? 1 : 0];
        sum += CIM_AO_TABLE[cimIsOccluding(w, x, y + 1, z) ? 1 : 0];
        return (int) Math.round(100.0 * (sum / 9.0));
    }

    /**
     * 14-e155 the page-lane group's mean AO factor over its own cell keys
     * (the coarse group rung: one display carries the whole group, the
     * per-cell AO variance collapses to the honest group mean -- the
     * per-vertex inject = the calibration walk's second increment).
     */
    private int cimAoPercentForKeys(World w, java.util.Set<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return 100;
        }
        double sum = 0.0;
        int n = 0;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String k : keys) {
            String[] f = k.split(",");
            if (f.length < 3) {
                continue;
            }
            String cellKey = f[0] + "," + f[1] + "," + f[2];
            if (!seen.add(cellKey)) {
                continue;
            }
            try {
                sum += cimAoPercent(w, Integer.parseInt(f[0].trim()),
                        Integer.parseInt(f[1].trim()),
                        Integer.parseInt(f[2].trim()));
                n++;
            } catch (NumberFormatException bad) {
                // the unparsable key: skip from the mean (honest)
            }
        }
        return n == 0 ? 100 : (int) Math.round(sum / n);
    }

    /**
     * Replay one truth-leg ENTITY gallery page manifest as REAL entities:
     * {@code c-imagine/scenes/gallery-entity-<ns>-p<page>.tsv} rows
     * {@code cell|x|y|z|entity|dyn|note} — one entity per cell, feet at the
     * cell position (x+0.5, y, z+0.5), yaw 180 / pitch 0 (the same freeze
     * contract the truth leg uses: Mob#setAware(false) = NMS NoAI,
     * NoGravity, Invulnerable, scoreboard tag {@code cimgallery}).
     *
     * <p>Entity types resolve through the Bukkit EntityType registry key
     * (vanilla keys only — a modded namespace has no stock-client renderer;
     * its rows are counted as {@code nochannel} and stay empty on this leg,
     * which the pixel join honestly reports RED until the entity-model
     * channel exists — roadmap M5.5/M5.6 accounting).
     *
     * <p>Returns the placed count; the RCON response marker is
     * {@code gallerypage-entity <ns> p<page> [series] -> placed=N nochannel=K
     * cells=M} — cells is the manifest's parsed cell-row count; a page with a
     * ZERO-cell manifest (create mobs: measured truth cells=0) is HONESTLY
     * empty, while cells=missing means the manifest file itself was absent —
     * two states that must never collapse into the same {0,0} again
     * (measured #34 forensics).
     */
    /**
     * 14-e38 THE MOB-VARIANT REPLAYS (wolf / cat / frog / villager) — the
     * second increment of the variant-kind channel. The truth walk spawns
     * the REAL variant mob frozen on the shared grid (NoAI + NoGravity +
     * invulnerable, yaw 180 = facing the camera); this replay spawns the
     * SAME subject through the Paper 26.3 Bukkit API: the variant resolved
     * from the manifest's namespaced id against the kind's own registry
     * ({@link org.bukkit.Registry#WOLF_VARIANT}, {@link
     * org.bukkit.Registry#CAT_VARIANT}, {@link org.bukkit.Registry#FROG_VARIANT},
     * {@link org.bukkit.Registry#VILLAGER_TYPE}), the mob frozen with
     * setAI(false) + invulnerable + no despawn, yaw 180. A subject the 26.3
     * registry does not carry = a NAMED variant-missing skip (the honest
     * cross-version gap channel). The gate reads the resulting
     * {@code ours-gal-v<kind>-*} shots as the walked-completeness channel.
     *
     * @return the number of subjects placed
     */
    private int galleryVariantMob(String kind, String ns, int page) {
        Path mf = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes",
                "gallery-variant-" + kind + "-" + ns + "-p" + page + ".tsv");
        if (!Files.isRegularFile(mf)) {
            log().warning(LOG_PREFIX + "f2v galleryvariant: manifest missing: " + mf);
            return -1;
        }
        World w = world(worldName());
        final java.util.List<String[]> cells = new java.util.ArrayList<>();
        try {
            for (String line : dev.cim.f2v.GalleryPack.readSceneLines(mf)) {
                if (line.startsWith("cell\t")) {
                    cells.add(line.split("\t", -1));
                }
                // header / skip rows — nothing to spawn
            }
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v galleryvariant: manifest read failed "
                    + mf + ": " + ioe);
            return -1;
        }
        int placed = 0, variantMissing = 0, failed = 0;
        for (String[] row : cells) {
            if (row.length < 5) {
                continue;
            }
            double x, y, z;
            try {
                x = Double.parseDouble(row[1]) + 0.5;
                y = Double.parseDouble(row[2]);
                z = Double.parseDouble(row[3]) + 0.5;
            } catch (NumberFormatException badCell) {
                continue;
            }
            String subject = row[4];
            org.bukkit.NamespacedKey key = org.bukkit.NamespacedKey.fromString(subject);
            final org.bukkit.Location at = new org.bukkit.Location(w, x, y, z);
            try {
                switch (kind) {
                    case "wolf" -> {
                        org.bukkit.entity.Wolf.Variant v = key == null ? null
                                : org.bukkit.Registry.WOLF_VARIANT.get(key);
                        if (v == null) { variantMissing++; logVariantMissing(kind, ns, page, subject); continue; }
                        w.spawn(at, org.bukkit.entity.Wolf.class, e -> {
                            e.addScoreboardTag("cimgallery");
                            e.setVariant(v);
                            freezeVariantDisplay(e);
                        });
                    }
                    case "cat" -> {
                        org.bukkit.entity.Cat.Type v = key == null ? null
                                : org.bukkit.Registry.CAT_VARIANT.get(key);
                        if (v == null) { variantMissing++; logVariantMissing(kind, ns, page, subject); continue; }
                        w.spawn(at, org.bukkit.entity.Cat.class, e -> {
                            e.addScoreboardTag("cimgallery");
                            e.setCatType(v);
                            freezeVariantDisplay(e);
                        });
                    }
                    case "frog" -> {
                        org.bukkit.entity.Frog.Variant v = key == null ? null
                                : org.bukkit.Registry.FROG_VARIANT.get(key);
                        if (v == null) { variantMissing++; logVariantMissing(kind, ns, page, subject); continue; }
                        w.spawn(at, org.bukkit.entity.Frog.class, e -> {
                            e.addScoreboardTag("cimgallery");
                            e.setVariant(v);
                            freezeVariantDisplay(e);
                        });
                    }
                    case "villager" -> {
                        org.bukkit.entity.Villager.Type v = key == null ? null
                                : org.bukkit.Registry.VILLAGER_TYPE.get(key);
                        if (v == null) { variantMissing++; logVariantMissing(kind, ns, page, subject); continue; }
                        w.spawn(at, org.bukkit.entity.Villager.class, e -> {
                            e.addScoreboardTag("cimgallery");
                            e.setVillagerType(v);
                            e.setProfession(org.bukkit.entity.Villager.Profession.NONE);
                            freezeVariantDisplay(e);
                        });
                    }
                    default -> {
                        return placed;
                    }
                }
                placed++;
            } catch (Throwable spawnFail) {
                failed++;
                log().warning(LOG_PREFIX + "f2v galleryvariant: spawn failed kind=" + kind
                        + " ns=" + ns + " page=" + page + " subject=" + subject
                        + " err=" + spawnFail);
            }
        }
        log().info(LOG_PREFIX + "f2v galleryvariant: kind=" + kind + " ns=" + ns + " page=" + page
                + " placed=" + placed + " cells=" + cells.size()
                + " variant-missing=" + variantMissing + " failed=" + failed);
        return placed;
    }

    /** The variant-replay freeze contract: NoAI, invulnerable, no despawn, yaw 180 (the camera). */
    private void freezeVariantDisplay(org.bukkit.entity.Mob e) {
        e.setAI(false);
        e.setInvulnerable(true);
        e.setRemoveWhenFarAway(false);
        e.setRotation(180f, 0f);
        e.addScoreboardTag("cimgallery");
    }

    private void logVariantMissing(String kind, String ns, int page, String subject) {
        log().warning(LOG_PREFIX + "f2v galleryvariant: variant-missing kind=" + kind
                + " ns=" + ns + " page=" + page + " subject=" + subject
                + " (the 26.3 registry has no such variant)");
    }

    /**
     * 14-e38(c) THE EFFECT / TRIM / ENCHANT REPLAYS — the third increment of
     * the variant-kind channel. The truth walk's mechanics, mirrored through
     * the Paper 26.3 Bukkit API:
     * <ul>
     * <li>{@code effect} — a Pig carrying the manifest's mob effect
     * ({@link org.bukkit.Registry#MOB_EFFECT} lookup, duration = the mod's
     * EFFECT_DURATION, ambient=false, particles=true — the same visual
     * contract; the kind is dyn=1: the particles are the content).</li>
     * <li>{@code trimmaterial} — an armor stand wearing an iron chestplate
     * with {@link org.bukkit.inventory.meta.trim.ArmorTrim}(the manifest's
     * TRIM_MATERIAL, the first registered TRIM_PATTERN); {@code trimpattern}
     * mirrors it (the fixed material, the manifest's pattern).</li>
     * <li>{@code enchant} — an armor stand holding an iron sword with the
     * manifest's enchantment at level 1 ({@link org.bukkit.Registry#ENCHANTMENT}).</li>
     * </ul>
     * A subject the 26.3 registry does not carry = a NAMED
     * variant-missing skip. The freeze contract = the mod's: yaw 180,
     * NoAI, invulnerable, no despawn.
     */
    private int galleryVariantEntity(String kind, String ns, int page) {
        Path mf = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes",
                "gallery-variant-" + kind + "-" + ns + "-p" + page + ".tsv");
        if (!Files.isRegularFile(mf)) {
            log().warning(LOG_PREFIX + "f2v galleryvariant: manifest missing: " + mf);
            return -1;
        }
        World w = world(worldName());
        final java.util.List<String[]> cells = new java.util.ArrayList<>();
        try {
            for (String line : dev.cim.f2v.GalleryPack.readSceneLines(mf)) {
                if (line.startsWith("cell\t")) {
                    cells.add(line.split("\t", -1));
                }
            }
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v galleryvariant: manifest read failed "
                    + mf + ": " + ioe);
            return -1;
        }
        // the fixed half of the trim pair: the FIRST registered entry of the
        // opposite registry (the mod's firstIdOrThrow law, mirrored)
        org.bukkit.inventory.meta.trim.TrimMaterial fixedMaterial = null;
        org.bukkit.inventory.meta.trim.TrimPattern fixedPattern = null;
        try {
            fixedMaterial = org.bukkit.Registry.TRIM_MATERIAL.stream().findFirst().orElse(null);
            fixedPattern = org.bukkit.Registry.TRIM_PATTERN.stream().findFirst().orElse(null);
        } catch (Throwable registryFail) {
            log().warning(LOG_PREFIX + "f2v galleryvariant: trim registry read failed: " + registryFail);
        }
        int placed = 0, variantMissing = 0, failed = 0;
        for (String[] row : cells) {
            if (row.length < 5) {
                continue;
            }
            double x, y, z;
            try {
                x = Double.parseDouble(row[1]) + 0.5;
                y = Double.parseDouble(row[2]);
                z = Double.parseDouble(row[3]) + 0.5;
            } catch (NumberFormatException badCell) {
                continue;
            }
            String subject = row[4];
            org.bukkit.NamespacedKey key = org.bukkit.NamespacedKey.fromString(subject);
            final org.bukkit.Location at = new org.bukkit.Location(w, x, y, z);
            try {
                switch (kind) {
                    case "effect" -> {
                        org.bukkit.potion.PotionEffectType t = key == null ? null
                                : org.bukkit.Registry.MOB_EFFECT.get(key);
                        if (t == null) { variantMissing++; logVariantMissing(kind, ns, page, subject); continue; }
                        w.spawn(at, org.bukkit.entity.Pig.class, e -> {
                            e.setAI(false);
                            e.setInvulnerable(true);
                            e.setRemoveWhenFarAway(false);
                            e.setRotation(180f, 0f);
                            e.addScoreboardTag("cimgallery");
                            e.addPotionEffect(new org.bukkit.potion.PotionEffect(
                                    t, VARIANT_EFFECT_DURATION_TICKS, 0, false, true));
                        });
                    }
                    case "trimmaterial", "trimpattern" -> {
                        if (fixedMaterial == null || fixedPattern == null) {
                            variantMissing++;
                            log().warning(LOG_PREFIX + "f2v galleryvariant: trim registries empty");
                            continue;
                        }
                        org.bukkit.inventory.meta.trim.TrimMaterial mat = fixedMaterial;
                        org.bukkit.inventory.meta.trim.TrimPattern pat = fixedPattern;
                        if ("trimmaterial".equals(kind)) {
                            org.bukkit.inventory.meta.trim.TrimMaterial m = key == null ? null
                                    : org.bukkit.Registry.TRIM_MATERIAL.get(key);
                            if (m == null) { variantMissing++; logVariantMissing(kind, ns, page, subject); continue; }
                            mat = m;
                        } else {
                            org.bukkit.inventory.meta.trim.TrimPattern pp = key == null ? null
                                    : org.bukkit.Registry.TRIM_PATTERN.get(key);
                            if (pp == null) { variantMissing++; logVariantMissing(kind, ns, page, subject); continue; }
                            pat = pp;
                        }
                        final org.bukkit.inventory.meta.trim.TrimMaterial fmat = mat;
                        final org.bukkit.inventory.meta.trim.TrimPattern fpat = pat;
                        w.spawn(at, org.bukkit.entity.ArmorStand.class, e -> {
                            e.setAI(false);
                            e.setInvulnerable(true);
                            e.setRemoveWhenFarAway(false);
                            e.setRotation(180f, 0f);
                            e.addScoreboardTag("cimgallery");
                            org.bukkit.inventory.ItemStack chest =
                                    new org.bukkit.inventory.ItemStack(org.bukkit.Material.IRON_CHESTPLATE);
                            org.bukkit.inventory.meta.ArmorMeta meta =
                                    (org.bukkit.inventory.meta.ArmorMeta) chest.getItemMeta();
                            meta.setTrim(new org.bukkit.inventory.meta.trim.ArmorTrim(fmat, fpat));
                            chest.setItemMeta(meta);
                            e.getEquipment().setChestplate(chest);
                        });
                    }
                    case "enchant" -> {
                        org.bukkit.enchantments.Enchantment ench = key == null ? null
                                : org.bukkit.Registry.ENCHANTMENT.get(key);
                        if (ench == null) { variantMissing++; logVariantMissing(kind, ns, page, subject); continue; }
                        final org.bukkit.enchantments.Enchantment fench = ench;
                        w.spawn(at, org.bukkit.entity.ArmorStand.class, e -> {
                            e.setAI(false);
                            e.setInvulnerable(true);
                            e.setRemoveWhenFarAway(false);
                            e.setRotation(180f, 0f);
                            e.addScoreboardTag("cimgallery");
                            org.bukkit.inventory.ItemStack sword =
                                    new org.bukkit.inventory.ItemStack(org.bukkit.Material.IRON_SWORD);
                            org.bukkit.inventory.meta.ItemMeta meta = sword.getItemMeta();
                            meta.addEnchant(fench, 1, true);
                            sword.setItemMeta(meta);
                            e.getEquipment().setItemInMainHand(sword);
                        });
                    }
                    default -> {
                        return placed;
                    }
                }
                placed++;
            } catch (Throwable spawnFail) {
                failed++;
                log().warning(LOG_PREFIX + "f2v galleryvariant: spawn failed kind=" + kind
                        + " ns=" + ns + " page=" + page + " subject=" + subject
                        + " err=" + spawnFail);
            }
        }
        log().info(LOG_PREFIX + "f2v galleryvariant: kind=" + kind + " ns=" + ns + " page=" + page
                + " placed=" + placed + " cells=" + cells.size()
                + " variant-missing=" + variantMissing + " failed=" + failed);
        return placed;
    }

    /** The 10-minute visual window the truth's effect walk uses (EFFECT_DURATION = 20*60*10). */
    static final int VARIANT_EFFECT_DURATION_TICKS = 20 * 60 * 10;

    /**
     * 14-e38(d) THE BLOCK-KIND REPLAYS (banner / pot / jukebox) — the fourth
     * increment of the variant-kind channel. The truth walk places REAL
     * blocks with real block-entity state on the block grid (pitch 1); this
     * replay sets the SAME blocks through the Bukkit block-state API:
     * <ul>
     * <li>{@code banner} — a white banner with ONE black layer of the
     * manifest's {@link org.bukkit.Registry#BANNER_PATTERN} id (the mod's
     * BannerPatternLayers(former, BLACK) over WHITE).</li>
     * <li>{@code pot} — a decorated pot with the manifest pattern's pottery
     * sherd on all four sides (the mod's PotDecorations(sherd x4); the
     * mapping = the mechanical name transform the vanilla ids share:
     * {@code <path> -> <PATH>_POTTERY_SHERD}).</li>
     * <li>{@code jukebox} — a jukebox with the manifest song's disc inserted
     * and PLAYING ({@code MUSIC_DISC_<PATH>} — the vanilla song ids and the
     * disc names share the same path; the note particles are the dyn
     * content).</li>
     * </ul>
     * A subject with no matching 26.3 registry entry or material = a NAMED
     * variant-missing skip.
     */
    private int galleryVariantBlock(String kind, String ns, int page) {
        Path mf = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes",
                "gallery-variant-" + kind + "-" + ns + "-p" + page + ".tsv");
        if (!Files.isRegularFile(mf)) {
            log().warning(LOG_PREFIX + "f2v galleryvariant: manifest missing: " + mf);
            return -1;
        }
        World w = world(worldName());
        final java.util.List<String[]> cells = new java.util.ArrayList<>();
        try {
            for (String line : dev.cim.f2v.GalleryPack.readSceneLines(mf)) {
                if (line.startsWith("cell\t")) {
                    cells.add(line.split("\t", -1));
                }
            }
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v galleryvariant: manifest read failed "
                    + mf + ": " + ioe);
            return -1;
        }
        int placed = 0, variantMissing = 0, failed = 0;
        for (String[] row : cells) {
            if (row.length < 5) {
                continue;
            }
            int x, y, z;
            try {
                x = Integer.parseInt(row[1]);
                y = Integer.parseInt(row[2]);
                z = Integer.parseInt(row[3]);
            } catch (NumberFormatException badCell) {
                continue;
            }
            String subject = row[4];
            org.bukkit.NamespacedKey key = org.bukkit.NamespacedKey.fromString(subject);
            if (key == null) {
                variantMissing++;
                logVariantMissing(kind, ns, page, subject);
                continue;
            }
            try {
                org.bukkit.block.Block b = w.getBlockAt(x, y, z);
                switch (kind) {
                    case "banner" -> {
                        org.bukkit.block.banner.PatternType pt =
                                org.bukkit.Registry.BANNER_PATTERN.get(key);
                        if (pt == null) { variantMissing++; logVariantMissing(kind, ns, page, subject); continue; }
                        b.setBlockData(org.bukkit.Material.WHITE_BANNER.createBlockData(), false);
                        if (b.getState() instanceof org.bukkit.block.Banner banner) {
                            banner.setBaseColor(org.bukkit.DyeColor.WHITE);
                            banner.setPatterns(java.util.List.of(
                                    new org.bukkit.block.banner.Pattern(org.bukkit.DyeColor.BLACK, pt)));
                            banner.update();
                        } else {
                            failed++;
                            continue;
                        }
                    }
                    case "pot" -> {
                        String sherdName = key.getKey().toUpperCase(java.util.Locale.ROOT)
                                + "_POTTERY_SHERD";
                        org.bukkit.Material sherd = org.bukkit.Material.matchMaterial(sherdName);
                        if (sherd == null) { variantMissing++; logVariantMissing(kind, ns, page, subject); continue; }
                        b.setBlockData(org.bukkit.Material.DECORATED_POT.createBlockData(), false);
                        if (b.getState() instanceof org.bukkit.block.DecoratedPot pot) {
                            for (org.bukkit.block.DecoratedPot.Side side : org.bukkit.block.DecoratedPot.Side.values()) {
                                pot.setSherd(side, sherd);
                            }
                            pot.update();
                        } else {
                            failed++;
                            continue;
                        }
                    }
                    case "jukebox" -> {
                        org.bukkit.Material disc = org.bukkit.Material.matchMaterial(
                                "MUSIC_DISC_" + key.getKey().toUpperCase(java.util.Locale.ROOT));
                        if (disc == null) { variantMissing++; logVariantMissing(kind, ns, page, subject); continue; }
                        b.setBlockData(org.bukkit.Material.JUKEBOX.createBlockData(), false);
                        if (b.getState() instanceof org.bukkit.block.Jukebox jb) {
                            jb.setRecord(new org.bukkit.inventory.ItemStack(disc));
                            jb.update();
                            // startPlaying on a FRESH state: the update() call
                            // invalidates the snapshot — the stale object's
                            // play would target the detached tile
                            if (w.getBlockAt(x, y, z).getState()
                                    instanceof org.bukkit.block.Jukebox live) {
                                try {
                                    live.startPlaying();
                                } catch (Throwable playFail) {
                                    // a refused play = the record still sits in
                                    // the box; the note-particle content names it
                                    log().warning(LOG_PREFIX + "f2v galleryvariant: jukebox play refused at "
                                            + x + "," + y + "," + z + ": " + playFail);
                                }
                            }
                        } else {
                            failed++;
                            continue;
                        }
                    }
                    default -> {
                        return placed;
                    }
                }
                placed++;
            } catch (Throwable placeFail) {
                failed++;
                log().warning(LOG_PREFIX + "f2v galleryvariant: block failed kind=" + kind
                        + " ns=" + ns + " page=" + page + " subject=" + subject
                        + " err=" + placeFail);
            }
        }
        log().info(LOG_PREFIX + "f2v galleryvariant: kind=" + kind + " ns=" + ns + " page=" + page
                + " placed=" + placed + " cells=" + cells.size()
                + " variant-missing=" + variantMissing + " failed=" + failed);
        return placed;
    }

    /**
     * 14-e38 THE PAINTING VARIANT REPLAY — the ours leg's FIRST variant-kind
     * channel. The truth walk hangs real {@code Painting} entities on the
     * support wall (the manifest carries the surviving cells with their
     * explicit x/y/z and the painting-variant registry id); this replay
     * spawns the SAME subjects through the Paper 26.3 Bukkit API: the same
     * smooth-stone support fill behind the wall plane (the north-facing
     * paintings attach south = z+1, the {@code HangingEntity#survives()}
     * contract), one painting per manifest cell row, the art resolved from
     * {@link org.bukkit.Registry#ART} by the manifest's own namespaced id.
     * A subject whose art does not exist on the 26.3 registry (the
     * cross-version gap) is a NAMED skip in the command response — the same
     * honesty channel the mod's walk prints. The gate reads the resulting
     * {@code ours-gal-vpainting-*} shots as the walked-completeness channel;
     * the pixel framediff stays report-only until the per-cell contract.
     *
     * @return the number of paintings placed
     */
    private int galleryVariantPainting(String ns, int page) {
        Path mf = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes",
                "gallery-variant-painting-" + ns + "-p" + page + ".tsv");
        if (!Files.isRegularFile(mf)) {
            log().warning(LOG_PREFIX + "f2v galleryvariant: manifest missing: " + mf);
            return -1;
        }
        World w = world(worldName());
        // THE SUPPORT WALL (the mod's fillPaintingSupport formula verbatim):
        // x [X0-1 .. X0+COLS], y [Y0-1 .. Y0+ROWS], z = Z+1 smooth stone —
        // every hung painting passes survives() on both stacks.
        for (int x = -6; x <= 6; x++) {
            for (int y = -61; y <= -51; y++) {
                try {
                    w.getBlockAt(x, y, 10).setBlockData(
                            org.bukkit.Material.SMOOTH_STONE.createBlockData(), false);
                } catch (Throwable fillFail) {
                    // a support fill failure cannot matter more than the
                    // spawn's own survives check naming the cell
                }
            }
        }
        final java.util.List<String[]> cells = new java.util.ArrayList<>();
        try {
            for (String line : dev.cim.f2v.GalleryPack.readSceneLines(mf)) {
                if (line.startsWith("cell\t")) {
                    cells.add(line.split("\t", -1));
                }
                // header / skip rows — nothing to spawn (the dissolved-race
                // law: the truth's shot is post-settlement, the skip row
                // names the absence, replaying it would spill)
            }
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v galleryvariant: manifest read failed "
                    + mf + ": " + ioe);
            return -1;
        }
        int placed = 0, artMissing = 0, failed = 0;
        for (String[] row : cells) {
            if (row.length < 5) {
                continue;
            }
            int x, y, z;
            try {
                x = Integer.parseInt(row[1]);
                y = Integer.parseInt(row[2]);
                z = Integer.parseInt(row[3]);
            } catch (NumberFormatException badCell) {
                continue;
            }
            String subject = row[4];
            org.bukkit.NamespacedKey key = org.bukkit.NamespacedKey.fromString(subject);
            org.bukkit.Art art = key == null ? null : org.bukkit.Registry.ART.get(key);
            if (art == null) {
                artMissing++;
                log().warning(LOG_PREFIX + "f2v galleryvariant: art-missing ns=" + ns
                        + " page=" + page + " subject=" + subject
                        + " (the 26.3 registry has no such painting variant)");
                continue;
            }
            try {
                org.bukkit.Location at = new org.bukkit.Location(w, x, y, z);
                w.spawn(at, org.bukkit.entity.Painting.class, e -> {
                    e.setFacingDirection(org.bukkit.block.BlockFace.NORTH, true);
                    e.setArt(art, true);
                    e.setInvulnerable(true);
                    e.addScoreboardTag("cimgallery");
                });
                placed++;
            } catch (Throwable spawnFail) {
                failed++;
                log().warning(LOG_PREFIX + "f2v galleryvariant: spawn failed ns=" + ns
                        + " page=" + page + " subject=" + subject + " err=" + spawnFail);
            }
        }
        log().info(LOG_PREFIX + "f2v galleryvariant: kind=painting ns=" + ns + " page=" + page
                + " placed=" + placed + " cells=" + cells.size()
                + " art-missing=" + artMissing + " failed=" + failed);
        return placed;
    }

    private int[] galleryPageEntity(String ns, int page, String series) {
        Path mf = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes",
                "gallery-entity" + (series.equals("mobs") ? "" : series)
                        + "-" + ns + "-p" + page + ".tsv");
        if (!Files.isRegularFile(mf)) {
            log().warning(LOG_PREFIX + "f2v gallery-entity: manifest missing: " + mf);
            return new int[]{0, 0, -1};
        }
        final java.util.List<String[]> cells = new java.util.ArrayList<>();
        try {
            for (String line : dev.cim.f2v.GalleryPack.readSceneLines(mf)) {
                if (line.startsWith("cell\t")) {
                    cells.add(line.split("\t", -1));
                }
                // header / skip rows — nothing to spawn
            }
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v gallery-entity: manifest read failed "
                    + mf + ": " + ioe);
            return new int[]{0, 0, -1};
        }
        final String nsf = ns;
        final int pagef = page;
        int[] counts = callSync(() -> {
            int placed = 0, nochannel = 0;
            World w = world(worldName());
            // CLEAR THE WALL REGION FIRST (measured afebfbc: the truth scene
            // sweeps the wall blocks to air before spawning, the ours replay
            // did not — the entity pages shot the CREATE BLOCK WALL with the
            // mobs in front, and every cell differed by construction). The
            // same sweep, same coordinates as CimSceneMod's gallery region.
            for (int bx = -6; bx <= 6; bx++) {
                for (int by = -60; by <= -53; by++) {
                    for (int bz = 8; bz <= 10; bz++) {
                        try {
                            w.getBlockAt(bx, by, bz).setType(Material.AIR, false);
                        } catch (Exception clearFail) {
                            // unloaded corner: forceload covers the region;
                            // never let one block abort the page
                        }
                    }
                }
            }
            // 14-du: the sweep cleared any light blocks in the band — the tracker follows
            placedLightBlocks.clear();
            for (String[] row : cells) {
                // cell|x|y|z|entity|dyn|note
                if (row.length < 5) {
                    continue;
                }
                int x, y, z;
                try {
                    x = Integer.parseInt(row[1]);
                    y = Integer.parseInt(row[2]);
                    z = Integer.parseInt(row[3]);
                } catch (NumberFormatException bad) {
                    continue;
                }
                String requestedKey = row[4];
                String entityKey = resolveReplayEntityKey(requestedKey);
                if (!entityKey.equals(requestedKey)) {
                    log().info(LOG_PREFIX + "f2v gallery-entity: alias " + requestedKey
                            + " -> " + entityKey + " (cell " + row[1] + "," + row[2] + "," + row[3] + ")");
                }
                org.bukkit.entity.EntityType type = null;
                for (org.bukkit.entity.EntityType t : org.bukkit.entity.EntityType.values()) {
                    // UNKNOWN is a legacy sentinel declared FIRST in the enum
                    // and getKey() THROWS on it (measured run de1679d:
                    // "EntityType doesn't have key! Is it UNKNOWN?" killed
                    // the whole replay on the first row) — skip it and any
                    // other keyless entry
                    if (t == org.bukkit.entity.EntityType.UNKNOWN) {
                        continue;
                    }
                    String k;
                    try {
                        k = t.getKey().toString();
                    } catch (Exception keyless) {
                        continue;
                    }
                    if (k.equals(entityKey)) {
                        type = t;
                        break;
                    }
                }
                if (type == null) {
                    // not spawnable through the stock registry (a modded
                    // namespace) — the cell stays empty on this leg and the
                    // pixel join names it; nothing is hidden
                    nochannel++;
                    log().warning(LOG_PREFIX + "f2v gallery-entity: no stock entity type "
                            + entityKey + " — cell " + row[1] + "," + row[2] + "," + row[3]
                            + " left empty (nochannel)");
                    continue;
                }
                org.bukkit.Location at = new org.bukkit.Location(w,
                        x + 0.5, y, z + 0.5, 180.0f, 0.0f);
                try {
                    // randomizeData=false: no finalizeSpawn, so no random variant or
                    // gear. The truth leg's type.create() gets the defaults too
                    org.bukkit.entity.Entity e = w.spawnEntity(at, type, false);
                    if (e instanceof org.bukkit.entity.Mob m) {
                        // NoAI equivalent (paper 26.3 surface): a still mob —
                        // no movement, no look-at, no AI despawn
                        m.setAware(false);
                        m.setRemoveWhenFarAway(false);
                    }
                    e.setGravity(false);
                    e.setInvulnerable(true);
                    e.setRotation(180.0f, 0.0f);
                    e.addScoreboardTag("cimgallery");
                    placed++;
                    log().info(LOG_PREFIX + "f2v gallery-entity: page " + pagef
                            + " cell " + row[1] + "," + row[2] + "," + row[3]
                            + " entity=" + entityKey + " uuid=" + e.getUniqueId());
                } catch (Exception ex) {
                    log().warning(LOG_PREFIX + "f2v gallery-entity: spawn failed "
                            + entityKey + " at " + row[1] + "," + row[2] + "," + row[3]
                            + ": " + ex);
                }
            }
            return new int[]{placed, nochannel, cells.size()};
        });
        return counts == null ? new int[]{0, 0, -1} : counts;
    }

    /**
     * Replay one truth-leg ITEM gallery page manifest as ItemDisplays:
     * {@code c-imagine/scenes/gallery-item-<ns>-p<page>.tsv} rows
     * {@code cell|x|y|z|item|dyn|note} — one display per cell at the cell
     * CENTER, billboard FIXED, light PINNED 15/15 (the same rig contract the
     * truth leg summons with). Item stacks resolve to pack CMD carriers
     * (paper + custom_model_data float) through the resolved visual-items
     * rows — the SAME item-model channel the M5.2 hotbar datum proved; the
     * CI pack step generates a row for every gallery item. An item with no
     * pack row is {@code nochannel}: the cell stays empty and the pixel
     * join names it (honest backlog, never a silent skip).
     *
     * <p>Returns {@code [placed, nochannel, cells]}; the RCON response marker
     * is {@code gallerypage-item <ns> p<page> -> placed=N nochannel=K cells=M}
     * (cells=-1 prints as {@code cells=missing} — the manifest file itself
     * was absent, never collapsed with a zero-cell page).
     */
    private int[] galleryPageItem(String ns, int page) {
        Path mf = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes",
                "gallery-item-" + ns + "-p" + page + ".tsv");
        if (!Files.isRegularFile(mf)) {
            log().warning(LOG_PREFIX + "f2v gallery-item: manifest missing: " + mf);
            return new int[]{0, 0, -1};
        }
        final java.util.List<String[]> cells = new java.util.ArrayList<>();
        try {
            for (String line : dev.cim.f2v.GalleryPack.readSceneLines(mf)) {
                if (line.startsWith("cell\t")) {
                    cells.add(line.split("\t", -1));
                }
                // header / skip rows — nothing to spawn
            }
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v gallery-item: manifest read failed "
                    + mf + ": " + ioe);
            return new int[]{0, 0, -1};
        }
        // item id -> pack CMD carrier (the resolved visual-items rows carry
        // BOTH the hand-written manifest and the CI-generated gallery rows)
        final java.util.Map<String, Float> cmdByItem = new java.util.HashMap<>();
        // 15-e58 THE ITEM COMPOUND-PICK LAW: per-cell compound rows (the
        // model-space captures' resolved rows, stateId = itemId@cellKey)
        // are the FIRST pick per cell — the item-page mirror of the wall's
        // 14-e167 compound-first law (galleryPage :3410). The plain
        // per-item carrier is the fallback only; a compound row the plain
        // lookup cannot see must never strand the cell at nochannel.
        final java.util.Map<String, dev.cim.f2v.GalleryPack.Resolved> itemByState =
                new java.util.HashMap<>();
        if (f2v != null) {
            for (dev.cim.f2v.F2vPack.VisualItem r : f2v.items()) {
                cmdByItem.putIfAbsent(r.moddedId(), r.cmd());
            }
            for (dev.cim.f2v.GalleryPack.Resolved r : f2v.gallery()) {
                itemByState.putIfAbsent(r.stateId(), r);
            }
        }
        final int pagef = page;
        int[] counts = callSync(() -> {
            int placed = 0, nochannel = 0;
            World w = world(worldName());
            // SAME wall sweep the truth scene runs (12-ac symmetry law)
            for (int bx = -6; bx <= 6; bx++) {
                for (int by = -60; by <= -53; by++) {
                    for (int bz = 8; bz <= 10; bz++) {
                        try {
                            w.getBlockAt(bx, by, bz).setType(Material.AIR, false);
                        } catch (Exception clearFail) {
                            // unloaded corner: forceload covers the region
                        }
                    }
                }
            }
            // 14-du: the sweep cleared any light blocks in the band — the tracker follows
            placedLightBlocks.clear();
            for (String[] row : cells) {
                // cell|x|y|z|item|dyn|note
                if (row.length < 5) {
                    continue;
                }
                int x, y, z;
                try {
                    x = Integer.parseInt(row[1]);
                    y = Integer.parseInt(row[2]);
                    z = Integer.parseInt(row[3]);
                } catch (NumberFormatException bad) {
                    continue;
                }
                String itemId = row[4];
                // compound-first: <itemId>@gallery-item-<ns>-p<page>:c<x+5>,r<y+60>
                // (the join's own cellKey form — col/row are the wall-grid
                // indices the manifests' world coords map to, as in :3410)
                dev.cim.f2v.GalleryPack.Resolved compound = itemByState.get(
                        itemId + "@gallery-item-" + ns + "-p" + pagef
                                + ":c" + (x + 5) + ",r" + (y + 60));
                // Float.valueOf keeps both ternary branches Float: a bare
                // compound.cmd() (primitive float) would unbox a null plain
                // fallback and NPE instead of reaching nochannel below.
                Float cmd = compound != null ? Float.valueOf(compound.cmd())
                        : cmdByItem.get(itemId);
                if (cmd == null) {
                    nochannel++;
                    log().warning(LOG_PREFIX + "f2v gallery-item: no pack CMD for "
                            + itemId + " — cell " + row[1] + "," + row[2] + ","
                            + row[3] + " left empty (nochannel)");
                    continue;
                }
                ItemStack stack = new ItemStack(Material.matchMaterial("paper"));
                stack.editMeta(meta -> {
                    CustomModelDataComponent c = meta.getCustomModelDataComponent();
                    c.setFloats(List.of(cmd));
                    meta.setCustomModelDataComponent(c);
                });
                org.bukkit.Location at = new org.bukkit.Location(w,
                        x + 0.5, y + 0.5, z + 0.5);
                final float fcmd = cmd;
                org.bukkit.entity.ItemDisplay display = w.spawn(at,
                        org.bukkit.entity.ItemDisplay.class, e -> {
                            e.setItemStack(stack);
                            e.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
                            // the same rig as the block pages, with the
                            // 14-e91j depth-law repair (the same capture
                            // pipeline = the same baked forward bias)
                            e.setTransformation(new org.bukkit.util.Transformation(
                                    new org.joml.Vector3f(GALLERY_TX, GALLERY_TY,
                                            GALLERY_TZ + GALLERY_DZ),
                                    new org.joml.Quaternionf(),
                                    new org.joml.Vector3f(GALLERY_SCALE, GALLERY_SCALE, GALLERY_SCALE),
                                    new org.joml.Quaternionf()));
                            e.setBrightness(new org.bukkit.entity.Display.Brightness(
                                    15, 15));
                        });
                log().info(LOG_PREFIX + "f2v gallery-item: page " + pagef
                        + " cell " + row[1] + "," + row[2] + "," + row[3]
                        + " item=" + itemId + " cmd=" + fcmd
                        + " uuid=" + display.getUniqueId()
                        + " at=" + at.getX() + "," + at.getY() + "," + at.getZ()
                        + " tr=[" + GALLERY_TX + "," + GALLERY_TY + ","
                        + (GALLERY_TZ + GALLERY_DZ) + "; q=0.0,0.0,0.0,1.0; s="
                        + GALLERY_SCALE + "," + GALLERY_SCALE + "," + GALLERY_SCALE
                        + "]");
                placed++;
            }
            return new int[]{placed, nochannel, cells.size()};
        });
        return counts == null ? new int[]{0, 0, -1} : counts;
    }

    /**
     * Replay one truth-leg PARTICLE gallery page manifest: every cell counts
     * as {@code nochannel} — Paper cannot spawn mod particles (the mod's
     * particle textures/logic exist only in the mod's client, which this
     * vanilla-client pack channel structurally cannot express). The wall is
     * still swept (the shot shows the honestly empty wall) and every cell is
     * counted, so the pixel join reports the full cell list — the particle
     * channel backlog is VISIBLE in the verdict, not a missing screenshot.
     *
     * <p>Returns {@code [placed=0, nochannel=N, cells=N]}; the RCON response
     * marker is {@code gallerypage-particle <ns> p<page> -> placed=0
     * nochannel=N cells=M} (cells=-1 prints as {@code cells=missing}).
     */
    /**
     * Replay one truth-leg SOUND gallery page manifest (2026-11-05, the F2V
     * SOUND channel — DIAGNOSTIC-first, first measurement). The truth leg's
     * capture is a packet-level ordered event-id stream; the replay sends
     * one REAL {@code ClientboundSoundPacket} per manifest cell to the rig
     * viewer and records the POST-rewrite id the vanilla 26.3 client
     * actually receives (one id per line, send order — the same artifact
     * shape the truth capture writes).
     *
     * <p>THE REWRITE: Paper's SOUND_EVENT registry holds no modded ids (a
     * modded {@code Holder} cannot even be constructed on this side), so the
     * replay resolves every cell through {@code c-imagine/f2v/
     * visual-sounds.tsv} (the pack-side mapping,
     * gallery-sounds-mapping.py): the mapped target is validated against the
     * LIVE registry and an absent target (drift) falls back to the
     * documented {@code minecraft:block.wood.place}, counted and logged as
     * {@code unmapped-fallback} — the stream records what actually played,
     * never a silence. A missing mapping file keeps the old honestly-empty
     * log (the channel is ABSENT, not empty).
     *
     * <p>Returns {@code [placed=N, nochannel=K, cells=M]}; the RCON marker
     * is {@code gallerypage-sound <ns> p<page> -> placed=N nochannel=K cells=M}.
     */
    private int[] galleryPageSound(String ns, int page) {
        Path mf = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes",
                "gallery-sound-" + ns + "-p" + page + ".tsv");
        if (!Files.isRegularFile(mf)) {
            log().warning(LOG_PREFIX + "f2v gallery-sound: manifest missing: " + mf);
            return new int[]{0, 0, -1};
        }
        // cell rows in file order: {x, y, z, soundId} (the truth plays them
        // in this order; the stream join is an ORDERED compare)
        java.util.List<String[]> cells = new java.util.ArrayList<>();
        try {
            for (String line : dev.cim.f2v.GalleryPack.readSceneLines(mf)) {
                String[] p = line.split("\t");
                // MEASURED (run 42085254497 ours boot log): the HEADER row is
                // "cell\tx\ty\tz\tsound\tnote" — it starts with "cell" too,
                // so a bare p[0] check admitted it and the send loop died on
                // Integer.parseInt("x") per page (empty capture logs, the
                // whole channel silent on ours). A data row carries a
                // NUMERIC second field; the header carries the literal "x".
                if (p.length >= 5 && p[0].equals("cell")
                        && p[1].matches("-?\\d+")) {
                    cells.add(new String[]{p[1], p[2], p[3], p[4]});
                }
                // header / skip rows
            }
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v gallery-sound: manifest read failed "
                    + mf + ": " + ioe);
            return new int[]{0, 0, -1};
        }
        Map<String, String> mapping = readVisualMapping("visual-sounds.tsv");
        if (mapping == null) {
            // NO MAPPING FILE = no channel (a stale seed): the empty log is
            // the honest measurement of the channel's absence, never a
            // missing file (indistinguishable from a crashed walk otherwise)
            writeEmptyCapture("gallery-sound-" + ns + "-p" + page + ".log");
            log().warning(LOG_PREFIX + "f2v gallery-sound: " + cells.size()
                    + " cell(s) nochannel — no visual-sounds.tsv (no F2V sound"
                    + " rewrite on this seed; the capture stream stays empty)");
            return new int[]{0, cells.size(), cells.size()};
        }
        final String nsf = ns;
        final int pagef = page;
        Integer sent = callSync(() -> {
            Player viewer = Bukkit.getPlayerExact("cimviewer");
            if (viewer == null) {
                log().warning(LOG_PREFIX + "f2v gallery-sound: no cimviewer online — "
                        + cells.size() + " cell(s) nochannel (the stream needs the rig)");
                return Integer.valueOf(-1);
            }
            try {
                Object handle = viewer.getClass().getMethod("getHandle").invoke(viewer);
                Object listener = NetWatch.connectionField(handle.getClass(), "connection").get(handle);
                java.util.List<String> stream = new java.util.ArrayList<>();
                java.util.List<String> subs = new java.util.ArrayList<>();
                int fallbacks = 0;
                int misses = 0;
                for (String[] cell : cells) {
                    String target = mapping.get(cell[3]);
                    if (target == null) {
                        subs.add(cell[3] + "\t" + DEFAULT_SOUND_TARGET + "\tunmapped");
                        target = DEFAULT_SOUND_TARGET;
                        fallbacks++;
                    }
                    Object holder = soundHolder(target);
                    if (holder == null && !target.equals(DEFAULT_SOUND_TARGET)) {
                        subs.add(cell[3] + "\t" + DEFAULT_SOUND_TARGET + "\tdrift:" + target);
                        fallbacks++;
                        target = DEFAULT_SOUND_TARGET;
                        holder = soundHolder(target);
                    }
                    if (holder == null) {
                        misses++;
                        continue;
                    }
                    Object id = makeIdentifier(identifierClass(), target);
                    Object packet = clientboundSoundPacket(holder,
                            Double.parseDouble(cell[0]) + 0.5,
                            Double.parseDouble(cell[1]) + 0.5,
                            Double.parseDouble(cell[2]) + 0.5);
                    if (packet == null) {
                        misses++;
                        continue;
                    }
                    sendToConnection(listener, packet);
                    stream.add(target);
                }
                writeCapture("gallery-sound-" + nsf + "-p" + pagef + ".log", stream);
                writeSubstitutions("gallery-sound-" + nsf + "-p" + pagef + ".subs.tsv", subs);
                log().warning(LOG_PREFIX + "f2v gallery-sound: page " + pagef
                        + " sent=" + stream.size() + " unmapped-fallback=" + fallbacks
                        + " substituted=" + subs.size() + " miss=" + misses
                        + " (the post-rewrite stream the vanilla client received;"
                        + " the per-source substitutions ride the .subs.tsv ledger)");
                return Integer.valueOf(stream.size());
            } catch (Throwable t) {
                log().warning(LOG_PREFIX + "f2v gallery-sound: replay failed: " + t);
                return Integer.valueOf(-2);
            }
        });
        if (sent == null || sent.intValue() < 0) {
            // viewer offline / reflection failure: no stream, honest nochannel
            writeEmptyCapture("gallery-sound-" + nsf + "-p" + pagef + ".log");
            return new int[]{0, cells.size(), cells.size()};
        }
        int placed = sent.intValue();
        return new int[]{placed, cells.size() - placed, cells.size()};
    }

    /** The documented last-resort stand-in of the SOUND channel. */
    private static final String DEFAULT_SOUND_TARGET = "minecraft:block.wood.place";

    /** The documented last-resort stand-in of the PARTICLE channel. */
    private static final String DEFAULT_PARTICLE_TARGET = "minecraft:poof";

    /**
     * Read one F2V visual mapping ({@code visual-sounds.tsv} /
     * {@code visual-particles.tsv}): {@code modded_id <TAB> target <TAB>
     * heuristic}. Returns null when the file is absent (the channel is
     * absent — callers keep their no-channel contract).
     */
    private static Map<String, String> readVisualMapping(String fileName) {
        Path f = Path.of(System.getProperty("user.dir"), "c-imagine", "f2v", fileName);
        if (!Files.isRegularFile(f)) {
            return null;
        }
        Map<String, String> out = new java.util.HashMap<>();
        try {
            for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                String[] p = line.split("\t");
                if (p.length >= 2 && !p[0].isEmpty() && !p[1].isEmpty()) {
                    out.putIfAbsent(p[0], p[1]);
                }
            }
        } catch (IOException ioe) {
            return null;
        }
        return out;
    }

    /** The f2v mapping class (26.3 renamed ResourceLocation -> Identifier). */
    private static Class<?> identifierClass() throws ClassNotFoundException {
        try {
            return Class.forName("net.minecraft.resources.Identifier");
        } catch (ClassNotFoundException older) {
            return Class.forName("net.minecraft.resources.ResourceLocation");
        }
    }

    /**
     * Resolve a vanilla sound id to its registry {@code Holder} on the live
     * Paper registry (javap-verified 26.3 surface: BuiltInRegistries.
     * SOUND_EVENT, ResourceKey.create(Registries.SOUND_EVENT, id),
     * HolderGetter.get(key) -> Optional<Holder.Reference>). Null when the
     * id is not registered.
     */
    private static Object soundHolder(String target) {
        try {
            Class<?> registries = Class.forName("net.minecraft.core.registries.BuiltInRegistries");
            Object registry = NetWatch.connectionField(registries, "SOUND_EVENT").get(null);
            Class<?> regKeys = Class.forName("net.minecraft.core.registries.Registries");
            Object regKey = NetWatch.connectionField(regKeys, "SOUND_EVENT").get(null);
            Class<?> rk = Class.forName("net.minecraft.resources.ResourceKey");
            Object key = rk.getMethod("create", regKey.getClass(),
                    identifierClass()).invoke(null, regKey,
                    makeIdentifier(identifierClass(), target));
            for (Method m : registry.getClass().getMethods()) {
                if (m.getName().equals("get") && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].isInstance(key)) {
                    Object v = m.invoke(registry, key);
                    if (v instanceof java.util.Optional<?> opt) {
                        return opt.orElse(null);
                    }
                    return v;
                }
            }
        } catch (Throwable t) {
            // fall through: unregistered / surface drift
        }
        return null;
    }

    /** Build the 26.3 {@code ClientboundSoundPacket} (MASTER, v1 p1, seed 0). */
    private static Object clientboundSoundPacket(Object holder,
                                                 double x, double y, double z) {
        try {
            Class<?> source = Class.forName("net.minecraft.sounds.SoundSource");
            Object master = source.getField("MASTER").get(null);
            Class<?> pkt = Class.forName(
                    "net.minecraft.network.protocol.game.ClientboundSoundPacket");
            for (java.lang.reflect.Constructor<?> c : pkt.getConstructors()) {
                Class<?>[] pt = c.getParameterTypes();
                if (pt.length == 8 && pt[0].isInstance(holder) && pt[1].isInstance(master)
                        && pt[2] == double.class && pt[5] == float.class && pt[7] == long.class) {
                    return c.newInstance(holder, master, x, y, z, 1.0f, 1.0f, 0L);
                }
            }
        } catch (Throwable t) {
            // fall through
        }
        return null;
    }

    /** Reflective one-arg send on the player's Connection (the NetWatch path). */
    private static void sendToConnection(Object listener, Object packet) throws Exception {
        for (Method m : listener.getClass().getMethods()) {
            if (m.getName().equals("send") && m.getParameterCount() == 1
                    && m.getParameterTypes()[0].isInstance(packet)) {
                m.invoke(listener, packet);
                return;
            }
        }
        throw new IllegalStateException("no Connection.send(Object) surface");
    }

    /** One resolved particle send: the id that will PLAY + its SIMPLE options. */
    private record ResolvedParticle(String id, Object options) {
    }

    /**
     * Resolve a vanilla particle id to SIMPLE options on the live registry:
     * the registry ParticleType when it is a ParticleOptions (a
     * SimpleParticleType is), else the documented {@code minecraft:poof}
     * default; null when even the default is unavailable. The returned id
     * is always what the client will actually receive (the stream records
     * it, never the failed candidate).
     */
    private static ResolvedParticle resolveParticle(String target) {
        try {
            Class<?> registries = Class.forName("net.minecraft.core.registries.BuiltInRegistries");
            Object registry = NetWatch.connectionField(registries, "PARTICLE_TYPE").get(null);
            Class<?> rl = identifierClass();
            Object id = makeIdentifier(rl, target);
            Object value = null;
            for (Method m : registry.getClass().getMethods()) {
                if (m.getName().equals("getValue") && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].isInstance(id)) {
                    value = m.invoke(registry, id);
                    break;
                }
            }
            Class<?> options = Class.forName("net.minecraft.core.particles.ParticleOptions");
            if (options.isInstance(value)) {
                return new ResolvedParticle(target, value);
            }
        } catch (Throwable t) {
            // fall through: unregistered / surface drift
        }
        Object poof = particleTypeField(DEFAULT_PARTICLE_TARGET);
        return poof == null ? null : new ResolvedParticle(DEFAULT_PARTICLE_TARGET, poof);
    }

    /** A ParticleTypes.* constant by 26.3 field name (SCREAMING path). */
    private static Object particleTypeField(String target) {
        try {
            String path = target.contains(":")
                    ? target.substring(target.indexOf(':') + 1) : target;
            Class<?> types = Class.forName("net.minecraft.core.particles.ParticleTypes");
            return types.getField(path.toUpperCase(Locale.ROOT)).get(null);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Build the 26.3 {@code ClientboundLevelParticlesPacket} (the 11-arg ctor). */
    private static Object clientboundLevelParticlesPacket(Object options,
                                                          double x, double y, double z) {
        try {
            Class<?> pkt = Class.forName(
                    "net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket");
            for (java.lang.reflect.Constructor<?> c : pkt.getConstructors()) {
                Class<?>[] pt = c.getParameterTypes();
                if (pt.length == 11 && pt[0].isInstance(options)
                        && pt[1] == boolean.class && pt[3] == double.class
                        && pt[6] == float.class && pt[10] == int.class) {
                    // overrideLimiter=false, alwaysShow=true (the broadcast
                    // shape of the truth leg's ServerLevel.sendParticles),
                    // deltas 0/0/0 speed 0 count 1 — one STATIC particle
                    return c.newInstance(options, false, true, x, y, z,
                            0.0f, 0.0f, 0.0f, 0.0f, 1);
                }
            }
        } catch (Throwable t) {
            // fall through
        }
        return null;
    }

    /** Write an EMPTY capture log (the no-channel contract artifact). */
    private void writeEmptyCapture(String name) {
        writeCapture(name, java.util.List.of());
    }

    /** Write one capture log: one id per line, arrival order. */
    private void writeCapture(String name, java.util.List<String> stream) {
        Path cap = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes", name);
        try {
            Files.createDirectories(cap.getParent());
            Files.writeString(cap,
                    stream.isEmpty() ? "" : String.join("\n", stream) + "\n",
                    StandardCharsets.UTF_8);
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v capture log write failed "
                    + cap + ": " + ioe);
        }
    }

    /**
     * THE SUBSTITUTION LEDGER (the content-fidelity audit, 2026-11-10): one
     * row per SUBSTITUTED source id — {@code source<TAB>resolved<TAB>reason}
     * ({@code unmapped} = no mapping row; {@code drift:<target>} = the mapped
     * target was absent from the live registry and degraded to the documented
     * default). Written for EVERY replay page even when empty: the
     * header-only file is the receipt that the page substituted nothing, so
     * "zero unexplained fallbacks" becomes a measured claim instead of an
     * absent one. The capture log's stream format stays untouched (the join
     * reads it positionally).
     */
    private void writeSubstitutions(String name, java.util.List<String> subs) {
        Path cap = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes", name);
        try {
            Files.createDirectories(cap.getParent());
            StringBuilder sb = new StringBuilder("source\tresolved\treason\n");
            for (String row : subs) {
                sb.append(row).append('\n');
            }
            Files.writeString(cap, sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v substitution ledger write failed "
                    + cap + ": " + ioe);
        }
    }

    /**
     * Replay one truth-leg GUI (MENU) gallery page manifest (2026-11-04,
     * DIAGNOSTIC-first). Paper cannot instantiate a mod MenuType (the
     * menu classes live in the mod jar; no menu translation exists in the
     * layer/plugin), so every row counts as nochannel. The viewer's open
     * inventory is closed for determinism (the truth leg opens the menu
     * AFTER its manifest write; this leg closes whatever was open) — the
     * shot shows the honestly closed screen.
     *
     * <p>Returns {@code [placed=0, nochannel=N, cells=N]}; the RCON marker
     * is {@code gallerypage-gui <ns> p<page> -> placed=0 nochannel=N cells=M}.
     */
    private int[] galleryPageGui(String ns, int page) {
        Path mf = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes",
                "gallery-gui-" + ns + "-p" + page + ".tsv");
        if (!Files.isRegularFile(mf)) {
            log().warning(LOG_PREFIX + "f2v gallery-gui: manifest missing: " + mf);
            return new int[]{0, 0, -1};
        }
        int cells = 0;
        String menuClass = null;
        String opener = "";
        String sneakOpener = null;
        String menuId = null;
        String replay = null;
        try {
            for (String line : dev.cim.f2v.GalleryPack.readSceneLines(mf)) {
                if (line.startsWith("cell\t")) {
                    cells++;
                    String[] row = line.split("\t", -1);
                    if (row.length > 6) {
                        menuClass = row[6];
                    }
                    if (row.length > 4) {
                        menuId = row[4];
                    }
                    if (row.length > 5) {
                        opener = row[5].replace("opened-by:", "").replace("sneak+", "");
                        sneakOpener = row[5].replace("opened-by:", "").startsWith("sneak+")
                                ? row[5].replace("opened-by:", "") : null;
                    }
                }
                if (line.startsWith("replay\t")) {
                    // The walk's opener said plainly (a tuned item placed, then clicked): the
                    // layer replays it with the mod's own code where the walk's own is specialized.
                    String[] row = line.split("\t", -1);
                    if (row.length > 5) {
                        replay = row[5];
                    }
                }
                // header / skip rows (open-failed notes pass through — the
                // join reads them from the manifest, not from here)
            }
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v gallery-gui: manifest read failed "
                    + mf + ": " + ioe);
            return new int[]{0, 0, -1};
        }
        final int cellsf = cells;
        final String hudClass = menuClass;
        final String hudId = menuId;
        // The truth leg holds the item that opened the menu, and its slot shows it.
        final String heldId = opener.startsWith("item:") ? opener.substring("item:".length()) : null;
        // The live opener keeps the walk's sneak (Create's linked controller opens on a
        // sneaking use only); the held item's id is the same either way.
        final String harnessOpener = replay != null ? replay : sneakOpener != null ? sneakOpener : opener;
        callSync(() -> {
            org.bukkit.entity.Player viewer =
                    org.bukkit.Bukkit.getPlayerExact("cimviewer");
            if (viewer != null) {
                // Skip/failed rows must not retain the previous custom screen.
                dev.cim.hud.HudBootstrap.closeForHarness(viewer);
                viewer.closeInventory();
                if (hudId != null) {
                    dev.cim.hud.HudBootstrap.openForHarness(viewer, hudId, hudClass, heldId, harnessOpener);
                }
            }
            World w = world(worldName());
            for (int bx = -6; bx <= 6; bx++) {
                for (int by = -60; by <= -53; by++) {
                    for (int bz = 8; bz <= 10; bz++) {
                        try {
                            w.getBlockAt(bx, by, bz).setType(Material.AIR, false);
                        } catch (Exception clearFail) {
                            // unloaded corner: forceload covers the region
                        }
                    }
                }
            }
            return cellsf;
        });
        log().warning(LOG_PREFIX + "f2v gallery-gui: " + cellsf
                + " menu(s) nochannel — Paper cannot instantiate a mod MenuType");
        return new int[]{0, cells, cells};
    }

    /**
     * Replay one truth-leg BIOME-TINT gallery page manifest (2026-11-04,
     * DIAGNOSTIC-first). The tint sample rig (grass_block + oak_leaves, the
     * same cells the truth rig uses) IS placeable on Paper — placed as real
     * blocks so the shot compares the SAME surfaces. The biome itself is
     * not: a modded biome id is not in the Paper registry (the layer that
     * registers it does not run in the gallery ours leg), so every row
     * counts as nochannel and the shot shows the honestly untinted rig.
     *
     * <p>Returns {@code [placed, nochannel, cells]}; the RCON marker is
     * {@code gallerypage-biome <ns> p<page> -> placed=N nochannel=K cells=M}.
     */
    private int[] galleryPageBiome(String ns, int page) {
        Path mf = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes",
                "gallery-biome-" + ns + "-p" + page + ".tsv");
        if (!Files.isRegularFile(mf)) {
            log().warning(LOG_PREFIX + "f2v gallery-biome: manifest missing: " + mf);
            return new int[]{0, 0, -1};
        }
        final java.util.List<String[]> rows = new java.util.ArrayList<>();
        try {
            for (String line : dev.cim.f2v.GalleryPack.readSceneLines(mf)) {
                if (line.startsWith("cell\t") || line.startsWith("skip\t")) {
                    rows.add(line.split("\t", -1));
                }
            }
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v gallery-biome: manifest read failed "
                    + mf + ": " + ioe);
            return new int[]{0, 0, -1};
        }
        int[] counts = callSync(() -> {
            int placed = 0, nochannel = 0;
            World w = world(worldName());
            // 14-du: stale light blocks never leak into the biome shots
            clearPlacedLights(w);
            for (int bx = -6; bx <= 6; bx++) {
                for (int by = -60; by <= -53; by++) {
                    for (int bz = 8; bz <= 10; bz++) {
                        try {
                            w.getBlockAt(bx, by, bz).setType(Material.AIR, false);
                        } catch (Exception clearFail) {
                            // unloaded corner: forceload covers the region
                        }
                    }
                }
            }
            // the SAME tint-sample rig the truth page places (real vanilla
            // blocks — placeable on both stacks; the TINT is the channel)
            try {
                w.getBlockAt(-5, -60, 9).setType(Material.GRASS_BLOCK, false);
                w.getBlockAt(-4, -60, 9).setType(Material.OAK_LEAVES, false);
            } catch (Exception rigFail) {
                // unloaded corner: forceload covers the region
            }
            for (String[] row : rows) {
                // cell|x|y|z|biome|note
                if (row.length < 5 || row[0].equals("skip")) {
                    continue;
                }
                // no biome translation: a modded id cannot be applied by
                // Paper (the vanilla surface fails by construction here —
                // the honest nochannel the join names)
                nochannel++;
            }
            return new int[]{placed, nochannel};
        });
        int cells = rows.size();
        log().warning(LOG_PREFIX + "f2v gallery-biome: " + (counts == null ? cells : counts[1])
                + " biome(s) nochannel — Paper has no modded-biome surface "
                + "(the sample rig is placed; the tint is not)");
        return new int[]{0, counts == null ? cells : counts[1], cells};
    }

    /**
     * The HELD leg of the ITEM gallery (2026-11-04, DIAGNOSTIC-first):
     * stage the page's FIRST item row into the viewer's hotbar slot 0 as
     * the pack's CMD carrier (the same resolution the item replay uses),
     * so the first-person shot (taken after the "1" hotbar key on BOTH
     * legs) proves the item channel in the hand. The item id comes from the
     * SAME manifest row the truth leg stages over RCON
     * ({@code item replace entity cimviewer hotbar.0 with <item>}) — the
     * two legs read the identical contract.
     *
     * <p>Returns {@code [itemId, cmd]} where cmd is the pack CMD number or
     * {@code nochannel}; the RCON marker is
     * {@code gallerypage-held <ns> p<page> -> held=<item> cmd=<n|nochannel>}.
     */
    private String[] galleryPageHeld(String ns, int page) {
        Path mf = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes",
                "gallery-item-" + ns + "-p" + page + ".tsv");
        if (!Files.isRegularFile(mf)) {
            log().warning(LOG_PREFIX + "f2v gallery-held: manifest missing: " + mf);
            return new String[]{"missing", "nochannel"};
        }
        String itemId = null;
        try {
            itemId = dev.cim.f2v.GalleryPack.firstSceneItem(mf);
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v gallery-held: manifest read failed "
                    + mf + ": " + ioe);
            return new String[]{"missing", "nochannel"};
        }
        if (itemId == null) {
            return new String[]{"none", "nochannel"};
        }
        Float cmd = null;
        if (f2v != null) {
            for (dev.cim.f2v.F2vPack.VisualItem r : f2v.items()) {
                if (r.moddedId().equals(itemId)) {
                    cmd = r.cmd();
                    break;
                }
            }
        }
        if (cmd == null) {
            log().warning(LOG_PREFIX + "f2v gallery-held: no pack CMD for " + itemId
                    + " — the hand stays empty (nochannel)");
            return new String[]{itemId, "nochannel"};
        }
        final float fcmd = cmd;
        final String fid = itemId;
        String placed = callSync(() -> {
            org.bukkit.entity.Player viewer =
                    org.bukkit.Bukkit.getPlayerExact("cimviewer");
            if (viewer == null) {
                return "no-viewer";
            }
            ItemStack stack = new ItemStack(Material.matchMaterial("paper"));
            final boolean heldBarItem = itemBars().contains(fid);
            stack.editMeta(meta -> {
                CustomModelDataComponent c = meta.getCustomModelDataComponent();
                c.setFloats(List.of(fcmd));
                meta.setCustomModelDataComponent(c);
                if (heldBarItem && meta instanceof org.bukkit.inventory.meta.Damageable d) {
                    // 14-e325 the held lane's mirror of the inv fill's bar route:
                    // the same width-0 background sprite the truth's hand view renders.
                    d.setMaxDamage(ITEM_BAR_DAMAGE);
                    d.setDamage(ITEM_BAR_DAMAGE);
                }
            });
            viewer.getInventory().setItem(0, stack);
            return fid;
        });
        return new String[]{placed == null ? "no-viewer" : placed, String.valueOf(cmd)};
    }

    /**
     * The INVENTORY gallery's ours-side fill (round 2, 2026-11-04,
     * DIAGNOSTIC-first): resolve EVERY manifest row's item through the pack
     * item channel (the SAME resolution the item replay uses) and set the
     * viewer's real inventory slots (0..8 hotbar, 9..35 main) to paper+CMD
     * carriers. The truth leg fills the SAME slots over RCON with the REAL
     * modded items (read from the SAME manifest) — the open-inventory shot
     * then compares the GUI ITEMS channel: real modded item models vs the
     * pack's CMD carriers, both in the vanilla inventory grid. Items with
     * no pack row count as nochannel (the slot stays empty, the join names
     * it). The E/ESC key presses and the shot live in the CI walk.
     *
     * <p>Returns {@code [placed, nochannel, cells, cleared]}; the RCON marker
     * is {@code gallerypage-inv <ns> p<page> -> placed=N nochannel=K cells=M
     * cleared=C} — cleared counts the manifest's air rows (the 14-e275
     * turn-over law) plus the nochannel slots, every one set to empty
     */
    private int[] galleryPageInv(String ns, int page) {
        Path mf = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes",
                "gallery-inv-" + ns + "-p" + page + ".tsv");
        if (!Files.isRegularFile(mf)) {
            log().warning(LOG_PREFIX + "f2v gallery-inv: manifest missing: " + mf);
            return new int[]{0, 0, -1};
        }
        final java.util.List<String[]> slots = new java.util.ArrayList<>();
        try {
            for (String line : dev.cim.f2v.GalleryPack.readSceneLines(mf)) {
                if (line.startsWith("slot\t")) {
                    continue;   // header
                }
                if (!line.isBlank()) {
                    slots.add(line.split("\t", -1));
                }
            }
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v gallery-inv: manifest read failed "
                    + mf + ": " + ioe);
            return new int[]{0, 0, -1};
        }
        // item id -> pack CMD carrier (the resolved visual-items rows carry
        // BOTH the hand-written manifest and the CI-generated gallery rows)
        final java.util.Map<String, Float> cmdByItem = new java.util.HashMap<>();
        if (f2v != null) {
            for (dev.cim.f2v.F2vPack.VisualItem r : f2v.items()) {
                cmdByItem.putIfAbsent(r.moddedId(), r.cmd());
            }
        }
        // 14-eb THE SLOT-FORMAT DETECTOR: the manifests crossed eras — the
        // pre-relabel writer emitted the RAW Bukkit indices (inventory.9..35)
        // and the relabeled writer names the vanilla main slots
        // (inventory.0..26, the #302 law). The raw rows >= 27 overflowed the
        // Bukkit range check and 9 slots dropped silently (the run
        // 43468177851 receipt: placed=27 nochannel=0 cells=36 — exactly the
        // 9 overflow rows). Detect the format from the rows themselves and
        // map both: the vanilla names map N -> Bukkit N+9, the raw rows
        // pass through unchanged.
        final boolean rawBukkit = slots.stream().anyMatch(r -> {
            if (r.length < 1 || !r[0].startsWith("inventory.")) {
                return false;
            }
            try {
                return Integer.parseInt(r[0].substring("inventory.".length())) > 26;
            } catch (NumberFormatException nfe) {
                return false;
            }
        });
        int[] counts = callSync(() -> {
            int placed = 0, nochannel = 0, cleared = 0;
            org.bukkit.entity.Player viewer =
                    org.bukkit.Bukkit.getPlayerExact("cimviewer");
            if (viewer == null) {
                log().warning(LOG_PREFIX + "f2v gallery-inv: no cimviewer online — fill skipped");
                return new int[]{0, slots.size(), slots.size(), 0};
            }
            for (String[] row : slots) {
                // slot|item  (slot = hotbar.0..8 | inventory.9..35)
                if (row.length < 2) {
                    continue;
                }
                String slotName = row[0];
                String itemId = row[1];
                int bukkitSlot;
                if (slotName.startsWith("hotbar.")) {
                    bukkitSlot = Integer.parseInt(slotName.substring("hotbar.".length()));
                } else if (slotName.startsWith("inventory.")) {
                    // THE VANILLA SLOT SEMANTICS (measured #302): the
                    // manifest's inventory.N names the vanilla MAIN slot N
                    // (0..26) — the truth's rcon `item replace` passes it
                    // raw — and Bukkit numbers the same slot N+9 (0..8
                    // hotbar, 9..35 main). The 14-eb detector accepts the
                    // pre-relabel raw-Bukkit rows (9..35) unchanged.
                    int n = Integer.parseInt(slotName.substring("inventory.".length()));
                    bukkitSlot = rawBukkit ? n : n + 9;
                } else {
                    continue;
                }
                if (bukkitSlot < 0 || bukkitSlot > 35) {
                    continue;
                }
                Float cmd = cmdByItem.get(itemId);
                // 14-e275 THE TURN-OVER LAW: an air row names an empty slot
                // explicitly (the manifest carries ALL 36 slots every page —
                // the walk's stale-inventory receipt, ae2-p10 ≡ bop-p10 at
                // 32/36 slots) — clear it, never leave the previous page's
                // carrier sitting there. Same for nochannel: a slot whose
                // item cannot resolve shows NOTHING (what ours can honestly
                // render), not the stale wrong item.
                if (itemId.equals("minecraft:air") || cmd == null) {
                    viewer.getInventory().setItem(bukkitSlot, null);
                    cleared++;
                    if (cmd == null) {
                        nochannel++;
                        log().warning(LOG_PREFIX + "f2v gallery-inv: no pack CMD for "
                                + itemId + " — slot " + slotName + " cleared (nochannel)");
                    }
                    continue;
                }
                ItemStack stack = new ItemStack(Material.matchMaterial("paper"));
                final float fcmd = cmd;
                final boolean barItem = itemBars().contains(itemId);
                stack.editMeta(meta -> {
                    CustomModelDataComponent c = meta.getCustomModelDataComponent();
                    c.setFloats(List.of(fcmd));
                    meta.setCustomModelDataComponent(c);
                    if (barItem && meta instanceof org.bukkit.inventory.meta.Damageable d) {
                        // 14-e325 THE ITEM BAR ROUTE: the truth renders the vanilla
                        // durability-bar BACKGROUND sprite (width 0, no fill) for the
                        // uncharged energy items — damage == max_damage rides the same
                        // law (isBarVisible: damage > 0; width round(13 - damage*13/max)
                        // = 0), the same sprite from the same vanilla atlas, pixel-exact,
                        // no pack bytes. The bar table = the measured rows
                        // (visual-bars-items.tsv); an absent file = no bars.
                        d.setMaxDamage(ITEM_BAR_DAMAGE);
                        d.setDamage(ITEM_BAR_DAMAGE);
                    }
                });
                viewer.getInventory().setItem(bukkitSlot, stack);
                placed++;
            }
            viewer.updateInventory();
            return new int[]{placed, nochannel, slots.size(), cleared};
        });
        return counts == null ? new int[]{0, 0, -1, 0} : counts;
    }

    /**
     * Replay one truth-leg PARTICLE gallery page manifest (2026-11-05, the
     * F2V PARTICLE channel — DIAGNOSTIC-first, first measurement). The truth
     * leg spawned one static particle per cell; the replay sends one REAL
     * {@code ClientboundLevelParticlesPacket} per manifest cell to the rig
     * viewer and records the POST-rewrite particle id the vanilla 26.3
     * client receives (one id per line, send order —
     * {@code gallery-particle-<ns>-p<page>.log}, the stream-diff artifact
     * shape; the pixel shots stay what they are, the stream is the new
     * channel proof).
     *
     * <p>THE OPTIONS CONTRACT (documented, gallery-particles-mapping.py): a
     * modded particle's serialized options bytes are NOT portable, so the
     * mapped vanilla type is sent as its SIMPLE default options (the
     * registry ParticleType when it is a SimpleParticleType) carrying the
     * original count/speed/offsets — data-carrying options DEGRADE to the
     * simple lookalike. An exact-name candidate absent from the live Paper
     * registry falls back to the documented {@code minecraft:poof}. A
     * missing mapping file keeps the old honestly-empty log (the channel is
     * ABSENT, not empty).
     *
     * <p>Returns {@code [placed=N, nochannel=K, cells=M]}; the RCON marker
     * is {@code gallerypage-particle <ns> p<page> -> placed=N nochannel=K cells=M}.
     */
    private int[] galleryPageParticle(String ns, int page) {
        Path mf = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes",
                "gallery-particle-" + ns + "-p" + page + ".tsv");
        if (!Files.isRegularFile(mf)) {
            log().warning(LOG_PREFIX + "f2v gallery-particle: manifest missing: " + mf);
            return new int[]{0, 0, -1};
        }
        // cell rows in file order: {x, y, z, particleId} (the truth spawned
        // them in this order; the stream join is an ORDERED compare)
        java.util.List<String[]> cells = new java.util.ArrayList<>();
        try {
            for (String line : dev.cim.f2v.GalleryPack.readSceneLines(mf)) {
                String[] p = line.split("\t");
                // MEASURED (run 42085254497 ours boot log): the HEADER row is
                // "cell\tx\ty\tz\tsound\tnote" — it starts with "cell" too,
                // so a bare p[0] check admitted it and the send loop died on
                // Integer.parseInt("x") per page (empty capture logs, the
                // whole channel silent on ours). A data row carries a
                // NUMERIC second field; the header carries the literal "x".
                if (p.length >= 5 && p[0].equals("cell")
                        && p[1].matches("-?\\d+")) {
                    cells.add(new String[]{p[1], p[2], p[3], p[4]});
                }
                // header / skip rows
            }
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v gallery-particle: manifest read failed "
                    + mf + ": " + ioe);
            return new int[]{0, 0, -1};
        }
        Map<String, String> mapping = readVisualMapping("visual-particles.tsv");
        if (mapping == null) {
            // NO MAPPING FILE = no channel (a stale seed): the empty log is
            // the honest measurement of the channel's absence
            writeEmptyCapture("gallery-particle-" + ns + "-p" + page + ".log");
            log().warning(LOG_PREFIX + "f2v gallery-particle: " + cells.size()
                    + " cell(s) nochannel — no visual-particles.tsv (no F2V"
                    + " particle channel on this seed; the capture stream stays empty)");
            return new int[]{0, cells.size(), cells.size()};
        }
        final String nsf = ns;
        final int pagef = page;
        Integer sent = callSync(() -> {
            World w = world(worldName());
            for (int bx = -6; bx <= 6; bx++) {
                for (int by = -60; by <= -53; by++) {
                    for (int bz = 8; bz <= 10; bz++) {
                        try {
                            w.getBlockAt(bx, by, bz).setType(Material.AIR, false);
                        } catch (Exception clearFail) {
                            // unloaded corner: forceload covers the region
                        }
                    }
                }
            }
            // 14-du: the sweep cleared any light blocks in the band — the tracker follows
            placedLightBlocks.clear();
            Player viewer = Bukkit.getPlayerExact("cimviewer");
            if (viewer == null) {
                log().warning(LOG_PREFIX + "f2v gallery-particle: no cimviewer online — "
                        + cells.size() + " cell(s) nochannel (the stream needs the rig)");
                return Integer.valueOf(-1);
            }
            try {
                Object handle = viewer.getClass().getMethod("getHandle").invoke(viewer);
                Object listener = NetWatch.connectionField(handle.getClass(), "connection").get(handle);
                java.util.List<String> stream = new java.util.ArrayList<>();
                java.util.List<String> subs = new java.util.ArrayList<>();
                int fallbacks = 0;
                int misses = 0;
                for (String[] cell : cells) {
                    String target = mapping.get(cell[3]);
                    if (target == null) {
                        subs.add(cell[3] + "\t" + DEFAULT_PARTICLE_TARGET + "\tunmapped");
                        target = DEFAULT_PARTICLE_TARGET;
                        fallbacks++;
                    }
                    ResolvedParticle resolved = resolveParticle(target);
                    if (resolved == null) {
                        misses++;
                        continue;
                    }
                    if (!resolved.id().equals(target)) {
                        subs.add(cell[3] + "\t" + resolved.id() + "\tdrift:" + target);
                        fallbacks++;
                    }
                    Object packet = clientboundLevelParticlesPacket(resolved.options(),
                            Double.parseDouble(cell[0]) + 0.5,
                            Double.parseDouble(cell[1]) + 0.5,
                            Double.parseDouble(cell[2]) + 0.5);
                    if (packet == null) {
                        misses++;
                        continue;
                    }
                    sendToConnection(listener, packet);
                    stream.add(resolved.id());
                }
                writeCapture("gallery-particle-" + nsf + "-p" + pagef + ".log", stream);
                writeSubstitutions("gallery-particle-" + nsf + "-p" + pagef + ".subs.tsv", subs);
                log().warning(LOG_PREFIX + "f2v gallery-particle: page " + pagef
                        + " sent=" + stream.size() + " unmapped-fallback=" + fallbacks
                        + " substituted=" + subs.size() + " miss=" + misses
                        + " (the post-rewrite stream the vanilla client received;"
                        + " the per-source substitutions ride the .subs.tsv ledger)");
                return Integer.valueOf(stream.size());
            } catch (Throwable t) {
                log().warning(LOG_PREFIX + "f2v gallery-particle: replay failed: " + t);
                return Integer.valueOf(-2);
            }
        });
        if (sent == null || sent.intValue() < 0) {
            // viewer offline / reflection failure: no stream, honest nochannel
            writeEmptyCapture("gallery-particle-" + nsf + "-p" + pagef + ".log");
            return new int[]{0, cells.size(), cells.size()};
        }
        int placed = sent.intValue();
        return new int[]{placed, cells.size() - placed, cells.size()};
    }

    /**
     * Replay one truth-leg FLUID gallery page manifest:
     * {@code c-imagine/scenes/gallery-fluid-<ns>-p<page>.tsv} rows
     * {@code cell|x|y|z|fluid|dyn|channel|extra}. THE MULTI-SURFACE LADDER's
     * ours side (round 2, 2026-11-04 + 14-cd 2026-11-07):
     * <ul>
     *   <li>THE GLASS CASE (14-cd) builds for EVERY non-skip cell row first —
     *       the truth leg shells every cell before the fluid goes in, the
     *       replay must frame identically (the #231 forensics: the shell
     *       skipped with the nochannel branch left the ours page bare sky);</li>
     *   <li>{@code block} — vanilla-namespace rows are placed as REAL liquid
     *       states (Bukkit BlockData) inside their glass cases — the vanilla
     *       client renders them through the same liquid surface the truth
     *       client uses; modded rows replay the settled native liquid capture
     *       with its registered material, geometry and vertex RGBA. A default
     *       falling state that settled to vanilla air replays that exact state;</li>
     *   <li>{@code mod-tank} — the per-cell native capture includes the settled
     *       tank block and its actual block-entity-rendered contents;</li>
     *   <li>{@code texture-model} — the fluid id resolves through the pack's
     *       fluid-texture manifest (visual-gallery-fluids.tsv) to a
     *       paper+CMD item_display rig; the truth side has NO native surface
     *       for these cells (the join compares truth-empty vs ours-model
     *       honestly, dyn class);</li>
     *   <li>everything else (buckets on cells whose rig the pack lacks,
     *       states Paper cannot express, bare nochannel) is {@code nochannel}:
     *       the cell keeps its glass case and the pixel join names it (honest
     *       backlog, never a silent skip). Skip rows pass through untouched
     *       (both legs recorded them identically).</li>
     * </ul>
     *
     * <p>Returns {@code [placed, nochannel, caseonly, cells]}; the RCON
     * response marker is {@code gallerypage-fluid <ns> p<page> -> placed=N
     * nochannel=K caseonly=J cells=M} (cells=-1 prints as {@code cells=missing}).
     */
    private int[] galleryPageFluid(String ns, int page) {
        Path mf = Path.of(System.getProperty("user.dir"), "c-imagine", "scenes",
                "gallery-fluid-" + ns + "-p" + page + ".tsv");
        if (!Files.isRegularFile(mf)) {
            log().warning(LOG_PREFIX + "f2v gallery-fluid: manifest missing: " + mf);
            return new int[]{0, 0, 0, -1};
        }
        final java.util.List<String[]> rows = new java.util.ArrayList<>();
        try {
            for (String line : dev.cim.f2v.GalleryPack.readSceneLines(mf)) {
                if (line.startsWith("cell\t") || line.startsWith("skip\t")) {
                    rows.add(line.split("\t", -1));
                }
            }
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v gallery-fluid: manifest read failed "
                    + mf + ": " + ioe);
            return new int[]{0, 0, 0, -1};
        }
        final java.util.Map<String, dev.cim.f2v.GalleryPack.Resolved> capturedTanks;
        try {
            capturedTanks = dev.cim.f2v.GalleryPack.capturedSceneRows(mf,
                    f2v == null ? List.of() : f2v.gallery());
        } catch (IOException ioe) {
            log().warning(LOG_PREFIX + "f2v gallery-fluid: native mesh context read failed " + mf + ": " + ioe);
            return new int[]{0, 0, 0, -1};
        }
        final int pagef = page;
        int[] counts = callSync(() -> {
            int placed = 0, nochannel = 0, caseonly = 0;
            World w = world(worldName());
            // SAME wall sweep the truth scene runs (12-ac symmetry law) —
            // covers the pitch-2 fluid grid and its glass cases entirely
            for (int bx = -6; bx <= 6; bx++) {
                for (int by = -60; by <= -53; by++) {
                    for (int bz = 8; bz <= 10; bz++) {
                        try {
                            w.getBlockAt(bx, by, bz).setType(Material.AIR, false);
                        } catch (Exception clearFail) {
                            // unloaded corner: forceload covers the region
                        }
                    }
                }
            }
            // 14-du: the sweep cleared any light blocks in the band — the tracker follows,
            // then this page's truth-measured light field lands (the glow fluids light
            // their cases: the liquid_null spill measured block 3-5 at the cells)
            placedLightBlocks.clear();
            String fluidMfName = mf.getFileName().toString();
            placeLightsFromTruth(w, mf.resolveSibling(
                    (fluidMfName.endsWith(".tsv")
                            ? fluidMfName.substring(0, fluidMfName.length() - 4) : fluidMfName)
                            + ".light"));
            for (String[] row : rows) {
                // cell|x|y|z|fluid|dyn|channel|extra   (skip|...|fluid|dyn|reason)
                if (row.length < 5 || row[0].equals("skip")) {
                    continue;
                }
                String channel = row.length > 6 ? row[6] : "";
                String extra = row.length > 7 ? row[7] : "";
                int x, y, z;
                try {
                    x = Integer.parseInt(row[1]);
                    y = Integer.parseInt(row[2]);
                    z = Integer.parseInt(row[3]);
                } catch (NumberFormatException bad) {
                    continue;
                }
                // THE GLASS CASE FIRST (14-cd): the truth leg builds the
                // sealed shell for EVERY channel=block/mod-tank row BEFORE
                // the fluid goes in — the ours replay must frame its cells
                // identically (the #231 forensics: the nochannel branch
                // skipped the shell too and the whole ours fluid page shot
                // read as bare sky, ae 370K-1.8M on rows whose truth content
                // was just the case + the neighbour spill). Skip rows keep
                // their recorded skip (both legs named it).
                try {
                    org.bukkit.block.data.BlockData glass = Material.GLASS.createBlockData();
                    int[][] faces = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0},
                            {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
                    for (int[] f : faces) {
                        int bx = x + f[0], by = y + f[1], bz = z + f[2];
                        if (by < -60) {
                            continue; // the floor stays
                        }
                        w.getBlockAt(bx, by, bz).setBlockData(glass, false);
                    }
                } catch (Exception caseFail) {
                    log().warning(LOG_PREFIX + "f2v gallery-fluid: glass case failed at "
                            + row[1] + "," + row[2] + "," + row[3] + ": " + caseFail);
                }
                // THE MULTI-SURFACE LADDER's ours side (round 2 + 14-cd):
                // block rows replay as real vanilla liquid states (unchanged);
                // Modded block rows replay their exact native liquid mesh;
                // a missing capture remains nochannel. The settled state may
                // genuinely be vanilla air, which replays as air. Mod-tank rows
                // replay the native captured tank and its filled contents;
                // texture-model rows
                // keep the flat fluid-texture rig. Everything else is
                // nochannel (the honest backlog).
                Float rigCmd = null;
                String tankState = null;
                boolean caseOnly = false;
                if (channel.equals("block")) {
                    if (extra.startsWith("minecraft:")) {
                        tankState = extra;
                    } else {
                        // Replay the actual settled native liquid mesh, including
                        // height, flow UVs, tint/alpha and translucent material.
                        var liquid = capturedTanks.get(row[1] + "," + row[2] + "," + row[3]);
                        if (liquid == null) {
                            nochannel++;
                            log().warning(LOG_PREFIX + "f2v gallery-fluid: no native liquid capture for "
                                    + row[4] + " at " + row[1] + "," + row[2] + "," + row[3]);
                            continue;
                        }
                        rigCmd = liquid.cmd();
                    }
                } else if (channel.equals("mod-tank")) {
                    // The captured model includes the real settled tank AND its BER contents.
                    // A missing capture remains a named failure; no empty/static/cube substitute.
                    dev.cim.f2v.GalleryPack.Resolved tank = capturedTanks.get(
                            row[1] + "," + row[2] + "," + row[3]);
                    if (tank == null) {
                        nochannel++;
                        log().warning(LOG_PREFIX + "f2v gallery-fluid: no native tank capture for " + row[4]
                                + " at " + row[1] + "," + row[2] + "," + row[3]);
                        continue;
                    }
                    rigCmd = tank.cmd();
                } else if (channel.equals("texture-model")) {
                    // extra = the fluid id
                    rigCmd = f2v != null ? f2v.fluids().get(extra) : null;
                    if (rigCmd == null) {
                        nochannel++;
                        log().warning(LOG_PREFIX + "f2v gallery-fluid: no pack fluid-texture row for "
                                + extra + " — cell " + row[1] + "," + row[2] + ","
                                + row[3] + " left empty (nochannel)");
                        continue;
                    }
                } else {
                    nochannel++;
                    log().warning(LOG_PREFIX + "f2v gallery-fluid: " + row[4]
                            + " channel=" + channel + " — cell " + row[1] + ","
                            + row[2] + "," + row[3] + " left empty (nochannel)");
                    continue;
                }
                try {
                    if (rigCmd != null) {
                        // the item_display rig grammar the item walk proved
                        // (paper + CMD carrier, fixed billboard, pinned
                        // brightness) — the 14-cd cube and the flat
                        // texture-model rigs share it
                        ItemStack stack = new ItemStack(Material.matchMaterial("paper"));
                        final float fcmd = rigCmd;
                        stack.editMeta(meta -> {
                            CustomModelDataComponent c = meta.getCustomModelDataComponent();
                            c.setFloats(List.of(fcmd));
                            meta.setCustomModelDataComponent(c);
                        });
                        org.bukkit.Location at = new org.bukkit.Location(w,
                                x + 0.5, y + 0.5, z + 0.5);
                        w.spawn(at, org.bukkit.entity.ItemDisplay.class, e -> {
                            e.setItemStack(stack);
                            e.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
                            if (channel.equals("mod-tank") || channel.equals("block")) {
                                e.setTransformation(new org.bukkit.util.Transformation(
                                        new org.joml.Vector3f(GALLERY_TX, GALLERY_TY,
                                                GALLERY_TZ + GALLERY_DZ),
                                        new org.joml.Quaternionf().rotationY((float) Math.PI),
                                        new org.joml.Vector3f(GALLERY_SCALE, GALLERY_SCALE, GALLERY_SCALE),
                                        new org.joml.Quaternionf()));
                            } else {
                                // the texture-model rig: the SAME 14-e91j
                                // depth repair (the same capture pipeline)
                                e.setTransformation(new org.bukkit.util.Transformation(
                                        new org.joml.Vector3f(GALLERY_TX, GALLERY_TY,
                                                GALLERY_TZ + GALLERY_DZ),
                                        new org.joml.Quaternionf(),
                                        new org.joml.Vector3f(GALLERY_SCALE, GALLERY_SCALE, GALLERY_SCALE),
                                        new org.joml.Quaternionf()));
                            }
                            e.setBrightness(new org.bukkit.entity.Display.Brightness(
                                    (channel.equals("mod-tank") || channel.equals("block")) ? 0 : 15, 15));
                        });
                        log().info(LOG_PREFIX + "f2v gallery-fluid: page " + pagef
                                + " cell " + row[1] + "," + row[2] + "," + row[3]
                                + " fluid=" + row[4] + " rig cmd=" + rigCmd
                                + " at=" + at.getX() + "," + at.getY() + "," + at.getZ()
                                + " tr=[" + GALLERY_TX + "," + GALLERY_TY + ","
                                + (GALLERY_TZ + GALLERY_DZ) + "; q="
                                + (channel.equals("mod-tank") || channel.equals("block")
                                        ? "0.0,0.7071,0.0,0.7071" : "0.0,0.0,0.0,1.0")
                                + "; s=" + GALLERY_SCALE + "," + GALLERY_SCALE + ","
                                + GALLERY_SCALE + "]");
                        placed++;
                    } else if (caseOnly) {
                        // the case IS the surface (the truth's decaying
                        // falling rows render case-only too) — counted, named
                        caseonly++;
                        log().info(LOG_PREFIX + "f2v gallery-fluid: page " + pagef
                                + " cell " + row[1] + "," + row[2] + "," + row[3]
                                + " fluid=" + row[4] + " case-only");
                    } else if (tankState != null) {
                        w.getBlockAt(x, y, z).setBlockData(Bukkit.createBlockData(tankState), false);
                        log().info(LOG_PREFIX + "f2v gallery-fluid: page " + pagef
                                + " cell " + row[1] + "," + row[2] + "," + row[3]
                                + " fluid=" + row[4] + " state=" + tankState);
                        placed++;
                    }
                } catch (IllegalArgumentException parseFail) {
                    nochannel++;
                    log().warning(LOG_PREFIX + "f2v gallery-fluid: state " + extra
                            + " not expressible on Paper — cell " + row[1] + ","
                            + row[2] + "," + row[3] + " left empty (nochannel: "
                            + parseFail.getMessage() + ")");
                }
            }
            return new int[]{placed, nochannel, caseonly, rows.size()};
        });
        return counts == null ? new int[]{0, 0, 0, -1} : counts;
    }

    /** Despawn every ItemDisplay AND every tagged gallery entity in every
     *  world (page swaps; the tag is shared with the truth leg). Returns the
     *  removed count. */
    private int galleryClear() {
        Integer removed = callSync(() -> {
            int n = 0;
            for (World w : Bukkit.getWorlds()) {
                for (org.bukkit.entity.ItemDisplay d : w.getEntitiesByClass(
                        org.bukkit.entity.ItemDisplay.class)) {
                    d.remove();
                    n++;
                }
                for (org.bukkit.entity.Entity e : w.getEntities()) {
                    if (e.getScoreboardTags().contains("cimgallery")) {
                        e.remove();
                        n++;
                    }
                }
            }
            // The truth's clearWall() sets every block of the wall region to air before each
            // page; this leg only despawned entities, so real blocks survived the page swap.
            // Measured (run 44559443368): the biome tint rig (grass_block + oak_leaves at
            // -5/-4,-60,9, persisted in the restored seed world) stood behind every block page
            // and 320 of 1723 red block cells were its greenery at wall columns 1-2.
            // The region is the truth's pitch-2 box (a superset of the pitch-1 one).
            World wall = world(worldName());
            for (int x = -6; x <= 16; x++) {
                for (int y = -60; y <= -47; y++) {
                    for (int z = 8; z <= 10; z++) {
                        org.bukkit.block.Block b = wall.getBlockAt(x, y, z);
                        if (!b.getType().isAir()) {
                            b.setType(Material.AIR, false);
                        }
                    }
                }
            }
            return n;
        });
        return removed == null ? 0 : removed;
    }

    // ---- helpers -------------------------------------------------------------

    private World world(String name) {
        World w = Bukkit.getWorld(name);
        if (w == null) {
            throw new IllegalStateException("world not found: " + name);
        }
        return w;
    }

    /** Run a Bukkit operation on the main thread; block the caller until done. */
    private <T> T callSync(java.util.function.Supplier<T> op) {
        if (Bukkit.isPrimaryThread()) {
            return op.get();
        }
        try {
            return Bukkit.getScheduler().callSyncMethod(this, op::get).get();
        } catch (java.util.concurrent.CompletionException e) {
            Throwable c = e.getCause() == null ? e : e.getCause();
            throw new IllegalStateException("bridge main-thread hop failed: " + c, c);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("bridge main-thread hop interrupted", e);
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable c = e.getCause() == null ? e : e.getCause();
            throw new IllegalStateException("bridge main-thread hop failed: " + c, c);
        }
    }

    // ---- command surface ------------------------------------------------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        // docs/bugs.md #18 THE WORLDGEN CENSUS: the full decoration report (the plan, the
        // coverage, the named gaps) — the campaign's own instrument.
        if (args.length == 1 && args[0].equalsIgnoreCase("worldgen-census")) {
            sender.sendMessage(dev.cim.worldgen.ModWorldgen.censusReport());
            log().info(LOG_PREFIX + "worldgen-census asked: "
                    + dev.cim.worldgen.ModWorldgen.censusReport().replace("\n", " | "));
            return true;
        }
        // Offer the actual served snapshot after login so the stand can
        // observe the client's real download AND reload protocol result.
        if (args.length == 2 && args[0].equalsIgnoreCase("pack")) {
            if (!sender.isOp()) {
                sender.sendMessage(LOG_PREFIX + "pack: operator required");
                return true;
            }
            var player = getServer().getPlayerExact(args[1]);
            if (player == null || visualPack == null) {
                sender.sendMessage(LOG_PREFIX + "pack: player or served pack unavailable");
                return true;
            }
            offerVisualPack(player, true);
            sender.sendMessage(LOG_PREFIX + "pack: offered " + visualPack.sha1() + " to " + player.getName());
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("hudpress")) {
            String done = callSync(() -> dev.cim.hud.HudBootstrap.pressForHarness(
                    org.bukkit.Bukkit.getPlayerExact("cimviewer"), args[1]));
            sender.sendMessage(LOG_PREFIX + "hudpress " + done);
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("hudlist")) {
            try {
                Path list = Path.of(System.getProperty("user.dir"), "c-imagine", "hud-screens.txt");
                Files.write(list, dev.cim.hud.HudBootstrap.listForHarness(), StandardCharsets.UTF_8);
                sender.sendMessage(LOG_PREFIX + "hudlist " + list);
            } catch (IOException e) {
                sender.sendMessage(LOG_PREFIX + "hudlist failed: " + e);
            }
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("hudopen")) {
            boolean opened = callSync(() -> dev.cim.hud.HudBootstrap.openNamedForHarness(
                    org.bukkit.Bukkit.getPlayerExact("cimviewer"), args[1]));
            sender.sendMessage(LOG_PREFIX + "hudopen " + opened);
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("hudaim")) {
            String aimed = callSync(() -> dev.cim.hud.HudBootstrap.aimForHarness(
                    org.bukkit.Bukkit.getPlayerExact("cimviewer"), args[1]));
            sender.sendMessage(LOG_PREFIX + "hudaim " + aimed);
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("guiclose")) {
            callSync(() -> {
                dev.cim.hud.HudBootstrap.closeForHarness(org.bukkit.Bukkit.getPlayerExact("cimviewer"));
                return 0;
            });
            return true;
        }
        // /cim postfx <player> <id[,id...]|clear> — the M5 harness surface
        // for the post-effect channel (parity matrix "atmosphere"): request
        // pack-contributed chains for a viewer, or clear them all.
        if (args.length >= 3 && args[0].equalsIgnoreCase("postfx")) {
            String player = args[1];
            java.util.List<String> ids;
            if (args[2].equalsIgnoreCase("clear")) {
                ids = java.util.List.of();
            } else {
                ids = java.util.Arrays.asList(args[2].split(","));
            }
            String result = sendPostEffects(player, ids);
            sender.sendMessage(LOG_PREFIX + "postfx " + player + " <- " + args[2]
                    + " -> " + result);
            return true;
        }
        // /cim inspect block|inv|entities — the server's own view (CIM-INSPECT lines) for the parity harness.
        if (args.length >= 2 && args[0].equalsIgnoreCase("inspect")) {
            if (!sender.isOp()) {
                sender.sendMessage(LOG_PREFIX + "inspect: operator required");
                return true;
            }
            inspect(sender, args);
            return true;
        }
        // /cim give <player> <moddedItemId> [count] — operator hand-out of a
        // modded item (manifest carrier first, then the allocated set).
        if (args.length >= 1 && args[0].equalsIgnoreCase("give")) {
            if (!sender.isOp()) {
                sender.sendMessage(LOG_PREFIX + "give: operator required");
                return true;
            }
            if (args.length < 3 || args.length > 4) {
                sender.sendMessage(LOG_PREFIX + "give: usage /cim give <player> <moddedItemId> [count]");
                return true;
            }
            giveModdedItem(sender, args[1], args[2], args.length == 4 ? args[3] : "1");
            return true;
        }
        // /cim placeblock <player> [moddedId] — the parity matrix "blocks"
        // pixel-leg surface: the note_block stand-in placed in the viewer's
        // front (block-channel-26-3.md).
        if (args.length >= 2 && args[0].equalsIgnoreCase("placeblock")) {
            String modded = args.length >= 3 ? args[2] : "cimtest:test_block";
            placeVisualBlock(args[1], modded);
            return true;
        }
        // /cim display <player> [moddedItemId] — the entity pixel-leg surface:
        // the item_display rig spawned in the viewer's view.
        if (args.length >= 2 && args[0].equalsIgnoreCase("display")) {
            String modded = args.length >= 3 ? args[2] : "cimtest:test_block";
            spawnDisplayFor(args[1], modded);
            return true;
        }
        // /cim brightdisplay <block> <sky> <x> <y> <z> — the 14-e30(c)
        // BUKKIT-PATH LIGHT PROBE: the same white quad the diagnostic shard's
        // NBT-spawned displays render, spawned through the PLUGIN's own
        // world().spawn + Display#setBrightness — crop E's luma vs the NBT
        // B's settles whether Paper 26.3's Bukkit Brightness write reaches
        // the same synched data the client consumes.
        if (args.length >= 6 && args[0].equalsIgnoreCase("brightdisplay")) {
            try {
                int bLight = Integer.parseInt(args[1]);
                int sLight = Integer.parseInt(args[2]);
                double dx = Double.parseDouble(args[3]);
                double dy = Double.parseDouble(args[4]);
                double dz = Double.parseDouble(args[5]);
                Material mat = args.length >= 7 ? Material.matchMaterial(args[6]) : Material.WHITE_CONCRETE;
                if (mat == null) mat = Material.WHITE_CONCRETE;
                ItemStack stack = new ItemStack(mat);
                org.bukkit.entity.ItemDisplay d = world(worldName()).spawn(
                        new org.bukkit.Location(world(worldName()), dx, dy, dz),
                        org.bukkit.entity.ItemDisplay.class, e -> {
                            e.setItemStack(stack);
                            e.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
                            e.setBrightness(new org.bukkit.entity.Display.Brightness(bLight, sLight));
                        });
                org.bukkit.entity.Display.Brightness rb = d.getBrightness();
                sender.sendMessage(LOG_PREFIX + "brightdisplay " + bLight + "/" + sLight
                        + " @" + dx + "," + dy + "," + dz + " mat=" + mat
                        + " readback=" + rb.getBlockLight() + "/" + rb.getSkyLight());
            } catch (Throwable t) {
                sender.sendMessage(LOG_PREFIX + "brightdisplay failed: " + t);
            }
            return true;
        }
        // /cim gallerypage <ns> <page> — the M5.5 GALLERY ours-leg surface:
        // replay a truth-leg page manifest (c-imagine/scenes/) as ItemDisplay
        // rigs — one per cell, carrying the state's pack CMD (GalleryPack).
        // The NOTE BLOCK channel is rejected here by owner directive.
        if (args.length >= 3 && args[0].equalsIgnoreCase("gallerypage")) {
            try {
                int page = Integer.parseInt(args[2]);
                int placed = galleryPage(args[1], page,
                        "gallery-" + args[1] + "-p" + page + ".tsv");
                sender.sendMessage(LOG_PREFIX + "gallerypage " + args[1]
                        + " p" + page + " -> placed=" + placed);
            } catch (NumberFormatException nfe) {
                sender.sendMessage(LOG_PREFIX + "gallerypage: bad page number: " + args[2]);
            }
            return true;
        }
        // /cim galleryisopage <ns> <page> — the 14-e32 ISOLATION ours-leg
        // surface: the same replay over the PITCH-2 manifest
        // (gallery-blockiso-<ns>-p<page>.tsv) — the displays spawn at the
        // manifest's own pitch-2 x/y/z (one block of air moat around every
        // state), so the ours leg's crop edges see the same air the truth
        // leg's do. The .light/.ctx siblings resolve off the manifest name
        // exactly like the pitch-1 lane.
        if (args.length >= 3 && args[0].equalsIgnoreCase("galleryisopage")) {
            try {
                int page = Integer.parseInt(args[2]);
                int placed = galleryPage(args[1], page,
                        "gallery-blockiso-" + args[1] + "-p" + page + ".tsv");
                sender.sendMessage(LOG_PREFIX + "galleryisopage " + args[1]
                        + " p" + page + " -> placed=" + placed);
            } catch (NumberFormatException nfe) {
                sender.sendMessage(LOG_PREFIX + "galleryisopage: bad page number: " + args[2]);
            }
            return true;
        }
        // /cim galleryvariant painting <ns> <page> — the 14-e38 VARIANT
        // ours-leg replay surface (the first of the 12 variant kinds): the
        // truth walk's manifest (gallery-variant-painting-<ns>-p<page>.tsv)
        // replayed as REAL paintings through the Bukkit Art registry.
        // /cim galleryvariantblockentity <ns> <page> — the 14-e40 BE-kind
        // replay: the variant-blockentity manifest through the PACK composites
        // (the same galleryPage machinery — the modded BE types exist on the
        // ours leg only as their captured composites; the pack carries them).
        if (args.length >= 3 && args[0].equalsIgnoreCase("galleryvariantblockentity")) {
            try {
                int page = Integer.parseInt(args[2]);
                int placed = galleryPage(args[1], page,
                        "gallery-variant-blockentity-" + args[1] + "-p" + page + ".tsv");
                sender.sendMessage(LOG_PREFIX + "galleryvariantblockentity " + args[1]
                        + " p" + page + " -> placed=" + placed);
            } catch (NumberFormatException nfe) {
                sender.sendMessage(LOG_PREFIX + "galleryvariantblockentity: bad page number: " + args[2]);
            }
            return true;
        }
        if (args.length >= 4 && args[0].equalsIgnoreCase("galleryvariant")) {
            String vkind = args[1].toLowerCase(java.util.Locale.ROOT);
            try {
                int page = Integer.parseInt(args[3]);
                int placed = switch (vkind) {
                    case "painting" -> galleryVariantPainting(args[2], page);
                    case "wolf", "cat", "frog", "villager" -> galleryVariantMob(vkind, args[2], page);
                    case "effect", "trimmaterial", "trimpattern", "enchant" -> galleryVariantEntity(vkind, args[2], page);
                    case "banner", "pot", "jukebox" -> galleryVariantBlock(vkind, args[2], page);
                    default -> Integer.MIN_VALUE;
                };
                if (placed == Integer.MIN_VALUE) {
                    sender.sendMessage(LOG_PREFIX + "galleryvariant: unknown kind " + vkind
                            + " (known: painting, wolf, cat, frog, villager, effect, trimmaterial, trimpattern, enchant, banner, pot, jukebox)");
                    return true;
                }
                sender.sendMessage(LOG_PREFIX + "galleryvariant " + vkind + " " + args[2]
                        + " p" + page + " -> placed=" + placed);
            } catch (NumberFormatException nfe) {
                sender.sendMessage(LOG_PREFIX + "galleryvariant: bad page number: " + args[3]);
            }
            return true;
        }
        // /cim gallerypage-entity <ns> <page> [dyn|large] — the M5.5 ENTITY
        // GALLERY ours-leg surface (owner directive 2026-10-31: mobs 100%
        // identical): replay a truth-leg entity manifest as REAL frozen
        // entities — the same spawn contract the truth leg uses, no pack
        // channel involved. Series tail: default = the gateable Mob wall;
        // `large` = oversized/animated Mobs (the dragon, ghast, wither —
        // universal bbox rule); `dyn` = non-Mobs. The non-default series
        // are diagnostics, never the gate.
        if (args.length >= 3 && args[0].equalsIgnoreCase("gallerypage-entity")) {
            try {
                int page = Integer.parseInt(args[2]);
                String series = args.length >= 4
                        && (args[3].equalsIgnoreCase("dyn") || args[3].equalsIgnoreCase("large"))
                        ? args[3].toLowerCase(java.util.Locale.ROOT) : "mobs";
                int[] counts = galleryPageEntity(args[1], page, series);
                sender.sendMessage(LOG_PREFIX + "gallerypage-entity " + args[1]
                        + " p" + page + (series.equals("mobs") ? "" : " " + series)
                        + " -> placed=" + counts[0]
                        + " nochannel=" + counts[1]
                        + " cells=" + (counts[2] < 0 ? "missing" : counts[2]));
            } catch (NumberFormatException nfe) {
                sender.sendMessage(LOG_PREFIX + "gallerypage-entity: bad page number: " + args[2]);
            }
            return true;
        }
        // /cim gallerypage-item <ns> <page> — the M5.5 ITEM gallery ours-leg
        // surface (owner directive 2026-10-31: ALL content under the verdict):
        // replay a truth-leg item manifest as ItemDisplays carrying the pack's
        // CMD carrier (the same item-model channel the M5.2 hotbar datum
        // proved — visual-items.tsv rows are generated for every gallery item
        // by the CI pack step). Items with no pack row count as nochannel
        // (empty cell, named by the pixel join) — never a silent skip.
        if (args.length >= 3 && args[0].equalsIgnoreCase("gallerypage-item")) {
            try {
                int page = Integer.parseInt(args[2]);
                int[] counts = galleryPageItem(args[1], page);
                sender.sendMessage(LOG_PREFIX + "gallerypage-item " + args[1]
                        + " p" + page + " -> placed=" + counts[0]
                        + " nochannel=" + counts[1]
                        + " cells=" + (counts[2] < 0 ? "missing" : counts[2]));
            } catch (NumberFormatException nfe) {
                sender.sendMessage(LOG_PREFIX + "gallerypage-item: bad page number: " + args[2]);
            }
            return true;
        }
        // /cim gallerypage-particle <ns> <page> — the M5.5 PARTICLE gallery
        // ours-leg surface: the truth manifests are the cell contract; Paper
        // has NO mod-particle channel, so every cell counts as nochannel and
        // the shot shows the honestly empty wall — the pixel join names every
        // cell (the backlog is visible, never hidden behind a missing shot).
        if (args.length >= 3 && args[0].equalsIgnoreCase("gallerypage-particle")) {
            try {
                int page = Integer.parseInt(args[2]);
                int[] counts = galleryPageParticle(args[1], page);
                sender.sendMessage(LOG_PREFIX + "gallerypage-particle " + args[1]
                        + " p" + page + " -> placed=" + counts[0]
                        + " nochannel=" + counts[1]
                        + " cells=" + (counts[2] < 0 ? "missing" : counts[2]));
            } catch (NumberFormatException nfe) {
                sender.sendMessage(LOG_PREFIX + "gallerypage-particle: bad page number: " + args[2]);
            }
            return true;
        }
        // /cim gallerypage-fluid <ns> <page> — the M5.5 FLUID gallery
        // ours-leg surface: replay a truth-leg fluid manifest;
        // vanilla-namespace block rows become REAL sealed liquid states,
        // everything else is nochannel (honest backlog the join names).
        if (args.length >= 3 && args[0].equalsIgnoreCase("gallerypage-fluid")) {
            try {
                int page = Integer.parseInt(args[2]);
                int[] counts = galleryPageFluid(args[1], page);
                sender.sendMessage(LOG_PREFIX + "gallerypage-fluid " + args[1]
                        + " p" + page + " -> placed=" + counts[0]
                        + " nochannel=" + counts[1]
                        + " cells=" + (counts[2] < 0 ? "missing" : counts[2]));
            } catch (NumberFormatException nfe) {
                sender.sendMessage(LOG_PREFIX + "gallerypage-fluid: bad page number: " + args[2]);
            }
            return true;
        }
        // /cim galleryclear — despawn every ItemDisplay + tagged gallery
        // entity (page swaps).
        // /cim gallerypage-sound <ns> <page> — the SOUND gallery ours-leg
        // surface (2026-11-04, DIAGNOSTIC-first): replay the truth-leg
        // sound manifest. Paper has NO mod-sound channel (no F2V sound
        // rewrite exists in this plugin — verified before wiring), so every
        // cell counts as nochannel and the page writes its own replay log
        // (the same artifact shape the truth leg's packet capture emits —
        // the file sound-diff.py joins). The empty stream is the honest
        // measurement of the channel's absence, never a silence.
        if (args.length >= 3 && args[0].equalsIgnoreCase("gallerypage-sound")) {
            try {
                int page = Integer.parseInt(args[2]);
                int[] counts = galleryPageSound(args[1], page);
                sender.sendMessage(LOG_PREFIX + "gallerypage-sound " + args[1]
                        + " p" + page + " -> placed=" + counts[0]
                        + " nochannel=" + counts[1]
                        + " cells=" + (counts[2] < 0 ? "missing" : counts[2]));
            } catch (NumberFormatException nfe) {
                sender.sendMessage(LOG_PREFIX + "gallerypage-sound: bad page number: " + args[2]);
            }
            return true;
        }
        // /cim gallerypage-gui <ns> <page> — the GUI (MENU) gallery
        // ours-leg surface (2026-11-04, DIAGNOSTIC-first): replay the
        // truth-leg gui manifest. Paper cannot instantiate a mod MenuType
        // (no menu translation in the layer/plugin), so every row counts as
        // nochannel — the shot shows the honestly closed screen.
        if (args.length >= 3 && args[0].equalsIgnoreCase("gallerypage-gui")) {
            try {
                int page = Integer.parseInt(args[2]);
                int[] counts = galleryPageGui(args[1], page);
                sender.sendMessage(LOG_PREFIX + "gallerypage-gui " + args[1]
                        + " p" + page + " -> placed=" + counts[0]
                        + " nochannel=" + counts[1]
                        + " cells=" + (counts[2] < 0 ? "missing" : counts[2]));
            } catch (NumberFormatException nfe) {
                sender.sendMessage(LOG_PREFIX + "gallerypage-gui: bad page number: " + args[2]);
            }
            return true;
        }
        // /cim gallerypage-biome <ns> <page> — the BIOME-TINT gallery
        // ours-leg surface (2026-11-04, DIAGNOSTIC-first): replay the
        // truth-leg biome manifest. Paper cannot set a modded biome
        // (the ids are not in the Paper registry without the layer), so
        // every row counts as nochannel — the shot shows the honestly
        // untinted sample rig.
        if (args.length >= 3 && args[0].equalsIgnoreCase("gallerypage-biome")) {
            try {
                int page = Integer.parseInt(args[2]);
                int[] counts = galleryPageBiome(args[1], page);
                sender.sendMessage(LOG_PREFIX + "gallerypage-biome " + args[1]
                        + " p" + page + " -> placed=" + counts[0]
                        + " nochannel=" + counts[1]
                        + " cells=" + (counts[2] < 0 ? "missing" : counts[2]));
            } catch (NumberFormatException nfe) {
                sender.sendMessage(LOG_PREFIX + "gallerypage-biome: bad page number: " + args[2]);
            }
            return true;
        }
        // /cim gallerypage-held <ns> <page> — the HELD (first-person) leg of
        // the ITEM gallery (2026-11-04, DIAGNOSTIC-first): take the page's
        // FIRST item row (the same manifest row the truth leg stages into
        // the viewer's hotbar over RCON), resolve its pack CMD carrier, and
        // put it into the viewer's hotbar slot 0 — the shot (after the
        // "1" hotbar key) proves the item channel in first person.
        if (args.length >= 3 && args[0].equalsIgnoreCase("gallerypage-held")) {
            try {
                int page = Integer.parseInt(args[2]);
                String[] res = galleryPageHeld(args[1], page);
                sender.sendMessage(LOG_PREFIX + "gallerypage-held " + args[1]
                        + " p" + page + " -> held=" + res[0] + " cmd=" + res[1]);
            } catch (NumberFormatException nfe) {
                sender.sendMessage(LOG_PREFIX + "gallerypage-held: bad page number: " + args[2]);
            }
            return true;
        }
        // /cim gallerypage-inv <ns> <page> — the INVENTORY gallery
        // ours-leg surface (round 2, DIAGNOSTIC-first): fill the viewer's
        // real inventory slots from the truth manifest (the same rows the
        // truth leg stages with real items over RCON), each item as the
        // pack's CMD carrier; the E/ESC key presses + the shot live in the
        // CI walk on BOTH legs.
        if (args.length >= 3 && args[0].equalsIgnoreCase("gallerypage-inv")) {
            try {
                int page = Integer.parseInt(args[2]);
                int[] counts = galleryPageInv(args[1], page);
                sender.sendMessage(LOG_PREFIX + "gallerypage-inv " + args[1]
                        + " p" + page + " -> placed=" + counts[0]
                        + " nochannel=" + counts[1]
                        + " cells=" + (counts[2] < 0 ? "missing" : counts[2])
                        + " cleared=" + counts[3]);
            } catch (NumberFormatException nfe) {
                sender.sendMessage(LOG_PREFIX + "gallerypage-inv: bad page number: " + args[2]);
            }
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("galleryclear")) {
            int removed = galleryClear();
            sender.sendMessage(LOG_PREFIX + "galleryclear -> removed=" + removed);
            return true;
        }
        // 15-e13 THE LIVE-PIN LAW: /cim gallerypin live — one LiveLight.sample pass
        // over every cimgal-tagged ItemDisplay. The gallery displays pin from the
        // day-measured light field at spawn (the pixel-faithful static route) and
        // the torch leg CHANGES the world light after the pins landed: the measured
        // torch diag rode the luma_scale 1.6 clamp on 30/61 rows because the torch's
        // block light never reached the displays' pins (the truth's real blocks
        // re-light; ours kept the day pins). The re-pin rides the SAME sampling law
        // the gameplay carriers ride (LiveLight.sample, the six face-adjacent cells'
        // mean) and preserves the AO pin scale from the cimao=NN side-channel (the
        // 14-e155b placement law). The fullbright companions stay untagged (their
        // (15,15) pin IS the law). Answers on the RCON response (the 14-e352
        // response-channel law): "gallerypin live: scanned=N changed=M".
        if (args.length == 2 && args[0].equalsIgnoreCase("gallerypin")
                && args[1].equalsIgnoreCase("live")) {
            int[] rcpt = callSync(() -> {
                int scanned = 0, changed = 0;
                for (World w : Bukkit.getWorlds()) {
                    for (org.bukkit.entity.ItemDisplay d : w.getEntitiesByClass(
                            org.bukkit.entity.ItemDisplay.class)) {
                        if (!d.getScoreboardTags().contains("cimgal")) {
                            continue;
                        }
                        scanned++;
                        try {
                            int[] lit = dev.cim.hud.LiveLight.sample(d.getLocation().getBlock());
                            float aoF = 1.0f; // the 14-e155b AO pin scale (the cimao=NN side-channel)
                            String cn = d.getCustomName();
                            if (cn != null && cn.startsWith("cimao=")) {
                                try {
                                    aoF = Integer.parseInt(cn.substring(6).trim()) / 100.0f;
                                } catch (NumberFormatException bad) {
                                    // the side-channel's own spelling — the untagged default rides
                                }
                            }
                            int nb = Math.round(lit[0] * aoF);
                            int ns = Math.round(lit[1] * aoF);
                            org.bukkit.entity.Display.Brightness cur = d.getBrightness();
                            if (cur == null || cur.getBlockLight() != nb || cur.getSkyLight() != ns) {
                                d.setBrightness(new org.bukkit.entity.Display.Brightness(nb, ns));
                                changed++;
                            }
                        } catch (Throwable t) {
                            log().warning(LOG_PREFIX + "gallerypin live: display "
                                    + d.getUniqueId() + " repin failed: " + t);
                        }
                    }
                }
                return new int[]{scanned, changed};
            });
            sender.sendMessage(LOG_PREFIX + "gallerypin live: scanned=" + rcpt[0]
                    + " changed=" + rcpt[1]);
            return true;
        }
        // 14-e7 the OURS leg's light poke — the mirror of the truth leg's
        // `cimscene lightpoke` (CimSceneMod.lightPoke). A starved client never
        // integrated the wall sections' light packets, and its dark frame is
        // as stable as a lit one — the settle loop's two-identical law cannot
        // tell (run 43498973328 measured 1008 such reds across 47 pages). The
        // poke re-sends the full-chunk light packets for the 3x3 chunk
        // neighborhood (the vanilla constructor path, null masks) to every
        // viewer: idempotent when already lit, integrating when starved —
        // exactly the re-verify contract the walk expects. Report-only: the
        // poke never mutates the world.
        if (args.length == 3 && args[0].equalsIgnoreCase("lightpoke")) {
            // 14-e8.1 the poke must ANSWER, never throw: a silent dead rcon
            // (run 43579201630: the mod-side poke killed the truth shards'
            // walk mid-settle) is exactly the failure mode this handler is
            // written against. catch Throwable — Errors included — and put
            // the reason on the wire.
            try {
                int[] xz = parsePokeArgs(args[1], args[2]);
                sender.sendMessage(LOG_PREFIX + callSync(() -> lightPoke(xz[0], xz[1])));
            } catch (NumberFormatException nfe) {
                sender.sendMessage(LOG_PREFIX + "lightpoke: bad coordinates: "
                        + args[1] + " " + args[2]);
            } catch (Throwable t) {
                sender.sendMessage(LOG_PREFIX + "lightpoke: degraded (" + t + ")");
            }
            return true;
        }
        sender.sendMessage(LOG_PREFIX + "c-imagine 0.1.0 (M3.3)");
        sender.sendMessage(LOG_PREFIX + "kernel: Paper 26.3 | layer: mini NeoForge 1.21.1");
        sender.sendMessage(LOG_PREFIX + "native module: loaded by CRUSSTY runtime before kernel classes");
        sender.sendMessage(LOG_PREFIX + "bridge: " + (worldReady ? "open" : "closed (world not ready)"));
        sender.sendMessage(LOG_PREFIX + "postfx: /cim postfx <player> <id[,id2]|clear>");
        sender.sendMessage(LOG_PREFIX + "give: /cim give <player> <moddedItemId> [count]");
        sender.sendMessage(LOG_PREFIX + "inspect: /cim inspect block <x> <y> <z> | blocks <x1> <y1> <z1> <x2> <y2> <z2> | inv <player> | entities <x> <y> <z> <r>");
        sender.sendMessage(LOG_PREFIX + "blocks: /cim placeblock <player> [moddedId]");
        sender.sendMessage(LOG_PREFIX + "entities: /cim display <player> [moddedItemId]");
        sender.sendMessage(LOG_PREFIX + "gallery: /cim gallerypage <ns> <page> "
                + "| /cim gallerypage-entity <ns> <page> | /cim galleryclear"
                + " | /cim gallerypin live");
        sender.sendMessage(LOG_PREFIX + "       /cim gallerypage-item <ns> <page> "
                + "| /cim gallerypage-particle <ns> <page> "
                + "| /cim gallerypage-fluid <ns> <page> "
                + "| /cim gallerypage-sound <ns> <page>");
        sender.sendMessage(LOG_PREFIX + "       /cim gallerypage-gui <ns> <page> "
                + "| /cim gallerypage-biome <ns> <page> "
                + "| /cim gallerypage-held <ns> <page> "
                + "| /cim gallerypage-inv <ns> <page>");
        for (String line : readStatusLines()) {
            sender.sendMessage(LOG_PREFIX + line);
        }
        return true;
    }

    /**
     * 14-e8 — the light poke, SECOND GENERATION (the chunk poke). The
     * first-generation poke (14-e7) re-sent light-ONLY packets and the
     * d0d59983 run measured it as a RENDER no-op (the batch->e7 gate reds
     * are bit-identical, 391/397): decompile-proven on 1.21.1, the light
     * packet's client path (applyLightData) integrates the data into the
     * light engine but NEVER marks the render sections dirty, so the
     * section meshes keep the lightmap they sampled at build time — a
     * mesh built starved stays black forever, and only the CHUNK packet's
     * enableChunkLight path forces the re-mesh. THE FIX: re-send the
     * vanilla (re)load shape — ClientboundLevelChunkWithLightPacket
     * (loaded chunk, engine [, masks]) for the 3x3 chunk neighborhood of
     * (x,z) to every online viewer. The packet carries the chunk's blocks,
     * block-entity tags AND the full light data; the client rebuilds every
     * affected section mesh with the integrated light. Idempotent for a
     * converged client (the rebuild is byte-identical — the settle loop's
     * re-verify accepts), integrating for a starved one (the frame CHANGES
     * — the fake settle is rejected). The plugin compiles against
     * paper-api only, so the NMS chain resolves by name through reflection
     * (the Paper 26.3 runtime is Mojang-mapped); the chunk packet ctor is
     * picked SHAPE-agnostically (any ctor whose first two params accept
     * (LevelChunk, LevelLightEngine), null-padded to the arity) because
     * the 26.3 mask-parameter shape is unverified on this classpath. If
     * the chunk path degrades, the poke falls back to the 14-e7 light-only
     * packets (better than nothing; the receipt names the degradation).
     * Every failure degrades to a logged message — the poke must never
     * break the walk; the rcon response is the receipt.
     */
    private String lightPoke(int x, int z) {
        // 14-e12 THE ROLLBACK: the chunk-path poke killed the mod-side truth
        // shards twice with an identical silent signature (no crash report,
        // no hs_err — the local probe with the exact construction but no
        // live client SURVIVED, so the sandbox cannot reproduce the send
        // half). The poke returns to the MEASURED-SAFE light-only instrument
        // (14-e7: the reflection chain with per-step degradation receipts;
        // the 14-dz block-loop integration receipts). The chunk path parks
        // as lane 14-e8: the wall darks belong to the 14-e10 front-air pin
        // (this build carries it), and the light-only packet's known limit
        // (no section re-mesh) matters only for the WORLD-lit lanes the
        // pin does not cover — the entity pages the 14-dz poke measured.
        int cx = x >> 4;
        int cz = z >> 4;
        int packets = 0;
        int viewers = 0;
        java.util.List<String> problems = new java.util.ArrayList<>();
        try {
            Class<?> packetClass = Class.forName(
                    "net.minecraft.network.protocol.game.ClientboundLightUpdatePacket");
            Class<?> chunkPosClass = Class.forName("net.minecraft.world.level.ChunkPos");
            Class<?> packetIface = Class.forName("net.minecraft.network.protocol.Packet");
            var ctor = packetClass.getConstructor(chunkPosClass,
                    Class.forName("net.minecraft.world.level.lighting.LevelLightEngine"),
                    java.util.BitSet.class, java.util.BitSet.class);
            var chunkCtor = chunkPosClass.getConstructor(int.class, int.class);
            for (var player : getServer().getOnlinePlayers()) {
                viewers++;
                Object handle;
                try {
                    handle = player.getClass().getMethod("getHandle").invoke(player);
                } catch (ReflectiveOperationException e) {
                    problems.add(player.getName() + ": no handle ("
                            + e.getClass().getSimpleName() + ")");
                    continue;
                }
                Object level;
                Object engine;
                Object conn;
                java.lang.reflect.Method send;
                try {
                    level = handle.getClass().getMethod("level").invoke(handle);
                    engine = level.getClass().getMethod("getLightEngine").invoke(level);
                    conn = instanceField(handle, "connection");
                    send = conn.getClass().getMethod("send", packetIface);
                } catch (ReflectiveOperationException e) {
                    problems.add(player.getName() + ": no chain ("
                            + e.getClass().getSimpleName() + ": " + e.getMessage() + ")");
                    continue;
                }
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        try {
                            Object cp = chunkCtor.newInstance(cx + dx, cz + dz);
                            Object pkt = ctor.newInstance(cp, engine, null, null);
                            send.invoke(conn, pkt);
                            packets++;
                        } catch (ReflectiveOperationException e) {
                            problems.add((cx + dx) + "," + (cz + dz) + ": "
                                    + e.getClass().getSimpleName()
                                    + (e.getCause() == null ? "" : (": " + e.getCause())));
                        }
                    }
                }
            }
        } catch (ClassNotFoundException e) {
            return "lightpoke: server classes absent (" + e.getMessage()
                    + ") — no packets sent";
        } catch (ReflectiveOperationException e) {
            return "lightpoke: reflection failed (" + e.getClass().getSimpleName()
                    + ": " + e.getMessage() + ") — no packets sent";
        }
        String base = "lightpoke " + packets + " packets -> " + viewers
                + " viewer(s) at chunk " + cx + "," + cz + " (14-e12 light-only)";
        return problems.isEmpty() ? base : base + " | " + String.join("; ", problems);
    }

    /** 14-e8.2: the loaded full chunk at (cx,cz) via the mojmap chain
     * ServerLevel.getChunkSource().getChunkNow(cx, cz) — the SAME overload
     * both 1.21.1 and 26.3 carry (javap-verified against the 26.3 client
     * jar: ServerChunkCache.getChunkNow(int,int) -> LevelChunk, and the
     * packet's LevelChunk lives in net.minecraft.world.level.chunk — the
     * 14-e8 first draft's net.minecraft.server.level.LevelChunk lookup was
     * a wrong-package miss that would have degraded every poke to the
     * light-only fallback). Returns null when the chunk is absent from the
     * map (skipped, never loaded on demand — the poke stays report-only). */
    private static Object getLoadedChunk(Object level, int cx, int cz)
            throws ReflectiveOperationException {
        Object src = level.getClass().getMethod("getChunkSource").invoke(level);
        return src.getClass().getMethod("getChunkNow", int.class, int.class)
                .invoke(src, cx, cz);
    }

    /** The declared field walk up the class chain (the connection field
     * lives on the packet listener holder's superclass in some mappings). */
    private static Object instanceField(Object owner, String name)
            throws ReflectiveOperationException {
        for (Class<?> c = owner.getClass(); c != null; c = c.getSuperclass()) {
            try {
                var f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(owner);
            } catch (NoSuchFieldException ignored) {
                // walk up
            }
        }
        throw new NoSuchFieldException(name);
    }

    /** BOP boats are vanilla Boat/ChestBoat subclasses (agent-22 §2): replay
     *  them through their stock 26.3 equivalents instead of nochannel-empty. */
    static final java.util.Map<String, String> ENTITY_REPLAY_ALIASES = java.util.Map.of(
            "biomesoplenty:boat", "minecraft:oak_boat",
            "biomesoplenty:chest_boat", "minecraft:oak_chest_boat");

    static String resolveReplayEntityKey(String id) {
        return ENTITY_REPLAY_ALIASES.getOrDefault(id, id);
    }

    /** The poke argument parse, split out for the offline selftest. */
    static int[] parsePokeArgs(String xs, String zs) {
        return new int[]{Integer.parseInt(xs.trim()), Integer.parseInt(zs.trim())};
    }

    /**
     * Read the module's persisted boot status. Expected shape (M2):
     *
     * <pre>{@code
     * {"init":{"state":"ok","layer":{"state":"ok","registries":78,...}},
     *  "mods":{"state":"ok","mods":8,"registered":{...},"moddedEntries":{...}}}
     * }</pre>
     *
     * Rendered with tiny hand-rolled extraction (no JSON lib on the Paper
     * side): a regex over the known fields keeps the plugin dependency-free.
     */
    private String[] readStatusLines() {
        java.nio.file.Path file = java.nio.file.Path.of(
                System.getProperty("user.dir"), "c-imagine", "status.json");
        if (!java.nio.file.Files.isRegularFile(file)) {
            return new String[] {"status: module has not written status.json yet"
                    + " (still booting or failed before ready)"};
        }
        try {
            String json = java.nio.file.Files.readString(file);
            return new String[] {
                "status: " + (json.contains("\"init\":{\"state\":\"ok\"")
                        && json.contains("\"mods\":{\"state\":\"ok\"") ? "ok" : "degraded"),
                "layer: " + extract(json, "\"registries\":(\\d+)"),
                "mods: " + extract(json, "\"mods\":(\\d+),\"registered\""),
                "detail: " + file,
            };
        } catch (Exception e) {
            return new String[] {"status: unreadable (" + e.getClass().getSimpleName() + ": "
                    + e.getMessage() + ")"};
        }
    }

    private String extract(String json, String regex) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(regex).matcher(json);
        return m.find() ? m.group(1) : "unknown";
    }
}
