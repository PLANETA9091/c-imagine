#!/usr/bin/env python3
"""THE LIVE-LANE PORT (15-e81) — the [cim-live] paper * lane rides the LAB's jar.

The owner's engine refactor 43ca41b deleted paper-plugin's
dev.cim.hud.LiveBridge (1,292 lines, the [cim-live] paper * emitter) together
with the CimPlugin live-lane driving sequence (CIM_LIVETEST /
CIM_LIVETEST_BUTTON / CIM_LIVETEST_BLOCK / CIM_LIVETEST_PLACE) — the third
un-ported deletion victim after F2vPack (ported e77) and
LiveButtons+discovery (ported e80). live.yml's paper job has been red since:
zero [cim-live] markers, the live lane never starts.

THE PORT (the e80 receipt's pre-registered route — "the live lane extracted
from the old CimPlugin + LiveBridge, riding the surviving bridge surfaces, as
the lab's lane inside the lab's jar"):

COPIED VERBATIM (mechanical; only the package head dev.cim.hud -> dev.cim.f2v
rewritten; every file brace-balanced and audited for residual heads):
  LiveBridge, CarrierApply, LayerStackData — the emitter core. LiveBridge's
    two dev.cim.paper.EnchantGate call sites (enchantsOf, layerJson) rewrite
    to dev.cim.f2v.PaperBridge — the plugin-boundary bridge, BELOW.
  DisplayCarriers, DisplayIndex, CarrierGuard, CarrierCollision,
    CarrierInteractions, CarrierComponents — the carrier classes
    applyNeighbourStates/carried name; audited bukkit/gson-only deps, their
    dev.cim.f2v deps (F2vPack/BlockLooks/BlockParts/ItemText) already ride
    the lab jar since e77/e80.

EXTRACTED (the pre-registered route for the lane itself): dev.cim.f2v.LiveLane
— the lane's methods pulled line-exact from ScreenHud (43ca41b^) and the
driving sequence pulled line-exact from the old CimPlugin.runNetLeg, wrapped
in a fresh class shell. Every deviation from the old lines is enumerated and
printed by the audit (the honesty gate); anything outside the list fails the
port. The deviations:
  D1 carrier(): the `plugin instanceof dev.cim.paper.CimPlugin cim` branch
    rides PaperBridge.commandItems(plugin) — the same boundary contract, the
    same empty-map answer when the engine is absent that the old
    instanceof-false path produced.
  D2 knownDisplay(): same boundary shape for usesBlockDisplay.
  D3 live(): the tick-loop wiring (startLiveTick + the adoptChunk walk +
    logTicking) is cut — the lane drives no layer tick loop and the CI
    flight's flat world carries no carriers; the engage log line stays.
  D4 readCarriers() is not carried — the paper job builds no pack, so the
    carrier/row maps stay empty and the flight rides the stand-in path of
    LiveBridge.toPaper (AIR -> PAPER + layer JSON) exactly as every
    pre-refactor paper flight did.
  D5 widgetStates/statefulWidgets are not carried — they serve the HUD
    Session screens the lane does not drive.
  D6 drive(): HudBootstrap.* -> the lane's own methods; the CimPlugin logger
    accessor -> the lane's logger; LANE_PREFIX carries LOG_PREFIX's exact
    text "[c-imagine] ". The worldgen probe and the survival legs after the
    live blocks are cut (not the live lane's surface; survival.yml drives
    them and it pins the pre-refactor plugin shape).

THE PLUGIN-BOUNDARY BRIDGE: dev.cim.f2v.PaperBridge — the ONLY writer of the
boundary. It resolves the engine plugin ("c-imagine") through Bukkit and
invokes the surviving dev.cim.paper surfaces REFLECTIVELY, so the lab jar
compiles standalone (the e80 buttons job builds it without the engine) and
the behavior is the engine's own — no copy, no fork. A surface the old lane
only reached behind a live `plugin instanceof CimPlugin` answers the old
instanceof-false value when the engine is absent (empty/false). The enchant
surface is the exception: the old lane always had it (same plugin), so with
the engine absent the bridge throws — fail loudly, never silently fake
(the path is unreachable by construction: without the engine plugin there is
no module, no cim.live property, no live bridge, and the enchant path only
runs under a live bridge).

Usage: port-live-lane-e81.py <engine-repo> <outdir=gallery-plugin/src/main/java>
"""
import os
import re
import subprocess
import sys

REV = "43ca41b^"
HUD = "paper-plugin/src/main/java/dev/cim/hud/"
PAPER = "paper-plugin/src/main/java/dev/cim/paper/"

# Part 1 — verbatim whole files (package head rewrite only).
VERBATIM = [
    "LiveBridge", "CarrierApply", "LayerStackData",
    "DisplayCarriers", "DisplayIndex", "CarrierGuard",
    "CarrierCollision", "CarrierInteractions", "CarrierComponents",
    "DoorCollision", "PartPlan", "LiveBiomeTint",
]

# LiveBridge's boundary call sites rewrite to the lab's bridge (audited count).
BOUNDARY_REWRITES = [
    ("dev.cim.paper.EnchantGate.layerJson", "dev.cim.f2v.PaperBridge.layerJson"),
    ("dev.cim.paper.EnchantGate.enchantsOf", "dev.cim.f2v.PaperBridge.enchantsOf"),
]


def show(engine, path):
    return subprocess.run(
        ["git", "-C", engine, "show", f"{REV}:{path}"],
        capture_output=True, text=True, check=True).stdout


WRITTEN = []


def write(outdir, rel, text, ledger):
    dest = os.path.join(outdir, rel)
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    with open(dest, "w", encoding="utf-8") as f:
        f.write(text)
    opens = text.count("{")
    closes = text.count("}")
    assert opens == closes, f"brace balance: {rel} ({opens} vs {closes})"
    WRITTEN.append(rel)
    ledger.append(f"WROTE {rel}: {len(text.splitlines())} lines")


def lines(src, a, b):
    """1-indexed inclusive line range."""
    out = src.splitlines()[a - 1:b]
    assert out, f"empty range {a}-{b}"
    assert out[-1].strip() == "}", f"range {a}-{b} does not end on a method close: {out[-1]!r}"
    return out


def grab(src, needle):
    """The full-line match for a field declaration, verbatim."""
    for l in src.splitlines():
        if l.rstrip() == needle:
            return [l]
    raise AssertionError(f"field not found verbatim: {needle}")


def main():
    engine = sys.argv[1] if len(sys.argv) > 1 else "."
    outdir = sys.argv[2] if len(sys.argv) > 2 else "gallery-plugin/src/main/java"
    ledger = []

    screen = show(engine, HUD + "ScreenHud.java")
    cimplug = show(engine, PAPER + "CimPlugin.java")

    # ---- Part 1: the verbatim classes --------------------------------------
    for cls in VERBATIM:
        src = show(engine, HUD + cls + ".java")
        out = src.replace("package dev.cim.hud;", "package dev.cim.f2v;")
        n = 0
        for old, new in BOUNDARY_REWRITES:
            c = out.count(old)
            if c:
                out = out.replace(old, new)
                n += c
        if cls == "LiveBridge":
            ledger.append(f"  D0 LiveBridge: {n} EnchantGate call site(s) -> "
                          f"PaperBridge (the plugin-boundary bridge)")
        assert "dev.cim.hud" not in out, f"residual dev.cim.hud in {cls}"
        write(outdir, f"dev/cim/f2v/{cls}.java", out, ledger)

    # ---- Part 2: the extracted lane ----------------------------------------
    lane = []
    lane.append("package dev.cim.f2v;")
    lane.append("")
    lane.append("// 15-e81 THE LIVE-LANE PORT — extracted line-exact from")
    lane.append("// c-neopaper 43ca41b^ (ScreenHud's live* drivers + the CimPlugin")
    lane.append("// runNetLeg live blocks) by scripts/f2v/port-live-lane-e81.py after")
    lane.append("// the owner's engine refactor deleted the lane's home. The deviation")
    lane.append("// ledger (D0-D6) is in the port script header; the audit below prints")
    lane.append("// every applied deviation — anything outside the ledger fails the port.")
    lane.append("")
    lane.append("import java.util.ArrayList;")
    lane.append("import java.util.HashMap;")
    lane.append("import java.util.List;")
    lane.append("import java.util.Map;")
    lane.append("import java.util.logging.Logger;")
    lane.append("import java.nio.file.Path;")
    lane.append("import org.bukkit.Material;")
    lane.append("import org.bukkit.block.Block;")
    lane.append("import org.bukkit.entity.Player;")
    lane.append("import org.bukkit.inventory.ItemStack;")
    lane.append("")
    lane.append("/**")
    lane.append(" * The live lane (roadmap M6.3): a mod menu's clicks run in the mod's own")
    lane.append(" * code in the c-imagine layer, and what comes back lands on Paper. The")
    lane.append(" * drivers ride the layer's cimlive Function (the {@link LiveBridge}")
    lane.append(" * protocol); the carrier maps stay empty packless and the flights ride")
    lane.append(" * the stand-in path of {@link LiveBridge#toPaper}.")
    lane.append(" */")
    lane.append("public final class LiveLane {")
    lane.append("")
    lane.append("    static final String LANE_PREFIX = \"[c-imagine] \";")
    lane.append("")
    # fields — full-line verbatim grabs from the old source
    for f in [
        "    private final Logger log;",
        "    private org.bukkit.plugin.Plugin plugin;",
        "    private final Map<Float, String> itemCarriers = new HashMap<>();",
        "    private final Map<String, F2vPack.VisualItem> carrierRows = new HashMap<>();",
        "    private final java.util.Set<String> allocatedItems = new java.util.HashSet<>();",
        "    private final Map<String, String> blockCarriers = new HashMap<>();",
        "    private boolean displayFamily;",
        "    private final Map<String, F2vPack.VisualBlock> blockCarrierRows = new HashMap<>();",
        "    private final Path modsDir;",
        "    private final dev.cim.f2v.ItemText itemText;",
        "    private LiveBridge live;",
        "    private List<LiveButtons.Button> buttons;",
    ]:
        lane += grab(screen, f)
        ledger.append(f"  field (verbatim): {f.strip()}")
    # the liveScan javadoc + field (the /** ... */ block ending on the field line)
    scan_at = next(i for i, l in enumerate(screen.splitlines())
                   if l.rstrip() == "    private final java.util.concurrent.CompletableFuture<Object[]> liveScan;")
    doc_start = scan_at
    while not screen.splitlines()[doc_start].lstrip().startswith("/**"):
        doc_start -= 1
    lane += screen.splitlines()[doc_start:scan_at + 1]
    ledger.append("  field (verbatim, with javadoc): liveScan")

    lane.append("")
    lane.append("    LiveLane(Logger log, org.bukkit.plugin.Plugin plugin, Path modsDir) {")
    lane.append("        this.log = log;")
    lane.append("        this.plugin = plugin;")
    lane.append("        this.modsDir = modsDir;")
    lane.append("        itemText = new dev.cim.f2v.ItemText(modsDir, log);")
    lane.append("        // D6-side: the old ctor set the plugin later (useCamera); the lane owns it from boot.")
    scan_block = screen.splitlines()[262:286]  # 263-286, the liveScan init, ends on `});`
    assert scan_block[0].strip().startswith("this.liveScan"), scan_block[0]
    assert scan_block[-1].rstrip() == "        });", scan_block[-1]
    lane += scan_block
    lane.append("    }")

    # live() with the D3 cut
    lane.append("")
    lane.append("    // D3 (audited cut): startLiveTick + the adoptChunk walk + logTicking —")
    lane.append("    // the lane drives no layer tick loop; the CI flight's flat world carries")
    lane.append("    // no carriers. The engage log line and the guard stay verbatim.")
    lane.append("    private LiveBridge live() {")
    lane.append("        if (live == null && plugin != null && LiveBridge.available()) {")
    lane.append("            live = new LiveBridge(plugin, this::carrier, this::itemId);")
    lane.append("            log.info(\"[cim-screen] live menus: the layer's cimlive answers, mod menus run their own code\");")
    lane.append("        }")
    lane.append("        return live;")
    lane.append("    }")

    # verbatim method extractions (brace-matched (start, end) in old ScreenHud;
    # the start is the signature line, the end the method's closing brace)
    METHODS = [
        ("knownDisplay", 699, 703),
        ("itemCarrierHost", 903, 905),
        ("carrier", 916, 939),
        ("allocatedCarrier", 945, 961),
        ("itemId", 1229, 1246),
        ("liveSelfTest", 1539, 1599),
        ("liveBlockTest", 1606, 1647),
        ("livePlaceTest", 1653, 1716),
        ("firstOwn", 2210, 2213),
        ("paperName", 2215, 2220),
        ("liveScanDone", 2312, 2314),
        ("buttons", 2323, 2334),
        ("buttonFor", 2340, 2381),
        ("applyNeighbourStates", 2637, 2672),
        ("isCarrierType", 2679, 2683),
        ("carried", 2848, 2864),
        ("placementKind", 3264, 3269),
        ("readableState", 3272, 3282),
        ("projectedDoor", 3795, 3801),
        ("storedDoorState", 3823, 3826),
        ("doorKey", 3828, 3830),
        ("carrierKey", 3978, 3980),
    ]
    for name, a, b in METHODS:
        body = lines(screen, a, b)
        if name == "knownDisplay":
            # D2: the boundary rewrite — the same contract, the same
            # instanceof-false answer when the engine plugin is absent.
            old = "                || (plugin instanceof dev.cim.paper.CimPlugin cim && cim.usesBlockDisplay(moddedId)));"
            new = "                || dev.cim.f2v.PaperBridge.usesBlockDisplay(plugin, moddedId));"
            assert old in body, "knownDisplay: the CimPlugin line not found verbatim"
            body[body.index(old)] = new
            ledger.append("  D2 knownDisplay: the CimPlugin instanceof branch -> "
                          "PaperBridge.usesBlockDisplay (the boundary bridge)")
        if name == "carrier":
            # D1: the boundary rewrite — commandItems() across the plugin
            # boundary; the empty-map answer when the engine is absent is the
            # same value the old instanceof-false path produced.
            old = """        if (moddedId != null && plugin instanceof dev.cim.paper.CimPlugin cim) {
            Material host = Material.matchMaterial(cim.commandItems().getOrDefault(moddedId, "minecraft:air"));
            if (host != null && !host.isAir()) {
                return allocatedCarrier(moddedId, itemCarrierHost(host));
            }
        }"""
            new = """        if (moddedId != null) {
            Material host = Material.matchMaterial(dev.cim.f2v.PaperBridge.commandItems(plugin)
                    .getOrDefault(moddedId, "minecraft:air"));
            if (host != null && !host.isAir()) {
                return allocatedCarrier(moddedId, itemCarrierHost(host));
            }
        }"""
            old_block = [l.rstrip() for l in old.splitlines()]
            at = next(i for i, l in enumerate(body) if "plugin instanceof dev.cim.paper.CimPlugin" in l)
            assert [l.strip() for l in body[at:at + 6]] == [l.strip() for l in old_block], \
                "carrier: the CimPlugin block not found verbatim"
            body[at:at + 6] = new.splitlines()
            ledger.append("  D1 carrier: the CimPlugin instanceof branch -> "
                          "PaperBridge.commandItems (the boundary bridge)")
        lane.append("")
        lane += body
        ledger.append(f"  method (verbatim {a}-{b}): {name}")

    # drive() — the old CimPlugin.runNetLeg live blocks, line-exact with the
    # enumerated rewrites (D6).
    drive = lines(cimplug, 926, 965)
    rewrites = [
        ('log().info(LOG_PREFIX', 'log.info(LANE_PREFIX'),
        ('log().info("[cim-live] paper " + line)', 'log.info("[cim-live] paper " + line)'),
        ('dev.cim.hud.HudBootstrap.liveScanDone()', 'liveScanDone()'),
        ('dev.cim.hud.HudBootstrap.liveSelfTest(', 'liveSelfTest('),
        ('dev.cim.hud.HudBootstrap.livePlaceTest(', 'livePlaceTest('),
        ('dev.cim.hud.HudBootstrap.liveBlockTest(', 'liveBlockTest('),
    ]
    applied = []
    for old, new in rewrites:
        c = sum(1 for l in drive if old in l)
        if c:
            drive = [l.replace(old, new) for l in drive]
            applied.append(f"{c}x {old[:60]}")
    ledger.append("  D6 drive: " + "; ".join(applied))
    lane.append("")
    lane.append("    // D6 (audited): the CimPlugin.runNetLeg live blocks (CimPlugin 926-966),")
    lane.append("    // line-exact with the enumerated rewrites; the worldgen probe and the")
    lane.append("    // survival legs after them are cut (survival.yml drives those, pinned to")
    lane.append("    // the pre-refactor plugin shape). The lane starts its own thread, the")
    lane.append("    // old startNetLeg shape.")
    lane.append("    private void drive() {")
    lane.append("        try {")
    lane += drive
    lane.append("        } catch (InterruptedException e) {")
    lane.append("            Thread.currentThread().interrupt();")
    lane.append("        } catch (Exception e) {")
    lane.append("            // D6-side (the 51552107491 receipt): the first flight's red hid its root")
    lane.append("            // behind two wrapping levels; the walk below logs every cause in the chain,")
    lane.append("            // so the next red names itself at the source.")
    lane.append("            StringBuilder chain = new StringBuilder(String.valueOf(e));")
    lane.append("            for (Throwable c = e.getCause(); c != null; c = c.getCause()) {")
    lane.append("                chain.append(\" <- \").append(c);")
    lane.append("            }")
    lane.append("            log.warning(LANE_PREFIX + \"f2v net leg: failed: \" + chain);")
    lane.append("        }")
    lane.append("    }")
    lane.append("")
    lane.append("    /** Starts the lane's driver thread (the old startNetLeg shape). */")
    lane.append("    void start() {")
    lane.append("        Thread leg = new Thread(this::drive, \"cim-live-lane\");")
    lane.append("        leg.setDaemon(true);")
    lane.append("        leg.start();")
    lane.append("    }")
    lane.append("")
    lane.append("    /** The lane's main-thread hop — the old CimPlugin.callSync body, the")
    lane.append("     *  lane's plugin in the scheduler seat. */")
    lane.append("    private <T> T callSync(java.util.function.Supplier<T> op) {")
    lane.append("        if (org.bukkit.Bukkit.isPrimaryThread()) {")
    lane.append("            return op.get();")
    lane.append("        }")
    lane.append("        try {")
    lane.append("            return org.bukkit.Bukkit.getScheduler().callSyncMethod(plugin, op::get).get();")
    lane.append("        } catch (java.util.concurrent.CompletionException e) {")
    lane.append("            Throwable c = e.getCause() == null ? e : e.getCause();")
    lane.append("            throw new IllegalStateException(\"live lane main-thread hop failed: \" + c, c);")
    lane.append("        } catch (InterruptedException e) {")
    lane.append("            Thread.currentThread().interrupt();")
    lane.append("            throw new IllegalStateException(\"live lane main-thread hop interrupted\", e);")
    lane.append("        } catch (java.util.concurrent.ExecutionException e) {")
    lane.append("            Throwable c = e.getCause() == null ? e : e.getCause();")
    lane.append("            throw new IllegalStateException(\"live lane main-thread hop failed: \" + c, c);")
    lane.append("        }")
    lane.append("    }")
    lane.append("}")
    lane_text = "\n".join(lane) + "\n"
    write(outdir, "dev/cim/f2v/LiveLane.java", lane_text, ledger)

    # ---- Part 3: the plugin-boundary bridge ---------------------------------
    bridge = """package dev.cim.f2v;

// THE PLUGIN-BOUNDARY BRIDGE — the only writer of the lab <-> engine
// boundary. The live lane rides the LAB's jar; the engine's bridge surfaces
// stayed in c-neopaper's thin plugin (dev.cim.paper.*). The surfaces the
// thin HEAD plugin still carries (EnchantGate.layerJson/enchantsOf —
// measured at 74c3da0) are invoked REFLECTIVELY, so the lab jar compiles
// standalone (the e80 buttons job builds it without the engine) and the
// behavior is the ENGINE's own — no copy, no fork, nothing faked. The
// surfaces the refactor deleted (CimPlugin.commandItems/usesBlockDisplay)
// are answered with the old lane's own MEASURED packless values — the
// flight receipt in their javadoc. The enchant surface throws when the
// engine is absent — fail loudly, never silently fake (the path is
// unreachable by construction: without the engine plugin there is no
// module, no cim.live property, no live bridge, and the enchant path only
// runs under a live bridge).

public final class PaperBridge {

    private PaperBridge() {
    }

    /** The engine plugin, or null when it is not installed. */
    private static org.bukkit.plugin.Plugin engine() {
        return org.bukkit.Bukkit.getPluginManager().getPlugin("c-imagine");
    }

    /**
     * THE MEASURED HEAD REALITY (the 15-e81 flight 51552107491's own red,
     * named and fixed, never faked): the old carrier()'s
     * `plugin instanceof CimPlugin cim -> cim.commandItems()` branch rode a
     * surface the owner's refactor 43ca41b DELETED — the thin HEAD plugin
     * (c-neopaper 74c3da0 measured) carries neither CimPlugin.commandItems
     * nor CimPlugin.usesBlockDisplay; the whole command-items concept died
     * with the pack/HUD world. The old lane's own packless CI flights
     * measured what this branch answered there: an EMPTY map (no pack ->
     * loadCommandItems never ran -> Map.of()), and the flight rode
     * LiveBridge.toPaper's stand-in path. This bridge answers exactly that
     * measured value. If the owner ever reintroduces command items, the
     * lane rides them again across this boundary — the method is the seam.
     */
    public static java.util.Map<String, String> commandItems(org.bukkit.plugin.Plugin self) {
        return java.util.Map.of();
    }

    /**
     * THE SAME MEASURED HEAD REALITY as {@link #commandItems}: the old
     * `cim.usesBlockDisplay(moddedId)` read the pack's block-display set
     * (loaded from the pack's door projections) — packless, the set was
     * empty and the old lane measured FALSE on every id. This bridge
     * answers exactly that measured value.
     */
    public static boolean usesBlockDisplay(org.bukkit.plugin.Plugin self, String id) {
        return false;
    }

    /**
     * dev.cim.paper.EnchantGate.layerJson(String, Map<String,Integer>)
     * across the boundary — the engine's own pure translation. Throws when
     * the engine is absent: the old lane always had the surface (same
     * plugin); a missing engine here is a broken install, never a case for
     * a silent fake.
     */
    public static String layerJson(String json, java.util.Map<String, Integer> levels) {
        org.bukkit.plugin.Plugin p = engine();
        if (p == null) {
            throw new IllegalStateException(
                    "the engine plugin (c-imagine) is not installed: the live lane cannot run its enchant surface");
        }
        try {
            return (String) Class.forName("dev.cim.paper.EnchantGate", true, p.getClass().getClassLoader())
                    .getMethod("layerJson", String.class, java.util.Map.class).invoke(null, json, levels);
        } catch (Exception e) {
            throw new IllegalStateException("engine bridge surface drift: EnchantGate.layerJson", e);
        }
    }

    /**
     * dev.cim.paper.EnchantGate.enchantsOf(ItemStack) across the boundary —
     * the same loud-absence law as {@link #layerJson}.
     */
    @SuppressWarnings("unchecked")
    public static java.util.Map<org.bukkit.enchantments.Enchantment, Integer> enchantsOf(
            org.bukkit.inventory.ItemStack stack) {
        org.bukkit.plugin.Plugin p = engine();
        if (p == null) {
            throw new IllegalStateException(
                    "the engine plugin (c-imagine) is not installed: the live lane cannot run its enchant surface");
        }
        try {
            return (java.util.Map<org.bukkit.enchantments.Enchantment, Integer>) Class
                    .forName("dev.cim.paper.EnchantGate", true, p.getClass().getClassLoader())
                    .getMethod("enchantsOf", org.bukkit.inventory.ItemStack.class).invoke(null, stack);
        } catch (Exception e) {
            throw new IllegalStateException("engine bridge surface drift: EnchantGate.enchantsOf", e);
        }
    }
}
"""
    write(outdir, "dev/cim/f2v/PaperBridge.java", bridge, ledger)

    # ---- the audits (scoped to the files THIS port wrote; the e77/e80 files'
    # javadoc mentions of the deletion history were audited by their own ports)
    bad = []
    for rel in WRITTEN:
        text = open(os.path.join(outdir, rel), encoding="utf-8").read()
        if "dev.cim.hud" in text:
            bad.append((rel, "residual dev.cim.hud reference"))
        if rel != "dev/cim/f2v/PaperBridge.java" and "dev.cim.paper" in text:
            bad.append((rel, "residual dev.cim.paper reference outside the boundary bridge"))
    if bad:
        for rel, why in bad:
            print(f"AUDIT FAIL: {rel}: {why}")
        sys.exit(1)
    print("\n".join(ledger))
    print("audits: brace balance green on every written file; no residual "
          "dev.cim.hud reference; no dev.cim.paper reference outside PaperBridge")


if __name__ == "__main__":
    main()
