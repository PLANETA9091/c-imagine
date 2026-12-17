#!/usr/bin/env python3
"""15-e14 THE HANGING-SIGN CHAIN-PLANE PROBE (the harness probe, report-only).

THE LIGHT-TAIL LAW (the 15-e63 leg (c) note, riding the dump harness's own
ledger): the probe_*.tsv meshes this writer emits ride the quads dump
UNTAILED BY DESIGN — the light tail (the per-vertex smooth-light pairs, the
41/42/47/48 shapes) is the WALK's own capture law; the probe lanes are the
seed-pack build's own report-only fixtures, staged outside the repo tree
(gitignored seed-pack/), never walk cells. The fidelity census's
light_untailed_quads names exactly these fixtures — the walk's own meshes
ride 0 untailed (the tail is COMPLETE); a future census reader must never
count the probe lanes as a capture gap.

THE CLASS (measured on the c1e365ac flight, run 47864355318): every
hanging-sign red family (456 reds = 26% of the campaign's verdict reds —
the farmersdelight *_hanging_canvas_sign and the biomesoplenty
*_hanging_sign families) renders the BOARD and loses the ABOVE-BOARD
content (the chains / the arch) on the ours leg. The offline forensics:

  - the pack's wrapper model (gallery/g71025.json) CARRIES the chain
    elements (8 elements: the chain front/back planes + the bar + the
    strips + the board front/back);
  - the hosted captured tile (captured_876f633eb0dd81a1.png, 64x32)
    CARRIES the chain pixels (28 opaque px in the chain uv rect);
  - an offline orthographic projection of the emitted model samples the
    tile rects EXACTLY like the truth's arch (the receipt render
    reproduced the truth crop pixel-for-pixel);
  - the 26.3 client source (decompiled from the real 26.3 client jar,
    vineflower): UnbakedCuboidGeometry.bake keeps every non-degenerate
    element, ItemQuads.split drops nothing, ItemFeatureRenderer submits
    every quad, DisplayRenderer$ItemDisplayRenderer is the standard
    180-degree Y submit — NOTHING in the vanilla path filters the chains;
  - the GREEN wall-sign wrapper (g71008) proves the same element class
    (0.02-deep center-plane boxes, south faces, rotations) RENDERS.

So the kill is a live render fact this static sweep cannot name. This
probe derives SEVEN mesh variations of the same captured sign mesh, adds
them to the pack inputs (the build assigns cmds and emits wrappers), and
the probe page (gallery-farmersdelight-p999) places them in one band for
one shot. The verdict measures the above-board dark presence per cell:

  p0 ctl      the verbatim mesh (the emission reproduces the class; the
              control that must stay RED/absent)
  p1 zbox     the chain planes as a REAL 6-quad box z 7..9 (the board
              box's own construction, proven renderable)
  p2 yin      the chain planes clamped y 10..15.75 (no y=16 touch)
  p3 uvfull   one chain plane with the FULL tile uv (0,0)-(16,16) — the
              alpha/cutout discrimination (the full tile renders the
              chains over sky if alpha is innocent)
  p4 uvopaque the chain planes sampling the BOARD's opaque rect — the
              presence control (opaque content must render or the whole
              plane class is dead)
  p5 down     the chain planes moved to y 2..8 (the board's proven
              renderable zone, same plane shape)
  p6 xshift   the chain planes moved to x 18..30 (out-of-block, the green
              wall sign's own out-of-bounds class)

Usage:
  sign-probe.py <seed-pack-dir> [--selftest]

  <seed-pack-dir>  the seed job's seed-pack dir (f2v/ + scenes/); the
  script reads the FD hanging-sign mesh from f2v/quads/, writes the seven
  variant meshes next to it, appends the seven rows to f2v/visual-gallery.tsv
  (the build resolves #qprobe<N> meshes and assigns the cmds), and writes
  scenes/gallery-farmersdelight-p999.tsv (the probe band manifest).

  Idempotent: re-running strips its own previous rows/files first.
"""
import argparse
import hashlib
import os
import shutil
import sys

from PIL import Image

# the captured FD brown hanging sign (attached=true,rotation=0) mesh in the
# seed's quads dir — the c1e365ac receipt (6564c5b806346b46.tsv, 12 quads)
SIGN_STATE = "farmersdelight:brown_hanging_canvas_sign[attached=true,rotation=0,waterlogged=false]"
SIGN_MESH = "6564c5b806346b46"
VARIANTS = ["ctl", "zbox", "yin", "uvfull", "uvopaque", "down", "xshift", "uvstrip", "uvrow", "uvtile", "uvdot",
            "zminus", "zfront", "zback", "uvstretch"]
# 15-e18 THE Z-EDGE BATTERY: the uvdot flight (the e88a9b99 rerun) measured
# the opaque-dot split DEAD — even the fully-opaque 1x1-texel windows die at
# the z-centered plane, while uvopaque's 14x2-texel fully-opaque window
# LIVES there and zbox's arch window LIVES at the board's z. The kill's z
# extent is unmeasured: the three new variants shift the VERBATIM chain
# planes off the exact center plane (7.98..8.0) — zminus (-0.02 -> 7.96..7.98),
# zfront (+0.02 -> 8.0..8.02), zback (-1.0 -> 6.98..7.02, the board's own
# back depth). The live edge names the emitter's re-z law (the re-z is
# pixel-free at the walk's yaw-0 vantages and ~0.04 px at any aim).
# 15-e16 THE WINDOW-SHAPE BATTERY: the 77b1fa20 flight (47912412200) named
# the kill's measured shape — a 2x2 table the client source cannot split
# further (the bake/submit path is IDENTICAL for every quad in the table:
# the same cutoutBlockItemSheet, the same TRANSPARENT family, the same
# winding): (z 7.98..8 planes) x (win 3.5..6.5x3..6) = DEAD (the ctl
# chains), the SAME z with win 0..16 = LIVE (uvfull), the SAME z with the
# fully-opaque win = LIVE (uvopaque), the SAME window at the board's
# z-depth = LIVE (zbox planes — the client's CuboidFace$UVs normalizes the
# window order away, so zbox's inverted json uv rides the IDENTICAL UVs
# record). The three new variants split the VERBATIM chain planes into
# sub-quads whose windows are the corresponding sub-rects of the captured
# window — the face mapping is preserved EXACTLY (the pixel-honest fix
# shape): uvstrip = the 12 per-texel-column sub-quads, uvrow = the 6
# per-texel-row sub-quads, uvtile = the 72 per-texel sub-quads. Whichever
# split restores the arch names the emitter's fix law.
PAGE = 9990
PAGE0 = 990
# the camera's eye offset: the viewer's feet at cell.y + 1 put the eye at
# cell.y + 2.62, so the whole cell (0..1) spans 10.8..17.1 deg below the
# frame center at the 8.5-block depth — the chains (mesh y 10..16) ride
# center + 112..137 px, inside every window the verdict needs.
CAM_BACK = 8
# xshift's chains: mesh x 18..30 -> 1.125..1.875 blocks right of the cell
# origin; the camera shifts to their center (mesh x 24 -> +1.5 blocks).
XSHIFT_CAM_DX = 1.5
# THE PROBE BAND = THE P4 BAND'S OWN CELLS (the seed reads the truth walk's
# gallery-farmersdelight-p4.tsv and picks seven evenly-spaced positions):
# the walk's world has real content ONLY at the band's own coordinates —
# the first flight measured the lesson (a synthetic flat band at y -70 rode
# the unloaded void: the shot = one full-dark frame, one blob, all seven
# cells honestly ABSENT). The displays replace the p4 cells (the leftover
# real blocks stay behind, the closer display geometry wins the pixels) and
# the shot rides the p4 page's own vantage (the walk's law on the p4 cells).
SOURCE_PAGE = 4
PICKS = 7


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


def vert_cols(px, py, pz, u, v):
    return [f"{px:.4f}", f"{py:.4f}", f"{pz:.4f}", f"{u:.4f}", f"{v:.4f}"]


def quad_row(sprite, mat, c2, verts, lights):
    """One 41-col captured-mesh row: sprite, mat, c2, 4x(p,u), 12 shade,
    4 alpha, block, sky. verts = [(px,py,pz,u,v) x4]."""
    row = [sprite, str(mat), str(c2)]
    for v in verts:
        row += vert_cols(*v)
    row += ["1.000"] * 12
    row += ["1.000000"] * 4
    row += [str(lights[0]), str(lights[1])]
    return row


def geom_bounds(rows):
    xs, ys, zs = [], [], []
    for r in rows:
        for i in range(4):
            o = 3 + i * 5
            xs.append(float(r[o])); ys.append(float(r[o + 1])); zs.append(float(r[o + 2]))
    return min(xs), min(ys), min(zs), max(xs), max(ys), max(zs)


def quad_area(r):
    """The quad's |normal| (the zero-area rows ride 0)."""
    vs = []
    for i in range(4):
        o = 3 + i * 5
        vs.append((float(r[o]), float(r[o + 1]), float(r[o + 2])))
    ux = [vs[1][k] - vs[0][k] for k in range(3)]
    vx = [vs[2][k] - vs[0][k] for k in range(3)]
    cx = ux[1] * vx[2] - ux[2] * vx[1]
    cy = ux[2] * vx[0] - ux[0] * vx[2]
    cz = ux[0] * vx[1] - ux[1] * vx[0]
    return (cx * cx + cy * cy + cz * cz) ** 0.5


def chain_rows(rows):
    """The captured chain-region quads with REAL area (the two front/back
    planes, q3/q5 in the c1e365ac receipt). The zero-area edge rows are the
    e330 skip's own input — the variants must measure the REAL planes."""
    out = []
    for r in rows:
        vs = []
        for i in range(4):
            o = 3 + i * 5
            vs.append((float(r[o]), float(r[o + 1]), float(r[o + 2]),
                       float(r[o + 3]), float(r[o + 4])))
        ys = [v[1] for v in vs]
        zs = [v[2] for v in vs]
        # the chain region = the upper half (y 10..16) at the center plane,
        # and the quad must carry real geometry (not the degenerate edges)
        if min(ys) >= 9.9 and max(ys) <= 16.1 and max(zs) <= 8.1 and quad_area(r) > 1.0:
            out.append(r)
    return out


def shift_rows(rows, dx=0.0, dy=0.0, dz=0.0):
    out = []
    for r in rows:
        r2 = list(r)
        for i in range(4):
            o = 3 + i * 5
            r2[o] = f"{float(r[o]) + dx:.4f}"
            r2[o + 1] = f"{float(r[o + 1]) + dy:.4f}"
            r2[o + 2] = f"{float(r[o + 2]) + dz:.4f}"
        out.append(r2)
    return out


def clamp_y(rows, ymax):
    """Clamp every vertex y to ymax (the y=16 boundary-touch variant)."""
    out = []
    for r in rows:
        r2 = list(r)
        for i in range(4):
            o = 3 + i * 5
            y = min(float(r[o + 1]), ymax)
            r2[o + 1] = f"{y:.4f}"
        out.append(r2)
    return out


def reuv_rows(rows, rect):
    """Rewrite the uv window of every quad to the given (u0,v0,u1,v1),
    preserving the captured corner order (the chain quads: v0/v1 = the top
    edge with u DECREASING in x — the mirrored-u convention; v2/v3 = the
    bottom). A per-rect monotone assignment keeps every quad a UV RECT
    (the rect route), never the polygon sheet route."""
    out = []
    for r in rows:
        r2 = list(r)
        u0, v0, u1, v1 = rect
        # v0 (top-right), v1 (top-left), v2 (bottom-left), v3 (bottom-right)
        r2[6] = f"{u1:.4f}"; r2[7] = f"{v0:.4f}"
        r2[11] = f"{u0:.4f}"; r2[12] = f"{v0:.4f}"
        r2[16] = f"{u0:.4f}"; r2[17] = f"{v1:.4f}"
        r2[21] = f"{u1:.4f}"; r2[22] = f"{v1:.4f}"
        out.append(r2)
    return out


def board_uv_rect(rows):
    """The board quads' uv window (the opaque rect) from the mesh itself."""
    for r in rows:
        vs = []
        for i in range(4):
            o = 3 + i * 5
            vs.append((float(r[o]), float(r[o + 1]), float(r[o + 2])))
        ys = [v[1] for v in vs]
        zs = [v[2] for v in vs]
        if max(ys) <= 10.1 and max(abs(z - 8.0) for z in zs) > 0.05:
            us = [float(r[3 + i * 5 + 3]) for i in range(4)]
            vv = [float(r[3 + i * 5 + 4]) for i in range(4)]
            return (min(us), min(vv), max(us), max(vv))
    return (0.5, 7.0, 4.0, 12.0)


def box_rows(rows, x0, x1, y0, y1, z0, z1):
    """The six box quads the BOARD box rides (the proven construction):
    front/back planes + 4 edge strips, uv = the chain window for the big
    faces, the board's uv for nothing (the strips ride the chain window
    too — they are 1px slivers in the source)."""
    sprite = rows[0][0]
    lights = (rows[0][39], rows[0][40])
    out = []
    # south face (z = z1): corners wound like the captured front plane
    out.append(quad_row(sprite, 1, -1, [
        (x1, y1, z1, 3.5, 3.0), (x0, y1, z1, 6.5, 3.0),
        (x0, y0, z1, 6.5, 6.0), (x1, y0, z1, 3.5, 6.0)], lights))
    # north face (z = z0)
    out.append(quad_row(sprite, 1, -1, [
        (x0, y1, z0, 3.5, 3.0), (x1, y1, z0, 6.5, 3.0),
        (x1, y0, z0, 6.5, 6.0), (x0, y0, z0, 3.5, 6.0)], lights))
    # west (x = x0), east (x = x1), top (y = y1), bottom (y = y0)
    out.append(quad_row(sprite, 1, -1, [
        (x0, y1, z1, 3.5, 3.0), (x0, y1, z0, 3.5, 6.0),
        (x0, y0, z0, 6.5, 6.0), (x0, y0, z1, 6.5, 3.0)], lights))
    out.append(quad_row(sprite, 1, -1, [
        (x1, y1, z0, 3.5, 3.0), (x1, y1, z1, 3.5, 6.0),
        (x1, y0, z1, 6.5, 6.0), (x1, y0, z0, 6.5, 3.0)], lights))
    out.append(quad_row(sprite, 1, -1, [
        (x0, y1, z0, 3.5, 3.0), (x1, y1, z0, 6.5, 3.0),
        (x1, y1, z1, 6.5, 6.0), (x0, y1, z1, 3.5, 6.0)], lights))
    out.append(quad_row(sprite, 1, -1, [
        (x0, y0, z1, 3.5, 3.0), (x1, y0, z1, 6.5, 3.0),
        (x1, y0, z0, 6.5, 6.0), (x0, y0, z0, 3.5, 6.0)], lights))
    return out


def derive_variants(mesh_rows, seed_dir=None):
    """The fifteen variant meshes: {name: [41-col rows]}.

    15-e16 adds the three SPLIT variants (the pixel-honest fix shapes):
    each rebuilds the chain quads as sub-quads whose windows are the
    corresponding sub-rects of the captured window — the union of the
    sub-windows equals the captured window and the union of the
    sub-positions equals the captured plane, so the face mapping is
    preserved exactly. The chain quads ride axis-aligned rects (x
    2..14, y 10..16, z 7.98..8.0), so the slices cut cleanly."""
    chains = chain_rows(mesh_rows)
    if not chains:
        raise SystemExit("sign-probe: no chain-region quads found in the mesh")
    buv = board_uv_rect(mesh_rows)
    out = {}
    # p0 ctl: the verbatim mesh (the zero-area edge rows ride — the
    # emission's own skip reproduces the class's exact input)
    out["ctl"] = [list(r) for r in mesh_rows]
    # p1 zbox: the chains as a real box z 7..9 (the board's construction)
    out["zbox"] = box_rows(mesh_rows, 2.0, 14.0, 10.0, 16.0, 7.0, 9.0)
    # p2 yin: the chain planes clamped under the y=16 boundary
    out["yin"] = clamp_y([list(r) for r in chains], 15.75)
    # p3 uvfull: the chain planes with the FULL tile uv
    out["uvfull"] = reuv_rows([list(r) for r in chains], (0.0, 0.0, 16.0, 16.0))
    # p4 uvopaque: the chain planes sampling the board's opaque rect
    out["uvopaque"] = reuv_rows([list(r) for r in chains], buv)
    # p5 down: the chain planes in the board's renderable zone
    out["down"] = shift_rows([list(r) for r in chains], dy=-8.0)
    # p6 xshift: the chain planes out of the block (the wall-sign class)
    out["xshift"] = shift_rows([list(r) for r in chains], dx=16.0)
    # 15-e16 the window-shape battery: the pixel-honest splits
    out["uvstrip"] = split_chain_quads(chains, cols=12, rows_n=1)
    out["uvrow"] = split_chain_quads(chains, cols=1, rows_n=6)
    out["uvtile"] = split_chain_quads(chains, cols=12, rows_n=6)
    # 15-e17 the OPAQUE-DOT split (the fix candidate the 2x2 table plus the
    # splits' death points at): the ab0583d2 flight measured ALL THREE
    # splits DEAD — any sub-window of the captured span kills the quad at
    # the z-centered plane — while the FULLY-OPAQUE window LIVES there
    # (uvopaque) and the mixed window lives at the board's z (zbox). uvdot
    # splits each chain quad into the per-opaque-texel sub-quads: the tile
    # (f2v/quads/textures/<sprite>.png) scans the quad's uv window; every
    # alpha-255 texel becomes one sub-quad riding its exact 1x1-texel
    # window (fully opaque -> the NONE family, the SOLID layer — the
    # uvopaque-proven live path), the transparent texels become nothing
    # (the cutout's own discard, pixel-identical); the face mapping is
    # preserved texel-for-texel.
    out["uvdot"] = split_opaque_texels(chains, seed_dir)
    # 15-e18 the z-edge battery: the verbatim chain planes shifted off the
    # block's center plane
    out["zminus"] = shift_rows([list(r) for r in chains], dz=-0.02)
    out["zfront"] = shift_rows([list(r) for r in chains], dz=+0.02)
    out["zback"] = shift_rows([list(r) for r in chains], dz=-1.0)
    # 15-e19 THE FULL-TILE REBASE (the last standing fix shape): the
    # d04905eb flight measured ALL THREE z-shifts DEAD — the captured
    # plane's identity itself rides the kill (any window of the captured
    # span, any z in the block, the constructed splits too) — while the
    # FULL-TILE window lives on the same planes (uvfull). uvstretch rebases
    # the chain quads onto a DERIVED TILE: the quad's uv window region is
    # stretched nearest-neighbor to fill a fresh 64x32 tile, the quad's
    # window becomes (0,0)-(16,16), and the face <-> texel mapping is
    # preserved exactly (the stretch factor cancels the window change:
    # every face unit still samples its own source texel, the texel
    # boundaries land at the same face positions). The measured law (2)
    # predicts LIVE.
    out["uvstretch"] = stretch_to_full_tile(chains, seed_dir)
    return out


def stretch_to_full_tile(chain_quads, seed_dir):
    """The full-tile rebase (15-e19). Each distinct sprite's window union is
    stretched nearest-neighbor to fill a fresh tile (named
    <base>_stretch.png next to the original); the quads re-point to the
    derived sprite with the full-tile window (0,0)-(16,16). The face
    mapping is preserved: the face position p within the original window
    maps the source texel floor((p - u0)/span * src_w); under the
    full-tile window the same face position maps the derived texel
    floor(p/span * dst_w) — the derived tile carries the source texel at
    exactly that index (the stretch copy), so the sampled content per face
    position is unchanged. Missing tile -> the quads ride unchanged (the
    honest absence)."""
    out = []
    tiles = {}
    for r in chain_quads:
        us = [float(r[3 + i * 5 + 3]) for i in range(4)]
        vv = [float(r[3 + i * 5 + 4]) for i in range(4)]
        u0, u1 = min(us), max(us)
        v0, v1 = min(vv), max(vv)
        sprite = r[0]
        if u1 - u0 < 1e-6 or v1 - v0 < 1e-6:
            continue
        entry = tiles.get(sprite)
        if entry is None:
            path = tile_path(seed_dir, sprite)
            if not os.path.isfile(path):
                continue
            src = Image.open(path).convert("RGBA")
            sw, sh = src.size
            x0 = int(round(u0 * sw / 16.0))
            x1 = int(round(u1 * sw / 16.0))
            y0 = int(round(v0 * sh / 16.0))
            y1 = int(round(v1 * sh / 16.0))
            dst = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
            dp = dst.load()
            sp = src.load()
            span_w = max(1, x1 - x0)
            span_h = max(1, y1 - y0)
            for Y in range(sh):
                sy = y0 + min(span_h - 1, Y * span_h // sh)
                for X in range(sw):
                    sx = x0 + min(span_w - 1, X * span_w // sw)
                    dp[X, Y] = sp[sx, sy]
            # 15-e20 THE 16-HEX NAME LAW: the build's hostSprite accepts
            # only ~[0-9a-f]{16} (the captured-sprite registry format) —
            # the derived tile rides a deterministic 16-hex digest of the
            # source name, never a suffixed name (the ab0583d2..472c539e
            # flight's uvstretch absence = the invalid-sprite reference,
            # the honest missing-texture, NOT the named kill)
            base = sprite.lstrip("~")
            new_name = hashlib.sha1(f"{base}stretch".encode()).hexdigest()[:16]
            dst_path = os.path.join(seed_dir, "f2v", "quads", "textures", f"{new_name}.png")
            os.makedirs(os.path.dirname(dst_path), exist_ok=True)
            dst.save(dst_path)
            entry = f"~{new_name}"
            tiles[sprite] = entry
        out.append(quad_row(r[0].replace(sprite, entry), 1, -1, [
            (float(r[3 + i * 5]), float(r[3 + i * 5 + 1]), float(r[3 + i * 5 + 2]),
             0.0 if i in (1, 2) else 16.0, 0.0 if i >= 2 else 16.0)
            for i in range(4)], (r[39], r[40])))
    return out


def tile_path(seed_dir, sprite):
    """The capture tile for a mesh sprite name ('~876f633e...' ->
    f2v/quads/textures/876f633e....png)."""
    base = sprite.lstrip("~")
    return os.path.join(seed_dir, "f2v", "quads", "textures", f"{base}.png")


def split_opaque_texels(chain_quads, seed_dir):
    """The opaque-dot split (15-e17). Each chain quad's uv window maps onto
    the tile; every fully-opaque texel inside becomes one 1x1-texel
    sub-quad at its exact face position. The face <-> texel mapping is the
    quad's own linear map, so the render is pixel-identical to the
    captured quad's opaque content (the transparent texels drew nothing in
    the truth either). Missing tile -> no dots (the variant rides empty —
    the honest absence, the receipt names it)."""
    out = []
    tile_cache = {}
    for r in chain_quads:
        x_min, y_min, z_min, x_max, y_max, z_max = geom_bounds([r])
        us = [float(r[3 + i * 5 + 3]) for i in range(4)]
        vv = [float(r[3 + i * 5 + 4]) for i in range(4)]
        u0, u1 = min(us), max(us)
        v0, v1 = min(vv), max(vv)
        if u1 - u0 < 1e-6 or v1 - v0 < 1e-6:
            continue  # the zero-span rows ride nothing (the emitter's own skip)
        sprite = r[0]
        tile = tile_cache.get(sprite)
        if tile is None:
            path = tile_path(seed_dir, sprite)
            if not os.path.isfile(path):
                continue  # the missing tile: no dots for this sprite
            tile = Image.open(path).convert("RGBA")
            tile_cache[sprite] = tile
        tw, th = tile.size
        tp = tile.load()
        # the quad's uv window in tile pixels (the 0..16 grid over the tile)
        px0 = int(round(u0 * tw / 16.0))
        px1 = int(round(u1 * tw / 16.0))
        py0 = int(round(v0 * th / 16.0))
        py1 = int(round(v1 * th / 16.0))
        # the linear face map: the face spans (x_min..x_max) x (y_min..y_max)
        # over the window's pixel rect (u_span x v_span)
        tex_w = max(1, px1 - px0)
        tex_h = max(1, py1 - py0)
        fx_per_tex = (x_max - x_min) / tex_w
        fy_per_tex = (y_max - y_min) / tex_h
        uu = 16.0 / tw   # one texel in u units
        vv = 16.0 / th   # one texel in v units
        for ty in range(py0, py1):
            for tx in range(px0, px1):
                if tp[tx, ty][3] != 255:
                    continue  # the transparent texel: nothing to draw
                fx0 = x_min + (tx - px0) * fx_per_tex
                fx1 = fx0 + fx_per_tex
                fy0 = y_min + (ty - py0) * fy_per_tex
                fy1 = fy0 + fy_per_tex
                su0 = tx * uu
                su1 = su0 + uu
                sv0 = ty * vv
                sv1 = sv0 + vv
                out.append(quad_row(r[0], 1, -1, [
                    (fx1, fy1, z_max, su0, sv0), (fx0, fy1, z_max, su1, sv0),
                    (fx0, fy0, z_max, su1, sv1), (fx1, fy0, z_max, su0, sv1)],
                    (r[39], r[40])))
    return out


def split_chain_quads(chain_quads, cols, rows_n):
    """The pixel-honest split: each chain quad (an axis-aligned rect x
    x0..x1, y y0..y1 at a fixed z) becomes cols x rows_n sub-quads whose
    positions slice the plane and whose uv windows slice the captured
    window proportionally — the face mapping (position <-> texel) is
    preserved exactly. The windows keep the captured u/v directions."""
    out = []
    for r in chain_quads:
        x_min, y_min, z_min, x_max, y_max, z_max = geom_bounds([r])
        # the captured window: the quad's uv corners (the mirrored
        # convention rides — the sub-windows slice the SAME span)
        us = [float(r[3 + i * 5 + 3]) for i in range(4)]
        vv = [float(r[3 + i * 5 + 4]) for i in range(4)]
        u0, u1 = min(us), max(us)
        v0, v1 = min(vv), max(vv)
        dw = (x_max - x_min) / cols
        du = (u1 - u0) / cols
        dh = (y_max - y_min) / rows_n
        dv = (v1 - v0) / rows_n
        for c in range(cols):
            for k in range(rows_n):
                sx0 = x_min + c * dw
                sx1 = x_min + (c + 1) * dw
                sy0 = y_min + k * dh
                sy1 = y_min + (k + 1) * dh
                su0 = u0 + c * du
                su1 = u0 + (c + 1) * du
                sv0 = v0 + k * dv
                sv1 = v0 + (k + 1) * dv
                # the south-face quad at the slice, the window = the
                # proportional sub-rect (the sprite's 0..16 grid)
                out.append(quad_row(r[0], 1, -1, [
                    (sx1, sy1, z_max, su0, sv0), (sx0, sy1, z_max, su1, sv0),
                    (sx0, sy0, z_max, su1, sv1), (sx1, sy0, z_max, su0, sv1)],
                    (r[39], r[40])))
    return out


def source_cells(scenes_dir):
    """The source page's own cell positions (the walk's loaded band)."""
    path = os.path.join(scenes_dir, f"gallery-farmersdelight-p{SOURCE_PAGE}.tsv")
    if not os.path.isfile(path):
        raise SystemExit(f"sign-probe: the source page manifest is missing: {path}")
    cells = []
    for line in open(path, encoding="utf-8"):
        parts = line.rstrip("\n").split("\t")
        if len(parts) >= 5 and parts[0] == "cell":
            try:
                cells.append((int(parts[1]), int(parts[2]), int(parts[3])))
            except ValueError:
                continue  # the header row names its columns 'x','y','z'
    if not cells:
        raise SystemExit("sign-probe: the source page has no cell rows")
    return cells


def probe_cells(scenes_dir):
    """Seven evenly-spaced cells of the band, sorted (x, y) so the verdict's
    blob order matches the manifest order deterministically."""
    cells = sorted(set(source_cells(scenes_dir)))
    n = len(cells)
    picks = [cells[round(i * (n - 1) / (PICKS - 1))] for i in range(PICKS)]
    # de-dup while keeping order (a tiny band could collide the rounding)
    seen = []
    for c in picks:
        if c not in seen:
            seen.append(c)
    return seen


def probe_manifest_rows(scenes_dir):
    cells = probe_cells(scenes_dir)
    rows = []
    for i, (x, y, z) in enumerate(cells):
        state = f"farmersdelight:probe_{VARIANTS[i]}[attached=true,rotation=0,waterlogged=false]#qprobe_{VARIANTS[i]}"
        rows.append(["cell", str(x), str(y), str(z), state, "", "", "", ""])
    return rows


def probe_vantage(scenes_dir):
    """The walk's own vantage law on the SOURCE page's cells: mean x,
    min y + 1, min z - 8 (the page walk's rig, byte-for-byte)."""
    cells = source_cells(scenes_dir)
    mx = sum(c[0] for c in cells) // len(cells)
    my = min(c[1] for c in cells) + 1
    mz = min(c[2] for c in cells) - 8
    return mx, my, mz


def variant_cell(scenes_dir, name):
    """The one cell row the variant's own page carries (the wide band's
    pick for this variant, sorted order = VARIANTS order)."""
    cells = probe_cells(scenes_dir)
    idx = VARIANTS.index(name)
    # the wide band de-duped the picks; the per-variant pages ride the same
    # order — if a band collided picks the tail variants ride the last cell
    return cells[min(idx, len(cells) - 1)]


def variant_vantage(scenes_dir, name):
    """The per-variant camera: the cell's own x center (the xshift chains'
    center instead), cell.y + 1 (the eye rides cell.y + 2.62, the cell spans
    10.8..17.1 deg below center), cell.z - CAM_BACK (the proven-free vantage
    z-line), yaw 0 pitch 0. The cimviewer holds position (the walk tps it
    mid-air all day — the spectator law)."""
    x, y, z = variant_cell(scenes_dir, name)
    cx = x + (XSHIFT_CAM_DX if name == "xshift" else 0.5)
    return f"{cx:g} {y + 1} {z - CAM_BACK}"


def selftest():
    tmp = "/tmp/sign-probe-selftest"
    shutil.rmtree(tmp, ignore_errors=True)
    os.makedirs(f"{tmp}/f2v/quads")
    os.makedirs(f"{tmp}/scenes")
    # a synthetic sign mesh: 2 real chain planes + 2 zero-area edges + the
    # board box (6 quads), one sprite, lights (0,15)
    sprite = "~876f633eb0dd81a1"
    L = ("1.000",) * 12 + ("1.000000",) * 4 + ("0", "15")
    def row(verts):
        r = [sprite, "1", "-1"]
        for v in verts:
            r += [f"{v[0]:.4f}", f"{v[1]:.4f}", f"{v[2]:.4f}", f"{v[3]:.4f}", f"{v[4]:.4f}"]
        r += list(L)
        return r
    mesh = [
        row([(14, 16, 8, 6.5, 3), (2, 16, 8, 3.5, 3), (2, 16, 8, 3.5, 3), (14, 16, 8, 6.5, 3)]),  # zero-area edge
        row([(14, 16, 8, 6.5, 3), (2, 16, 8, 3.5, 3), (2, 10, 8, 3.5, 6), (14, 10, 8, 6.5, 6)]),  # chain front
        row([(2, 16, 8, 9.5, 3), (14, 16, 8, 6.5, 3), (14, 10, 8, 6.5, 6), (2, 10, 8, 9.5, 6)]),  # chain back
        row([(1, 10, 9, 4, 7), (15, 10, 9, 0.5, 7), (15, 0, 9, 0.5, 12), (1, 0, 9, 4, 12)]),      # board front
        row([(1, 10, 7, 8, 7), (15, 10, 7, 4.5, 7), (15, 0, 7, 4.5, 12), (1, 0, 7, 8, 12)]),      # board back
    ]
    write_rows(f"{tmp}/f2v/quads/{SIGN_MESH}.tsv", mesh)
    # the synthetic capture tile: 64x32 RGBA, the arch's window region
    # (u px 14..26, v px 6..12) carries 5 opaque texels (the rest
    # transparent), the back plane's region (u px 26..38) stays empty
    os.makedirs(f"{tmp}/f2v/quads/textures", exist_ok=True)
    tw, th = 64, 32
    tile = Image.new("RGBA", (tw, th), (0, 0, 0, 0))
    tp = tile.load()
    opaque_dots = [(15, 7), (18, 8), (21, 9), (24, 10), (20, 6)]
    for tx, ty in opaque_dots:
        tp[tx, ty] = (40, 40, 50, 255)
    for tx in range(2, 16):
        for ty in range(14, 24):
            tp[tx, ty] = (95, 70, 41, 255)   # the board region (opaque)
    tile.save(f"{tmp}/f2v/quads/textures/{sprite.lstrip('~')}.png")
    with open(f"{tmp}/f2v/visual-gallery.tsv", "w") as f:
        f.write(f"{SIGN_STATE}#q{SIGN_MESH}\n")
    # a synthetic p4 manifest: 11x7 band at z 9 (the walk's own law)
    with open(f"{tmp}/scenes/gallery-farmersdelight-p{SOURCE_PAGE}.tsv", "w") as f:
        f.write("cell\tx\ty\tz\tstate\tdyn\tlight\n")
        for x in range(-5, 6):
            for k in range(7):
                y = -65 - x + 2 * k
                f.write(f"cell\t{x}\t{y}\t9\tfarmersdelight:stub[{k}]\t0\t0\n")
    rows = derive_variants(read_rows(f"{tmp}/f2v/quads/{SIGN_MESH}.tsv"), tmp)
    assert set(rows) == set(VARIANTS), f"variant set mismatch: {set(rows)}"
    for name, vr in rows.items():
        for r in vr:
            assert len(r) == 41, f"{name}: row width {len(r)}"
    # ctl = verbatim
    assert rows["ctl"] == mesh, "ctl must ride verbatim"
    # zbox = 6 quads, the box spans z 7..9
    b = geom_bounds(rows["zbox"])
    assert (b[0], b[1], b[2], b[3], b[4], b[5]) == (2.0, 10.0, 7.0, 14.0, 16.0, 9.0), f"zbox bounds {b}"
    # yin: nothing above 15.75, the x/y/z span otherwise the chain planes'
    b = geom_bounds(rows["yin"])
    assert b[4] == 15.75, f"yin ymax {b[4]}"
    # uvfull: the uv window spans the full tile
    us = [float(r[3 + i * 5 + 3]) for r in rows["uvfull"] for i in range(4)]
    vv = [float(r[3 + i * 5 + 4]) for r in rows["uvfull"] for i in range(4)]
    assert (min(us), min(vv), max(us), max(vv)) == (0.0, 0.0, 16.0, 16.0), "uvfull window"
    # uvopaque: the uv window = the board rect (the mesh's board front quad)
    us = [float(r[3 + i * 5 + 3]) for r in rows["uvopaque"] for i in range(4)]
    vv = [float(r[3 + i * 5 + 4]) for r in rows["uvopaque"] for i in range(4)]
    assert (min(us), min(vv), max(us), max(vv)) == (0.5, 7.0, 4.0, 12.0), f"uvopaque window {(min(us), min(vv), max(us), max(vv))}"
    # down: the chains shifted into y 2..8
    b = geom_bounds(rows["down"])
    assert (b[1], b[4]) == (2.0, 8.0), f"down y {b[1]}..{b[4]}"
    # xshift: the chains at x 18..30
    b = geom_bounds(rows["xshift"])
    assert (b[0], b[3]) == (18.0, 30.0), f"xshift x {b[0]}..{b[3]}"
    # 15-e16 the splits: the sub-quad counts, the plane union preserved, the
    # windows slicing the captured span proportionally
    chains = chain_rows(mesh)
    chain_bounds = geom_bounds(chains)
    for name, cols, rows_n in (("uvstrip", 12, 1), ("uvrow", 1, 6), ("uvtile", 12, 6)):
        vr = rows[name]
        assert len(vr) == len(chains) * cols * rows_n, f"{name}: {len(vr)} quads"
        b = geom_bounds(vr)
        assert b == chain_bounds, f"{name}: bounds {b} != the chain planes {chain_bounds}"
        for r in vr:
            assert len(r) == 41, f"{name}: row width {len(r)}"
        us = [float(r[3 + i * 5 + 3]) for r in vr for i in range(4)]
        vv = [float(r[3 + i * 5 + 4]) for r in vr for i in range(4)]
        cu = [float(r[3 + i * 5 + 3]) for r in chains for i in range(4)]
        cv = [float(r[3 + i * 5 + 4]) for r in chains for i in range(4)]
        assert (min(us), max(us)) == (min(cu), max(cu)), f"{name}: the u span must equal the captured span"
        assert (min(vv), max(vv)) == (min(cv), max(cv)), f"{name}: the v span must equal the captured span"
    # 15-e17 uvdot: one sub-quad per opaque texel in the quad's window (5 in
    # the synthetic front plane, 0 in the empty back plane), each riding its
    # exact 1x1-texel window (0.25 x 0.5 uv units on the 64x32 tile)
    dots = rows["uvdot"]
    assert len(dots) == len(opaque_dots), f"uvdot: {len(dots)} quads, want {len(opaque_dots)}"
    for r in dots:
        assert len(r) == 41, f"uvdot: row width {len(r)}"
        us = [float(r[3 + i * 5 + 3]) for i in range(4)]
        vv = [float(r[3 + i * 5 + 4]) for i in range(4)]
        assert abs((max(us) - min(us)) - 0.25) < 1e-6, f"uvdot: the u span {max(us) - min(us)}"
        assert abs((max(vv) - min(vv)) - 0.5) < 1e-6, f"uvdot: the v span {max(vv) - min(vv)}"
        ys = [float(r[3 + i * 5 + 1]) for i in range(4)]
        zs = [float(r[3 + i * 5 + 2]) for i in range(4)]
        assert max(ys) <= 16.0 and min(ys) >= 10.0, f"uvdot: the y span {min(ys)}..{max(ys)}"
        assert all(abs(z - 8.0) < 1e-6 for z in zs), f"uvdot: the z {zs}"
    # the manifest: 7 cells of the p4 band, sorted (x, y), the vantage rides
    mf = probe_manifest_rows(f"{tmp}/scenes")
    assert len(mf) == 7
    pos = [(int(r[1]), int(r[2])) for r in mf]
    assert pos == sorted(pos), pos
    band = set((x, y) for x in range(-5, 6) for y in range(-70, -47))
    assert all((px, py) in band for px, py in pos), pos
    for i, r in enumerate(mf):
        assert f"#qprobe_{VARIANTS[i]}" in r[4]
    vx, vy, vz = probe_vantage(f"{tmp}/scenes")
    assert (vx, vy, vz) == (0, -69, 1), (vx, vy, vz)  # the synthetic band spans y -70..-48
    # the full run writes into the tmp seed-pack
    run(tmp)
    gal = open(f"{tmp}/f2v/visual-gallery.tsv").read().splitlines()
    assert len(gal) == 1 + len(VARIANTS), f"gallery rows after the run: {len(gal)}"
    hashes = [ln.split("#q")[1] for ln in gal if "#q" in ln]
    assert hashes[1:] == [f"probe_{v}" for v in VARIANTS], hashes
    for v in VARIANTS:
        assert os.path.isfile(f"{tmp}/f2v/quads/probe_{v}.tsv")
    assert os.path.isfile(f"{tmp}/scenes/gallery-farmersdelight-p{PAGE}.tsv")
    # 15-e15/e16 the per-variant pages: one row each + the variant's own vantage
    for i, name in enumerate(VARIANTS):
        ppath = f"{tmp}/scenes/gallery-farmersdelight-p{PAGE0 + 1 + i}.tsv"
        assert os.path.isfile(ppath), f"the per-variant page is missing: {ppath}"
        plines = open(ppath, encoding="utf-8").read().splitlines()
        assert plines[0].startswith("# vantage: "), plines[0]
        rows_p = [ln for ln in plines if not ln.startswith("#")]
        assert len(rows_p) == 1, f"{name}: the page must carry ONE row: {rows_p}"
        assert f"#qprobe_{name}" in rows_p[0], rows_p[0]
        cxx, cyy, czz = variant_cell(f"{tmp}/scenes", name)
        want = f"{cxx + (XSHIFT_CAM_DX if name == 'xshift' else 0.5):g} {cyy + 1} {czz - CAM_BACK}"
        assert plines[0] == f"# vantage: {want}", (plines[0], want)
    # the xshift camera rides the chains' own center (+1.5), the rest +0.5
    ctl_v = variant_vantage(f"{tmp}/scenes", "ctl")
    xs_v = variant_vantage(f"{tmp}/scenes", "xshift")
    assert ctl_v.split()[0] == f"{variant_cell(f'{tmp}/scenes', 'ctl')[0] + 0.5:g}", ctl_v
    assert xs_v.split()[0] == f"{variant_cell(f'{tmp}/scenes', 'xshift')[0] + XSHIFT_CAM_DX:g}", xs_v
    # idempotence: the second run strips and rewrites its own rows
    run(tmp)
    gal = open(f"{tmp}/f2v/visual-gallery.tsv").read().splitlines()
    assert len(gal) == 1 + len(VARIANTS), f"rows after re-run: {len(gal)}"
    for i, name in enumerate(VARIANTS):
        ppath = f"{tmp}/scenes/gallery-farmersdelight-p{PAGE0 + 1 + i}.tsv"
        assert os.path.isfile(ppath)  # the pages survive the re-run
    # 15-e19 uvstretch: the derived tile written next to the original, the
    # sprites swapped, the windows = the full tile, the stretch carries the
    # source texels at the face-position-preserving indices
    st = rows["uvstretch"]
    assert len(st) == 2, f"uvstretch: {len(st)} quads (the two real planes)"
    import re as _re
    st_sprite = st[0][0]
    m = _re.match(r"~([0-9a-f]{16})$", st_sprite)
    assert m, f"uvstretch: the derived sprite must be a 16-hex name: {st_sprite}"
    dpath = f"{tmp}/f2v/quads/textures/{m.group(1)}.png"
    assert os.path.isfile(dpath), f"the derived tile is missing: {dpath}"
    dimg = Image.open(dpath).convert("RGBA")
    assert dimg.size == (64, 32), dimg.size
    dp = dimg.load()
    assert dp[8, 8][3] == 255, "the stretch must carry the dot at (15,7) -> block(6..10, 6..15)"
    assert dp[0, 0][3] == 0, "the derived tile's corner rides the source window's transparent texel"
    for r in st:
        assert r[0] == st_sprite, (r[0], st_sprite)
        us = [float(r[3 + i * 5 + 3]) for i in range(4)]
        vv = [float(r[3 + i * 5 + 4]) for i in range(4)]
        assert (min(us), max(us)) == (0.0, 16.0), f"uvstretch: the u span {min(us)}..{max(us)}"
        assert (min(vv), max(vv)) == (0.0, 16.0), f"uvstretch: the v span {min(vv)}..{max(vv)}"
        zs = [float(r[3 + i * 5 + 2]) for i in range(4)]
        assert all(abs(z - 8.0) < 1e-6 for z in zs), f"uvstretch: the z {zs}"
    print(f"sign-probe selftest: ALL OK ({len(VARIANTS)} variants, the split windows, the opaque dots, the full-tile rebase, manifest, idempotence)")


def run(seed_dir):
    quads = os.path.join(seed_dir, "f2v", "quads")
    mesh_path = os.path.join(quads, f"{SIGN_MESH}.tsv")
    if not os.path.isfile(mesh_path):
        raise SystemExit(f"sign-probe: the sign mesh is missing: {mesh_path}")
    gal = os.path.join(seed_dir, "f2v", "visual-gallery.tsv")
    if not os.path.isfile(gal):
        raise SystemExit(f"sign-probe: visual-gallery.tsv missing: {gal}")
    # strip the previous probe rows (idempotence)
    lines = open(gal, encoding="utf-8").read().splitlines()
    kept = [ln for ln in lines if "#qprobe_" not in ln]
    mesh_rows = read_rows(mesh_path)
    variants = derive_variants(mesh_rows, seed_dir)
    with open(gal, "w", encoding="utf-8") as f:
        for ln in kept:
            f.write(ln + "\n")
        for v in VARIANTS:
            f.write(f"{SIGN_STATE.replace('brown_hanging_canvas_sign', 'probe_' + v)}#qprobe_{v}\n")
    for v in VARIANTS:
        write_rows(os.path.join(quads, f"probe_{v}.tsv"), variants[v])
    scenes = os.path.join(seed_dir, "scenes")
    os.makedirs(scenes, exist_ok=True)
    rows = probe_manifest_rows(scenes)
    vx, vy, vz = probe_vantage(scenes)
    with open(os.path.join(scenes, f"gallery-farmersdelight-p{PAGE}.tsv"), "w",
              encoding="utf-8") as f:
        f.write(f"# vantage: {vx} {vy} {vz}\n")
        for r in rows:
            f.write("\t".join(r) + "\n")
    # 15-e15 the per-variant pages: the battery's own isolation law — each
    # page carries ONE cell row + the variant's own vantage line, so the
    # step's cycle places/shoots/kills ONE sign at a time (the wide band's
    # neighbors rendered 44-97 px from the aimed cell's window — the
    # fcd7eff lesson)
    for i, v in enumerate(VARIANTS):
        x, y, z = variant_cell(scenes, v)
        state = f"farmersdelight:probe_{v}[attached=true,rotation=0,waterlogged=false]#qprobe_{v}"
        with open(os.path.join(scenes, f"gallery-farmersdelight-p{PAGE0 + 1 + i}.tsv"), "w",
                  encoding="utf-8") as f:
            f.write(f"# vantage: {variant_vantage(scenes, v)}\n")
            f.write("\t".join(["cell", str(x), str(y), str(z), state, "", "", "", ""]) + "\n")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("seed_dir", nargs="?", default=None)
    ap.add_argument("--selftest", action="store_true")
    args = ap.parse_args()
    if args.selftest:
        selftest()
        return
    if not args.seed_dir:
        raise SystemExit("usage: sign-probe.py <seed-pack-dir>")
    run(args.seed_dir)
    print(f"sign-probe: {len(VARIANTS)} variants written into {args.seed_dir} "
          f"(rows + meshes + the wide page p{PAGE} "
          f"+ the per-variant pages p{PAGE0 + 1}..p{PAGE0 + len(VARIANTS)})")


if __name__ == "__main__":
    main()
