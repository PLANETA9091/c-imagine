#!/usr/bin/env python3
"""15-e67 THE ITEM-CHANNEL SAMPLING BATTERY — the e66 next-legs pre-registration
executed (the probe-page instrument class, the e14/e30l route on the four p8
item reds, report-only: never gates, the honest absence rides named).

THE PRE-REGISTRATION (item-winding-dig-e66.json, next_legs_pre_registered[0]):
"THE ITEM-CHANNEL SAMPLING BATTERY: the face-tile route vs the atlas-window
route vs the mip-class variants A/B'd on the probe pages, the ae judge per
the ladder's own law — the sampling class lands or dies on the measured
read; the bothsides port rides ONLY as the null control if the battery
flies."

THE MEASURED TARGET (the e66 dig, 857097c2 + 2c2c1fe5): the four p8 item
reds share ONE class — geometry dead (the planar-quad law), pose dead (the
e64c identity-transform jar dig), phase dead (the fractional sweep removes
0%), light-scale dead (the 9-14% ceiling), cull dead (the identity law) —
the NAMED LIVE CANDIDATE = the sampling class: the truth's item samples
through its item ATLAS (the stitched sprite + the mip chain + the pad
columns) while ours' item faces ride the captured sprite DIRECTLY through
the 26.3 atlas on the item-display pipeline (the i-route wrappers carry
plain cuboid elements with the captured textures — read off the landed
pack's items/i1424.json), and the 26.3 item-display pipeline BILINEARLY
FILTERS its textures at the ~3.58 px/texel magnification (the 14-cd
measured law, named but never measured on the item channel).

THE ROUTES (what each variant discriminates):
  ctl     the verbatim mesh rows through the probe item channel — the SAME
          wrapper construction the standing serve rides (synthesizeQuadModel
          with the captured sprite textures). The honest control: the class
          must reproduce (the standing aes 60893/80476/76118/62405 modulo
          the ae churn); the probe-vs-standing delta names the staging's own
          bias (the neighbour-absence margin).
  ftile   THE FACE-TILE ROUTE (the 14-bs construction faithful): every
          row's uv window bakes as an EXACT 1:1 tile inside a 2px gutter
          ring on a derived standalone texture; the face samples its own
          pixels through the guttered slot and the atlas layout stops
          mattering. The block-lane doors' proven route, on the item
          channel's magnification context for the first time.
  sdens4  THE SCREEN-DENSITY ROUTE (the 14-cd pre-compensation law): every
          sprite nearest-upsamples to 4 px/texel (16 -> 64); the uv windows
          ride VERBATIM (the model-uv frame maps 1:1 onto the same texels,
          now 4x the density). The client's bilinear then rides ~0.9x
          MINIFICATION and reproduces the truth's crisp texel staircase —
          the magnify class's own fix shape.
  mip2    THE MIP-CLASS VARIANT: every sprite box-downsamples 2x2 -> 1
          (16 -> 8, alpha averaged — the mip-1 content emulated at bake);
          the uv windows verbatim. The dig's "(the mips ride)" reading's
          own arm — predicted worse (the pre-blur), the honest kill if the
          magnify class carries the ae.
  bilin57/bilin64   THE E68 WIDENING (the judge's live axis): the whole
          sprite bilinear-resized to 57/64 px, the uv verbatim — KILLED
          MEASURED (the ae worse than ctl on every cell); the kill rides
          as the corrected arm's precedent: 57.0-vs-57.3 + the (0,0)
          origin = the drift the e70 battery must not repeat.
  ramp    15-e70 THE RAMP-ALIGNMENT BATTERY (the alpha-axis-dig-e69.json
          next-legs pre-registration's own leg, the corrected arm): the
          RGBA sprite pre-resampled to the MEASURED SCREEN SCALE at the
          10x sub-grid — the e66's own projection law applied per mesh:
          F_PX = 360/tan(35deg) = 514.13, the front face's depth
          zc = Z - (front_z - 8)/16 (the Ry180 pose, the display at
          z+0.5, the camera feet z=0.5 -> the eye z cancels), the scale
          = F_PX/zc px/block (the door/pane/flour front z_m=8.5 ->
          57.325 px/block = the e66's measured 57.3 anchor; the slab's
          front z_m=16 -> 60.486), the bake N = round(scale * 10) =
          573 / 605 — the scale drift killed EXACTLY (the residual
          0.02-0.04% = 0.01-0.03 screen px over the span, under the
          fetch's own quantization). The uv windows ride VERBATIM (the
          whole-sprite tile: the model-uv frame maps the same texels at
          the 10x density). THE PHASE-ALIGNED ORIGIN IS INTRINSIC: the
          tile texel m = the continuous bilinear blend evaluated at the
          texel-center position (m+0.5)*16/N - 0.5 (PIL's own center
          convention), and ours' texel-edge-quantized nearest fetch
          (the measured nearest-consistent sampler law) reads m =
          floor(u*N) -> the blend at u*16 - 0.5 +- 16/(2N) texel — the
          SAME continuous function at the SAME model position regardless
          of the fractional screen origin: the ramps land where the
          truth's bilinear boundary lands for EVERY cell's origin, no
          per-cell phase baking exists or is needed. The selftest proves
          the receipt (the fractional-origin sweep: the fetched profile
          vs the direct blend within the quantization bound). The
          literal 58px bake + the uv window rescaled to the 57.3 span
          computes to a 1.2% CONTENT compression (the blend positions
          scaled 57.326/58, the ramps drifting 0.7px at the far end) —
          the very drift the e69 named; the 10x bake is the corrected
          arm and the integer-window reading dies on the arithmetic
          before the flight.

THE STAGING (the funnel-probe pattern, the seed-pack build's report-only
fixtures, staged in the gitignored seed-pack/, never walk cells):
  - the variant meshes -> f2v/quads/iprobe-<mesh>-<variant>.tsv;
  - the derived tiles  -> f2v/quads/textures/<digest>.png (the sha1 digest
    law, deterministic, idempotent; the rows name ~<digest>);
  - the probe items    -> f2v/quads/items.tsv rows (the item -> the variant
    mesh) + f2v/visual-items.tsv rows (the paper CMD carriers, cmds
    950000+ — above every existing threshold, the ascending range_dispatch
    order preserved);
  - the probe pages    -> scenes/gallery-item-create-p9920..p9935.tsv (ONE
    variant cell each at the ORIGINAL item slot — the e16 isolation law,
    the projection matches the real cell's own off-axis angle) + the wide
    p9992 band (the recorded manual frame, never parsed);
  - the ours s0 probe cycle shoots them through the ITEM RIG ITSELF
    (`cim gallerypage-item` — the same summon law the ours item cells ride:
    the display at (x+0.5, y+0.5, z+0.5), billboard FIXED, brightness
    15/15, the depth-law translation) and the OFFLINE judge
    (item-sampling-verdict-e67.py) re-diffs the probe crops against the
    flight's own truth crops through THE JOIN'S OWN CODE imported verbatim
    (gallery-diff.py best_ae + crop_cell — zero port drift, the e52
    discipline).

THE LIGHT-TAIL LAW (the 15-e63 leg (c) note): the iprobe_*.tsv meshes ride
the quads dump UNTAILED BY DESIGN — the light tail is the WALK's own
capture law; the probe lanes are the seed-pack build's own report-only
fixtures, never walk cells. A census reader must never count the probe
lanes as a capture gap. (The four item meshes' rows carry (15,15) verbatim
— the item lane's own pin — copied whole.)

Usage:
  item-sampling-probe-e67.py <seed-pack-dir> [--selftest]

  <seed-pack-dir>  the seed job's seed-pack dir (f2v/ + scenes/); reads
  f2v/quads/{items.tsv, sprite-aliases.tsv, <hash>.tsv, textures/}, writes
  the variant meshes + the derived tiles + the items/CMD rows + the probe
  page manifests.

  Idempotent: re-running strips its own previous rows/files/pages first.
"""
import argparse
import hashlib
import math
import os
import shutil
import sys

from PIL import Image

# THE FOUR P8 ITEM REDS (the e66 dig's own CELLS table — the measured aes
# ride the #801 attempt-2 flight, the standing values the battery's ctl
# reproduces modulo the ae-only churn):
# THE PIN HISTORY (the dig receipt, 15-e82): the pins are pointers into the
# payload's CONTENT-ADDRESSED mesh store (quads/<hash>.tsv, named by the
# quad dump's content hash, indexed by quads/items.tsv item->hash). The
# e67 original pins (72d86b56af555317 / 2665903794cc6926 / 8083fa586e4c988e
# / 4ebf8460bd55e440) rode every flight through cache hits; 15-e76 re-pinned
# three of them (7a2433ea9185c1eb / 83e34da8fbaacee9 / db498f827e727412)
# from flight 51335886894's fresh pack — a pack built while the owner's
# refactor (43ca41b) was mid-flight. 15-e82: the FIRST fresh walk since
# then (this repo's scene-mod change re-keyed the truth cache — the walk
# re-ran and re-measured) names the ORIGINAL e67 values again, byte-level
# via the payload's own quads/items.tsv index (train_door ->
# 72d86b56af555317, pane -> 2665903794cc6926, slab unchanged ->
# 8083fa586e4c988e, flour -> 4ebf8460bd55e440) — the e76 hashes were the
# transient post-refactor state, not the standing content. The pins ride
# the CURRENT measured payload (and the judge's own untouched table — the
# judge predates the re-pin and never moved, which is how the e76 drift
# stayed readable: the judge is report-only, the probe's missing-mesh
# assert is the hard gate that named it).
CELLS = [
    ("c2r1", 2, 1, "create:train_door", 60893, "72d86b56af555317"),
    ("c1r2", 1, 2, "create:vertical_framed_glass_pane", 80476, "2665903794cc6926"),
    ("c3r4", 3, 4, "create:waxed_weathered_copper_shingle_slab", 76118, "8083fa586e4c988e"),
    ("c8r5", 8, 5, "create:wheat_flour", 62405, "4ebf8460bd55e440"),
]
VARIANTS = ["ctl", "ftile", "sdens4", "mip2", "bilin57", "bilin64",
            "ramp"]
# THE ITEM BAND (the e66 measured rig): 11x7 = 77 cells, X0=-5, Y0=-60, Z=9;
# the item displays summon at (x+0.5, y+0.5, z+0.5) — the probe pages place
# the variant cells at the ORIGINAL slots so the crop law (the join's own
# crop_cell at the wall-plane projection) yields the same 56px tile.
X0, Y0, Z = -5, -60, 9
# THE PROBE PAGES: p9920.. = one isolated page per (mesh, variant) pair (the
# e16 isolation law), p9992 = the wide band. MAXP=460 caps the walk strides
# — the probe pages never collide with any stride page.
PAGE0 = 9920
PAGE_WIDE = 9992
CMD_BASE = 950000   # above every existing threshold (the e61 ascending law)
# THE FTILE GUTTER (the 14-bs law: 2px gutters beat the mip radius)
FTILE_GUTTER = 2
# THE SDENS DENSITY (the 14-cd precedent: the tile keeps the 4px/texel
# screen density; the client minifies it ~0.9x at the item pages' ~3.58)
SDENS = 4
# 15-e70 THE RAMP ROUTE'S PROJECTION LAW (the e66's own rig, applied per
# mesh): the camera feet (0.5, -60, 0.5), yaw 0/pitch 0 (looking +z), the
# fov 70 VERTICAL -> F_PX = 360/tan(35deg); the item display summons at
# z+0.5; the Ry180 pose maps the front face (the model +z rows) to world
# z = (Z+0.5) - (front_z-8)/16; the eye z (0.5) cancels -> the front
# face's depth zc = Z - (front_z-8)/16 and the screen scale = F_PX/zc
# px/block. The bake rides the 10x sub-grid: N = round(scale*10) -> the
# fetch quantization 16/(2N) texel = 0.014 screen px, the scale residual
# under it. THE DRIFT LAW (the e69): 57.0-vs-57.3 + the (0,0) origin must
# not repeat — the 10x bake kills both by construction. (The measured
# anchors: the door/pane/flour front z_m=8.5 -> 57.325 px/block = the
# e66's measured 57.3, bake 573; the slab's front z_m=16 -> 60.486,
# bake 605.)
F_PX = 360.0 / 0.7002075382097097   # 514.133 = 360/tan(35deg), the e66 rig
RAMP_SUB = 10
MODEL_CENTER = 8.0                  # the item model's center (8,8,8)
PROBE_NS = "c-imagine:iprobe"


def read_rows(path):
    rows = []
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.rstrip("\n")
            if line and not line.startswith("#"):
                rows.append(line.split("\t"))
    return rows


def write_rows(path, rows):
    with open(path, "w", encoding="utf-8") as f:
        for r in rows:
            f.write("\t".join(r) + "\n")


def digest(*parts):
    return hashlib.sha1("|".join(str(p) for p in parts).encode()).hexdigest()[:16]


def front_face_z(mesh_rows):
    """The front face's model z (the max z among the model +z-normal rows,
    the Newell normal in the e66 dig's own accumulation). The sprite faces
    ride n_z > 0 in the captured model space (the e65: the front = +512 on
    the full 16x16 window). The honest fallback = the item display's
    default 1-unit depth (front at 8.5)."""
    best = None
    for r in mesh_rows:
        vs = [[float(r[3 + k * 5 + j]) for j in range(3)] for k in range(4)]
        n = [0.0, 0.0, 0.0]
        for i in range(4):
            a, b = vs[i], vs[(i + 1) % 4]
            n[0] += (a[1] - b[1]) * (a[2] + b[2])
            n[1] += (a[2] - b[2]) * (a[0] + b[0])
            n[2] += (a[0] - b[0]) * (a[1] + b[1])
        if n[2] > 1e-6:
            zmax = max(v[2] for v in vs)
            if best is None or zmax > best:
                best = zmax
    return MODEL_CENTER + 0.5 if best is None else best


def ramp_size(front_z):
    """The bake size N at the 10x screen-scale sub-grid (the e66 law).
    zc = Z - (front_z - 8)/16; the scale = F_PX/zc px/block."""
    zc = Z - (front_z - MODEL_CENTER) / 16.0
    return int(round(F_PX / zc * RAMP_SUB))


def load_sprite(quads, aliases, sprite):
    """The sprite's RGBA pixels via the alias law (native name -> ~<hash>
    -> quads/textures/<hash>.png). None = the honest absence."""
    base = aliases.get(sprite, sprite).lstrip("~")
    p = os.path.join(quads, "textures", f"{base}.png")
    if not os.path.isfile(p):
        return None, base
    return Image.open(p).convert("RGBA"), base


def window_px(uvs, vv, w, h):
    """The uv window's pixel rect on the sprite (the model-uv 16-unit frame
    maps onto the sprite's own pixel grid)."""
    u0, u1 = min(uvs), max(uvs)
    v0, v1 = min(vv), max(vv)
    x0 = max(0, min(w - 1, int(round(u0 / 16.0 * w))))
    x1 = max(1, min(w, int(round(u1 / 16.0 * w))))
    y0 = max(0, min(h - 1, int(round(v0 / 16.0 * h))))
    y1 = max(1, min(h, int(round(v1 / 16.0 * h))))
    return x0, y0, max(1, x1 - x0), max(1, y1 - y0)


def ftile_tile(src, uvs, vv):
    """The 14-bs construction: the window's own pixels 1:1 inside a 2px
    gutter ring. Returns (tile, frame) where frame = the window's model-uv
    rect inside the tile (u_lo, v_lo, u_hi, v_hi in the tile's 16-unit
    frame)."""
    w, h = src.size
    x0, y0, pw, ph = window_px(uvs, vv, w, h)
    g = FTILE_GUTTER
    tile = Image.new("RGBA", (pw + 2 * g, ph + 2 * g), (0, 0, 0, 0))
    tile.paste(src.crop((x0, y0, x0 + pw, y0 + ph)), (g, g))
    tw, th = tile.size
    u_lo = g / tw * 16.0
    u_hi = (g + pw) / tw * 16.0
    v_lo = g / th * 16.0
    v_hi = (g + ph) / th * 16.0
    return tile, (u_lo, v_lo, u_hi, v_hi)


def remap_uv(value, lo, hi, nlo, nhi):
    """The linear uv remap (the 14-bs law: mirrored windows keep their
    orientation — the corner order preserved because the map rides the
    vertex's own relative position, never an index-based rect)."""
    if hi == lo:
        return nlo
    t = (value - lo) / (hi - lo)
    return nlo + t * (nhi - nlo)


def sdens_tile(src):
    """The screen-density tile: the whole sprite nearest-upsamples to
    SDENS px/texel. The model-uv frame (16 units) maps onto the same texels
    at the higher density, so the uv windows ride VERBATIM."""
    w, h = src.size
    return src.resize((w * SDENS, h * SDENS), Image.NEAREST)


def bilin_tile(src, px):
    """15-e68 THE BILINEAR-DENSITY ROUTE (the judge's own live axis): the
    whole sprite bilinear-resizes to px px/tile (the truth's mip-0
    magnification filter emulated at bake — the boundary blends land in
    the tile's own pixels; ours' nearest fetch then rides ~1:1 and
    reproduces the truth's smooth staircase)."""
    return src.resize((px, px), Image.BILINEAR)


def ramp_tile(src, front_z):
    """15-e70 THE RAMP-ALIGNMENT ROUTE (the corrected arm): the whole
    sprite pre-resampled to the MEASURED SCREEN SCALE at the 10x sub-grid
    (the e66 law per mesh — see ramp_size). The tile texel m = the
    continuous bilinear blend at the texel-center position
    (m+0.5)*16/N - 0.5 — PIL's own center convention, the phase-aligned
    origin intrinsic (the fetched ramps land at the truth's boundary
    positions for every fractional screen origin, the selftest receipt).
    Non-square sprites scale each dim by the same factor."""
    n = ramp_size(front_z)
    w, h = src.size
    return src.resize((max(1, int(round(w * n / 16.0))),
                       max(1, int(round(h * n / 16.0)))), Image.BILINEAR)


def mip2_tile(src):
    """The mip-class tile: the whole sprite box-downsamples 2x2 -> 1
    (alpha averaged — the mip-1 content emulated at bake)."""
    w, h = src.size
    px = src.load()
    ow, oh = w // 2, h // 2
    out = Image.new("RGBA", (ow, oh))
    op = out.load()
    for Y in range(oh):
        for X in range(ow):
            ar = ag = ab = aa = 0
            for dy in (0, 1):
                for dx in (0, 1):
                    r, g_, b, a = px[min(w - 1, X * 2 + dx), min(h - 1, Y * 2 + dy)]
                    ar += r; ag += g_; ab += b; aa += a
            op[X, Y] = (ar // 4, ag // 4, ab // 4, aa // 4)
    return out


def derive_variants(mesh_rows, seed_dir, ramp_front_z=None):
    """{variant: [41-col rows]} per mesh + the derived tiles written under
    quads/textures/ + the honest-absence receipt list. The tile cache keys
    on (base, variant, window) — the shared windows share the tile. The
    ramp bake size rides the mesh's own front face (front_face_z when the
    caller passes no explicit value)."""
    if ramp_front_z is None:
        ramp_front_z = front_face_z(mesh_rows)
    quads = os.path.join(seed_dir, "f2v", "quads")
    aliases = {}
    apath = os.path.join(quads, "sprite-aliases.tsv")
    if os.path.isfile(apath):
        for line in open(apath, encoding="utf-8"):
            line = line.rstrip("\n")
            if line and not line.startswith("#"):
                c = line.split("\t")
                if len(c) == 2:
                    aliases[c[0]] = c[1]
    tiles = {}
    missing = []
    out = {v: [] for v in VARIANTS}
    for r in mesh_rows:
        sprite = r[0]
        src, base = load_sprite(quads, aliases, sprite)
        out["ctl"].append(list(r))
        if src is None:
            missing.append(sprite)
            for v in VARIANTS:
                if v != "ctl":
                    out[v].append(list(r))   # the honest absence: unchanged rows
            continue
        us = [float(r[3 + i * 5 + 3]) for i in range(4)]
        vv = [float(r[3 + i * 5 + 4]) for i in range(4)]
        # --- ftile: the per-(sprite, window) guttered 1:1 tile + the remap
        key = (base, "ftile", tuple(round(x, 4) for x in sorted(us) + sorted(vv)))
        entry = tiles.get(key)
        if entry is None:
            tile, frame = ftile_tile(src, us, vv)
            d = digest(base, "ftile", frame[0], frame[1], frame[2], frame[3],
                       tile.size[0], tile.size[1])
            tile.save(os.path.join(quads, "textures", f"{d}.png"))
            entry = (f"~{d}", frame)
            tiles[key] = entry
        tname, (ul, vl, uh, vh) = entry
        u_lo, u_hi = min(us), max(us)
        v_lo, v_hi = min(vv), max(vv)
        r2 = list(r)
        r2[0] = tname
        for i in range(4):
            o = 3 + i * 5
            r2[o + 3] = f"{remap_uv(us[i], u_lo, u_hi, ul, uh):.4f}"
            r2[o + 4] = f"{remap_uv(vv[i], v_lo, v_hi, vl, vh):.4f}"
        out["ftile"].append(r2)
        # --- sdens4 / mip2 / bilin57 / bilin64 / ramp: the whole-sprite
        # tiles, the uv verbatim (the ramp's bake size rides the mesh's
        # own front face — computed once per mesh outside the row loop)
        for v, fn in (("sdens4", sdens_tile), ("mip2", mip2_tile),
                      ("bilin57", lambda t: bilin_tile(t, 57)),
                      ("bilin64", lambda t: bilin_tile(t, 64)),
                      ("ramp", lambda t: ramp_tile(t, ramp_front_z))):
            key = (base, v)
            entry = tiles.get(key)
            if entry is None:
                tile = fn(src)
                d = digest(base, v, tile.size[0], tile.size[1])
                tile.save(os.path.join(quads, "textures", f"{d}.png"))
                entry = f"~{d}"
                tiles[key] = entry
            r2 = list(r)
            r2[0] = entry
            out[v].append(r2)
    return out, missing


def strip(seed_dir):
    """The instrument's own previous staging, stripped whole (the idempotence
    law: only its own family)."""
    quads = os.path.join(seed_dir, "f2v", "quads")
    scenes = os.path.join(seed_dir, "scenes")
    for fn in os.listdir(quads):
        if fn.startswith("iprobe-") and fn.endswith(".tsv"):
            os.unlink(os.path.join(quads, fn))
    for pg in range(PAGE0, PAGE0 + len(CELLS) * len(VARIANTS) + 1):
        p = os.path.join(scenes, f"gallery-item-create-p{pg}.tsv")
        if os.path.isfile(p):
            os.unlink(p)
    pw = os.path.join(scenes, f"gallery-item-create-p{PAGE_WIDE}.tsv")
    if os.path.isfile(pw):
        os.unlink(pw)
    for rel in (os.path.join("f2v", "visual-items.tsv"),
                os.path.join("f2v", "quads", "items.tsv")):
        p = os.path.join(seed_dir, rel)
        if not os.path.isfile(p):
            continue
        kept = [ln for ln in open(p, encoding="utf-8").read().splitlines()
                if "iprobe/" not in ln]
        with open(p, "w", encoding="utf-8") as f:
            for ln in kept:
                f.write(ln + "\n")


def run(seed_dir):
    quads = os.path.join(seed_dir, "f2v", "quads")
    scenes = os.path.join(seed_dir, "scenes")
    os.makedirs(scenes, exist_ok=True)
    strip(seed_dir)
    receipts = {"missing": [], "pages": [], "items": [], "cells": 0}
    cmd = CMD_BASE
    for cell, col, row, state, ae, mesh in CELLS:
        mesh_path = os.path.join(quads, f"{mesh}.tsv")
        if not os.path.isfile(mesh_path):
            raise SystemExit(f"item-sampling-probe: mesh missing: {mesh_path}")
        mesh_rows = read_rows(mesh_path)
        variants, missing = derive_variants(mesh_rows, seed_dir)
        for m in missing:
            if m not in receipts["missing"]:
                receipts["missing"].append(m)
        for v in VARIANTS:
            name = f"{mesh}-{v}"
            write_rows(os.path.join(quads, f"iprobe-{name}.tsv"), variants[v])
            item_id = f"{PROBE_NS}/{name}"
            # the CMD carrier (the visual-items row) + the mesh mapping
            with open(os.path.join(seed_dir, "f2v", "visual-items.tsv"), "a",
                      encoding="utf-8") as f:
                f.write(f"{item_id}\tpaper\t{cmd}.0\n")
            with open(os.path.join(quads, "items.tsv"), "a", encoding="utf-8") as f:
                f.write(f"{item_id}\tiprobe-{name}\n")
            receipts["items"].append(f"{item_id} cmd={cmd}")
            # the isolated probe page: ONE cell at the ORIGINAL slot
            # (the e16 isolation law — the projection matches the real
            # cell's own off-axis angle), the item rig's default vantage.
            x, y = X0 + col, Y0 + row
            with open(os.path.join(scenes, f"gallery-item-create-p{cmd - CMD_BASE + PAGE0}.tsv"),
                      "w", encoding="utf-8") as f:
                f.write(f"# 15-e67 item sampling battery: {cell} {state} ae{ae} {v}\n")
                f.write("\t".join(["cell", str(x), str(y), str(Z), item_id, "0", "ok"]) + "\n")
            receipts["pages"].append(f"p{cmd - CMD_BASE + PAGE0}={cell}/{v}")
            cmd += 1
            receipts["cells"] += 1
    # the wide band: the recorded manual frame, never parsed — the 16
    # cells spread across the band's first two rows (i % 11 / i // 11, no
    # slot collisions); the original-slot reproduction rides the isolated
    # ctl pages, the wide = the band overview only.
    wide = os.path.join(scenes, f"gallery-item-create-p{PAGE_WIDE}.tsv")
    with open(wide, "w", encoding="utf-8") as f:
        f.write("# 15-e67 the wide band (recorded never parsed)\n")
        i = 0
        for cell, col, row, state, ae, mesh in CELLS:
            for v in VARIANTS:
                c, r = i % 11, i // 11
                x, y = X0 + c, Y0 + r
                f.write("\t".join(["cell", str(x), str(y), str(Z),
                                   f"{PROBE_NS}/{mesh}-{v}", "0", "ok"]) + "\n")
                i += 1
    receipts["pages"].append(f"p{PAGE_WIDE}=wide")
    return receipts


def selftest():
    tmp = "/tmp/item-sampling-probe-selftest"
    shutil.rmtree(tmp, ignore_errors=True)
    os.makedirs(f"{tmp}/f2v/quads/textures")
    os.makedirs(f"{tmp}/scenes")
    # a synthetic 16x16 sprite: a bright column at x=3 (the wood-edge stand-in),
    # a dark interior, alpha 0 at the margins
    sp = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = sp.load()
    for y in range(16):
        for x in range(16):
            if 3 <= x <= 12 and 3 <= y <= 12:
                px[x, y] = (200, 60, 40, 255) if x != 3 else (230, 220, 180, 255)
    sp.save(f"{tmp}/f2v/quads/textures/abcdef0123456789.png")
    with open(f"{tmp}/f2v/quads/sprite-aliases.tsv", "w") as f:
        f.write("# native sprite\tdecoded capture\ntest:sprite\t~abcdef0123456789\n")

    def row(sprite, verts, lights=("15", "15")):
        r = [sprite, "1", "0"]
        for v in verts:
            r += [f"{v[0]:.4f}", f"{v[1]:.4f}", f"{v[2]:.4f}", f"{v[3]:.4f}", f"{v[4]:.4f}"]
        r += ["1.000"] * 12 + ["1.000000"] * 4 + list(lights)
        return r

    # the front-face-like row (the full window, the mirrored-u corner order
    # the captured door row carries: u DECREASES in x on the second pair)
    front = row("test:sprite", [
        (0, 0, 8.5, 0.0156, 0.0156), (16, 0, 8.5, 15.9844, 0.0156),
        (16, 16, 8.5, 15.9844, 15.9844), (0, 16, 8.5, 0.0156, 15.9844)])
    # a mirrored 1-texel wall column (the u 3.999 -> 3.001 form)
    wall = row("test:sprite", [
        (3.49, 0, 7.99, 3.999, 2.0), (3.51, 0, 7.99, 3.001, 2.0),
        (3.51, 14, 7.99, 3.001, 15.98), (3.49, 14, 7.99, 3.999, 15.98)])
    mesh = [front, wall]
    with open(f"{tmp}/f2v/quads/aa11bb22cc33dd44.tsv", "w") as f:
        for r in mesh:
            f.write("\t".join(r) + "\n")
    with open(f"{tmp}/f2v/quads/items.tsv", "w") as f:
        f.write("test:thing\taa11bb22cc33dd44\n")
    with open(f"{tmp}/f2v/visual-items.tsv", "w") as f:
        f.write("test:thing\tpaper\t301427.0\n")

    variants, missing = derive_variants(mesh, tmp)
    assert not missing, missing
    # ctl verbatim
    assert variants["ctl"] == [list(r) for r in mesh]
    # ftile: the full-window row's tile = 20x20 (16+2x2 gutters), the frame
    # = the inner rect in model units
    fr = variants["ftile"][0]
    assert fr[0].startswith("~"), fr[0]
    d = fr[0][1:]
    tile = Image.open(f"{tmp}/f2v/quads/textures/{d}.png")
    assert tile.size == (20, 20), tile.size
    # the remapped uv corners: the frame lo = 2/20*16 = 1.6, hi = 18/20*16 = 14.4
    for i, expect in ((0, 1.6), (1, 14.4), (2, 14.4), (3, 1.6)):
        got = float(fr[3 + i * 5 + 3])
        assert abs(got - expect) < 1e-3, (i, got)
    # the mirrored wall's 1-texel tile = 5x18 wide, chirality preserved
    wr = variants["ftile"][1]
    d2 = wr[0][1:]
    t2 = Image.open(f"{tmp}/f2v/quads/textures/{d2}.png")
    assert t2.size == (5, 18), t2.size
    us2 = [float(wr[3 + i * 5 + 3]) for i in range(4)]
    # the vertex-0 (u=3.999 = the hi side) maps hi; the vertex-1 (u=3.001) maps lo
    assert us2[0] > us2[1], us2
    # sdens4: the 64x64 tile, the uv verbatim, the texel correspondence
    sr = variants["sdens4"][0]
    d3 = sr[0][1:]
    t3 = Image.open(f"{tmp}/f2v/quads/textures/{d3}.png")
    assert t3.size == (64, 64), t3.size
    assert sr[3 + 3] == front[3 + 3] and sr[3 + 4] == front[3 + 4], "uv moved"
    tp = t3.load()
    spx = sp.load()
    for i in range(16):
        assert tp[i * 4, 4 * 4] == spx[i, 4], (i, tp[i * 4, 4 * 4], spx[i, 4])
    # mip2: the 8x8 tile, the box blend (the bright column at x=3 blends 1/2)
    mr = variants["mip2"][0]
    d4 = mr[0][1:]
    t4 = Image.open(f"{tmp}/f2v/quads/textures/{d4}.png")
    assert t4.size == (8, 8), t4.size
    mp = t4.load()
    # the sprite cols 2,3 -> the mip col 1: col2=(200,60,40,255)? no — col2 is
    # transparent at y=4? the interior starts at 3: cols 2,3 at y 4,5:
    # col2=(0,0,0,0), col3=(230,220,180,255) -> (115,110,90,127)
    got = mp[1, 2]
    assert got == (115, 110, 90, 127), got  # (0+230)//2 per channel, alpha 510//4
    # 15-e70 THE RAMP ROUTE'S RECEIPTS (the corrected arm):
    # (a) the size law — the synthetic mesh's front at z=8.5 -> the e66's
    # measured 57.325 px/block -> the 10x bake 573; a z=16 front (the slab
    # class) -> 605; the front_face_z detection rides the Newell +z rows
    assert front_face_z(mesh) == 8.5, front_face_z(mesh)
    assert ramp_size(8.5) == 573, ramp_size(8.5)
    assert ramp_size(16.0) == 605, ramp_size(16.0)
    rr = variants["ramp"][0]
    d5 = rr[0][1:]
    t5 = Image.open(f"{tmp}/f2v/quads/textures/{d5}.png")
    assert t5.size == (573, 573), t5.size
    assert rr[3 + 3] == front[3 + 3] and rr[3 + 4] == front[3 + 4], "uv moved"
    # (b) THE BLEND ALGEBRA — a 1-D step sprite (cols 0..7 = 40, cols
    # 8..15 = 200): the tile texel m = the continuous blend at
    # (m+0.5)*16/573 - 0.5 (PIL's center convention); the 50% point sits
    # at m=286 (p=7.5), the pure regions reproduce the texels, the
    # transition spans m 269..304 (p in (7,8) = 36 texels) monotone
    step = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    spx2 = step.load()
    for y in range(16):
        for x in range(16):
            v = 40 if x < 8 else 200
            spx2[x, y] = (v, v, v, 255)
    st = ramp_tile(step, 8.5)
    assert st.size == (573, 573), st.size
    stp = st.load()
    mid = 573 // 2
    m50 = int(round((7.5 + 0.5) * 573.0 / 16.0 - 0.5))
    assert m50 == 286, m50
    got50 = stp[m50, mid][0]
    assert abs(got50 - 120) <= 2, (m50, got50)
    assert stp[100, mid][0] == 40, stp[100, mid]
    assert stp[400, mid][0] == 200, stp[400, mid]
    prof = [stp[m, mid][0] for m in range(269, 305)]
    assert all(prof[i] <= prof[i + 1] for i in range(len(prof) - 1)), \
        "the transition not monotone"
    assert prof[0] < 45 and prof[-1] > 195, (prof[0], prof[-1])
    # (c) THE PHASE-ALIGNMENT RECEIPT (the drift-must-not-repeat proof):
    # simulate ours' texel-edge-quantized nearest fetch (m = floor(u*N))
    # against the direct continuous blend f(u*16-0.5) for FRACTIONAL
    # screen origins — the fetched profile must reproduce the truth's
    # blend within the quantization bound for EVERY origin (the
    # phase-aligned origin intrinsic); the bilin57 arm's error rides
    # LARGER under the same sweep (the e69 drift, measured here)
    S = F_PX / (Z - (8.5 - 8.0) / 16.0)          # 57.325 px/block, exact
    tsprite = [40.0] * 8 + [200.0] * 16

    def blend_at(pos):
        a = int(math.floor(pos))
        fr = pos - a
        ca = tsprite[max(0, min(15, a))]
        cb = tsprite[max(0, min(15, a + 1))]
        return ca * (1.0 - fr) + cb * fr

    def fetch_err(tile_px, mid_row, n, scale):
        worst = 0.0
        for o in (0.0, 0.17, 0.5, 0.83):
            for x in range(58):
                u = (x + 0.5 - o) / scale
                if u < 0 or u >= 1:
                    continue
                m = int(math.floor(u * n))
                m = max(0, min(n - 1, m))
                got = tile_px[m, mid_row][0]
                want = blend_at(u * 16.0 - 0.5)
                worst = max(worst, abs(got - want))
        return worst

    err_ramp = fetch_err(stp, mid, 573, S)
    assert err_ramp <= 4.0, err_ramp
    st57 = step.resize((57, 57), Image.BILINEAR)
    err_b57 = fetch_err(st57.load(), 28, 57, S)
    assert err_b57 > err_ramp, (err_b57, err_ramp)
    print(f"  the ramp receipts: the 50% blend {got50} at m={m50}, "
          f"the fetch error ramp573={err_ramp:.1f} vs bilin57={err_b57:.1f} luma")
    # the digest law: deterministic across runs
    v2, m2 = derive_variants(mesh, tmp)
    assert v2["ftile"][0][0] == fr[0], "digest drifted"

    # the full staging on a synthetic seed dir
    with open(f"{tmp}/f2v/quads/{CELLS[0][5]}.tsv", "w") as f:
        for r in mesh:
            f.write("\t".join(r) + "\n")
    with open(f"{tmp}/f2v/quads/{CELLS[1][5]}.tsv", "w") as f:
        for r in mesh:
            f.write("\t".join(r) + "\n")
    with open(f"{tmp}/f2v/quads/{CELLS[2][5]}.tsv", "w") as f:
        for r in mesh:
            f.write("\t".join(r) + "\n")
    with open(f"{tmp}/f2v/quads/{CELLS[3][5]}.tsv", "w") as f:
        for r in mesh:
            f.write("\t".join(r) + "\n")
    rec = run(tmp)
    assert rec["cells"] == len(CELLS) * len(VARIANTS), rec["cells"]
    assert len(rec["items"]) == len(CELLS) * len(VARIANTS), rec["items"]
    p0 = open(f"{tmp}/scenes/gallery-item-create-p{PAGE0}.tsv").read().splitlines()
    assert p0[0].startswith("#"), p0[0]
    cell0 = p0[1].split("\t")
    assert cell0[0] == "cell" and cell0[1] == str(X0 + 2) and cell0[2] == str(Y0 + 1) \
        and cell0[3] == str(Z), cell0
    assert cell0[4] == f"{PROBE_NS}/{CELLS[0][5]}-ctl", cell0[4]
    # the cmds ride 950000+ ascending
    vi = [ln for ln in open(f"{tmp}/f2v/visual-items.tsv").read().splitlines()
          if "iprobe/" in ln]
    assert len(vi) == len(CELLS) * len(VARIANTS), len(vi)
    assert vi[0].endswith("\t950000.0"), vi[0]
    # the idempotence: the second run lands byte-identical staging
    before = {fn: open(f"{tmp}/scenes/{fn}").read()
              for fn in os.listdir(f"{tmp}/scenes")}
    run(tmp)
    after = {fn: open(f"{tmp}/scenes/{fn}").read()
             for fn in os.listdir(f"{tmp}/scenes")}
    assert before == after, "idempotence broke"
    # the honest absence: an unknown sprite rides unchanged + named
    ghost = list(front)
    ghost[0] = "test:missing"
    v3, m3 = derive_variants([ghost], tmp)
    assert m3 == ["test:missing"] and v3["ftile"][0][0] == "test:missing"
    # the ramp honest absence rides the same law
    assert v3["ramp"][0][0] == "test:missing", v3["ramp"][0][0]
    print("item-sampling-probe-e67 selftest: ALL OK")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("seed_dir", nargs="?")
    ap.add_argument("--selftest", action="store_true")
    a = ap.parse_args()
    if a.selftest:
        selftest()
        return
    if not a.seed_dir:
        raise SystemExit("usage: item-sampling-probe-e67.py <seed-pack-dir> [--selftest]")
    rec = run(a.seed_dir)
    print(f"item-sampling-probe-e67: staged {rec['cells']} probe items "
          f"({len(VARIANTS)} routes x {len(CELLS)} meshes), "
          f"{len(rec['pages'])} pages (p{PAGE0}..p{PAGE0 + rec['cells'] - 1} + p{PAGE_WIDE})")
    if rec["missing"]:
        print("  honest absences (the rows ride unchanged): "
              + ", ".join(rec["missing"]))


if __name__ == "__main__":
    main()
