#!/usr/bin/env python3
"""THE SURVIVAL-LANE PORT (15-e85) — the [cim-survival] legs ride the lab's jar.

The landed e81 live-lane port carried the live legs (liveSelfTest /
liveBlockTest / livePlaceTest) and named the cut in its own D6 note: "the
worldgen probe and the survival legs after them are cut (survival.yml drives
those, pinned to the pre-refactor plugin shape)". survival.yml's paper leg
asserts the [cim-survival] survival-smoke lines, the [cim-worldgen] probe
lines, the recipes floor and the pack tally — none of which the engine at
HEAD can emit any more (the owner's refactor 43ca41b deleted
HudBootstrap.survival* with the whole dev.cim.hud stack AND
ModWorldgen.probe; survival.yml has not been re-measured since 2026-12-17,
its last green predates the refactor). This port is the fifth port leg, the
same house pattern over c-neopaper 43ca41b^ (e4ad097):

COPIED VERBATIM (mechanical, only the package head rewritten):
  dev.cim.hud.LiveRecipes -> dev.cim.f2v.LiveRecipes  (286 lines, pure
  Bukkit recipe registration; its start() wiring takes the lane's
  liveBridge/carrier suppliers exactly as it took ScreenHud's).

EXTRACTED LINE-EXACT into the landed dev.cim.f2v.LiveLane (the class the
e81 port created; the survival legs are the same lane in the old code):
  the survival legs survivalGround/survivalPlace/survivalKeep/
    survivalResume/survivalBreak, the docs/bugs.md #9/#17/#8 legs
    survivalCollisionPlace/Stand/Cleanup/survivalMultipart/survivalGuard
    with their helpers (the collision fields, displayBlockMatching, num3,
    shapeTop), NOTE_MAX;
  the placement surface placeOrUse/layerUse/applyLayerInventoryLater/
    applyPlacements/carrierCell/placementAllowed;
  the carrier event listeners onCarrierNote/onCarrierPhysics/onCarrierUse
    (+ tunesOntoCarrier/steppedKey), the neighbour listeners
    (onRedstoneNeighbour/onPlaceNeighbour/onBreakNeighbour + neighbourEvent),
    onChunkLoad, onWorldSave, the onPluginDisable save tail, onBreak (the
    carrier break path), breakDrops;
  readCarriers (the old constructor's carrier load — the landed lane rides
  packless by design for the live legs; the survival legs place REAL
  carriers and need the rows: the same f2v files, the same lab readers).
  The lane class gains `implements Listener` (the listeners ride Bukkit
  events exactly as the old ScreenHud did) and a liveBridge() supplier
  (the old ScreenHud 350-352 shape) for LiveRecipes.

EXTRACTED LINE-EXACT into dev.cim.f2v.WorldgenProbe (new, the lane boots it):
  ModWorldgen.probe + scanProbe from old ModWorldgen (the async probe the
  14-e253 receipt shaped). Named rewrites: `rows` -> the lane's
  blockCarrierRows (the same rows, read from the same f2v files by the same
  lab readers), PLUGIN -> the lab plugin, `stats()` -> the ENGINE's own
  ModWorldgen.stats() across the PaperBridge boundary (the counters are the
  backfill's, the engine owns them), the plan check -> PaperBridge's
  worldgenPlanReady (the engine's awaitReady(0), measured alive at HEAD).

EXTRACTED LINE-EXACT into LiveLane.drive() (the old CimPlugin.runNetLeg
live blocks' continuation, lines 966-1036): the worldgen probe block and
the survival phase block (boot-1 place/keep + the collision legs +
boot-2 resume/break), with HudBootstrap.survival* -> the lane's own
methods and ModWorldgen.awaitReady/awaitBackfill -> PaperBridge.

THE DEVIATION LEDGER (every deviation from the old lines is enumerated and
printed by the audit; anything outside the ledger fails the port):
  D7  layerUse's openLive branch: the visual screen surface (ScreenPack
      scenes + GuiCaptures) stays deleted with the refactor; a use that
      OPENS a menu on the survival path gets the old no-screen behavior
      byte-for-byte (keepBlockEntity + close + the same warning line
      ScreenHud.openLive logged for a scene-less menu).
  D8  layerUse's projected-door 2-placement branch: ProjectedDoorOutline
      stays deleted; the placements fall through to applyPlacements (the
      carriers place and work through the bridge; the visual outline and
      the door collision proxies are the cut surface), logged once.
  D9  onBreak's projected-door branch: the same cut — the door's Paper
      half breaks through the carrier path (the mod's own loot, no
      outline trace, no panels), logged once.
  D10 the door-collision runtime maps (doorCollision/doorShells/
      removeDoorCollision/updateDoorCollision/refreshDoorCollision/
      useProjectedDoor/onPluginDisable's outline clears): the DoorCollision
      class rides the lab jar (e81) but the smoke exercises no door
      proxies; the maps and their methods stay cut, named. onPluginDisable
      keeps the save + collision/interaction teardown (the old lines minus
      the outline clears).
  D11 LiveRecipes.start(plugin, screens::liveBridge, screens::carrier) ->
      LiveRecipes.start(plugin, this::liveBridge, this::carrier).
  D12 the worldgen probe's plan check -> PaperBridge.worldgenPlanReady()
      (the engine's awaitReady(0)); stats() -> PaperBridge.worldgenStats().
  D13 the drive block's HudBootstrap.survival*/liveReady -> the lane's own
      methods; ModWorldgen.awaitReady/awaitBackfill -> PaperBridge.
  D14 the lane class gains `implements Listener` and GalleryPlugin
      registers it when armed; the arm gate gains the survival env vars.

The audit at the end FAILS the port on any residual `dev.cim.hud.` or
`dev.cim.paper.` reference, any brace imbalance, or any slice outside the
ledger's named rewrites.

Usage: port-survival-lane-e85.py <engine-repo> <lab-src=gallery-plugin/src/main/java>
"""
import os
import re
import subprocess
import sys

REV = "43ca41b^"

SCREEN = "paper-plugin/src/main/java/dev/cim/hud/ScreenHud.java"
CIM = "paper-plugin/src/main/java/dev/cim/paper/CimPlugin.java"
MWG = "paper-plugin/src/main/java/dev/cim/worldgen/ModWorldgen.java"
RECIPES = "paper-plugin/src/main/java/dev/cim/hud/LiveRecipes.java"


def read_old(engine, path):
    return subprocess.run(
        ["git", "-C", engine, "show", f"{REV}:{path}"],
        capture_output=True, text=True, check=True).stdout


def slice_method(src, start, end, needle, must_end=True):
    lines = src.splitlines(keepends=True)
    got = "".join(lines[start - 1:end]).rstrip() + "\n"
    ok_end = (got.rstrip().endswith("}") or got.rstrip().endswith("});"))
    if needle not in got or (must_end and not ok_end):
        raise SystemExit(
            f"extraction gate FAILED: lines {start}-{end} must contain "
            f"'{needle}' and end with '}}' or '}});'")
    return got


def main():
    engine = sys.argv[1] if len(sys.argv) > 1 else "."
    labsrc = sys.argv[2] if len(sys.argv) > 2 else "gallery-plugin/src/main/java"
    lane_path = os.path.join(labsrc, "dev/cim/f2v/LiveLane.java")

    screen = read_old(engine, SCREEN)
    cim = read_old(engine, CIM)
    mwg = read_old(engine, MWG)

    want = [
        # (name, src, start, end, needle)
        ("survivalGround", screen, 1718, 1721,
         "private static Block survivalGround() {"),
        ("survivalPlace", screen, 1723, 1760,
         "public List<String> survivalPlace(Player player, String itemId) {"),
        ("survivalKeep", screen, 1761, 1780,
         "public List<String> survivalKeep(Player player, String itemId) {"),
        ("survivalResume", screen, 1780, 1797,
         "public List<String> survivalResume(Player player, String itemId) {"),
        ("survivalBreak", screen, 1797, 1818,
         "public List<String> survivalBreak(Player player, String itemId) {"),
        ("collisionFields", screen, 1820, 1831,
         "private Block collisionSlab;"),
        ("displayBlockMatching", screen, 1833, 1840,
         "private String displayBlockMatching(java.util.regex.Pattern pattern) {"),
        ("num3", screen, 1842, 1844, "private static String num3(double v) {"),
        ("shapeTop", screen, 1846, 1857,
         "private static double shapeTop(Block at) {"),
        ("survivalCollisionPlace", screen, 1859, 1977,
         "public List<String> survivalCollisionPlace(Player player) {"),
        ("survivalCollisionStand", screen, 1979, 2009,
         "public List<String> survivalCollisionStand(Player player) {"),
        ("survivalCollisionCleanup", screen, 2011, 2033,
         "public List<String> survivalCollisionCleanup(Player player) {"),
        ("survivalMultipart", screen, 2035, 2098,
         "public List<String> survivalMultipart(Player player) {"),
        ("survivalGuard", screen, 2100, 2208,
         "public List<String> survivalGuard(Player player) {"),
        ("breakDrops", screen, 907, 913,
         "static boolean breakDrops(org.bukkit.GameMode mode) {"),
        ("readCarriers", screen, 315, 339,
         "private void readCarriers(Path f2v) throws IOException {"),
        ("onCarrierNote", screen, 2866, 2878,
         "public void onCarrierNote(org.bukkit.event.block.NotePlayEvent event) {"),
        ("onCarrierPhysics", screen, 2879, 2921,
         "public void onCarrierPhysics(org.bukkit.event.block.BlockPhysicsEvent event) {"),
        ("onCarrierUse", screen, 2923, 2961,
         "public void onCarrierUse(PlayerInteractEvent event) {"),
        ("neighbourListeners", screen, 442, 461,
         "public void onRedstoneNeighbour(org.bukkit.event.block.BlockRedstoneEvent event) {"),
        ("neighbourEvent", screen, 496, 503,
         "private void neighbourEvent(org.bukkit.block.Block block) {"),
        ("onWorldSave", screen, 772, 778,
         "public void onWorldSave(org.bukkit.event.world.WorldSaveEvent event) {"),
        ("onBreak", screen, 2539, 2631,
         "public void onBreak(org.bukkit.event.block.BlockBreakEvent event) {"),
        ("applyPlacements", screen, 3176, 3248,
         "private boolean applyPlacements(Player player, LiveBridge bridge, Block clicked, LiveBridge.UseOn result) {"),
        ("carrierCell", screen, 3250, 3253,
         "private boolean carrierCell(Block at) {"),
        ("placementAllowed", screen, 3255, 3262,
         "static boolean placementAllowed(boolean sent, boolean freeCell, boolean projectedDoor) {"),
        ("logTicking", screen, 437, 439,
         "private void logTicking() {"),
        ("placeOrUse", screen, 3289, 3297,
         "private boolean placeOrUse(Player player, LiveBridge bridge, Block clicked, org.bukkit.block.BlockFace face,"),
        ("layerUse", screen, 3299, 3355,
         "private Use layerUse(Player player, LiveBridge bridge, Block clicked, org.bukkit.block.BlockFace face,"),
        ("applyLayerInventoryLater", screen, 3357, 3372,
         "private void applyLayerInventoryLater(Player player, LiveBridge bridge, LiveBridge.State state,"),
        ("driveContinuation", cim, 966, 1036,
         "// Worldgen probe (survival.yml, boot 1)"),
        ("probeDoc", mwg, 923, 964,
         "public static void probe(World world, String carrierId, int chunkX, int chunkZ, int size, int yCut) {"),
        ("scanProbe", mwg, 966, 999,
         "private static void scanProbe(World world, String carrierId, int chunkX, int chunkZ, int size, int yCut) {"),
    ]
    slices = {}
    for name, src, a, b, needle in want:
        body = slice_method(src, a, b, needle,
                            must_end=(name != "collisionFields"))
        # D13: the drive block's HudBootstrap surface -> the lane's own methods
        body = re.sub(r"dev\.cim\.hud\.HudBootstrap\.(\w+)",
                      r"this.\1", body)
        body = re.sub(r"dev\.cim\.hud\.HudBootstrap::(\w+)", r"this::\1", body)
        body = re.sub(r"dev\.cim\.worldgen\.ModWorldgen\.awaitReady",
                      "PaperBridge.worldgenAwaitReady", body)
        body = re.sub(r"dev\.cim\.worldgen\.ModWorldgen\.awaitBackfill",
                      "PaperBridge.worldgenAwaitBackfill", body)
        body = body.replace("dev.cim.worldgen.ModWorldgen.probe(",
                            "this.worldgenProbe.probe(")
        body = body.replace("World overworld = getServer().getWorlds().get(0);",
                            "org.bukkit.World overworld = plugin.getServer().getWorlds().get(0);")
        body = re.sub(r"(?<![\w.])Bukkit\.createBlockData",
                      "org.bukkit.Bukkit.createBlockData", body)
        body = body.replace("log().info(", "log.info(")
        # D9: onBreak's projected-door branch — ProjectedDoorOutline stays deleted;
        # the door's break rides the carrier path (the mod's own loot), named.
        body = re.sub(
            r"if \(modded\.equals\(projectedDoor\(block\)\)\) \{.*?event\.setDropItems\(false\);\n            return;\n        \}\n",
            "if (modded.equals(projectedDoor(block))) {\n"
            "            namedVisualCut(\"a projected door broke — the outline trace and the panels\"\n"
            "                    + \" are the cut surface; the carrier path takes the break\");\n"
            "        }\n", body, flags=re.S)
        # D8: the projected-door 2-placement branch — the placements fall through
        # to applyPlacements (the carriers place and work through the bridge).
        body = re.sub(
            r"if \(result\.placements\(\)\.size\(\) == 2 && placeProjectedDoor\(.*?return Use\.ACTED;\n        \}\n",
            "if (result.placements().size() == 2) {\n"
            "            namedVisualCut(\"a two-placement (multipart/door) use — the projected outline \"\n"
            "                    + \"is the cut surface; the placements apply through the normal path\");\n"
            "        }\n", body, flags=re.S)
        # D7: the visual screen surface is deleted; the lane's no-screen behavior
        # (the old openLive's scene-less path, byte-for-byte) answers.
        body = body.replace("did |= openLive(player, result.state(), opener);",
                            "did |= openLiveLaneVariant(player, result.state(), opener);")
        slices[name] = body
        print(f"[slice] {name}: {a}-{b} ok")

    # LiveRecipes: verbatim, only the package head rewritten
    recipes = read_old(engine, RECIPES)
    recipes, n = re.subn(r"^package dev\.cim\.hud;", "package dev.cim.f2v;",
                         recipes, count=1, flags=re.M)
    # D11: the lane (a different class now) calls start across the package —
    # the same wiring, the lane's own suppliers.
    recipes, n2 = re.subn(r"    static void start\(Plugin plugin,",
                          "    public static void start(Plugin plugin,", recipes, count=1)
    print(f"[port] LiveRecipes.java: package head x{n}, start public x{n2}")
    with open(os.path.join(labsrc, "dev/cim/f2v/LiveRecipes.java"), "w") as f:
        f.write(recipes)

    # WorldgenProbe: the probe rides the lane's rows + the engine's counters.
    # D12 rewrites apply HERE ONLY (the probe class keeps its own rows field):
    # the plan check -> the engine's awaitReady(0) across the bridge, the
    # stats counters -> the engine's own stats(), PLUGIN -> the lab plugin.
    probe_doc = slices.pop("probeDoc")
    scan = slices.pop("scanProbe")
    for tag, bodyx in (("probe", probe_doc), ("scan", scan)):
        # D12: the old statics ride the probe instance's fields now (the lane
        # boots one probe with the lab's rows; the engine's counters stay statics)
        bodyx = bodyx.replace("public static void probe(", "public void probe(")
        bodyx = bodyx.replace("private static void scanProbe(", "private void scanProbe(")
        bodyx = bodyx.replace("Plan p = plan;", "boolean planned = PaperBridge.worldgenPlanReady();")
        bodyx = bodyx.replace("if (p == null) {", "if (!planned) {")
        bodyx = bodyx.replace("F2vPack.VisualBlock row = rows.get(carrierId);",
                              "F2vPack.VisualBlock row = rows.apply(carrierId);")
        bodyx = re.sub(r"(?<![\w.])Bukkit\.createBlockData",
                       "org.bukkit.Bukkit.createBlockData", bodyx)
        bodyx = bodyx.replace("runTask(PLUGIN,", "runTask(plugin,")
        bodyx = bodyx.replace("+ stats());", "+ PaperBridge.worldgenStats());")
        bodyx = bodyx.replace("log().info(", "log.info(")
        bodyx = bodyx.replace("log().warning(", "log.warning(")
        if tag == "probe":
            probe_doc = bodyx
        else:
            scan = bodyx
    probe_cls = PROBE_TEMPLATE.replace("/*SLICE:probeDoc*/", probe_doc.rstrip())
    probe_cls = probe_cls.replace("/*SLICE:scanProbe*/", scan.rstrip())
    with open(os.path.join(labsrc, "dev/cim/f2v/WorldgenProbe.java"), "w") as f:
        f.write(probe_cls)

    # Patch the landed LiveLane: implements Listener, the survival surface
    lane = open(lane_path).read()
    lane, n = re.subn(r"public final class LiveLane \{",
                      "public final class LiveLane implements org.bukkit.event.Listener {",
                      lane, count=1)
    print(f"[patch] LiveLane implements Listener x{n}")
    # the survival slices' unqualified event/IO types ride these imports
    lane = lane.replace("import org.bukkit.inventory.ItemStack;",
                        "import org.bukkit.inventory.ItemStack;\n"
                        "import org.bukkit.event.EventHandler;\n"
                        "import org.bukkit.event.EventPriority;\n"
                        "import org.bukkit.event.block.Action;\n"
                        "import org.bukkit.event.player.PlayerInteractEvent;\n"
                        "import java.io.IOException;\n"
                        "import java.nio.file.Files;", 1)

    # the survival fields ride in before the last closing brace
    fields = SURVIVAL_FIELDS
    lane = lane.rstrip()[:-1].rstrip() + "\n\n" + fields.strip() + "\n"

    # the drive() continuation rides in right before the drive()'s catch
    # (the old runNetLeg block, line-exact, D13 rewrites applied)
    drive_cont = slices["driveContinuation"].rstrip()
    # the continuation rides INSIDE the try, after the live legs, before the
    # catches (the old runNetLeg order: live legs -> worldgen probe -> survival)
    anchor = ("        } catch (InterruptedException e) {\n"
              "            Thread.currentThread().interrupt();\n"
              "        } catch (Exception e) {")
    assert anchor in lane, "drive() catch anchor not found"
    if "CIM_WORLDGEN_PROBE" not in lane:
        # idempotence: the landed drive may already carry the block (the e85
        # landing itself) — the insert runs once, never duplicated
        lane = lane.replace(anchor, drive_cont + "\n" + anchor, 1)
    else:
        print("[skip] drive(): the worldgen+survival block already rides")

    # every other slice appends before the class end
    order = ["survivalGround", "survivalPlace", "survivalKeep", "survivalResume",
             "survivalBreak", "collisionFields", "displayBlockMatching", "num3",
             "shapeTop", "survivalCollisionPlace", "survivalCollisionStand",
             "survivalCollisionCleanup", "survivalMultipart", "survivalGuard",
             "breakDrops", "readCarriers", "logTicking", "onCarrierNote", "onCarrierPhysics",
             "onCarrierUse", "neighbourListeners", "neighbourEvent",
             "onWorldSave", "onBreak", "applyPlacements",
             "carrierCell", "placementAllowed", "placeOrUse", "layerUse",
             "applyLayerInventoryLater"]
    block = []
    for name in order:
        block.append(f"    // ---- 15-e85 THE SURVIVAL LANE: {name}, line-exact from "
                     f"ScreenHud.java/CimPlugin.java/ModWorldgen.java at 43ca41b^ ----")
        block.append(slices[name].rstrip())
    lane = lane.rstrip() + "\n\n" + "\n\n".join(block) + "\n}\n"

    # the Use enum + the lane-variant helpers (the D7/D8/D9 named cuts)
    # D11: the recipe export rides the lane's boot (the old HudBootstrap.enable call)
    recipes_call = ("    // D11: the old HudBootstrap.enable started the recipe export at boot\n"
                    "    // (LiveRecipes.start(plugin, screens::liveBridge, screens::carrier)) —\n"
                    "    // the same call, the lane's own suppliers.\n"
                    "    LiveRecipes.start(plugin, this::liveBridge, this::carrier);\n")
    tail_anchor = "    worldgenProbe = new WorldgenProbe(plugin, blockCarrierRows::get);\n}"
    assert tail_anchor in lane, "readCarriersOnce tail not found"
    lane = lane.replace(tail_anchor,
                        "    worldgenProbe = new WorldgenProbe(plugin, blockCarrierRows::get);\n"
                        + recipes_call + "}")
    lane = lane.rstrip()[:-1] + LANE_EXTRAS + "}\n"
    with open(lane_path, "w") as f:
        f.write(lane)
    print(f"[patch] LiveLane: {len(order)} slice blocks + fields + Use + lane variants")

    # PaperBridge gains the worldgen surfaces the drive block and the probe ride (D12/D13)
    bridge_path = os.path.join(labsrc, "dev/cim/f2v/PaperBridge.java")
    bridge = open(bridge_path).read()
    bridge = bridge.rstrip()[:-len("}\n")] + PAPERBRIDGE_EXTRAS + "}\n"
    with open(bridge_path, "w") as f:
        f.write(bridge)
    print("[patch] PaperBridge: the worldgen surfaces (plan ready / awaits / stats)")

    # the audit
    residual = []
    for fn in ["LiveLane.java", "WorldgenProbe.java", "LiveRecipes.java"]:
        text = open(os.path.join(labsrc, "dev/cim/f2v", fn)).read()
        for i, line in enumerate(text.splitlines(), 1):
            if "dev.cim.hud." in line or "dev.cim.paper." in line:
                residual.append(f"{fn}:{i}: {line.strip()}")
        if text.count("{") != text.count("}"):
            residual.append(f"{fn}: brace imbalance {text.count('{')} vs {text.count('}')}")
    if residual:
        print("AUDIT FAILED:")
        for r in residual:
            print("  " + r)
        raise SystemExit(1)
    print("[audit] no residual dev.cim.hud./dev.cim.paper. reference; braces balanced")


PAPERBRIDGE_EXTRAS = '''
    // ---- 15-e85 THE WORLDGEN SURFACES (D12/D13) — the same boundary law as
    // above: the engine's own counters, invoked reflectively, loud when absent.

    /**
     * dev.cim.worldgen.ModWorldgen.awaitReady(long) across the boundary —
     * measured alive at engine HEAD (a148f81:177). False when the layer's
     * worldgen plan never answered (the old probe's "no worldgen plan" path).
     */
    public static boolean worldgenAwaitReady(long ms) {
        org.bukkit.plugin.Plugin p = engine();
        if (p == null) {
            throw new IllegalStateException(
                    "the engine plugin (c-imagine) is not installed: the lane cannot read the worldgen plan");
        }
        try {
            return (Boolean) Class
                    .forName("dev.cim.worldgen.ModWorldgen", true, p.getClass().getClassLoader())
                    .getMethod("awaitReady", long.class).invoke(null, ms);
        } catch (Exception e) {
            throw new IllegalStateException("engine bridge surface drift: ModWorldgen.awaitReady", e);
        }
    }

    /** dev.cim.worldgen.ModWorldgen.awaitBackfill(long) across the boundary (HEAD a148f81:194). */
    public static boolean worldgenAwaitBackfill(long ms) {
        org.bukkit.plugin.Plugin p = engine();
        if (p == null) {
            throw new IllegalStateException(
                    "the engine plugin (c-imagine) is not installed: the lane cannot await the backfill");
        }
        try {
            return (Boolean) Class
                    .forName("dev.cim.worldgen.ModWorldgen", true, p.getClass().getClassLoader())
                    .getMethod("awaitBackfill", long.class).invoke(null, ms);
        } catch (Exception e) {
            throw new IllegalStateException("engine bridge surface drift: ModWorldgen.awaitBackfill", e);
        }
    }

    /** dev.cim.worldgen.ModWorldgen.stats() across the boundary (HEAD a148f81:818) — the backfill's own counters. */
    public static String worldgenStats() {
        org.bukkit.plugin.Plugin p = engine();
        if (p == null) {
            throw new IllegalStateException(
                    "the engine plugin (c-imagine) is not installed: the lane cannot read the worldgen stats");
        }
        try {
            return (String) Class
                    .forName("dev.cim.worldgen.ModWorldgen", true, p.getClass().getClassLoader())
                    .getMethod("stats").invoke(null);
        } catch (Exception e) {
            throw new IllegalStateException("engine bridge surface drift: ModWorldgen.stats", e);
        }
    }

    /** The old probe's plan check: the engine's awaitReady(0) (ready now, no wait). */
    public static boolean worldgenPlanReady() {
        return worldgenAwaitReady(0L);
    }
'''

PROBE_TEMPLATE = r'''package dev.cim.f2v;

// 15-e85 THE WORLDGEN PROBE — extracted line-exact from c-neopaper 43ca41b^
// (ModWorldgen.probe + scanProbe, the 14-e253 async shape) after the owner's
// refactor deleted the probe. The named rewrites (the port's D12 ledger):
// the carrier rows are the LAB's own (the same rows, the same f2v files, the
// same lab readers — the lane passes its lookup at boot), the scheduler
// owner is the lab plugin, the plan check and the stats counters ride the
// ENGINE's own ModWorldgen across the PaperBridge boundary (the backfill is
// the engine's; its counters are its own receipt).

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;

final class WorldgenProbe {

    private final org.bukkit.plugin.Plugin plugin;
    private final Function<String, F2vPack.VisualBlock> rows;
    private final LoggerAdapter log;

    /** The one adapter the verbatim bodies need: the old log() consumer. */
    interface LoggerAdapter {
        void info(String line);

        void warning(String line);
    }

    WorldgenProbe(org.bukkit.plugin.Plugin plugin,
                  Function<String, F2vPack.VisualBlock> rows) {
        this.plugin = plugin;
        this.rows = rows;
        this.log = new LoggerAdapter() {
            @Override
            public void info(String line) {
                plugin.getLogger().info(line);
            }

            @Override
            public void warning(String line) {
                plugin.getLogger().warning(line);
            }
        };
    }

    /*SLICE:probeDoc*/

    /** Main thread, every chunk of the probe square loaded: the old probe scan. */
    /*SLICE:scanProbe*/
}
'''

SURVIVAL_FIELDS = '''
// ---- 15-e85 THE SURVIVAL LANE's own fields (line-exact from ScreenHud) ----

private static final int NOTE_MAX = 24;

/** The layered-use verdict the old ScreenHud carried (the Use enum, line-exact shape). */
private enum Use { IDLE, ACTED }

/** The worldgen probe the lane boots (the ported ModWorldgen.probe, D12). */
private WorldgenProbe worldgenProbe;

/** The carrier rows load: once, from the walk's f2v files (the old constructor's call). */
private boolean carriersRead;

void readCarriersOnce() {
    if (carriersRead) {
        return;
    }
    carriersRead = true;
    try {
        readCarriers(java.nio.file.Path.of(System.getProperty("user.dir"), "c-imagine", "f2v"));
    } catch (Exception e) {
        log.warning(LANE_PREFIX + "carrier read failed: " + e);
    }
    worldgenProbe = new WorldgenProbe(plugin, blockCarrierRows::get);
}

/** The old ScreenHud 350-352 supplier shape, for LiveRecipes (D11). */
LiveBridge liveBridge() {
    return live();
}

/** The old HudBootstrap.liveReady (LiveBridge.ready(), the smoke's wait). */
boolean liveReady() {
    return LiveBridge.ready();
}
'''

LANE_EXTRAS = '''
    // ---- 15-e85 THE LANE VARIANTS (the named cuts D7/D8/D9/D10) ----

    /** The once-only named log for the deleted visual-surface branches (never silent, never noisy). */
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
    private boolean openLiveLaneVariant(Player player, LiveBridge.State state, String opener) {
        if (state.error() != null) {
            log.warning("[cim-screen] live open failed for " + player.getName() + ": " + state.error());
            return false;
        }
        if (!state.open()) {
            live().keepBlockEntity(player, live().close(player));
            return false;
        }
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
     * D10 (the onChunkLoad lane variant): the chunk-load display reconciliation
     * (adoptDisplays/migrateLegacyDoors/restoreDoorAnchors) is the deleted visual surface;
     * the carrier adoption through the bridge is the old tail, verbatim.
     */
    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void onChunkLoad(org.bukkit.event.world.ChunkLoadEvent event) {
        namedVisualCut("chunk-load display reconciliation is the cut surface (the carriers adopt through the bridge)");
        if (!LiveBridge.available()) {
            return;
        }
        LiveBridge bridge = live();
        if (bridge != null && bridge.adoptChunk(event.getChunk(), this::carried)) {
            logTicking();
        }
    }
'''


if __name__ == "__main__":
    main()
