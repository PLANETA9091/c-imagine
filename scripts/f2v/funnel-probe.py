#!/usr/bin/env python3
"""15-e30l THE FUNNEL-SLOT BATTERY — the e14 route on the belt funnel's slot.

THE LIGHT-TAIL LAW (the 15-e63 leg (c) note, riding the dump harness's own
ledger): the fprobe_*.tsv meshes this writer emits ride the quads dump
UNTAILED BY DESIGN — the light tail (the per-vertex smooth-light pairs, the
41/42/47/48 shapes) is the WALK's own capture law; the probe lanes are the
seed-pack build's own report-only fixtures, staged outside the repo tree
(gitignored seed-pack/), never walk cells. The fidelity census's
light_untailed_quads names exactly these fixtures — the walk's own meshes
ride 0 untailed (the tail is COMPLETE); a future census reader must never
count the probe lanes as a capture gap.

THE CLASS (the #728 receipt, 15-e30k): the belt funnel's DARK SLOT renders
BRASS on ours — the slot's inner faces die on 26.3's render path and the
brass body behind shows through. The witness (the #728 s15 c0_r0 crop,
read directly): truth = the brass funnel with the rim AND the dark slot
(the vertical opening = the dark inner column); ours = the rim + the body
brass with THE SLOT REGION RENDERED BRASS. The ae is flight-deterministic
(88366 = 88366, two boots apart) — a real reproducible render defect, not
a race, not a phase, not boot variance. The family unifies with the
15-e14 thin-plane class (the hanging sign's chains: the same
zero-thickness plane quads the battery measured live).

THE BATTERY (the e14 route on the funnel's own captured mesh): twelve
variations of create:brass_belt_funnel[facing=north,powered=false,
shape=retracted,waterlogged=false] ride the pack (the #qfprobe_<variant>
rows + the meshes + the probe pages p1007..p1018 + the wide p9991); the
wall-ours probe step shoots each variant in isolation (the stable
pair-diff quadruplet a1/a2/b1/b2) and the verdict names WHICH construction
restores the slot's dark column:

  p0 ctl      the verbatim mesh (the class reproduces; the slot dark ABSENT)
  p1 zbox     the slot planes as REAL 6-quad boxes, depth 1.0, centered on
              each plane (the construction the hanging sign's BOARD rides
              and renders live — the e30k pre-registered first read)
  p2 boxzero  only the ZERO-THICKNESS interior planes as boxes — the
              subgroup split (the real mesh's zero family: the chamber
              walls + the nozzles' zero-x side planes)
  p3 boxthin  only the THIN sliver quads (0 < min-dim < 0.15, the mouths'
              top/bottom faces) as boxes — the subgroup split
  p4 uvfull   the slot planes with the FULL tile uv (the alpha/cutout
              discrimination)
  p5 uvopaque the slot planes sampling the shell's own uv rect (the
              presence control — the shell's faces render live)
  p6 deep     the slot planes shifted +2 z (fully inside, off the shell's
              north face — the face-proximity law)
  p7 zedge    the slot planes shifted -0.02 off their exact plane
              coordinates (the e18 exact-coordinate law)
  p8 v2proud  the slot planes as REAL 6-quad boxes with the FRONT face one
              unit forward (the z0 face at the plane's own z0 - 1.0 — the
              e30n pre-registered v2 shape: the e30l boxes' faces at the
              shell's front plane z=8 z-FOUGHT the front panel away, the
              proud face renders where nothing is coplanar; the verifier
              = the dark delta INSIDE the opening region, never the
              below-mouths share)
  p9 boxslab  the ZERO family as boxes at the ObjMesh materializer's own
              DEPTH (0.02, the plane +-0.01: the faithful geometry, the
              parallax under the gate-visible threshold) — the e34b
              pre-registered lever (a): the failed e34 depth-1.0 law's own
              scope at the faithful depth; the ae judge (the p15 anchor)
              reads whether the parallax was the ONLY regression
  p10 uvstretch the slot planes at their OWN position (depth 0) re-pointed
              to the derived stretched tiles with the FULL-TILE window
              (0,0)-(16,16) — the e34b lever (b), the e21 uvstretch cell's
              shape (the sign battery measured the full-tile window LIVE
              at any z): the per-(sprite, window) nearest-neighbor stretch
              preserves the face<->texel mapping exactly; a missing tile
              rides the planes UNCHANGED (the honest absence, the receipt
              names the sprites)
  p11 bothsides each slot plane TWICE — its own winding + the flipped
              copy (the vertex order reversed): the single-face element
              replay renders only the winding's side (the e37 WINDING-SIDE
              LAW: the rotated south face's world normal = the captured
              winding's Newell normal; the client culls the back), and the
              away-winding rows die from the walk's vantage — the thin
              mouths ride 8/8 backface, the zero family 5/11. The truth's
              own BER drew the chamber interior both-sided (the dump
              carries both windings where both were drawn); the both-side
              replay renders the plane from ANY vantage at its OWN
              position — the cull axis isolated (no geometry, no window,
              no parallax)

15-e35 THE DIG RECEIPT (the offline discriminator dig, the e34b lever
(c)): the row-level features do NOT name the funnel kill — the WINDOW
ALPHA law is falsified for this class (78.4% of the dying planes ride
FULLY-OPAQUE uv windows vs 92.5% living — the e21 mixed-window law does
not generalize here), the ENCLOSURE (closed-cavity) hypothesis is
falsified (the dying planes are the MOST open: 48.6% ride zero
buttressed edges vs 17.7% living), the legacy 41-col capture schema
rides 100% of the dying meshes but also 18.1k LIVING interior rows (a
correlate, not the law), and the light/shade/span/position tables all
ride overlapping distributions. The two depth legs (boxslab/uvstretch)
measure WHICH mechanism restores the planes: the slab leg reads the
parallax-depth axis, the uvstretch leg reads the sampler-window axis on
the captured planes at their own position.

THE SELECTORS (mechanical, receipt-named): the shell = the bounding box of
the brass_funnel_neutral rows; the ZERO family = the zero-thickness
brass_funnel rows whose fixed coordinate rides the x/y axis inside the
shell window (the z-fixed plates are the tube's own walls — the face the
witness shows THROUGH the slot: they render, they are not the class); the
THIN family = the sliver rows (0 < min-dim < 0.15, the mouths'
top/bottom faces). The slot planes = zero ∪ thin. The real #728 mesh
splits 11 zero + 8 thin = 19 slot planes (the receipt names the live
counts every flight).

Usage:
  funnel-probe.py <seed-pack-dir> [--selftest]

  <seed-pack-dir>  the seed job's seed-pack dir (f2v/ + scenes/); the
  script reads the funnel mesh from f2v/quads/ (the state's row in
  rows.tsv, the e30l receipt hash as the fallback), writes the nine
  variant meshes next to it, appends the nine rows to f2v/visual-gallery.tsv
  (the build resolves #qfprobe_<v> meshes and assigns the cmds), and
  writes scenes/gallery-create-p9991.tsv (the wide band) plus the
  per-variant pages gallery-create-p1007..p1017 (ONE row + its own
  vantage each — the e16 isolation law).

  Idempotent: re-running strips its own previous rows/files/pages first.
"""
import argparse
import hashlib
import os
import re
import shutil
import sys

try:
    from PIL import Image
except ImportError:          # the stretch leg degrades to the honest absence
    Image = None

# the captured brass belt funnel (facing=north, retracted) mesh in the
# seed's quads dir — the #728 receipt (the p15 c0_r0 red, ae 88366)
FUNNEL_STATE = ("create:brass_belt_funnel[facing=north,powered=false,"
                "shape=retracted,waterlogged=false]")
FUNNEL_MESH = "029dd1ab8432b51f"
VARIANTS = ["ctl", "zbox", "boxzero", "boxthin", "uvfull", "uvopaque", "deep", "zedge",
            "v2proud", "boxslab", "uvstretch", "bothsides"]
NS = "create"
PAGE = 9991          # the wide band (the manual frame, recorded never parsed)
PAGE0 = 1006         # the per-variant pages ride PAGE0 + 1 .. PAGE0 + len(VARIANTS)
SOURCE_PAGE = 15     # the belt page the class was measured on (the p15 band)
PICKS = 8
CAM_BACK = 8         # the walk's own vantage distance (the proven-free z-line)
SHELL_SPRITE = "create:block/funnel/brass_funnel_neutral"
CHAMBER_SPRITE = "create:block/funnel/brass_funnel"
NOZZLE_SPRITES = {"create:block/funnel/brass_funnel",
                  "create:block/funnel/brass_funnel_unpowered"}
ZERO_DIM = 1e-6      # below = the zero-thickness plane family
THIN_DIM = 0.15      # above = a real box face, not a sliver
BOX_DEPTH = 1.0      # the zbox box law (the board box's own depth class)
PROUD_DEPTH = 1.0    # the v2proud law (the e30n pre-registration): the
                     # box's FRONT (z0) face one unit forward — the e30l
                     # boxes' faces AT the shell's front plane z=8 rode
                     # exactly coplanar with the front panel and z-fought
                     # away; the proud face renders where nothing is
                     # coplanar. The back face stays on the plane's own
                     # span (the coverage law).
SLAB_DEPTH = 0.02    # the boxslab law (the e34b pre-registered lever (a)):
                     # the ObjMesh materializer's own DEPTH — the plane
                     # +-0.01, the faithful geometry, the parallax under
                     # the gate-visible threshold. The e34 flight's
                     # depth-1.0 slabs rendered the column but the +-0.5
                     # parallax scored WORSE than the brass-through they
                     # replaced; the slab leg reads whether the depth was
                     # the ONLY regression.


# ---------------------------------------------------------------- helpers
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


def quad_min_dim(r):
    """The quad's smallest axis span (0 = the zero-thickness plane family)."""
    vs = [(float(r[3 + i * 5]), float(r[3 + i * 5 + 1]), float(r[3 + i * 5 + 2]))
          for i in range(4)]
    return (min(max(v[k] for v in vs) - min(v[k] for v in vs) for k in range(3)))


def thin_axis(r):
    """(axis, fixed coordinate) of the quad's thinnest axis."""
    vs = [(float(r[3 + i * 5]), float(r[3 + i * 5 + 1]), float(r[3 + i * 5 + 2]))
          for i in range(4)]
    spans = [max(v[k] for v in vs) - min(v[k] for v in vs) for k in range(3)]
    k = spans.index(min(spans))
    return "xyz"[k], (min(v[k] for v in vs) + max(v[k] for v in vs)) / 2.0


def uv_window(r):
    us = [float(r[3 + i * 5 + 3]) for i in range(4)]
    vv = [float(r[3 + i * 5 + 4]) for i in range(4)]
    return (min(us), min(vv), max(us), max(vv))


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


def reuv_rows(rows, rect, sprite=None):
    """Rewrite the uv window of every quad to (u0,v0,u1,v1), preserving the
    captured corner order (v0/v1 = the top edge with u DECREASING in x —
    the mirrored-u convention; v2/v3 = the bottom). sprite swaps the row's
    sprite (the uvopaque control samples the shell's own hosted region)."""
    out = []
    u0, v0, u1, v1 = rect
    for r in rows:
        r2 = list(r)
        if sprite is not None:
            r2[0] = sprite
        # v0 (top-right), v1 (top-left), v2 (bottom-left), v3 (bottom-right)
        r2[6] = f"{u1:.4f}"; r2[7] = f"{v0:.4f}"
        r2[11] = f"{u0:.4f}"; r2[12] = f"{v0:.4f}"
        r2[16] = f"{u0:.4f}"; r2[17] = f"{v1:.4f}"
        r2[21] = f"{u1:.4f}"; r2[22] = f"{v1:.4f}"
        out.append(r2)
    return out


# --------------------------------------------------------------- selectors
def shell_bbox(rows):
    """The outer shell's bounds = the bounding box of the neutral-sprite
    rows (the funnel's outer box: the faces the witness shows around the
    slot — they render live, they are the control)."""
    sel = [r for r in rows if r[0] == SHELL_SPRITE]
    if not sel:
        raise SystemExit("funnel-probe: no shell (neutral-sprite) rows in the mesh")
    return geom_bounds(sel)


def zero_rows(rows, shell):
    """The slot's ZERO family: the zero-thickness brass_funnel rows whose
    fixed coordinate rides the x/y axis inside the shell window (the
    z-fixed rows are the tube's own plates — they render, not the class).
    Windows (the real-mesh law, tuned to the shell's own faces): x inside
    [x0+1.5, x1-1.5] (the skirt's x 0/1/15/16 planes stay out), y inside
    [y0-0.2, y1-0.5] (the nozzle bottoms ride y ~= the shell floor)."""
    x0, y0, z0, x1, y1, z1 = shell
    wx = (x0 + 1.5, x1 - 1.5)
    wy = (y0 - 0.2, y1 - 0.5)
    out = []
    for r in rows:
        if r[0] != CHAMBER_SPRITE:
            continue
        if quad_min_dim(r) >= ZERO_DIM:
            continue
        axis, c = thin_axis(r)
        if axis not in ("x", "y"):
            continue
        lo, hi = wx if axis == "x" else wy
        if lo <= c <= hi:
            out.append(r)
    return out


def thin_rows(rows, shell):
    """The slot's THIN family: the thin-but-not-zero sliver rows (the mouths'
    families' slivers + side planes), either funnel sprite."""
    out = []
    for r in rows:
        if r[0] not in NOZZLE_SPRITES:
            continue
        d = quad_min_dim(r)
        if ZERO_DIM < d < THIN_DIM:
            out.append(r)
    return out


# ------------------------------------------------------------ constructions
def axis_box_rows(plane, depth=BOX_DEPTH, proud=False):
    """One thin plane -> the REAL 6-quad box (the board box's own
    construction): the box centered on the plane's thin axis, depth-wide,
    the plane's own span on the other two axes; every face rides the
    plane's own uv window with the mirrored-u convention (u decreasing in
    x, v decreasing in y — the captured front-plane law). proud=True
    (the v2proud law, e30n): the box's FRONT (z0) face one unit forward
    — the z-fight class dies where nothing is coplanar."""
    sprite = plane[0]
    lights = (plane[39], plane[40])
    u0, v0, u1, v1 = uv_window(plane)
    vs = [(float(plane[3 + i * 5]), float(plane[3 + i * 5 + 1]), float(plane[3 + i * 5 + 2]))
          for i in range(4)]
    spans = [max(v[k] for v in vs) - min(v[k] for v in vs) for k in range(3)]
    k = spans.index(min(spans))
    lo = min(v[k] for v in vs)
    hi = max(v[k] for v in vs)
    c_lo = lo - (depth - (hi - lo)) / 2.0
    c_hi = c_lo + depth
    axis = "xyz"[k]
    if axis == "z":                      # the plane spans x (horiz) x y (vert)
        x0, x1 = min(v[0] for v in vs), max(v[0] for v in vs)
        y0, y1 = min(v[1] for v in vs), max(v[1] for v in vs)
        z0, z1 = c_lo, c_hi
        if proud:                        # the front face one unit forward
            z0 -= PROUD_DEPTH
        faces = [
            [(x1, y1, z1, u0, v0), (x0, y1, z1, u1, v0), (x0, y0, z1, u1, v1), (x1, y0, z1, u0, v1)],
            [(x0, y1, z0, u0, v0), (x1, y1, z0, u1, v0), (x1, y0, z0, u1, v1), (x0, y0, z0, u0, v1)],
            [(x0, y1, z1, u0, v0), (x0, y1, z0, u0, v1), (x0, y0, z0, u1, v1), (x0, y0, z1, u1, v0)],
            [(x1, y1, z0, u0, v0), (x1, y1, z1, u0, v1), (x1, y0, z1, u1, v1), (x1, y0, z0, u1, v0)],
            [(x0, y1, z0, u0, v0), (x1, y1, z0, u1, v0), (x1, y1, z1, u1, v1), (x0, y1, z1, u0, v1)],
            [(x0, y0, z1, u0, v0), (x1, y0, z1, u1, v0), (x1, y0, z0, u1, v1), (x0, y0, z0, u0, v1)],
        ]
    elif axis == "x":                    # the plane spans z (horiz) x y (vert)
        z0, z1 = min(v[2] for v in vs), max(v[2] for v in vs)
        y0, y1 = min(v[1] for v in vs), max(v[1] for v in vs)
        x0, x1 = c_lo, c_hi
        if proud:                        # the front face one unit forward
            z0 -= PROUD_DEPTH
        faces = [
            [(x0, y1, z1, u0, v0), (x0, y1, z0, u0, v1), (x0, y0, z0, u1, v1), (x0, y0, z1, u1, v0)],
            [(x1, y1, z0, u0, v0), (x1, y1, z1, u0, v1), (x1, y0, z1, u1, v1), (x1, y0, z0, u1, v0)],
            [(x0, y1, z0, u0, v0), (x1, y1, z0, u1, v0), (x1, y1, z1, u1, v1), (x0, y1, z1, u0, v1)],
            [(x0, y0, z1, u0, v0), (x1, y0, z1, u1, v0), (x1, y0, z0, u1, v1), (x0, y0, z0, u0, v1)],
            [(x0, y1, z1, u0, v0), (x0, y1, z0, u0, v1), (x1, y1, z0, u1, v1), (x1, y1, z1, u1, v0)],
            [(x0, y0, z0, u0, v0), (x0, y0, z1, u0, v1), (x1, y0, z1, u1, v1), (x1, y0, z0, u1, v0)],
        ]
    else:                                # y-thin: the plane spans x (horiz) x z (depth)
        x0, x1 = min(v[0] for v in vs), max(v[0] for v in vs)
        z0, z1 = min(v[2] for v in vs), max(v[2] for v in vs)
        y0, y1 = c_lo, c_hi
        if proud:                        # the front face one unit forward
            z0 -= PROUD_DEPTH
        faces = [
            [(x0, y0, z1, u0, v0), (x1, y0, z1, u1, v0), (x1, y0, z0, u1, v1), (x0, y0, z0, u0, v1)],
            [(x1, y1, z0, u0, v0), (x0, y1, z0, u1, v0), (x0, y1, z1, u1, v1), (x1, y1, z1, u0, v1)],
            [(x0, y1, z1, u0, v0), (x0, y1, z0, u0, v1), (x0, y0, z0, u1, v1), (x0, y0, z1, u1, v0)],
            [(x1, y1, z0, u0, v0), (x1, y1, z1, u0, v1), (x1, y0, z1, u1, v1), (x1, y0, z0, u1, v0)],
            [(x0, y1, z0, u0, v0), (x1, y1, z0, u1, v0), (x1, y1, z1, u1, v1), (x0, y1, z1, u0, v1)],
            [(x0, y0, z1, u0, v0), (x1, y0, z1, u1, v0), (x1, y0, z0, u1, v1), (x0, y0, z0, u0, v1)],
        ]
    return [quad_row(sprite, 1, -1, f, lights) for f in faces]


def zedge_shift(rows, shell):
    """The exact-coordinate law (the e18 route): every slot plane moves
    -0.02 along its own thin axis (the captured plane's identity shifted
    off its exact coordinate)."""
    out = []
    for r in rows:
        r2 = list(r)
        axis, _c = thin_axis(r)
        o = 3 + {"x": 0, "y": 1, "z": 2}[axis]
        for i in range(4):
            r2[o + i * 5] = f"{float(r2[o + i * 5]) - 0.02:.4f}"
        out.append(r2)
    return out


def read_sprite_aliases(seed_dir):
    """The capture's own alias table (quads/sprite-aliases.tsv): the native
    sprite -> ~<capture hash> mapping (capture-fingerprint's contract)."""
    path = os.path.join(seed_dir, "f2v", "quads", "sprite-aliases.tsv")
    out = {}
    if os.path.isfile(path):
        for line in open(path, encoding="utf-8"):
            line = line.rstrip("\n")
            if not line or line.startswith("#"):
                continue
            parts = line.split("\t")
            if len(parts) >= 2:
                out[parts[0]] = parts[1]
    return out


def stretch_to_full_tile(slot_rows, seed_dir, aliases):
    """The depth-0 route (the e34b lever (b), the e21 uvstretch cell's
    shape): every slot plane rides its OWN position, re-pointed to the
    derived stretched tile with the FULL-TILE window (0,0)-(16,16). The
    per-(sprite, window) nearest-neighbor stretch preserves the
    face<->texel mapping exactly (the stretch factor cancels the window
    change: every face unit samples its own source texel, the texel
    boundaries land at the same face positions — the e19 doc). The
    derived tile rides the 16-hex digest law (sha1 of the base name + the
    window — the e20 name law's own format, deterministic, idempotent).
    A missing tile/alias/PIL rides the plane UNCHANGED (the honest
    absence; the receipt names the sprites via the selector receipt's
    uvstretch_missing list)."""
    out = []
    missing = []
    if Image is None:
        return [list(r) for r in slot_rows], [r[0] for r in slot_rows]
    quads = os.path.join(seed_dir, "f2v", "quads")
    tiles = {}
    for r in slot_rows:
        r2 = list(r)
        sprite = r[0]
        us = [float(r[3 + i * 5 + 3]) for i in range(4)]
        vv = [float(r[3 + i * 5 + 4]) for i in range(4)]
        u0, u1 = min(us), max(us)
        v0, v1 = min(vv), max(vv)
        key = (sprite, round(u0, 4), round(v0, 4), round(u1, 4), round(v1, 4))
        entry = tiles.get(key)
        if entry is None:
            base = aliases.get(sprite, sprite.lstrip("~")).lstrip("~")
            src_path = os.path.join(quads, "textures", f"{base}.png")
            if not os.path.isfile(src_path):
                missing.append(sprite)
                tiles[key] = None
            else:
                src = Image.open(src_path).convert("RGBA")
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
                digest = hashlib.sha1(
                    f"{base}stretch:{u0:.4f},{v0:.4f},{u1:.4f},{v1:.4f}".encode()
                ).hexdigest()[:16]
                dst_path = os.path.join(quads, "textures", f"{digest}.png")
                dst.save(dst_path)
                entry = f"~{digest}"
                tiles[key] = entry
        if entry is None:
            out.append(r2)          # the honest absence: the plane unchanged
            continue
        r2[0] = entry
        # the full-tile window in the mirrored-u convention (v0/v1 = the
        # top edge with u DECREASING in x; v2/v3 = the bottom) — the
        # sign-probe stretch's own corner order
        for i in range(4):
            r2[6 + i * 5] = f"{0.0 if i in (1, 2) else 16.0:.4f}"
            r2[7 + i * 5] = f"{0.0 if i >= 2 else 16.0:.4f}"
        out.append(r2)
    return out, missing


def flip_winding(rows):
    """The winding-flip copies (the e37 bothsides law): every row's vertex
    order reversed (v3,v2,v1,v0 with the uv/shade/alpha/light columns
    riding their vertices) — the Newell normal flips, so the replay's
    single-face element faces the OTHER side. The bothsides variant rides
    each slot plane TWICE (the plane's own winding + the flipped copy):
    the truth's own BER renderer drew the chamber interior both-sided (the
    capture's dump carries both windings where both were drawn — the
    measured 4.95/8.00/11.05 duplicate pairs), and the recorder's
    canonical order loses the draw-side for the away-winding rows (the
    thin mouths 8/8 backface). The both-side replay renders the plane
    from ANY vantage at its OWN position (no geometry, no parallax, no
    window change — the cull axis isolated)."""
    out = []
    for r in rows:
        r2 = list(r)
        for i in range(4):
            src = 3 + (3 - i) * 5
            dst = 3 + i * 5
            for k in range(5):
                r2[dst + k] = r[src + k]
        out.append(r2)
    return out


def newell_of(row):
    """The row's Newell normal (the e37 winding law's own probe-side form —
    the same formula the emitter's ObjMesh.normal rides)."""
    vs = [(float(row[3 + i * 5]), float(row[4 + i * 5]), float(row[5 + i * 5]))
          for i in range(4)]
    nx = ny = nz = 0.0
    for i in range(4):
        a = vs[i]
        b = vs[(i + 1) % 4]
        nx += (a[1] - b[1]) * (a[2] + b[2])
        ny += (a[2] - b[2]) * (a[0] + b[0])
        nz += (a[0] - b[0]) * (a[1] + b[1])
    return (nx, ny, nz)


def derive_variants(mesh_rows, seed_dir=None):
    """The eleven variant meshes: {name: [41-col rows]}. The stretch leg
    (uvstretch) needs the seed dir's quads/textures + sprite-aliases.tsv
    (a None seed dir or a missing tile rides the honest absence)."""
    shell = shell_bbox(mesh_rows)
    zero = zero_rows(mesh_rows, shell)
    thin = thin_rows(mesh_rows, shell)
    if not zero:
        raise SystemExit("funnel-probe: no zero-thickness planes selected — the "
                         "selector receipt would be empty (the honest abort)")
    if not thin:
        raise SystemExit("funnel-probe: no thin slivers selected — the "
                         "selector receipt would be empty (the honest abort)")
    slot = [list(r) for r in zero] + [list(r) for r in thin]
    shell_uv = uv_window([r for r in mesh_rows if r[0] == SHELL_SPRITE][0])
    out = {}
    # p0 ctl: the verbatim mesh (the emission reproduces the class)
    out["ctl"] = [list(r) for r in mesh_rows]
    # p1 zbox: ALL slot planes as real boxes (the board box's own law)
    out["zbox"] = [q for p in slot for q in axis_box_rows(p)]
    # p2 boxzero: only the zero-thickness planes as boxes (the thin verbatim)
    out["boxzero"] = [list(r) for r in mesh_rows if r not in zero and r not in thin] \
        + [q for p in zero for q in axis_box_rows(p)]
    # p3 boxthin: only the thin slivers as boxes (the zero planes verbatim)
    out["boxthin"] = [list(r) for r in mesh_rows if r not in zero and r not in thin] \
        + [q for p in thin for q in axis_box_rows(p)]
    # p4 uvfull: the slot planes with the full tile uv (the alpha family)
    out["uvfull"] = reuv_rows(slot, (0.0, 0.0, 16.0, 16.0))
    # p5 uvopaque: the slot planes sampling the shell's own hosted region
    out["uvopaque"] = reuv_rows(slot, shell_uv, sprite=SHELL_SPRITE)
    # p6 deep: the slot planes +2 z (off the shell's north face)
    out["deep"] = shift_rows(slot, dz=2.0)
    # p7 zedge: the slot planes -0.02 off their exact coordinates
    out["zedge"] = zedge_shift(slot, shell)
    # p8 v2proud: the e30n pre-registered shape — all slot planes as real
    # boxes with the FRONT face one unit forward (the z0 face off the
    # shell's front plane z=8, the coplanar z-fight class dies)
    out["v2proud"] = [q for p in slot for q in axis_box_rows(p, proud=True)]
    # p9 boxslab: the e34b lever (a) — boxzero's own scope at the faithful
    # slab depth (the plane +-0.01, the ObjMesh materializer's own depth
    # class): the A/B against the failed e34 depth-1.0 law is pure depth
    out["boxslab"] = [list(r) for r in mesh_rows if r not in zero and r not in thin] \
        + [q for p in zero for q in axis_box_rows(p, depth=SLAB_DEPTH)]
    # p10 uvstretch: the e34b lever (b) — the depth-0 route, the planes at
    # their OWN position on the derived stretched tiles + the full-tile
    # window (the e21 shape); a missing tile rides the planes unchanged
    # (the honest absence the receipt names)
    missing = []
    if seed_dir is not None:
        aliases = read_sprite_aliases(seed_dir)
        out["uvstretch"], missing = stretch_to_full_tile(slot, seed_dir, aliases)
    else:
        out["uvstretch"] = [list(r) for r in slot]
        missing = sorted({r[0] for r in slot})
    # p11 bothsides: the e37 winding-flip route — the body verbatim minus
    # the slot planes, and each slot plane rides TWICE in its place (its
    # own winding + the flipped copy): the both-side replay at the plane's
    # own position (the cull axis isolated, no geometry). THE E38 DESIGN
    # CORRECTION (the 48861280141 flight's honest read): the first shape
    # rode the slot planes ONLY (no body) and the probe's opening region
    # measured the BACKGROUND, not the column (opening_dark 85 = the dead
    # control level while the rows themselves rendered 617 stable px) —
    # the boxzero design (the body + the construction in the planes'
    # place) is the measure's own frame.
    out["bothsides"] = [list(r) for r in mesh_rows if r not in zero and r not in thin] \
        + [list(r) for r in slot] + flip_winding(slot)
    return out, {"zero": len(zero), "thin": len(thin), "slot": len(slot),
                 "shell_bounds": [round(v, 3) for v in shell],
                 "shell_uv": [round(v, 3) for v in shell_uv],
                 "uvstretch_missing": sorted(set(missing))}


# ------------------------------------------------------------ pack writing
def find_mesh(seed_dir):
    """The funnel's captured mesh: the state's row in rows.tsv, the e30l
    receipt hash as the fallback (the seed cache keeps the capture stable)."""
    quads = os.path.join(seed_dir, "f2v", "quads")
    rows_path = os.path.join(quads, "rows.tsv")
    if os.path.isfile(rows_path):
        for line in open(rows_path, encoding="utf-8"):
            line = line.strip()
            if not line or line.startswith("#") or "#" not in line:
                continue
            state, qh = line.split("#q", 1)
            if state == FUNNEL_STATE:
                path = os.path.join(quads, f"{qh}.tsv")
                if os.path.isfile(path):
                    return path
    path = os.path.join(quads, f"{FUNNEL_MESH}.tsv")
    if os.path.isfile(path):
        return path
    raise SystemExit(f"funnel-probe: the funnel mesh is missing "
                     f"(rows.tsv lookup + the receipt hash {FUNNEL_MESH})")


def source_cells(scenes_dir):
    """The source page's own cell positions (the walk's loaded band)."""
    path = os.path.join(scenes_dir, f"gallery-{NS}-p{SOURCE_PAGE}.tsv")
    if not os.path.isfile(path):
        raise SystemExit(f"funnel-probe: the source page manifest is missing: {path}")
    cells = []
    for line in open(path, encoding="utf-8"):
        parts = line.rstrip("\n").split("\t")
        if len(parts) >= 5 and parts[0] == "cell":
            try:
                cells.append((int(parts[1]), int(parts[2]), int(parts[3])))
            except ValueError:
                continue  # the header row names its columns 'x','y','z'
    if not cells:
        raise SystemExit("funnel-probe: the source page has no cell rows")
    return cells


def probe_cells(scenes_dir):
    """Eight evenly-spaced cells of the band, sorted (x, y) so the order is
    deterministic (the e14 law)."""
    cells = sorted(set(source_cells(scenes_dir)))
    n = len(cells)
    picks = [cells[round(i * (n - 1) / (PICKS - 1))] for i in range(PICKS)]
    seen = []
    for c in picks:
        if c not in seen:
            seen.append(c)
    return seen


def variant_cell(scenes_dir, name):
    cells = probe_cells(scenes_dir)
    # v2proud rides ctl's own cell (index 8 wraps to 0): the direct
    # comparison site — same cell, same vantage line, separate pages
    # (the e16 isolation law: ONE funnel at a time); the e35 legs ride
    # the wrap's own cells (boxslab -> 1, uvstretch -> 2)
    return cells[VARIANTS.index(name) % len(cells)]


def variant_vantage(scenes_dir, name):
    """The per-variant camera: the cell's own x center, cell.y + 1 (the eye
    rides cell.y + 2.62), cell.z - CAM_BACK (the proven-free vantage
    z-line), yaw 0 pitch 0 — the funnel faces north, the camera reads the
    slot's front (the p15 band's own geometry)."""
    x, y, z = variant_cell(scenes_dir, name)
    return f"{x + 0.5:g} {y + 1} {z - CAM_BACK}"


def probe_state(name):
    return (f"{NS}:funnelprobe_{name}[facing=north,powered=false,"
            f"shape=retracted,waterlogged=false]#qfprobe_{name}")


def run(seed_dir):
    gal = os.path.join(seed_dir, "f2v", "visual-gallery.tsv")
    if not os.path.isfile(gal):
        raise SystemExit(f"funnel-probe: visual-gallery.tsv missing: {gal}")
    mesh_path = find_mesh(seed_dir)
    mesh_rows = read_rows(mesh_path)
    variants, sel = derive_variants(mesh_rows, seed_dir=seed_dir)
    # strip the previous probe rows (idempotence — only its own family)
    lines = open(gal, encoding="utf-8").read().splitlines()
    kept = [ln for ln in lines if "#qfprobe_" not in ln]
    with open(gal, "w", encoding="utf-8") as f:
        for ln in kept:
            f.write(ln + "\n")
        for v in VARIANTS:
            f.write(probe_state(v) + "\n")
    quads = os.path.join(seed_dir, "f2v", "quads")
    for v in VARIANTS:
        write_rows(os.path.join(quads, f"fprobe_{v}.tsv"), variants[v])
    scenes = os.path.join(seed_dir, "scenes")
    os.makedirs(scenes, exist_ok=True)
    cells = probe_cells(scenes)
    src = source_cells(scenes)
    mx = sum(c[0] for c in src) // len(src)
    my = min(c[1] for c in src) + 1
    mz = min(c[2] for c in src) - CAM_BACK
    # the wide band (the manual frame, recorded never parsed)
    with open(os.path.join(scenes, f"gallery-{NS}-p{PAGE}.tsv"), "w", encoding="utf-8") as f:
        f.write(f"# vantage: {mx} {my} {mz}\n")
        # the wide band keeps the e30l EIGHT verbatim (byte-identical
        # artifacts — the e30n receipt's own read); v2proud rides its own
        # isolated page only (the e16 isolation law is the verdict's read)
        for (x, y, z), v in zip(cells, VARIANTS[:len(cells)]):
            f.write("\t".join(["cell", str(x), str(y), str(z), probe_state(v), "", "", "", ""]) + "\n")
    # the per-variant pages: ONE row + the variant's own vantage (the e16
    # isolation law — each cycle places/shoots/kills ONE funnel at a time)
    for i, v in enumerate(VARIANTS):
        x, y, z = variant_cell(scenes, v)
        with open(os.path.join(scenes, f"gallery-{NS}-p{PAGE0 + 1 + i}.tsv"), "w",
                  encoding="utf-8") as f:
            f.write(f"# vantage: {variant_vantage(scenes, v)}\n")
            f.write("\t".join(["cell", str(x), str(y), str(z), probe_state(v), "", "", "", ""]) + "\n")
    return sel


def selftest():
    tmp = "/tmp/funnel-probe-selftest"
    shutil.rmtree(tmp, ignore_errors=True)
    os.makedirs(f"{tmp}/f2v/quads")
    os.makedirs(f"{tmp}/scenes")
    # a synthetic funnel mesh: the shell box (6 neutral zero-thickness
    # faces), 3 zero-thickness planes (x/y-fixed), 4 thin slivers
    # slivers (thin, y-fixed), 2 real-box fillers — one sprite family each
    # + the chamber sprite's OWN tile + alias (the uvstretch leg's inputs,
    # the capture-fingerprint contract's fixture form)
    SF, SN, SB = CHAMBER_SPRITE, SHELL_SPRITE, "create:block/brass_block"

    def row(sprite, verts, lights=("0", "14")):
        r = [sprite, "1", "-1"]
        for v in verts:
            r += [f"{v[0]:.4f}", f"{v[1]:.4f}", f"{v[2]:.4f}", f"{v[3]:.4f}", f"{v[4]:.4f}"]
        r += ["1.000"] * 12 + ["1.000000"] * 4 + [lights[0], lights[1]]
        return r
    mesh = [
        # the shell box (neutral, zero-thickness faces of x 0..16, y -3..16, z 8..14)
        row(SN, [(0, -3, 8, 0, 7), (16, -3, 8, 8, 7), (16, 16, 8, 8, 0), (0, 16, 8, 0, 0)]),
        row(SN, [(16, -3, 14, 0, 7), (0, -3, 14, 8, 7), (0, 16, 14, 8, 0), (16, 16, 14, 0, 0)]),
        row(SN, [(0, -3, 14, 8, 0), (0, -3, 8, 0, 0), (0, 16, 8, 0, 7), (0, 16, 14, 8, 7)]),
        row(SN, [(16, -3, 8, 0, 7), (16, -3, 14, 8, 7), (16, 16, 14, 8, 0), (16, 16, 8, 0, 0)]),
        row(SN, [(0, 16, 8, 0, 0), (16, 16, 8, 8, 0), (16, 16, 14, 8, 7), (0, 16, 14, 0, 7)]),
        row(SN, [(0, -3, 14, 0, 7), (16, -3, 14, 8, 7), (16, -3, 8, 8, 0), (0, -3, 8, 0, 0)]),
        # the zero-thickness planes (x/y-fixed — the ZERO family's law)
        row(SF, [(2, 10.05, 8, 13, 7.5), (14, 10.05, 8, 16, 7.5), (14, 10.05, 14, 16, 13.5), (2, 10.05, 14, 13, 13.5)]),
        row(SF, [(1.95, -3, 8, 13, 6), (1.95, -3, 14, 16, 6), (1.95, 10.05, 14, 16, 12.5), (1.95, 10.05, 8, 13, 12.5)]),
        row(SF, [(14.05, -3, 8, 13, 9.5), (14.05, -3, 14, 16, 9.5), (14.05, 10.05, 14, 16, 16), (14.05, 10.05, 8, 13, 16)]),
        # a z-fixed zero-thickness plate (the tube's own wall — NOT the class)
        row(SF, [(2, -2, 12, 0, 0), (14, -2, 12, 6, 0), (14, 14, 12, 6, 8), (2, 14, 12, 0, 8)]),
        # the thin slivers (0 < min-dim < 0.15, y-fixed — the THIN family)
        row(SF, [(2, -2.95, 7.75, 6, 14), (5, -2.86, 7.75, 7.5, 14), (5, -2.86, 8.75, 7.5, 14.5), (2, -2.95, 8.75, 6, 14.5)], ("solid", "0")),
        row(SF, [(5, -2.95, 7.75, 6, 14), (8, -2.86, 7.75, 7.5, 14), (8, -2.86, 8.75, 7.5, 14.5), (5, -2.95, 8.75, 6, 14.5)], ("solid", "0")),
        row(SF, [(8, -2.95, 7.75, 6, 14), (11, -2.86, 7.75, 7.5, 14), (11, -2.86, 8.75, 7.5, 14.5), (8, -2.95, 8.75, 6, 14.5)], ("solid", "0")),
        row(SF, [(11, -2.95, 7.75, 6, 14), (14, -2.86, 7.75, 7.5, 14), (14, -2.86, 8.75, 7.5, 14.5), (11, -2.95, 8.75, 6, 14.5)], ("solid", "0")),
        # real-box fillers (the selectors must skip them)
        row(SB, [(0, -5, 14, 0, 14), (16, -5, 14, 16, 14), (16, -5, 16, 16, 16), (0, -5, 16, 0, 16)]),
        row(SB, [(0, -5, 16, 0, 8), (16, -5, 16, 16, 8), (16, -2, 16, 16, 16), (0, -2, 16, 0, 16)]),
    ]
    write_rows(f"{tmp}/f2v/quads/{FUNNEL_MESH}.tsv", mesh)
    with open(f"{tmp}/f2v/quads/rows.tsv", "w") as f:
        f.write(f"{FUNNEL_STATE}#q{FUNNEL_MESH}\n")
    with open(f"{tmp}/f2v/visual-gallery.tsv", "w") as f:
        f.write(f"{FUNNEL_STATE}#q{FUNNEL_MESH}\n")
    # the chamber sprite's own tile + alias (the uvstretch leg's inputs):
    # a 16x16 tile whose texel color encodes its own coords (x*16, y*16, 7)
    # — the stretch mapping is assertable texel-exact
    os.makedirs(f"{tmp}/f2v/quads/textures", exist_ok=True)
    tile = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    tp = tile.load()
    for ty in range(16):
        for tx in range(16):
            tp[tx, ty] = (tx * 16, ty * 16, 7, 255)
    TILE_HEX = "0123456789abcdef"
    tile.save(f"{tmp}/f2v/quads/textures/{TILE_HEX}.png")
    with open(f"{tmp}/f2v/quads/sprite-aliases.tsv", "w") as f:
        f.write(f"# native sprite\tdecoded capture\n{CHAMBER_SPRITE}\t~{TILE_HEX}\n")
    # a synthetic p15 manifest: the 11x6 band at z 9 (the walk's own law)
    with open(f"{tmp}/scenes/gallery-{NS}-p{SOURCE_PAGE}.tsv", "w") as f:
        f.write("cell\tx\ty\tz\tstate\tdyn\tlight\n")
        for x in range(-5, 6):
            for k in range(6):
                f.write(f"cell\t{x}\t{-60 + k}\t9\tcreate:stub[{k}]\t0\t0\n")

    variants, sel = derive_variants(read_rows(f"{tmp}/f2v/quads/{FUNNEL_MESH}.tsv"),
                                    seed_dir=tmp)
    assert sel["zero"] == 3, f"zero picks {sel['zero']} != 3"
    assert sel["thin"] == 4, f"thin picks {sel['thin']} != 4"
    assert set(variants) == set(VARIANTS), f"variant set mismatch: {set(variants)}"
    for name, vr in variants.items():
        for r in vr:
            assert len(r) == 41, f"{name}: row width {len(r)}"
    # ctl = verbatim
    assert variants["ctl"] == mesh, "ctl must ride verbatim"
    # the zbox bounds = the slot planes' bounds widened by the box depth on
    # each plane's thin axis; the quad count = 7 planes x 6 faces
    assert len(variants["zbox"]) == (sel["zero"] + sel["thin"]) * 6, len(variants["zbox"])
    zb = geom_bounds(variants["zbox"])
    assert zb[0] == 1.95 - 0.5 and zb[3] == 14.05 + 0.5, f"zbox x {zb[0]}..{zb[3]}"
    # the thin slivers ride y — their z span stays the plane's own 7.75..8.75,
    # the zero planes' z span 8..14 sets the box family's z reach
    assert zb[2] == 7.75 and zb[5] == 14.0, f"zbox z {zb[2]}..{zb[5]}"
    # p8 v2proud = the zbox construction + the FRONT face one unit forward:
    # same quad count, same x/y spans, every box's z-min exactly -1.0
    assert len(variants["v2proud"]) == (sel["zero"] + sel["thin"]) * 6, \
        len(variants["v2proud"])
    for zi, vp in zip(variants["zbox"], variants["v2proud"]):
        zs = [float(vp[3 + i * 5 + 2]) for i in range(4)]
        zz = [float(zi[3 + i * 5 + 2]) for i in range(4)]
        assert min(zs) == min(zz) - PROUD_DEPTH, (min(zz), min(zs))
        assert max(zs) == max(zz), (max(zz), max(zs))
        xs = [float(vp[3 + i * 5]) for i in range(4)]
        xi = [float(zi[3 + i * 5]) for i in range(4)]
        assert (min(xs), max(xs)) == (min(xi), max(xi)), (xi, xs)
    vp = geom_bounds(variants["v2proud"])
    assert vp[2] == zb[2] - PROUD_DEPTH and vp[5] == zb[5], f"v2proud z {vp[2]}..{vp[5]}"
    # boxzero = the verbatim mesh minus the zero planes plus their boxes
    assert len(variants["boxzero"]) == len(mesh) - sel["zero"] - sel["thin"] \
        + sel["zero"] * 6, len(variants["boxzero"])
    # boxthin = the verbatim mesh minus the thin slivers plus their boxes
    assert len(variants["boxthin"]) == len(mesh) - sel["zero"] - sel["thin"] \
        + sel["thin"] * 6, len(variants["boxthin"])
    # uvfull: the slot planes' uv window spans the full tile
    us = [float(r[3 + i * 5 + 3]) for r in variants["uvfull"] for i in range(4)]
    vv = [float(r[3 + i * 5 + 4]) for r in variants["uvfull"] for i in range(4)]
    assert (min(us), min(vv), max(us), max(vv)) == (0.0, 0.0, 16.0, 16.0), "uvfull window"
    assert len(variants["uvfull"]) == sel["zero"] + sel["thin"], "uvfull rides the slot planes only"
    # uvopaque: the sprite swaps to the shell's own and the window = the shell's
    for r in variants["uvopaque"]:
        assert r[0] == SHELL_SPRITE, r[0]
        w = uv_window(r)
        assert w == tuple(sel["shell_uv"]), (w, sel["shell_uv"])
    # deep: the slot planes shifted +2 z (the rest untouched)
    db = geom_bounds(variants["deep"])
    assert db[2] == 7.75 + 2.0 and db[5] == 14.0 + 2.0, f"deep z {db[2]}..{db[5]}"
    assert len(variants["deep"]) == sel["zero"] + sel["thin"], "deep rides the slot planes only"
    # zedge: every slot plane's thin-axis coordinate -0.02 (the e18 route);
    # the mesh's own slot families: the zero planes' west/east walls ride x
    # (1.95/14.05), the zero ceiling + the four thin mouths ride y
    zr = variants["zedge"]
    xs = sorted(round(thin_axis(r)[1], 4) for r in zr if thin_axis(r)[0] == "x")
    assert xs == [round(1.95 - 0.02, 4), round(14.05 - 0.02, 4)], f"zedge x coords {xs}"
    ys = sorted(round(thin_axis(r)[1], 4) for r in zr if thin_axis(r)[0] == "y")
    assert ys[0] == round((-2.95 + -2.86) / 2 - 0.02, 4), f"zedge y coords {ys}"
    assert ys[-1] == round(10.05 - 0.02, 4), f"zedge ceiling {ys[-1]}"
    assert len(variants["zedge"]) == sel["zero"] + sel["thin"], "zedge rides the slot planes only"
    # p9 boxslab: boxzero's own scope at the slab depth (the e34b lever (a))
    # — the row count = boxzero's, the slab boxes' thin-axis span = 0.02
    # centered on the plane's own coordinate, the body verbatim
    assert len(variants["boxslab"]) == len(mesh) - sel["zero"] - sel["thin"] \
        + sel["zero"] * 6, len(variants["boxslab"])
    slab = variants["boxslab"][-sel["zero"] * 6:]
    assert len(slab) == sel["zero"] * 6, len(slab)
    zero_planes = zero_rows(mesh, shell_bbox(mesh))
    zc = sorted(round(thin_axis(p)[1], 4) for p in zero_planes)
    sc = []
    for bi in range(0, len(slab), 6):
        box = slab[bi:bi + 6]
        ax = thin_axis(box[0])[0]
        o = {"x": 0, "y": 1, "z": 2}[ax]
        vals = [float(r[3 + i * 5 + o]) for r in box for i in range(4)]
        lo, hi = min(vals), max(vals)
        # the box's thin-axis span = the slab depth (each FACE stays a flat
        # rect — the e34 single-pass law's own fact; the extent lives in the
        # 6-face group, never in one quad)
        assert abs((hi - lo) - SLAB_DEPTH) < 1e-6, (hi - lo, ax)
        sc.append(round((lo + hi) / 2, 4))
    sc = sorted(sc)
    assert zc == sc, (zc, sc)
    # the slab family's bounds stay inside the zero planes' own bounds
    # +-0.01 (the faithful geometry — the plane's own spans kept, the depth
    # the only widening, no proud face)
    sb = geom_bounds(slab)
    zb0 = geom_bounds([list(r) for r in zero_planes])
    for k in range(6):
        assert zb0[k] - 0.0101 <= sb[k] <= zb0[k] + 0.0101, (k, sb, zb0)
    # p10 uvstretch: the planes at their OWN position (byte-equal x/y/z)
    # on the derived stretched tiles + the full-tile window (the e21 shape)
    uv = variants["uvstretch"]
    assert len(uv) == sel["zero"] + sel["thin"], len(uv)
    assert sel["uvstretch_missing"] == [], sel["uvstretch_missing"]
    slot_planes = zero_planes + thin_rows(mesh, shell_bbox(mesh))
    for src, r in zip(slot_planes, uv):
        for i in range(4):
            assert r[3 + i * 5] == src[3 + i * 5] \
                and r[4 + i * 5] == src[4 + i * 5] \
                and r[5 + i * 5] == src[5 + i * 5], (src[3:8], r[3:8])
        assert re.fullmatch(r"~[0-9a-f]{16}", r[0]), r[0]
        w = uv_window(r)
        assert w == (0.0, 0.0, 16.0, 16.0), w
    # the derived tiles exist and carry the stretch texel-exact: the
    # derived texel (X,Y) = the source texel (x0 + X*span_w//sw,
    # y0 + Y*span_h//sh) — the e19/e20 verification's own form
    for src, r in zip(slot_planes, uv):
        us = [float(src[3 + i * 5 + 3]) for i in range(4)]
        vv = [float(src[3 + i * 5 + 4]) for i in range(4)]
        u0, u1, v0, v1 = min(us), max(us), min(vv), max(vv)
        x0 = int(round(u0 * 16 / 16.0))
        x1 = int(round(u1 * 16 / 16.0))
        y0 = int(round(v0 * 16 / 16.0))
        y1 = int(round(v1 * 16 / 16.0))
        span_w = max(1, x1 - x0)
        span_h = max(1, y1 - y0)
        digest = hashlib.sha1(
            f"{TILE_HEX}stretch:{u0:.4f},{v0:.4f},{u1:.4f},{v1:.4f}".encode()
        ).hexdigest()[:16]
        assert r[0] == f"~{digest}", (r[0], digest)
        dtile = Image.open(f"{tmp}/f2v/quads/textures/{digest}.png").convert("RGBA")
        assert dtile.size == (16, 16), dtile.size
        assert dtile.getpixel((0, 0)) == tp[x0, y0], \
            (dtile.getpixel((0, 0)), tp[x0, y0])
        sx = x0 + min(span_w - 1, 15 * span_w // 16)
        sy = y0 + min(span_h - 1, 15 * span_h // 16)
        assert dtile.getpixel((15, 15)) == tp[sx, sy], \
            (dtile.getpixel((15, 15)), tp[sx, sy])
    # the stretch is per-(sprite, window): the derived tile count rides the
    # slot's own distinct (sprite, window) pairs (the per-window stretch law)
    wins = set()
    for src in slot_planes:
        us = [float(src[3 + i * 5 + 3]) for i in range(4)]
        vv = [float(src[3 + i * 5 + 4]) for i in range(4)]
        wins.add((src[0], round(min(us), 4), round(min(vv), 4),
                  round(max(us), 4), round(max(vv), 4)))
    assert len({r[0] for r in uv}) == len(wins), \
        (len({r[0] for r in uv}), len(wins))
    # p11 bothsides: the winding-flip route (the e37 law) — each slot
    # plane twice: the original + the flipped copy; the flip swaps the
    # vertex GROUPS (every column rides its vertex), the Newell normal
    # flips sign, the position set stays byte-equal
    bs = variants["bothsides"]
    # the e38 design: the body verbatim minus the slot planes, then the
    # slot planes twice (the boxzero frame + the winding flips)
    assert len(bs) == len(mesh) - sel["zero"] - sel["thin"] \
        + (sel["zero"] + sel["thin"]) * 2, len(bs)
    body_n = len(mesh) - sel["zero"] - sel["thin"]
    for j, src in enumerate(slot_planes):
        own = bs[body_n + j]
        flip = bs[body_n + len(slot_planes) + j]
        assert own == src, (j, "the own-winding row rides verbatim")
        assert flip[0] == src[0] and flip[1] == src[1] and flip[2] == src[2], \
            (j, "the sprite/material/c2 columns ride verbatim")
        for i in range(4):
            k = 3 - i
            for col in range(5):
                assert flip[3 + i * 5 + col] == src[3 + k * 5 + col], \
                    (j, i, col, "the vertex groups swap whole")
        n_own = newell_of(src)
        n_flip = newell_of(flip)
        for axis in range(3):
            assert abs(n_own[axis] + n_flip[axis]) < 1e-9, \
                (j, axis, n_own, n_flip, "the winding must flip")
    # the full run writes into the tmp seed-pack
    sel2 = run(tmp)
    assert sel2 == sel, sel2
    gal = open(f"{tmp}/f2v/visual-gallery.tsv").read().splitlines()
    assert len(gal) == 1 + len(VARIANTS), f"gallery rows after the run: {len(gal)}"
    for i, v in enumerate(VARIANTS):
        assert f"#qfprobe_{v}" in gal[1 + i], gal[1 + i]
    for v in VARIANTS:
        assert os.path.isfile(f"{tmp}/f2v/quads/fprobe_{v}.tsv")
    assert os.path.isfile(f"{tmp}/scenes/gallery-{NS}-p{PAGE}.tsv")
    # the wide band: 8 rows at the band's own cells + the walk's vantage law
    wlines = open(f"{tmp}/scenes/gallery-{NS}-p{PAGE}.tsv").read().splitlines()
    assert wlines[0] == "# vantage: 0 -59 1", wlines[0]
    wrows = [ln for ln in wlines if not ln.startswith("#")]
    assert len(wrows) == min(len(VARIANTS), PICKS), len(wrows)
    pos = [(int(r.split("\t")[1]), int(r.split("\t")[2])) for r in wrows]
    assert pos == sorted(pos), pos
    # the per-variant pages: one row each + the variant's own vantage
    for i, name in enumerate(VARIANTS):
        ppath = f"{tmp}/scenes/gallery-{NS}-p{PAGE0 + 1 + i}.tsv"
        assert os.path.isfile(ppath), f"the per-variant page is missing: {ppath}"
        plines = open(ppath, encoding="utf-8").read().splitlines()
        assert plines[0].startswith("# vantage: "), plines[0]
        rows_p = [ln for ln in plines if not ln.startswith("#")]
        assert len(rows_p) == 1, f"{name}: the page must carry ONE row: {rows_p}"
        assert f"#qfprobe_{name}" in rows_p[0], rows_p[0]
        cx, cy, cz = variant_cell(f"{tmp}/scenes", name)
        want = f"{cx + 0.5:g} {cy + 1} {cz - CAM_BACK}"
        assert plines[0] == f"# vantage: {want}", (plines[0], want)
    # idempotence: the second run strips and rewrites its own rows
    run(tmp)
    gal = open(f"{tmp}/f2v/visual-gallery.tsv").read().splitlines()
    assert len(gal) == 1 + len(VARIANTS), f"rows after re-run: {len(gal)}"
    for i, name in enumerate(VARIANTS):
        ppath = f"{tmp}/scenes/gallery-{NS}-p{PAGE0 + 1 + i}.tsv"
        assert os.path.isfile(ppath)  # the pages survive the re-run
    print(f"funnel-probe selftest: ALL OK ({len(VARIANTS)} variants, the selector "
          f"picks {sel['zero']}+{sel['thin']}, the box laws, the slab depth, "
          f"the stretch tiles, the winding flips, the uv swaps, manifest, pages, idempotence)")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("seed_dir", nargs="?", default=None)
    ap.add_argument("--selftest", action="store_true")
    args = ap.parse_args()
    if args.selftest:
        selftest()
        return
    if not args.seed_dir:
        raise SystemExit("usage: funnel-probe.py <seed-pack-dir>")
    sel = run(args.seed_dir)
    print(f"funnel-probe: {len(VARIANTS)} variants written into {args.seed_dir} "
          f"(zero {sel['zero']} + thin {sel['thin']} slot planes; "
          f"rows + meshes + the wide page p{PAGE} "
          f"+ the per-variant pages p{PAGE0 + 1}..p{PAGE0 + len(VARIANTS)})")


if __name__ == "__main__":
    main()
