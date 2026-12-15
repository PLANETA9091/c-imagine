#!/usr/bin/env python3
"""15-e58 leg (a) — the quad-capture fidelity inventory (the model-space re-scope).

The owner directive (AGENTS.md, 2026-12-14) rejected the PNG-tile route as the
served architecture: the capture must be MODEL-SPACE — the truth's actual
geometry per cell rebuilt into a real 3D pack model, accepted from multiple
angles. The 14-cz quad channel (QuadDump -> GalleryPack.synthesizeQuadModel)
already IS a model-space capture/rebuild path; this inventory is its precise
cell-level fidelity statement, riding BEFORE any rebuilt-lane code.

Inputs (all offline, no shots):
  --quads DIR      the scene-mod quad dump dir (scripts' artifact "quads/"):
                   <64hex>.tsv meshes (one per cell's real baked model),
                   rows.tsv ("state#q<hash>" per cell), items.tsv
                   ("itemId\\tmeshHash" per item cell), sprite-aliases.tsv.
  --scenes DIR     optional: the walk's scenes dir holding the per-page
                   <page>.ctx.tsv files ("x\\ty\\tz\\tq<hash>" per cell) —
                   turns the mesh-level inventory into the cell-level one.
  --pixelroute TSV the pixelroute ledger (paper-plugin resource rows.tsv):
                   the failing cells it names are the rebuild REFERENCE LIST.
  --out FILE       the inventory JSON (default stdout).

The per-mesh fidelity axes (each mesh = one cell's real baked model):
  quads                the mesh's quad count.
  ao_gradient          per-vertex rgb spread INSIDE a quad (the dump bakes the
                       renderer's per-vertex AO x shade x tint into the 12 rgb
                       columns byte-quantized). The 14-cz rebuild ALREADY
                       re-expresses this: ObjMesh's tile bake interpolates the
                       face's per-vertex colors barycentrically into the baked
                       texture. The axis measures the population the bake
                       carries (flat quads ride zero spread) and flags the
                       byte-quantization residual — not a rebuild blocker.
  light_census         VERTEX 0's (block, sky) pair per quad (the renderer's
                       vertex-0 sample merged with the baked AO nibbles, 14-cy);
                       15-e61 THE GRADIENT TAIL: the 4 per-vertex samples ride
                       the 47/48 shapes when the vertices differ. The replay
                       pins each mesh's lightmap by its dominant pair (the
                       14-cy census) and splits fullbright only (the 14-cy.2
                       binary law); the minority pins replay at the dominant
                       pin's lightmap (the minority_light_quads census), and
                       the per-vertex light GRADIENT replays through the
                       parked LIGHT_GRADIENT_LIVE bake (the measured-first
                       flip: the next dig's census + the ORBIT judge).
  provenance           native (jar-resolvable) vs captured ("~"-prefixed)
                       sprites: captured = runtime-generated or GPU-readback
                       textures — the pack MUST host the captured pngs.
  materials            solid/cutout/translucent census; mixed-material meshes
                       split into per-layer models (the pack's own law).
  alpha                rows whose alpha < 1 ride cutout/translucent content.
  motion_properties    the state string's motion-ish properties (open, half,
                       powered, extended, hinge, facing...). The dump freezes
                       ONE state per cell: state/motion behavior is the
                       per-state/BER routes' own territory, a static snapshot
                       cannot carry it — named per cell, never hidden.

The SCHEMA LAW table (emitted into every inventory) states, per axis, what the
capture carries vs what the truth render consumed vs the pack model's
expression path. Every claim in this file is byte-readable from the dump
shapes the pack reader already parses (39/40/41/42-column rows, GalleryPack;
the 15-e61 gradient shapes 47/48 append vertices 1..3's light pairs).

Usage:
  python3 scripts/f2v/quad-fidelity-inventory-e58.py --quads <dir> \
      [--scenes <dir>] [--pixelroute paper-plugin/src/main/resources/f2v/pixelroute/rows.tsv] \
      [--out inventory.json]
"""

import argparse
import collections
import json
import os
import re
import sys

# 15-e58: the byte-quantized rgb granularity is 1/255; a real AO/shade
# gradient produces >= 2-byte steps (dithering noise is exact bytes too, so
# the threshold sits at 1.5 bytes: any spread above counts as a gradient).
AO_GRADIENT_EPS = 1.5 / 255.0

# The mesh-file comment shapes the dump writes (QuadDump: the empty-mesh
# sentinel; rows.tsv and items.tsv have no headers).
MESH_COMMENT = re.compile(r"^#")
MESH_ROW_MIN_COLS = 23  # the pack reader's own minimum (sprite..rgb)
ITEM_ROW_MIN_COLS = 2

MOTION_PROPERTIES = (
    "open", "half", "powered", "extended", "hinge", "facing",
    "lit", "triggered", "extension", "face", "attached", "in_wall",
)

SCHEMA_LAW = {
    "geometry": {
        "capture_carries": "per-quad 4-vertex positions (x16 model units) + sprite-local UVs, per cell",
        "truth_consumed": "the same baked quads through the real SectionCompiler/BER pipeline",
        "rebuild_path": "1:1 — the pack model element list rides the captured quads verbatim",
    },
    "textures": {
        "capture_carries": "sprite owner per quad + sprite-local UV window; captured (~) pngs for runtime/GPU-only textures",
        "truth_consumed": "the stitched client atlas",
        "rebuild_path": "the pack hosts the sprite pngs; uv windows re-expressed per face",
    },
    "tint": {
        "capture_carries": "per-vertex rgb = packed tint x per-vertex brightness (AO x shade), byte-quantized",
        "truth_consumed": "the same product per vertex",
        "rebuild_path": "ALREADY RE-EXPRESSED: ObjMesh's tile bake interpolates the face's per-vertex colors barycentrically into the baked texture (the l[0]*c0+l[1]*ct+l[2]*ct+1 law) — the gradient rides; the ao_gradient axis measures the population the bake carries (a flat quad = zero spread) plus the byte-quantization residual",
    },
    "light": {
        "capture_carries": "VERTEX 0's (block, sky) sample per quad (merged with the baked AO nibbles, 14-cy); 15-e61 THE GRADIENT TAIL: the 4 per-vertex merged samples ride the 47/48 shapes when the vertices differ (the WITHIN-quad gradient the flat tail could not carry)",
        "truth_consumed": "per-vertex smooth light, 4 samples per quad (LevelRenderer.getLightColor through ModelBlockRenderer's AoFaceData lightmap; the flat path rides int[1])",
        "rebuild_path": "the dominant-pin replay + the minority-pins' ratio bakes (14-e19 dim / 15-e43 bright); THE GRADIENT BAKE (15-e61): the parked LIGHT_GRADIENT_LIVE route multiplies the sprite's texels by the per-vertex ratios barycentrically (the 14-cz color law's own route) — the flip rides the measured population (the next dig's census on the NEW tail) + the ORBIT judge",
    },
    "state_motion": {
        "capture_carries": "ONE settled state per cell (the wall's own snapshot)",
        "truth_consumed": "the live state machine (doors, pistons, bells...)",
        "rebuild_path": "per-state captures + the property routes; a static snapshot never carries motion",
    },
    "multi_mesh": {
        "capture_carries": "one mesh per cell (static model + fluid + BER quads in one stream)",
        "truth_consumed": "the same composition, rendered per layer",
        "rebuild_path": "the pack splits per material/light layer (the fullbright split, the mixed-material law)",
    },
}


def parse_mesh_rows(text):
    """Split a mesh file into its quad rows (comment lines skipped)."""
    rows = []
    for line in text.splitlines():
        if not line or MESH_COMMENT.match(line):
            continue
        rows.append(line.split("\t"))
    return rows


def quad_ao_spread(cols):
    """The per-vertex rgb spread of one quad row (the 12 rgb columns).

    Row shapes (the pack reader's own law, GalleryPack 14-cy.1):
      39 = block capture (alpha, no material, no light)
      40 = named chunk material (material@39)
      41 = block capture + light tail (block@39, sky@40)
      42 = material + light (material@39, block@40, sky@41)
    The rgb block sits at columns 23..34 in every shape.
    """
    if len(cols) < MESH_ROW_MIN_COLS:
        return None
    try:
        vals = [float(c) for c in cols[23:35]]
    except ValueError:
        return None
    spread = 0.0
    for ch in range(3):
        vs = vals[ch * 4:(ch + 1) * 4]
        spread = max(spread, max(vs) - min(vs))
    return spread


def quad_alpha_min(cols):
    """The minimum alpha of one quad row (None when absent)."""
    if len(cols) < 39:
        return None
    try:
        return min(float(c) for c in cols[35:39])
    except ValueError:
        return None


def quad_light(cols):
    """VERTEX 0's (block, sky) light pair of one quad row, or None (no tail).

    Row shapes (the pack reader's own 15-e61 law, GalleryPack):
      41/47 = block capture + light (block@39, sky@40)
      42/48 = material + light (material@39, block@40, sky@41)
    The gradient shapes (47/48) append vertices 1..3's pairs AFTER vertex
    0's — the pair stays at the shape law's own columns (the legacy
    last-two-columns read would silently name vertex 3 on a gradient row).
    """
    n = len(cols)
    if n not in (41, 42, 47, 48):
        return None
    try:
        if n in (42, 48):
            return int(cols[40]), int(cols[41])
        return int(cols[39]), int(cols[40])
    except ValueError:
        return None


def quad_light_gradient(cols):
    """The 15-e61 gradient tail: the quad's 4 per-vertex (block, sky) pairs
    (the 47/48 shapes), or None (the flat tail — one sample per quad)."""
    n = len(cols)
    if n not in (47, 48):
        return None
    base = 42 if n == 48 else 41
    try:
        pairs = [(int(cols[39]), int(cols[40])) if n == 47 else (int(cols[40]), int(cols[41]))]
        for i in range(3):
            pairs.append((int(cols[base + i * 2]), int(cols[base + 1 + i * 2])))
        return pairs
    except ValueError:
        return None


def quad_material(cols, block=True):
    """The row's chunk material (the pack reader's own default law)."""
    if len(cols) == 40 or len(cols) == 42:
        m = cols[39]
        if m in ("solid", "cutout", "translucent"):
            return m
    return "cutout" if block else "translucent"


def mesh_vector(rows, block=True):
    """The per-mesh fidelity vector over the named axes."""
    quads = 0
    gradient_quads = 0
    gradient_light_quads = 0
    max_spread = 0.0
    alpha_quads = 0
    provenance = collections.Counter()
    materials = collections.Counter()
    light_pairs = collections.Counter()
    light_tailed = 0
    fullbright = 0
    max_light_samples = 0
    for cols in rows:
        if len(cols) < MESH_ROW_MIN_COLS:
            continue
        quads += 1
        sprite = cols[0]
        provenance["captured" if sprite.startswith("~") else "native"] += 1
        spread = quad_ao_spread(cols)
        if spread is not None:
            max_spread = max(max_spread, spread)
            if spread > AO_GRADIENT_EPS:
                gradient_quads += 1
        a = quad_alpha_min(cols)
        if a is not None and a < 1.0 - 1e-6:
            alpha_quads += 1
        materials[quad_material(cols, block)] += 1
        pair = quad_light(cols)
        if pair is not None:
            light_tailed += 1
            light_pairs[pair] += 1
            if pair == (15, 15):
                fullbright += 1
            grad = quad_light_gradient(cols)
            if grad is not None:
                if any(p != grad[0] for p in grad[1:]):
                    gradient_light_quads += 1
                max_light_samples = max(max_light_samples, len(grad))
            else:
                max_light_samples = max(max_light_samples, 1)
    dominant = light_pairs.most_common(1)[0][0] if light_pairs else None
    minority = sum(n for p, n in light_pairs.items() if p != dominant) if light_pairs else 0
    return {
        "quads": quads,
        "ao_gradient_quads": gradient_quads,
        "max_ao_spread": round(max_spread, 6),
        "alpha_quads": alpha_quads,
        "provenance": dict(provenance),
        "materials": dict(materials),
        "light_tailed_quads": light_tailed,
        "light_pairs": {"%d/%d" % k: v for k, v in sorted(light_pairs.items())},
        "dominant_light": ("%d/%d" % dominant) if dominant else None,
        "minority_light_quads": minority,
        "fullbright_quads": fullbright,
        "light_gradient_quads": gradient_light_quads,
        "light_samples_per_quad": max(max_light_samples, 0) or 1,
        "state_snapshots_per_cell": 1,
    }


def motion_properties(state):
    """The state string's motion-ish properties (the static-snapshot axis).

    Sorted for a stable, byte-comparable inventory (the receipt law).
    """
    found = []
    for prop in MOTION_PROPERTIES:
        # the property may ride first ("[facing=east") or after a comma
        if re.search(r"(^|,|\[)" + prop + "=", state):
            found.append(prop)
    return sorted(found)


def load_quads_dir(quads):
    """Read the dump dir: meshes, rows.tsv, items.tsv."""
    meshes = {}
    for fn in sorted(os.listdir(quads)):
        if not fn.endswith(".tsv") or fn in ("rows.tsv", "items.tsv", "sprite-aliases.tsv"):
            continue
        h = fn[:-4]
        with open(os.path.join(quads, fn), encoding="utf-8") as f:
            meshes[h] = parse_mesh_rows(f.read())
    rows = {}
    rows_path = os.path.join(quads, "rows.tsv")
    if os.path.exists(rows_path):
        with open(rows_path, encoding="utf-8") as f:
            for line in f:
                line = line.strip()
                if not line:
                    continue
                state, _, h = line.rpartition("#q")
                rows[state] = h
    items = {}
    items_path = os.path.join(quads, "items.tsv")
    if os.path.exists(items_path):
        with open(items_path, encoding="utf-8") as f:
            for line in f:
                c = line.rstrip("\n").split("\t")
                if len(c) >= ITEM_ROW_MIN_COLS:
                    items[c[0]] = c[1]
    return meshes, rows, items


def load_ctx(scenes):
    """Read the per-page ctx.tsv files: cell coords -> mesh hash.

    The page name rides verbatim: <manifest>.ctx.tsv strips the 8-char
    ".ctx.tsv" suffix, leaving the walk's manifest name (e.g.
    "gallery-create-p389") — the same spelling the pixelroute cellKey
    uses before the ":".
    """
    cells = []
    for fn in sorted(os.listdir(scenes)):
        if not fn.endswith(".ctx.tsv"):
            continue
        page = fn[:-8]
        with open(os.path.join(scenes, fn), encoding="utf-8") as f:
            for line in f:
                c = line.rstrip("\n").split("\t")
                if len(c) == 4 and c[3].startswith("q"):
                    cells.append({"page": page, "x": int(c[0]), "y": int(c[1]),
                                  "z": int(c[2]), "mesh": c[3][1:]})
    return cells


def load_pixelroute(path):
    """Read the pixelroute ledger rows (state/cellKey/png/rects)."""
    out = []
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.rstrip("\n")
            if not line or line.startswith("#"):
                continue
            c = line.split("\t")
            if len(c) >= 2:
                out.append({"state": c[0], "cellKey": c[1]})
    return out


def cell_key_parse(cell_key):
    m = re.match(r"gallery(?:-blockiso)?-(.+)-p(\d+):c(\d+),r(\d+)", cell_key)
    if not m:
        return None
    return {"ns": m.group(1), "page": int(m.group(2)),
            "col": int(m.group(3)), "row": int(m.group(4))}


def load_manifest_lattice(path):
    """Read the walk's gallery.tsv: (page#, col, row) -> (x, y, z).

    The manifest carries wall/col/row/x/y/z per cell (gallery-walk.py's
    own schema); the page number rides the manifest's page column when
    present, else the wall index (the walk's one-wall-per-page shape).
    """
    out = {}
    with open(path, encoding="utf-8") as f:
        header = None
        for line in f:
            c = line.rstrip("\n").split("\t")
            if header is None:
                header = c
                continue
            if len(c) < len(header):
                continue
            r = dict(zip(header, c))
            try:
                page = int(r.get("page", r["wall"]))
                out[(page, int(r["col"]), int(r["row"]))] = (
                    int(r["x"]), int(r["y"]), int(r["z"]))
            except (KeyError, ValueError):
                continue
    return out


def inventory(quads_dir, scenes_dir=None, pixelroute_path=None, manifest_path=None):
    meshes, rows, items = load_quads_dir(quads_dir)
    vectors = {h: mesh_vector(r, block=True) for h, r in meshes.items()}
    # the item channel's meshes ride their own material default (the pack
    # reader's own law: the item quad path passes no chunk material —
    # translucent); the item vectors join separately so the materials axis
    # stays honest per channel.
    item_mesh_hashes = set(items.values())
    item_vectors = {h: mesh_vector(meshes[h], block=False)
                    for h in item_mesh_hashes if h in meshes}

    cells = []
    if scenes_dir:
        state_of_hash = {h: st for st, h in rows.items()}
        item_of_hash = {h: it for it, h in items.items()}
        for cell in load_ctx(scenes_dir):
            h = cell["mesh"]
            vec = vectors.get(h)
            state = state_of_hash.get(h) or item_of_hash.get(h)
            entry = dict(cell)
            entry["state"] = state
            if vec:
                entry["fidelity"] = vec
                entry["motion_properties"] = motion_properties(state or "")
            cells.append(entry)

    # The wall lattice crosswalk (optional): the walk's own manifest carries
    # wall/col/row/x/y/z per cell — the c/r lattice the pixelroute cellKey
    # and the join reports speak. The ctx coordinates ride the same world
    # space, so (x, z) names the cell exactly (the wall's y band is uniform
    # per row; the manifest's own mapping is the authority).

    totals = {
        "meshes": len(meshes),
        "distinct_states": len(rows),
        "items": len(items),
        "quads": sum(v["quads"] for v in vectors.values()),
        "ao_gradient_quads": sum(v["ao_gradient_quads"] for v in vectors.values()),
        "alpha_quads": sum(v["alpha_quads"] for v in vectors.values()),
        "minority_light_quads": sum(v["minority_light_quads"] for v in vectors.values()),
        "light_gradient_quads": sum(v["light_gradient_quads"] for v in vectors.values()),
        "fullbright_meshes": sum(1 for v in vectors.values() if v["fullbright_quads"]),
        "captured_sprites": sum(v["provenance"].get("captured", 0) for v in vectors.values()),
        "native_sprites": sum(v["provenance"].get("native", 0) for v in vectors.values()),
    }
    # the meshes whose light tail is absent ride the legacy pin (the schema
    # fact named honestly per inventory, never averaged away)
    totals["light_untailed_quads"] = sum(
        v["quads"] - v["light_tailed_quads"] for v in vectors.values())

    # The reference list: the pixelroute ledger's failing cells joined to
    # their mesh vectors by the state spelling (the exact compound state the
    # dump's rows.tsv carries). The BLOCK channel joins through rows.tsv; a
    # row the block join misses rides the ITEM channel join through
    # items.tsv (the bare item spelling the item-gate law drops — the e56
    # law's own cell joins its item-channel mesh). The cellKey rides
    # verbatim; when both the ctx files and the walk manifest are present
    # the c/r crosswalk names the cell's world position too. Unmatched rows
    # are named honestly, never dropped.
    reference = []
    unmatched = []
    if pixelroute_path:
        manifest_xyz = {}
        if manifest_path:
            manifest_xyz = load_manifest_lattice(manifest_path)
        for led in load_pixelroute(pixelroute_path):
            entry = dict(led)
            channel = "block"
            h = rows.get(led["state"])
            if h is None:
                h = items.get(led["state"])
                if h is not None:
                    channel = "item"
            v = (item_vectors.get(h) if channel == "item" else vectors.get(h)) \
                if h else None
            if h and v:
                entry["mesh"] = h
                entry["channel"] = channel
                entry["fidelity"] = v
                entry["motion_properties"] = motion_properties(led["state"])
                axes = []
                if v["ao_gradient_quads"]:
                    axes.append("ao_gradient")
                if v["minority_light_quads"]:
                    axes.append("minority_light_pins")
                if v["light_gradient_quads"]:
                    axes.append("light_gradient")
                if v["fullbright_quads"]:
                    axes.append("fullbright_split")
                if v["provenance"].get("captured"):
                    axes.append("captured_textures")
                if len(v["materials"]) > 1:
                    axes.append("mixed_materials")
                if v["quads"] - v["light_tailed_quads"]:
                    axes.append("legacy_light_pin")
                if motion_properties(led["state"]):
                    axes.append("state_motion")
                entry["rebuild_axes"] = axes
                parsed = cell_key_parse(led["cellKey"])
                if parsed and manifest_path:
                    xyz = manifest_xyz.get((parsed["page"], parsed["col"], parsed["row"]))
                    if xyz:
                        entry["x"], entry["y"], entry["z"] = xyz
            else:
                entry["mesh"] = None
                unmatched.append(entry["cellKey"])
            reference.append(entry)

    return {
        "schema_law": SCHEMA_LAW,
        "totals": totals,
        "meshes": vectors,
        "cells": cells,
        "reference": reference,
        "unmatched_ledger": unmatched,
    }


def main():
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--quads", required=True, help="the quad dump dir")
    ap.add_argument("--scenes", default=None, help="the walk's scenes dir (ctx.tsv files)")
    ap.add_argument("--pixelroute", default=None, help="the pixelroute ledger rows.tsv")
    ap.add_argument("--manifest", default=None,
                    help="the walk's gallery.tsv (the c/r lattice crosswalk)")
    ap.add_argument("--out", default=None, help="output json (default stdout)")
    args = ap.parse_args()

    inv = inventory(args.quads, args.scenes, args.pixelroute, args.manifest)
    text = json.dumps(inv, indent=2, sort_keys=True)
    if args.out:
        with open(args.out, "w", encoding="utf-8") as f:
            f.write(text)
        print("quad-fidelity-inventory: %s meshes, %d cells, %d reference rows -> %s" % (
            inv["totals"]["meshes"], len(inv["cells"]), len(inv["reference"]), args.out))
    else:
        print(text)


if __name__ == "__main__":
    main()
