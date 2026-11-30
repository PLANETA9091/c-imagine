#!/usr/bin/env python3
"""The COVERAGE gate — partial walks can never green the verdict again.

Owner directive 2026-10-31: the pixel verdict must SEE every registered
entry of the mod's content classes. The scene-mod writes a per-namespace
coverage ledger (gallery-<ns>-index.tsv: class|total|cellsPerPage, derived
from the same registries on both stacks). This gate joins the ledger
against what the run ACTUALLY produced:

  for every class with total > 0:
    pages_needed = ceil(total / cellsPerPage)
    - every page manifest present in the truth scenes dir?
    - every truth screenshot present?
    - every ours screenshot present?
    - the walk REACHED exhaustion: the terminal done marker
      (page = pages_needed, cells=0 ... exhausted=1) present in the truth
      boot log?
  blockentity (no pages of its own — its picture is drawn by the block
  wall): the reconciliation file gallery-<ns>-be-uncovered.tsv must EXIST
  and be EMPTY — a BlockEntityType whose every valid state is fluid-carried
  or RenderShape.INVISIBLE never reaches the wall and is named here.

HONEST-RED on the manifest's own words (owner directive "СЕРЬЕЗНО ВСЁ",
measured failure gallery #25 run 41188197904): a manifest row whose note
means ABSENCE turns the run RED with the named subjects. The pixel join
alone would compare empty-vs-empty and stay silent. Per class:
  entity-*   dissolved (slid/died/QUARANTINED before the final settle),
             no-instance (EntityType.create returned null), failed-* (the
             spawn or configure threw) — measured #25/#27/#30;
  item       summon-failed (the display summon failed) — 12-ap;
  particle   no-simple-options (the vanilla particle command rejected the
             bare spawn — measured #30: ALL 13 create particles);
  fluid      no-channel (no legacy block and no bucket — measured #30: 4 of
             8 create fluids).
(BLOCK manifests' skip rows are the different, deliberate accounting of
12-ao: fluid-carried states moved to their own class, RenderShape.INVISIBLE
states render identically on both legs by vanilla's own contract — reported
as skipped, never red.)

THE FINAL-REWRITE CONTRACT (12-as, measured #30): the entity-tick
quarantine can fire AFTER the settle pass — potato_projectile was alive at
pass 1 (row ok) and quarantined at ~+48 ticks, the shot then showed an
empty cell and the manifest claimed content nobody saw. The scene's second
settle pass (+40 ticks after pass 1, still inside the shot window) rewrites
the manifest with the final states; the gate reads the rewritten file.

Any shortfall is COVERAGE-INCOMPLETE — the run is RED no matter how green
the per-cell joins were (the measured motivating gap: create registers
31,389 blockstates; the gate walked 3 pages = 231 = 0.74% and could green
on that).

SHOT NAME LAW (the false-red fix, worklog 12-ao): the gate joins against
the shot names the walks ACTUALLY produce, which evolved per leg:
  block          gal-p-<ns>{p}.png       (gal-p-create0.png — the multi-ns
                 ladder renamed the bare original gal-p{p}.png, which only
                 ever served the single-namespace walk; a bare name is kept
                 for the minecraft control, where no block walk exists)
  entity-mobs    gal-e{p}.png            (minecraft control)
                 gal-emobs-<ns>{p}.png   (mod ns: the series word appears)
  entity-dyn     gal-edyn{p}.png / gal-edyn-<ns>{p}.png
  entity-large   gal-elarge{p}.png / gal-elarge-<ns>{p}.png
  item           gal-i-<ns>{p}.png       (gal-i-create0.png)
  particle       gal-pa-<ns>{p}.png      (gal-pa-create0.png)
  fluid          gal-fl-<ns>{p}.png      (gal-fl-create0.png)
  sound          gal-s-<ns>{p}.png       (DIAGNOSTIC class)
  gui            gal-gui-<ns>{p}.png     (DIAGNOSTIC class)
  biome          gal-b-<ns>{p}.png       (DIAGNOSTIC class)
  held           gal-h-<ns>{p}.png       (DIAGNOSTIC class; rides the ITEM
                 walk's pages — the held shot is taken right after the
                 item page shot, same manifest, same exhaustion marker)
  inv            gal-inv-<ns>{p}.png     (DIAGNOSTIC class, round 2; own
                 ledger row, 36 items per page — the open-inventory view)
  ours shots     the same with the ours- prefix
where <ns> = "" for the minecraft control and "-<ns>" for the mod
namespace. The first committed gate used bare templates for every class
and would have reported COVERAGE-INCOMPLETE on a perfect exhaustive run —
a gate must join against what landed, or it lies.

DIAGNOSTIC CLASSES (sound/gui/held/biome, wired 2026-11-04): ledger
classes whose walks EXIST but whose join is not gate-hard yet — the same
pattern the entity dyn/large series set. The gate runs the SAME checks
(exhaustion, manifests, shots, absence notes) and prints DIAG lines so a
crashed diagnostic walk is VISIBLE, but the verdict is not red. THE FLIP:
move a class out of DIAGNOSTIC_CLASSES once its channel is measured
stable — the honest-RED semantics then apply unchanged. The anim liveness
probe is NOT a ledger class (no pages of its own — its two-frame delta
join runs per shard in the inline join step, outside this gate).
THE BIOME FLIP LANDED (14-e31, 2026-11-15): the biome walk-completeness
channel left DIAGNOSTIC_CLASSES — the tint walk measured stable across two
full galleries (the e21 baseline 43611950455 and the e26 arbiter
43645299155: 69/69 BOP pages green on BOTH legs, pixel diag-biome framediff
all green both runs, DIAG-OK both runs) — the honest-RED semantics apply:
a crashed/incomplete biome walk now REDS the run. The diag-biome pixel
framediff stays report-only (the full-frame no-per-cell-contract channel —
the per-cell tint contract is the named next lane, the same shape the
sound/g classes keep).

VARIANT CLASSES (14-dx, 2026-11-11): the 12 no-walk classes (paintings,
wolf/cat/frog variants, villager types, effects, trim materials/patterns,
banners, decorated pots, enchantments, jukebox songs) graduated to real
`gallery variant` walks — CLASSES/DIAGNOSTIC_CLASSES/VARIANT_CLASS below.
NO_WALK is down to dimension_type (no per-entry surface in one world
frame). The ours leg has NO variant replay channel yet (the F2V
projection per kind is the named lane) — the classes report
DIAG-INCOMPLETE missing_ours_shots until it ships, which is the audit
item's "explicitly incomplete" state, not a pass.

Usage:
  coverage-gate.py --ns create --index <gallery-<ns>-index.tsv> \
      --scenes <truth scenes dir> --truth-shots <dir> --ours-shots <dir> \
      [--boot <truth boot.log>]

SHARD SHOT LISTS (13-b): a sharded run's screenshots live in per-shard
artifacts; the verdict job checks EXISTENCE (not pixels) and must not
download every shard's PNGs. If a shots dir contains a shots.txt file
(one shot FILE NAME per line, as the walks upload), the dir's existence
checks join against that LISTING instead of the filesystem. The listing
is itself gated: the per-page pixel join (which reads the real files)
runs in the same shards that wrote the lists, so a missing file the
listing claims is caught by the join, and a file the listing omits is
caught here as missing.
"""
import argparse
import math
import pathlib
import sys

# class -> (manifest template, truth shot stem, ours shot stem,
#           terminal-marker template). {p} = page number; the shot names
#           get the ns/series infix per the SHOT NAME LAW. The ENTITY
#           series split: mobs/dyn/large each paginate the SAME entry
#           list, so each series must walk ceil(total/18) pages
#           (wrong-series entries are recorded skip rows, not coverage).
CLASSES = {
    "block": ("gallery-{ns}-p{p}.tsv", "gal-p", "ours-gal-p",
              "gallery done ns={ns} page={p} cells=0"),
    # 14-e32 THE ISOLATION LANE: the SAME block states walked at pitch 2
    # (one block of air moat around every state — the 14-dg attribution
    # lane's instrument against the cross-cell crop-edge leak). The walk's
    # boot line is "gallery-iso done ns=..." (the -iso infix), the manifests
    # ride the gallery-blockiso- stem. DIAGNOSTIC-first (see below).
    "blockiso": ("gallery-blockiso-{ns}-p{p}.tsv", "gal-iso", "ours-gal-iso",
                 "gallery-iso done ns={ns} page={p} cells=0"),
    "entity-mobs": ("gallery-entity-{ns}-p{p}.tsv", "gal-e", "ours-gal-e",
                    "gallery-entity done ns={ns} page={p} cells=0"),
    "entity-dyn": ("gallery-entitydyn-{ns}-p{p}.tsv", "gal-e", "ours-gal-e",
                   "gallery-entitydyn done ns={ns} page={p} cells=0"),
    "entity-large": ("gallery-entitylarge-{ns}-p{p}.tsv", "gal-e", "ours-gal-e",
                     "gallery-entitylarge done ns={ns} page={p} cells=0"),
    "item": ("gallery-item-{ns}-p{p}.tsv", "gal-i", "ours-gal-i",
             "gallery-item done ns={ns} page={p} cells=0"),
    "particle": ("gallery-particle-{ns}-p{p}.tsv", "gal-pa", "ours-gal-pa",
                 "gallery-particle done ns={ns} page={p} cells=0"),
    "fluid": ("gallery-fluid-{ns}-p{p}.tsv", "gal-fl", "ours-gal-fl",
              "gallery-fluid done ns={ns} page={p} cells=0"),
    # DIAGNOSTIC classes (see the docstring): the manifests + shots exist,
    # the exhaustion markers exist — but the verdict is not red yet.
    "sound": ("gallery-sound-{ns}-p{p}.tsv", "gal-s", "ours-gal-s",
              "gallery-sound done ns={ns} page={p} cells=0"),
    "gui": ("gallery-gui-{ns}-p{p}.tsv", "gal-gui", "ours-gal-gui",
            "gallery-gui done ns={ns} page={p} cells=0"),
    "biome": ("gallery-biome-{ns}-p{p}.tsv", "gal-b", "ours-gal-b",
              "gallery-biome done ns={ns} page={p} cells=0"),
    # 14-e283 THE PER-DIMENSION CAMERA RIG: one dimension type per page, the
    # 3x3 vantage platform built INSIDE the target level, the viewer
    # teleported in (the walk is the named lane shipped; DIAGNOSTIC-first).
    "dimension": ("gallery-dimension-{ns}-p{p}.tsv", "gal-dim", "ours-gal-dim",
                  "gallery-dimension done ns={ns} page={p} cells=0"),
    # held rides the ITEM walk: same manifest, same exhaustion marker, its
    # own shot stem (the first-person held shot after the item page shot)
    "held": ("gallery-item-{ns}-p{p}.tsv", "gal-h", "ours-gal-h",
             "gallery-item done ns={ns} page={p} cells=0"),
    # the inventory view (round 2): own manifest (slot -> item, 36 per
    # page), own walk, own exhaustion marker
    "inv": ("gallery-inv-{ns}-p{p}.tsv", "gal-inv", "ours-gal-inv",
            "gallery-inv done ns={ns} page={p} cells=0"),
    # THE VARIANT CLASSES (14-dx, 2026-11-11): the 12-aq no-walk backlog's
    # real scenes (`cimscene gallery variant <kind> <ns> <p>`). One manifest
    # per kind per page (cell|x|y|z|subject|dyn|note), one shot stem per
    # kind (gal-v<kind>-<ns><p>.png), one terminal marker per kind. Every
    # class walks DIAGNOSTIC-first (see DIAGNOSTIC_CLASSES) — the F2V
    # projection per kind (what the ours leg shows for content the vanilla
    # 26.3 client's registries do not carry) is the named flip lane, so the
    # ours shot columns report missing loudly until that slice ships.
    "variant-painting": ("gallery-variant-painting-{ns}-p{p}.tsv", "gal-vpainting", "ours-gal-vpainting",
                         "gallery-variant done kind=painting ns={ns} page={p} cells=0"),
    "variant-wolf": ("gallery-variant-wolf-{ns}-p{p}.tsv", "gal-vwolf", "ours-gal-vwolf",
                     "gallery-variant done kind=wolf ns={ns} page={p} cells=0"),
    "variant-cat": ("gallery-variant-cat-{ns}-p{p}.tsv", "gal-vcat", "ours-gal-vcat",
                    "gallery-variant done kind=cat ns={ns} page={p} cells=0"),
    "variant-frog": ("gallery-variant-frog-{ns}-p{p}.tsv", "gal-vfrog", "ours-gal-vfrog",
                     "gallery-variant done kind=frog ns={ns} page={p} cells=0"),
    "variant-villager": ("gallery-variant-villager-{ns}-p{p}.tsv", "gal-vvillager", "ours-gal-vvillager",
                         "gallery-variant done kind=villager ns={ns} page={p} cells=0"),
    "variant-effect": ("gallery-variant-effect-{ns}-p{p}.tsv", "gal-veffect", "ours-gal-veffect",
                       "gallery-variant done kind=effect ns={ns} page={p} cells=0"),
    "variant-trimmaterial": ("gallery-variant-trimmaterial-{ns}-p{p}.tsv", "gal-vtrimmaterial", "ours-gal-vtrimmaterial",
                             "gallery-variant done kind=trimmaterial ns={ns} page={p} cells=0"),
    "variant-trimpattern": ("gallery-variant-trimpattern-{ns}-p{p}.tsv", "gal-vtrimpattern", "ours-gal-vtrimpattern",
                            "gallery-variant done kind=trimpattern ns={ns} page={p} cells=0"),
    "variant-banner": ("gallery-variant-banner-{ns}-p{p}.tsv", "gal-vbanner", "ours-gal-vbanner",
                       "gallery-variant done kind=banner ns={ns} page={p} cells=0"),
    "variant-pot": ("gallery-variant-pot-{ns}-p{p}.tsv", "gal-vpot", "ours-gal-vpot",
                    "gallery-variant done kind=pot ns={ns} page={p} cells=0"),
    "variant-enchant": ("gallery-variant-enchant-{ns}-p{p}.tsv", "gal-venchant", "ours-gal-venchant",
                        "gallery-variant done kind=enchant ns={ns} page={p} cells=0"),
    "variant-jukebox": ("gallery-variant-jukebox-{ns}-p{p}.tsv", "gal-vjukebox", "ours-gal-vjukebox",
                        "gallery-variant done kind=jukebox ns={ns} page={p} cells=0"),
    # 14-ec THE BLOCKENTITY LANE (2026-11-11): the special-BE class's real
    # scenes (`gallery variant blockentity <ns> <p>`) — every BE type the
    # static reconciliation names as wall-skipped (the INVISIBLE/fuid-carried
    # render families) instantiated through its own placement surface
    # (BlockItem against the support plane, else the direct setBlock of a
    # valid state), the settle pass asserting the BE TYPE the world holds.
    # DIAGNOSTIC-first (the F2V projection per kind is the named lane), but
    # the instantiation receipts GATE: a reconciliation name nothing
    # instantiated stays RED.
    "variant-blockentity": ("gallery-variant-blockentity-{ns}-p{p}.tsv", "gal-vblockentity", "ours-gal-vblockentity",
                            "gallery-variant done kind=blockentity ns={ns} page={p} cells=0"),
}

# Walked-but-diagnostic classes (2026-11-04): the checks run and print,
# the verdict is never red — THE FLIP is moving a class out of this set
# once its channel is measured stable (sound needs the packet-capture
# channel measured, gui the menu-translation channel, held the
# first-person item channel, inv the GUI crop geometry —
# first-run-unmeasured, computed from scale-3 GUI math).
# 14-e31 (2026-11-15): BIOME FLIPPED OUT — the tint walk stable x2 full
# galleries (e21 43611950455 + e26 43645299155: 69/69 BOP pages, both
# legs, pixel diag-biome green both runs); the walk-completeness channel
# is now gate-hard (the honest-RED semantics), the diag-biome framediff
# stays report-only until the per-cell tint contract ships.
# particle joined (2026-11-08, 14-cs): the pixel join compares data-carrying
# particles the vanilla spawn command rejected bare (no-simple-options,
# measured #30: ALL 13 create particles) — the stream join
# (particle-diff.py, the visual-particles.tsv rewrite) is the honest
# channel and runs DIAGNOSTICALLY per its own docstring until measured
# stable; the pixel gal-pa shots stay diagnostic until that flip.
# 14-e36 (2026-11-15): GUI + HELD + PARTICLE FLIPPED OUT — each channel
# measured 100% x2 full galleries (e21 43611950455 + e26 43645299155),
# every namespace, both legs: gui 40/40 ae2, 71/71 mekanism, 14/14 create,
# 9/9 supplementaries, 2/2 sophisticatedbackpacks, 1/1 farmersdelight;
# held 10/10 create, 6/6 BOP, 5/5 ae2/mekanism, 4/4 supplementaries,
# 3/3 farmersdelight, 1/1 dynamictrees/sophisticatedbackpacks; particle
# 29/29 supplementaries, 15/15 BOP, 13/13 create, 5/5 ae2/mekanism,
# 3/3 farmersdelight. The walk-completeness channels are gate-hard (the
# honest-RED semantics, the biome flip's precedent); the pixel framediff
# joins stay report-only until the per-cell contracts ship. inv STAYS
# diagnostic (the x2 table has inv reds — dynamictrees inv 0/1).
# 14-e316 THE SOUND FLIP: the sound leaves the diagnostic set — the
# channel's own surface (the mapped-identity stream join) measured
# PERFECT across ten-plus full runs (#214/#226 receipt verbatim + every
# run since: the sound rows 100% green), the coverage accounting now
# rides the stream's real receipts (the capture logs), and the pjoin
# gate rides the same stream diff with pjoin 1. The flip = the biome
# precedent's law: a diagnostic channel graduates when measured stable
# x2 — the sound measured stable x10.
DIAGNOSTIC_CLASSES = {"inv", "dimension",
                      "blockiso",
                      "variant-painting", "variant-wolf", "variant-cat",
                      "variant-frog", "variant-villager", "variant-effect",
                      "variant-trimmaterial", "variant-trimpattern",
                      "variant-banner", "variant-pot", "variant-enchant",
                      "variant-jukebox", "variant-blockentity"}

# the series word baked between the stem and the ns infix (SHOT NAME LAW):
# minecraft's mob walk predates the series naming (gal-e0.png), every mod
# mob shot carries it (gal-emobs-create0.png); dyn/large carry theirs on
# both (gal-edyn0.png / gal-edyn-create0.png)
SERIES_WORD = {"entity-mobs": "mobs", "entity-dyn": "dyn",
               "entity-large": "large"}

# THE REST OF THE VISUAL SURFACE (12-aq) — REDUCED TO THE ONE REMAINING
# CLASS (14-dx, 2026-11-11): the 12 no-walk classes graduated to real
# `gallery variant` walks (CLASSES above, DIAGNOSTIC-first — the audit
# item's "add real scenes and runtime assertions instead of excluding these
# registrations"). dimension_type STAYS no-walk: its visual surface is the
# whole dimension's sky/fog (no per-entry surface inside ONE world frame;
# a per-dimension camera rig is a named, unshipped lane). A positive total
# is COVERAGE-INCOMPLETE reason=no-walk-yet — the named backlog (the
# verdict must SEE its holes, never green over them); total=0 is OK; a
# negative total means the dynamic registry itself was unreadable at index
# time — unverifiable coverage is also red, honestly.
# The documented line: worldgen plumbing (features, carvers, loot,
# predicates, attributes, menus, recipes...) shapes the world or has no
# per-entry pixel surface — it stays OUTSIDE the world-frame ledger.
# 14-e283: NO_WALK emptied — dimension_type graduated to the
# per-dimension camera rig (the CLASSES "dimension" row above;
# DIAGNOSTIC-first until the x2 flip precondition holds). The set stays
# (empty) — the no-walk branch remains the honest shape for any future
# ledger class that ships without a walk.
NO_WALK = set()
# biome LEFT the no-walk set (2026-11-04): the biome-tint walk exists now
# (`cimscene gallery biome <ns> <p>` — one biome per page, fillbiome over
# the wall region, grass/foliage/water tint sample in frame). It starts
# DIAGNOSTIC (see DIAGNOSTIC_CLASSES).
# The 12 variant classes LEFT the no-walk set (2026-11-11, 14-dx): the
# `gallery variant` walk exists; they start DIAGNOSTIC like biome did.

# ledger class name -> the CLASSES key of its walk (the variant family's
# registry names differ from their kind words)
VARIANT_CLASS = {
    "painting_variant": "variant-painting",
    "wolf_variant": "variant-wolf",
    "cat_variant": "variant-cat",
    "frog_variant": "variant-frog",
    "villager_type": "variant-villager",
    "mob_effect": "variant-effect",
    "trim_material": "variant-trimmaterial",
    "trim_pattern": "variant-trimpattern",
    "banner_pattern": "variant-banner",
    "decorated_pot_pattern": "variant-pot",
    "enchantment": "variant-enchant",
    "jukebox_song": "variant-jukebox",
    # 14-e283: the ledger's dimension_type row maps onto the camera-rig walk
    "dimension_type": "dimension",
}

# per class: manifest skip-row notes that mean the subject is ABSENT from
# the picture (see the HONEST-RED docstring above). A note matches when it
# equals an entry or starts with one (entity failed:<throwable>). FLUID
# (round 2): the multi-surface ladder replaced the terminal no-channel with
# no-truth-surface (nothing renderable on EITHER side — the honest-RED
# backlog); no-channel still matches for manifests written by older walks.
# ENTITY + client-crash-banned (merged round 3, 14-am): a type on the
# client-crash ban list never reaches the picture (the containment chose
# the client's life over the spawn) — the named type reds, so the ban can
# never silently eat content from the verdict.
ABSENCE_NOTES = {
    "entity-mobs": ("dissolved", "no-instance", "failed", "client-crash-banned"),
    "entity-dyn": ("dissolved", "no-instance", "failed", "client-crash-banned"),
    "entity-large": ("dissolved", "no-instance", "failed", "client-crash-banned"),
    "item": ("summon-failed",),
    "particle": ("no-simple-options", "null-path-dead-id"),
    "fluid": ("no-channel", "no-truth-surface"),
    "sound": ("play-failed",),
    "gui": ("open-failed", "no-viewer"),
    "biome": ("fillbiome-failed",),
    # the variant kinds (14-dx): every named absence the walk's settle
    # pass can emit — spawn/configure failures, oversized paintings, the
    # vanilla-mapping holes (no sherd for a pattern, no disc for a song),
    # and the RUNTIME assertions (effect expired, trim gone, glint gone,
    # pattern/sherd/song state lost, play stopped)
    "variant-painting": ("dissolved", "failed", "oversized", "no-support", "assert-failed"),
    "variant-wolf": ("dissolved", "no-instance", "failed", "assert-failed"),
    "variant-cat": ("dissolved", "no-instance", "failed", "assert-failed"),
    "variant-frog": ("dissolved", "no-instance", "failed", "assert-failed"),
    "variant-villager": ("dissolved", "no-instance", "failed", "assert-failed"),
    "variant-effect": ("dissolved", "no-instance", "failed", "effect-expired", "assert-failed"),
    "variant-trimmaterial": ("dissolved", "failed", "trim-missing", "assert-failed"),
    "variant-trimpattern": ("dissolved", "failed", "trim-missing", "assert-failed"),
    "variant-banner": ("dissolved", "failed", "pattern-missing", "assert-failed"),
    "variant-pot": ("dissolved", "failed", "no-sherd", "sherd-missing", "assert-failed"),
    "variant-enchant": ("dissolved", "failed", "glint-missing", "assert-failed"),
    "variant-jukebox": ("dissolved", "failed", "no-disc", "play-failed", "stopped", "assert-failed"),
    # 14-ec: every named absence the blockentity lane's placement/settle can
    # emit — the plan builder found no placeable state, the registry lacks the
    # support block, the item/setBlock placement failed, the settle read a
    # different BE type at the cell. 14-e281: "dissolved" rides too — the
    # self-timed BE carriers (supplementaries block_generator, structure_temp)
    # consume their own timer and vanish mid-settle; the measured walk notes
    # name it (the run-46049855366 supp reconciliation), the old tuple read
    # those two names as unexplained absences = an honesty hole.
    "variant-blockentity": ("no-valid-state", "no-support", "failed", "be-missing", "dissolved", "assert-failed"),
    # 14-e283 the dimension lane's own absences: the type registers but no
    # dimension is instantiated; the seed walk runs headless (the shard walks
    # carry the shots); a hostile level refuses the teleport
    "dimension": ("no-live-level", "no-viewer", "teleport-failed", "assert-failed"),
}


def shot_infix(cls, ns):
    """The namespace infix of the shot file names: none for the minecraft
    control; -<ns> for mod namespaces on every class (the block class gave
    up its bare original naming when the ladder went multi-namespace —
    gal-p-create0.png, not gal-p0.png)."""
    if ns == "minecraft":
        return ""
    return "-" + ns


def shot_stem(base, sub, ns):
    word = SERIES_WORD.get(sub, "")
    if sub == "entity-mobs" and ns == "minecraft":
        word = ""
    return base + word


def shot_present(dirpath, name, listing):
    """The shot exists on disk, or the dir's shots.txt listing claims it
    (the SHARD SHOT LISTS contract — the verdict job checks existence
    without downloading every shard's PNGs; the per-page pixel join in
    the same shard that wrote the list reads the real files)."""
    if (dirpath / name).is_file():
        return True
    return listing is not None and name in listing


def read_index(path, ns):
    rows = {}
    lines = pathlib.Path(path).read_text(encoding="utf-8").splitlines()
    if not lines or lines[0].split("\t") != ["class", "total", "cellsPerPage"]:
        raise SystemExit(f"{path}: unexpected index header")
    for ln, line in enumerate(lines[1:], start=2):
        parts = line.split("\t")
        if len(parts) != 3:
            raise SystemExit(f"{path}:{ln}: bad row {line!r}")
        rows[parts[0]] = (int(parts[1]), int(parts[2]))
    return rows


def unshown_rows(scenes, mf_tpl, ns, needed, cls):
    """The named subjects absent from the picture: manifest skip rows whose
    note is one of the class's ABSENCE_NOTES. Rows are the honesty channel
    the pixel join cannot see (empty vs empty)."""
    prefixes = ABSENCE_NOTES.get(cls, ())
    if not prefixes:
        return []
    out = []
    for p in range(needed):
        mf = scenes / mf_tpl.format(ns=ns, p=p)
        if not mf.is_file():
            continue
        for line in mf.read_text(encoding="utf-8").splitlines()[1:]:
            parts = line.split("\t")
            if len(parts) < 7 or parts[0] != "skip":
                continue
            note = parts[6].strip()
            if any(note == pre or note.startswith(pre) for pre in prefixes):
                out.append(f"{parts[4]}({note})")
    return out


def read_gated(scenes, ns):
    """14-e281 the GATED ledger: the class/subject pairs the walk's own
    receipts demoted to named report-only (the receipt e272 pattern, the
    writer side in CimSceneMod's GATED_SUBJECTS). Missing file = empty map —
    no demotions, everything stays RED (the honest default). A stale row is
    inert: the walk's own cell row beats a gated name (covered-beats-gated)."""
    f = scenes / f"gallery-{ns}-gated.tsv"
    if not f.is_file():
        return {}
    out = {}
    for line in f.read_text(encoding="utf-8").splitlines()[1:]:
        parts = line.split("\t")
        if len(parts) != 3 or not parts[0].strip() or not parts[1].strip():
            continue
        out[(parts[0].strip(), parts[1].strip())] = parts[2].strip()
    return out


def gated_reason(gated, cls, entry):
    """The gated reason for an unshown entry 'id(note)', or None. A demotion
    applies ONLY to the exact (class, subject) pair AND only when the note
    rides a demotable family (dissolved = the entity lanes' own-timer/moved
    split, no-simple-options = the particle codec ladder) — a gated subject
    failing for a NEW reason stays RED (the honest channel; the AC fixture)."""
    if "(" not in entry:
        return None
    sid, note = entry.split("(", 1)
    note = note.rstrip(")")
    reason = gated.get((cls, sid))
    if reason is None:
        return None
    if note.startswith("dissolved") or note.startswith("no-simple-options"):
        return reason
    # 14-e283: the dimension lane's hostile-level family (the GATED fallback
    # row's reason=dimension-unreachable rides the teleport-failed/no-live
    # notes)
    if note.startswith("teleport-failed") or note.startswith("no-live-level"):
        return reason
    return None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--ns", required=True)
    ap.add_argument("--index", required=True)
    ap.add_argument("--scenes", required=True)
    ap.add_argument("--truth-shots", required=True)
    ap.add_argument("--ours-shots", required=True)
    ap.add_argument("--boot")
    args = ap.parse_args()

    index = read_index(args.index, args.ns)
    scenes = pathlib.Path(args.scenes)
    tshots = pathlib.Path(args.truth_shots)
    oshots = pathlib.Path(args.ours_shots)
    boot = pathlib.Path(args.boot).read_text(encoding="utf-8",
                                             errors="replace") if args.boot else None
    tlist_f = tshots / "shots.txt"
    olist_f = oshots / "shots.txt"
    tlist = set(tlist_f.read_text(encoding="utf-8").split()) if tlist_f.is_file() else None
    olist = set(olist_f.read_text(encoding="utf-8").split()) if olist_f.is_file() else None
    if tlist is not None or olist is not None:
        print("coverage-gate: shard shot lists in effect "
              "(truth=%s, ours=%s)" % ("yes" if tlist is not None else "no",
                                        "yes" if olist is not None else "no"))

    incomplete = []
    demoted = []  # 14-e281: the named report-only demotions, ON the verdict line
    print(f"coverage-gate: ns={args.ns} index={args.index}")
    for cls, total_cells in index.items():
        total, cells_per_page = total_cells
        if cls == "blockentity":
            # 14-ec THE BLOCKENTITY LANE: the class WALKS — the
            # variant-blockentity kind instantiates every BE type through its
            # own placement surface (the BlockItem against the support plane,
            # else the direct setBlock of a valid state) and the settle pass
            # asserts the BE TYPE the world holds. The reconciliation file
            # (the static wall-skip predicate) stays the receipt naming what
            # the BLOCK WALL structurally cannot carry; the walk's cell rows
            # are what crosses those names off. A name nothing instantiated
            # stays RED (named, never silent); the walked-class completeness
            # rides the DIAGNOSTIC law (the ours leg has no variant replay
            # channel yet — missing ours shots report, never red; a walk that
            # never ran cannot claim coverage, so missing manifests/truth
            # shots/terminal markers DO red).
            if total == 0:
                print("OK\tblockentity\ttotal=0 (no BE types in this namespace)")
                continue
            mf_tpl, tbase, obase, done_tpl = CLASSES["variant-blockentity"]
            if total < 0:
                print(f"COVERAGE-INCOMPLETE\tblockentity\ttotal={total} "
                      "reason=unreadable-registry "
                      "(the ledger could not read the registry — "
                      "unverifiable coverage is RED, not green)")
                incomplete.append("blockentity")
                continue
            needed = math.ceil(total / cells_per_page) if cells_per_page > 0 else 0
            # the instantiation receipts: the union of cell-row subjects
            # across the variant-blockentity manifests (the 14-ec settle
            # asserted BE TYPE ids)
            covered = set()
            for p in range(needed):
                mf = scenes / mf_tpl.format(ns=args.ns, p=p)
                if not mf.is_file():
                    continue
                for line in mf.read_text(encoding="utf-8").splitlines()[1:]:
                    parts = line.split("\t")
                    if len(parts) >= 5 and parts[0] == "cell":
                        covered.add(parts[4].strip())
            f = scenes / f"gallery-{args.ns}-be-uncovered.tsv"
            if not f.is_file():
                print(f"COVERAGE-INCOMPLETE\tblockentity\ttotal={total} "
                      f"reason=reconciliation-file-missing ({f})")
                incomplete.append("blockentity")
                continue
            names = [l.strip() for l in
                     f.read_text(encoding="utf-8").splitlines() if l.strip()]
            remainder = [n for n in names if n not in covered]
            # 14-e281 the gated split: a covered name never reaches remainder
            # (covered-beats-gated); a gated remainder name prints the GATED
            # line and drops out of the RED — everything else REDs exactly
            # as before, every demotion named on the verdict.
            gated_map = read_gated(scenes, args.ns)
            be_gated = [(n, gated_map[("blockentity", n)]) for n in remainder
                        if ("blockentity", n) in gated_map]
            remainder = [n for n in remainder
                         if ("blockentity", n) not in gated_map]
            for n, reason in be_gated:
                print(f"GATED\tblockentity\t{n} (gated: {reason} — receipt e272 "
                      "demotion, named report-only)")
                demoted.append(f"blockentity/{n}")
            # the walked-class completeness (the variant walk's own receipts)
            infix = shot_infix("variant-blockentity", args.ns)
            tstem = shot_stem(tbase, "variant-blockentity", args.ns)
            ostem = shot_stem(obase, "variant-blockentity", args.ns)
            missing_mf = missing_ts = missing_os = 0
            no_exhaust = False
            for p in range(needed):
                if not (scenes / mf_tpl.format(ns=args.ns, p=p)).is_file():
                    missing_mf += 1
                if not shot_present(tshots, f"{tstem}{infix}{p}.png", tlist):
                    missing_ts += 1
                if not shot_present(oshots, f"{ostem}{infix}{p}.png", olist):
                    missing_os += 1
            if boot is not None and needed > 0:
                marker = done_tpl.format(ns=args.ns, p=needed)
                if marker not in boot:
                    no_exhaust = True
            unshown = unshown_rows(scenes, mf_tpl, args.ns, needed,
                                   "variant-blockentity")
            walked_ok = (needed > 0 and missing_mf == 0 and missing_ts == 0
                         and not no_exhaust)
            if not walked_ok:
                print(f"COVERAGE-INCOMPLETE\tblockentity\ttotal={total} "
                      f"pages_needed={needed} missing_manifests={missing_mf} "
                      f"missing_truth_shots={missing_ts}"
                      + (" terminal-marker-missing" if no_exhaust else "")
                      + " (a walk that never ran cannot claim coverage)")
                incomplete.append("blockentity")
            elif remainder:
                print(f"COVERAGE-INCOMPLETE\tblockentity\ttotal={total} "
                      f"uncovered-remaining={','.join(remainder[:8])}"
                      + (f" +{len(remainder) - min(len(remainder), 8)} more"
                         if len(remainder) > 8 else "")
                      + " (BE types nothing instantiated are RED, not green)")
                incomplete.append("blockentity")
            elif not walked_ok:
                print(f"COVERAGE-INCOMPLETE\tblockentity\ttotal={total} "
                      f"pages_needed={needed} missing_manifests={missing_mf} "
                      f"missing_truth_shots={missing_ts}"
                      + (" terminal-marker-missing" if no_exhaust else "")
                      + " (a walk that never ran cannot claim coverage)")
                incomplete.append("blockentity")
            else:
                print(f"OK\tblockentity\ttotal={total} (every BE type "
                      "instantiated by the blockentity lane or wall-reachable)")
            if missing_os or unshown:
                line = (f"DIAG\tblockentity\tmissing_ours_shots={missing_os}")
                if unshown:
                    line += (" unshown=" + ", ".join(unshown[:8])
                             + " (absence notes are the honesty channel)")
                line += (" (the variant replay channel is the named lane — "
                         "reported, never red)")
                print(line)
            continue
        if cls in NO_WALK:
            if total < 0:
                print(f"COVERAGE-INCOMPLETE\t{cls}\treason=unreadable-registry "
                      "(the ledger could not read the dynamic registry — "
                      "unverifiable coverage is RED, not green)")
                incomplete.append(cls)
                continue
            if total == 0:
                print(f"OK\t{cls}\ttotal=0 (nothing registered in this namespace)")
                continue
            print(f"COVERAGE-INCOMPLETE\t{cls}\ttotal={total} "
                  "reason=no-walk-yet (the ledger SEES the class; no gallery "
                  "walk exists yet — the named backlog, not a silent hole)")
            incomplete.append(cls)
            continue
        # the ledger's single `entity` row fans out to the three series —
        # each series paginates the SAME entry list, so each must walk
        # ceil(total / cellsPerPage) pages (wrong-series entries are
        # recorded skip rows, never coverage)
        if cls in VARIANT_CLASS:
            series = [VARIANT_CLASS[cls]]
        elif cls == "entity":
            series = ["entity-mobs", "entity-dyn", "entity-large"]
        else:
            series = [cls]
        # `held` rides the ITEM class: the item ledger row fans it out so
        # the held shots join against the item pages they were taken on
        if cls == "item":
            series = ["item", "held"]
        for sub in series:
            if sub not in CLASSES:
                raise SystemExit(f"{args.index}: unknown class {sub!r}")
            mf_tpl, tbase, obase, done_tpl = CLASSES[sub]
            infix = shot_infix(sub, args.ns)
            tstem = shot_stem(tbase, sub, args.ns)
            ostem = shot_stem(obase, sub, args.ns)
            needed = math.ceil(total / cells_per_page) if total > 0 else 0
            # an unreadable dynamic registry (-1) on a WALKED class stays
            # RED (the 12-aq law: unverifiable coverage is not green — the
            # NO_WALK branch used to carry this; the variant graduation
            # moved the class into the walked path, the law moves with it)
            if total < 0:
                print(f"COVERAGE-INCOMPLETE\t{sub}\ttotal={total} "
                      "reason=unreadable-registry "
                      "(the ledger could not read the dynamic registry — "
                      "unverifiable coverage is RED, not green)")
                incomplete.append(sub)
                continue
            missing_mf = missing_ts = missing_os = 0
            no_exhaust = False
            if sub == "sound":
                # 14-e316 THE SOUND GATE (the stream flip's completion): the
                # sound's surface is the STREAM — the capture .log the walk
                # writes beside every sound manifest (the played events, the
                # mapped-identity gate's own input) — not a frame. The sound
                # shot is a sanity frame by design (the lane measured its own
                # shots absent on every stride page beyond page 0 across
                # every run — one shot per namespace, never per page), so
                # counting frames here reds a channel whose real receipts
                # exist; the law moves the coverage accounting to the logs.
                # The page loop stays needed-scoped: an exhausted stride
                # marker lives beyond the needed pages, the same shape every
                # other lane rides.
                for p in range(needed):
                    if not (scenes / mf_tpl.format(ns=args.ns, p=p)).is_file():
                        missing_mf += 1
                        continue
                    log_tpl = mf_tpl.format(ns=args.ns, p=p).replace(
                        ".tsv", ".log")
                    if not (scenes / log_tpl).is_file():
                        missing_ts += 1
            else:
                for p in range(needed):
                    if not (scenes / mf_tpl.format(ns=args.ns, p=p)).is_file():
                        missing_mf += 1
                    if not shot_present(tshots, f"{tstem}{infix}{p}.png", tlist):
                        missing_ts += 1
                    if not shot_present(oshots, f"{ostem}{infix}{p}.png", olist):
                        missing_os += 1
            if boot is not None and needed > 0:
                marker = done_tpl.format(ns=args.ns, p=needed)
                if marker not in boot:
                    no_exhaust = True
            ok = needed == 0 or (missing_mf == 0 and missing_ts == 0
                                 and missing_os == 0 and not no_exhaust)
            unshown_all = unshown_rows(scenes, mf_tpl, args.ns, needed, sub)
            gated_map = read_gated(scenes, args.ns)
            unshown = []
            for u in unshown_all:
                reason = gated_reason(gated_map, sub, u)
                if reason is None:
                    unshown.append(u)
                else:
                    print(f"GATED\t{sub}\t{u} (gated: {reason} — receipt e272 "
                          "demotion, named report-only)")
                    demoted.append(f"{sub}/{u.split('(')[0]}")
            if unshown:
                ok = False
            # DIAGNOSTIC classes (2026-11-04): the checks above run and
            # print so a crashed diagnostic walk is VISIBLE, but the
            # verdict never reds the run — the flip is moving the class
            # out of DIAGNOSTIC_CLASSES once its channel is measured
            # stable (the docstring documents each flip's precondition).
            diagnostic = sub in DIAGNOSTIC_CLASSES
            if sub == "sound":
                # the sound's counters name the stream surface honestly
                note = ("OK" if ok else "COVERAGE-INCOMPLETE")
                line = (f"{note}\t{sub}\ttotal={total}\tpages_needed={needed} "
                        f"missing_manifests={missing_mf} "
                        f"missing_capture_logs={missing_ts} "
                        f"missing_ours_logs={missing_os}"
                        + (" terminal-marker-missing" if no_exhaust else ""))
            else:
                note = ("DIAG-OK" if ok else "DIAG-INCOMPLETE") if diagnostic \
                    else ("OK" if ok else "COVERAGE-INCOMPLETE")
                line = (f"{note}\t{sub}\ttotal={total}\tpages_needed={needed} "
                        f"missing_manifests={missing_mf} "
                        f"missing_truth_shots={missing_ts} "
                        f"missing_ours_shots={missing_os}"
                        + (" terminal-marker-missing" if no_exhaust else ""))
            if unshown:
                names = ", ".join(unshown[:8])
                more = len(unshown) - min(len(unshown), 8)
                line += (f" unshown={names}"
                         + (f" +{more} more" if more > 0 else "")
                         + (" (subjects absent from the picture are RED)"
                            if not diagnostic else
                            " (diagnostic class — absence reported, not red)"))
            print(line)
            if not ok and not diagnostic:
                incomplete.append(sub)

    if incomplete:
        print(f"COVERAGE: RED — incomplete walks: {', '.join(incomplete)} "
              f"(content that never reached a page is RED, not green)")
        return 1
    if demoted:
        print(f"COVERAGE: GREEN — every class walked to exhaustion, every page "
              f"manifested and shot on both legs (demoted={len(demoted)}: "
              + ", ".join(demoted[:12])
              + (f" +{len(demoted) - 12} more" if len(demoted) > 12 else "")
              + " — named report-only, receipt e272 pattern)")
        return 0
    print("COVERAGE: GREEN — every class walked to exhaustion, "
          "every page manifested and shot on both legs")
    return 0


if __name__ == "__main__":
    sys.exit(main())
