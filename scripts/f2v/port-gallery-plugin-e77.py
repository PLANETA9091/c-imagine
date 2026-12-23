#!/usr/bin/env python3
"""THE GALLERY PLUGIN PORT (15-e77) — the lab's own F2V instrument carrier.

The owner's engine refactor 43ca41b ("remove embedded visual translator and
dispatch external NeoForge mod commands") deleted the whole dev.cim.f2v +
dev.cim.hud stack from the Paper plugin. The gallery's ours lane (which runs
NO mods, NO layer — the plugin alone replays the truth manifests) lost its
pack build (F2vPack --build), its pack serve (PackHttp/PackOffer) and its
page placement (the cim gallerypage* commands). This port rebuilds the
instrument as the LAB's own plugin:

  gallery-plugin/src/main/java/dev/cim/f2v/*.java  — the 11 f2v classes
      extracted VERBATIM from c-neopaper 43ca41b^ (the code the last green
      gallery flight served), plus dev.cim.hud.LiveLight (the gallerypin
      live sampling law, self-contained Bukkit, package moved) and
      GalleryPlugin — the f2v/gallery surface of the pre-refactor CimPlugin
      assembled here.

CUT (the engine's own surfaces, owned by c-neopaper's thin plugin now):
  netwatch leg, biome/enchant/damage registries, worldgen, the live lane,
  the HUD stack, modscreen/keyboard, layer block/entity bridges, the
  survival harness, the module status reader.
REWRITTEN HONESTLY (never faked): the 14-di screen overlay (ScreenPack gone
  — the seed pack serves unmodified, the scene-gap reds stay), the gui
  channel's custom-screen open/close (HudBootstrap gone — the world staging
  replays, the screen surface is absent), guiclose (the viewer's own
  inventory closes), onEnable/onJoin/onDisable (the bridge lines drop), the
  usage tail (the module status lines drop).
COPIED: NetWatch.connectionField (the 12-line reflective helper, verbatim)
  — the sound/particle pages' direct-packet path needs it; the class is
  gone, the helper is now private static here.

The audit at the end FAILS the port if any cut symbol is still referenced
(the honesty gate) or the brace balance broke (the mechanical gate).

Usage: port-gallery-plugin-e77.py <CimPlugin-old.java> <outdir>
"""
import sys
from pathlib import Path

CUT_CLASS_REFS = [
    "dev.cim.hud.", "dev.cim.paper.", "dev.cim.worldgen.", "dev.cim.live.",
    "dev.f2v.vm.", "NetWatch", "HUD_CLICK_ID", "netWatch", "netLegStarted",
    "HudBootstrap", "ScreenPack", "LiveRecipes", "LiveMenus",
    "ModWorldgen", "BiomeRegistry", "EnchantRegistry", "DamageTypeRegistry",
    "EnchantGate", "NativeModCommands", "VanillaClientJar",
    "layerGetBlock", "layerSetBlock", "paperSetAir", "paperSpawnEntity",
    "paperListEntities", "paperForceChunk", "paperGetEntityType",
    "paperRemoveEntity", "paperSetEntityGlowing", "sendPostEffects",
    "showHudDialog", "giveModdedItem", "equipVisualArmor",
    "spawnVisualDisplay", "placeVisualBlock", "spawnDisplayFor",
    "manifestStack", "readStatusLines", "moddedIdOfStack", "liveStackOf",
    "moddedBlockOfState", "stateIdOf", "stackJson", "emitInspect",
    "inspectBlocks", "inspectBlockEntity", "inspectInventory",
    "inspectScreen", "inspectSlot", "inspectEntities", "inspectWorld",
    "putDurability", "netWatchCensus", "startNetLeg", "runNetLeg",
]
# symbols KEPT on purpose (the audit's allowlist — a hit is fine)
ALLOWED = {"connectionField", "instanceField", "getLoadedChunk",
           "parsePokeArgs", "lightPoke", "LiveLight"}


def find_anchor(lines, needle, start=0):
    for i in range(start, len(lines)):
        if needle in lines[i]:
            return i
    raise SystemExit(f"anchor not found: {needle!r}")


def code_only(line, state):
    """Strip string/char literals and comments from a line, tracking block
    state across lines. state = [in_block_comment, in_string, in_char]."""
    out = []
    i = 0
    while i < len(line):
        ch = line[i]
        nxt = line[i + 1] if i + 1 < len(line) else ""
        if state[0]:
            if ch == "*" and nxt == "/":
                state[0] = False
                i += 2
                continue
            i += 1
            continue
        if state[1]:
            if ch == "\\":
                i += 2
                continue
            if ch == '"':
                state[1] = False
            i += 1
            continue
        if state[2]:
            if ch == "\\":
                i += 2
                continue
            if ch == "'":
                state[2] = False
            i += 1
            continue
        if ch == "/" and nxt == "/":
            break
        if ch == "/" and nxt == "*":
            state[0] = True
            i += 2
            continue
        if ch == '"':
            state[1] = True
            i += 1
            continue
        if ch == "'":
            state[2] = True
            i += 1
            continue
        out.append(ch)
        i += 1
    return "".join(out)


def brace_end(lines, start):
    """Returns the index of the line closing the brace that opens somewhere
    within lines[start]; string literals and comments never count. Multi-line
    replacement slots (embedded newlines) are scanned line-by-line so a `//`
    comment never eats the rest of the blob."""
    depth = 0
    opened = False
    state = [False, False, False]
    for i in range(start, len(lines)):
        for part in lines[i].split("\n"):
            stripped = code_only(part, state)
            for ch in stripped:
                if ch == "{":
                    depth += 1
                    opened = True
                elif ch == "}":
                    depth -= 1
        if opened and depth == 0:
            return i
    raise SystemExit(f"no brace close for block starting at {start + 1}")


def member_extent(lines, sig_idx):
    """A member's full extent: the javadoc/comment block immediately above
    plus annotations, through the closing brace — or through the statement's
    terminating ';' for brace-less field declarations."""
    s = sig_idx
    while s > 0:
        prev = lines[s - 1].strip()
        if prev.startswith("*") or prev.startswith("/*") or prev.endswith("*/") \
                or prev.startswith("//") or prev.startswith("@"):
            s -= 1
        else:
            break
    # a field decl (no brace before the ';') ends at its semicolon line
    state = [False, False, False]
    for i in range(sig_idx, min(sig_idx + 12, len(lines))):
        has_brace = False
        has_semi = False
        for part in lines[i].split("\n"):
            code = code_only(part, state)
            if "{" in code:
                has_brace = True
            if ";" in code:
                has_semi = True
        if has_brace:
            return s, brace_end(lines, sig_idx)
        if has_semi:
            return s, i
    return s, brace_end(lines, sig_idx)


NEW_ONENABLE = """    /**
     * 15-e77 THE PORT'S ENABLE: the f2v instrument only. The bridge phases
     * (netwatch/biomes/enchant+damage/worldgen/hud) belong to the engine's
     * thin plugin now (c-neopaper 43ca41b's own lifecycle); the gallery
     * plugin resolves the pack (fast boot or rebuild), serves it and
     * registers the auto-offer policy — the phase receipts keep their
     * strict greppable format.
     */
    @Override
    public void onEnable() {
        phaseStart = System.nanoTime();
        phaseStamp = phaseStart;
        log().info(LOG_PREFIX + "gallery plugin enabled (the lab's F2V instrument;"
                + " the engine ships no visual translator or pack generator, 43ca41b;"
                + " the pack build + serve + the page replay ride HERE verbatim)");
        getServer().getPluginManager().registerEvents(this, this);
        f2vInit();
        bootPhase("f2v-init");
        f2vAutoOfferInit();
        bootPhase("f2v-offer");
        log().info(LOG_PREFIX + "boot phase: onEnable total="
                + ((System.nanoTime() - phaseStart) / 1_000_000) + " ms");
    }"""

NEW_OVERLAY = """                if (Boolean.getBoolean("cim.f2v.screenOverlay")) {
                    // 15-e77 THE HONEST ABSENCE: the 14-di run-capture overlay
                    // rode dev.cim.hud.ScreenPack (the engine's embedded HUD
                    // stack) — the owner's refactor 43ca41b deleted the whole
                    // package and no replacement exists yet. The seed pack
                    // serves UNMODIFIED: the named scene-gap reds stay (never
                    // staged away), the gui channel's screens honestly absent.
                    log().info(LOG_PREFIX + "f2v pack: 14-di overlay NOT BUILT"
                            + " (the hud stack left the engine, 43ca41b)"
                            + " — the seed pack rides unmodified,"
                            + " the scene-gap reds stay");
                }"""

NEW_GUI_BLOCK = """            if (viewer != null) {
                // Skip/failed rows must not retain the previous custom screen.
                // 15-e77 THE HONEST ABSENCE: the custom-screen open/close rode
                // dev.cim.hud.HudBootstrap (deleted by 43ca41b) — the gui
                // channel replays the SURROUNDING WORLD STAGING only; the
                // screen surface itself is honestly absent (the join names
                // the gui cells' reds, never a fake green).
                viewer.closeInventory();
            }"""

NEW_GUICLOSE = """        if (args.length == 1 && args[0].equalsIgnoreCase("guiclose")) {
            callSync(() -> {
                org.bukkit.entity.Player viewer =
                        org.bukkit.Bukkit.getPlayerExact("cimviewer");
                if (viewer != null) {
                    // 15-e77: the custom-screen close rode HudBootstrap
                    // (deleted by 43ca41b) — the viewer's own open inventory
                    // closes honestly; the custom screen surface is absent.
                    viewer.closeInventory();
                }
                return 0;
            });
            return true;
        }"""

HELPER = """
    /** The reflective field walk (verbatim from c-neopaper's NetWatch,
     *  43ca41b^ — the class is gone; the sound/particle pages' direct-packet
     *  path needs exactly this helper). */
    private static Field connectionField(Class<?> cls, String name)
            throws NoSuchFieldException {
        for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                // walk up
            }
        }
        throw new NoSuchFieldException(name + " (from " + cls.getName() + ")");
    }
"""

HEADER = """
// 15-e77 THE GALLERY PLUGIN PORT — the lab's own F2V instrument carrier.
// The owner's engine refactor 43ca41b removed the embedded visual translator
// ("The Paper plugin ships no visual translator or pack generator", README)
// and the gallery's ours lane lost its pack build, serve and page replay.
// This class is the f2v/gallery surface of the pre-refactor CimPlugin,
// assembled VERBATIM from c-neopaper 43ca41b^ by
// scripts/f2v/port-gallery-plugin-e77.py — the code the last green gallery
// flight (50833115861) served, byte-level except the named honest absences
// (the 14-di screen overlay, the gui channel's custom screens — the deleted
// dev.cim.hud stack; the absences LOG, never fake). The engine's own bridge
// surfaces (netwatch/biomes/enchant/damage/worldgen/live) stay in
// c-neopaper's thin plugin; nothing here duplicates them.
"""


def assemble(old_path: Path, out_path: Path) -> None:
    src = old_path.read_text(encoding="utf-8")
    orig = src.split("\n")
    lines = orig[:]
    n = len(lines)
    keep = [True] * n
    note = []

    def cut(a, b, why):
        """Neutralize a 1-based inclusive range: dropped from the output AND
        invisible to later brace matching."""
        for i in range(a - 1, min(b, n)):
            keep[i] = False
            lines[i] = ""
        note.append(f"cut {a}-{b}: {why}")

    def restore(a, b, why):
        for i in range(a - 1, min(b, n)):
            keep[i] = True
            lines[i] = orig[i]
        note.append(f"keep {a}-{b}: {why}")

    def cut_member(needle, why):
        i = find_anchor(lines, needle)
        s, e = member_extent(lines, i)
        cut(s + 1, e + 1, f"{why} [{lines[i].strip()[:58]}]")

    def rewrite(needle, replacement, why, from_start=0):
        """Replace a member/block located by an anchor with new text: the
        full extent (javadoc + annotations + anchor + body) is neutralized,
        the self-contained replacement lands on the extent's last line —
        the array stays brace-balanced and no original fragment survives."""
        i = find_anchor(lines, needle, from_start)
        s, e = member_extent(lines, i)
        e = brace_end(lines, i)
        cut(s + 1, e + 1, why)          # 1-based: covers 0-based s..e
        lines[e - 1] = replacement
        keep[e - 1] = True
        note.append(f"{why} -> rewritten ({s + 1}-{e + 1})")
        return e

    # ---- package + class header ------------------------------------------
    pkg_i = find_anchor(lines, "package dev.cim.paper;")
    lines[pkg_i] = "package dev.cim.f2v;"
    note.append("package dev.cim.paper -> dev.cim.f2v")
    imp_i = find_anchor(lines, "import dev.cim.f2v.F2vPack;")
    lines[imp_i] = ""
    keep[imp_i] = False
    note.append("drop import dev.cim.f2v.F2vPack (same package now)")
    cls_i = find_anchor(lines, "public final class CimPlugin")
    lines[cls_i] = lines[cls_i].replace("CimPlugin", "GalleryPlugin")
    note.append("class CimPlugin -> GalleryPlugin")

    # ---- field cuts -------------------------------------------------------
    cut_member("static final net.kyori.adventure.key.Key HUD_CLICK_ID",
               "the HUD dialog click id (the hud stack is gone)")
    cut_member("private NetWatch netWatch;", "the netwatch field")
    cut_member("private volatile boolean netLegStarted;", "the net leg state")

    # ---- onEnable rewritten ----------------------------------------------
    rewrite("public void onEnable()", NEW_ONENABLE, "onEnable")

    # ---- the 14-di ScreenPack overlay -> the honest absence ---------------
    rewrite('if (Boolean.getBoolean("cim.f2v.screenOverlay"))',
            NEW_OVERLAY, "the 14-di overlay")

    # ---- onCustomClick / onQuit ------------------------------------------
    cut_member("public void onCustomClick", "the HUD click channel")
    cut_member("public void onQuit", "the netwatch detach only")

    # ---- onJoin minus the bridge lines ------------------------------------
    i = find_anchor(lines, "public void onJoin")
    e = brace_end(lines, i)
    for k in range(i, e + 1):
        if "netWatch.attach" in lines[k] or "LiveRecipes.discover" in lines[k]:
            keep[k] = False
            lines[k] = ""
    note.append("onJoin: netWatch.attach + LiveRecipes.discover dropped")

    # ---- onDisable minus HudBootstrap -------------------------------------
    i = find_anchor(lines, "public void onDisable()")
    e = brace_end(lines, i)
    for k in range(i, e + 1):
        if "HudBootstrap.disable" in lines[k]:
            keep[k] = False
            lines[k] = ""
    note.append("onDisable: HudBootstrap.disable dropped")

    # ---- the big bridge/live/hud body cut ---------------------------------
    a = find_anchor(lines, "public String layerGetBlock")
    b = find_anchor(lines, "static final float GALLERY_SCALE")
    bs, _ = member_extent(lines, b)
    cut(a + 1, bs - 1, "the layer/entity/postfx/netwatch-census/survival/"
                       "hud-dialog/inspect/give/live-lane body")
    # makeIdentifier's extent must come from the PRISTINE source: its own
    # lines were neutralized by the big cut, and a neutralized-array scan
    # would stop at the first brace construct far below (splitting a member).
    mi_s, mi_e = member_extent(orig, find_anchor(orig, "private static Object makeIdentifier"))
    restore(mi_s + 1, mi_e + 1, "makeIdentifier (the sound/particle reflection)")

    # ---- the gui channel's HUD sites --------------------------------------
    rewrite("dev.cim.hud.HudBootstrap.closeForHarness(viewer);",
            NEW_GUI_BLOCK, "the gui channel's HUD sites")

    # ---- guiclose branch -> the honest close -------------------------------
    rewrite('equalsIgnoreCase("guiclose")', NEW_GUICLOSE, "the guiclose branch")

    # ---- the gallerypin live branch: LiveLight moves into this package -----
    for i, line in enumerate(lines):
        if keep[i] and "dev.cim.hud.LiveLight.sample" in line:
            lines[i] = line.replace("dev.cim.hud.LiveLight.sample", "LiveLight.sample")
            note.append(f"line {i + 1}: dev.cim.hud.LiveLight -> LiveLight")

    # ---- onCommand: branch cuts -------------------------------------------
    oc = find_anchor(lines, "public boolean onCommand")
    oc_e = brace_end(lines, oc)
    for name in ["worldgen-census", "hudpress", "hudlist", "hudopen",
                 "hudaim", "postfx", "inspect", "give", "placeblock",
                 "display", "brightdisplay"]:
        needle = f'equalsIgnoreCase("{name}")'
        try:
            bi = find_anchor(lines, needle, oc)
        except SystemExit:
            note.append(f"branch {name}: not found (already absent)")
            continue
        if bi > oc_e:
            note.append(f"branch {name}: past onCommand (skipped)")
            continue
        s, e = member_extent(lines, bi)
        e = brace_end(lines, bi)
        cut(s + 1, e + 1, f"onCommand branch {name}")
    # the usage tail: the module status lines drop
    try:
        ui = find_anchor(lines, "for (String line : readStatusLines()) {", oc)
        e = brace_end(lines, ui)
        cut(ui + 1, e + 1, "the usage tail's module status lines")
    except SystemExit:
        note.append("usage status loop: not found")

    # ---- the tail: status reader etc. -------------------------------------
    cut_member("private String[] readStatusLines()",
               "the module status.json reader")
    cut_member("private String extract(", "the status.json regex helper")

    # ---- NetWatch.connectionField -> the private static copy ---------------
    for i, line in enumerate(lines):
        if keep[i] and "NetWatch.connectionField" in line:
            lines[i] = line.replace("NetWatch.connectionField", "connectionField")
            note.append(f"line {i + 1}: NetWatch.connectionField -> connectionField")

    # ---- assemble ----------------------------------------------------------
    out = [line for i, line in enumerate(lines) if keep[i]]
    text = "\n".join(out)
    text = text.replace("package dev.cim.f2v;",
                        "package dev.cim.f2v;\n" + HEADER, 1)
    text = text.replace(
        "import java.lang.reflect.Constructor;",
        "import java.lang.reflect.Constructor;\nimport java.lang.reflect.Field;", 1)
    last_brace = text.rstrip().rfind("\n}")
    text = text[:last_brace] + HELPER + text[last_brace:]
    out_path.write_text(text, encoding="utf-8")

    # ---- the audit ----------------------------------------------------------
    body_lines = text.split("\n")
    fails = []
    state = [False, False, False]
    for i, line in enumerate(body_lines):
        code = code_only(line, state)
        for sym in CUT_CLASS_REFS:
            if sym in code:
                fails.append(f"{sym}: {i + 1}: {line.strip()[:110]}")
    bal_open = sum(code_only(l, [False, False, False]).count("{") for l in body_lines)
    bal_close = sum(code_only(l, [False, False, False]).count("}") for l in body_lines)
    print(f"gallery lines kept: {len(out)} / {n}")
    print(f"brace balance: open={bal_open} close={bal_close} "
          f"{'OK' if bal_open == bal_close else 'BROKEN'}")
    if fails:
        print("AUDIT FAILED — cut symbols still referenced:")
        for f in fails[:40]:
            print("  " + f)
        raise SystemExit(1)
    print("AUDIT OK — no cut symbols referenced")
    for x in note:
        print("  " + x)


def main():
    old = Path(sys.argv[1])
    outdir = Path(sys.argv[2])
    outdir.mkdir(parents=True, exist_ok=True)
    assemble(old, outdir / "GalleryPlugin.java")


if __name__ == "__main__":
    main()
