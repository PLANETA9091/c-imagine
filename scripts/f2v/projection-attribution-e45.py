#!/usr/bin/env python3
"""15-e45 the projection attribution: each funnel mesh row's quad -> the
crop's pixels -> the divergence ownership.

Camera law (the walk's own constants, gallery-diff.py):
  wall plane z=9, camera at z=0.5 facing SOUTH (+z, yaw 0), fov 70 ->
  F = (H/2)/tan(35deg) = 514.1 px
  px = W/2 - F*(wx - CAM_X)/d, py = H/2 - F*(wy - EYE_Y)/d, d = wz - 0.5
  world = block corner + local/16 (the capture's local block space)
  crop = the cell's 56x56 box (the walk's crop_cell math, PITCH=1)
"""
import json, os
import numpy as np
from PIL import Image

W, H = 1280, 720
F = (H / 2.0) / np.tan(np.radians(35.0))
CAM_X = 0.5
EYE_Y = -58.38
GALLERY_X0, GALLERY_Y0 = -5, -60
WALL_Z = 9.0
CAM_Z = 0.5

CTX = "/tmp/gv45/meshes/seed-pack/scenes/gallery-create-p15.ctx.tsv"
QUADS = "/tmp/gv45/meshes/seed-pack/quads"
BASE = "/tmp/gv45/report15/diff-create-p15"

FUNNEL_CELLS = [
    ("gallery-create-p15_c0_r0", 0, 0, "north retracted (ANCHOR)", 88372),
    ("gallery-create-p15_c4_r0", 4, 0, "north pushing", 95391),
    ("gallery-create-p15_c6_r0", 6, 0, "north pulling", 95563),
    ("gallery-create-p15_c0_r4", 0, 4, "east pushing", 83956),
    ("gallery-create-p15_c2_r4", 2, 4, "east pulling", 90546),
    ("gallery-create-p15_c10_r2", 10, 2, "west retracted", 81274),
]

def cell_block(col, row):
    return (GALLERY_X0 + col, GALLERY_Y0 + row)

def crop_box(bx, by):
    sx = W / 2.0 - F * (bx + 0.5 - CAM_X) / (WALL_Z - CAM_Z)
    sy = H / 2.0 - F * (by + 0.5 - EYE_Y) / (WALL_Z - CAM_Z)
    half = (F / (WALL_Z - CAM_Z)) * 0.92 / 2.0
    return (int(sx - half), int(sy - half), int(sx + half), int(sy + half)), sx, sy

def project(lx, ly, lz, bx, by):
    wx = bx + lx / 16.0
    wy = by + ly / 16.0
    wz = WALL_Z + lz / 16.0
    d = wz - CAM_Z
    px = W / 2.0 - F * (wx - CAM_X) / d
    py = H / 2.0 - F * (wy - EYE_Y) / d
    return px, py

def rasterize(pts, box):
    """The projected quad -> the pixel set (a scanline fill on the bbox)."""
    x0, y0, x1, y1 = box
    xs = [p[0] - x0 for p in pts]
    ys = [p[1] - y0 for p in pts]
    w, h = x1 - x0, y1 - y0
    minx = max(0, int(np.floor(min(xs))))
    maxx = min(w - 1, int(np.ceil(max(xs))))
    miny = max(0, int(np.floor(min(ys))))
    maxy = min(h - 1, int(np.ceil(max(ys))))
    if minx > maxx or miny > maxy:
        return np.zeros((0, 2), dtype=int)
    # even-odd point-in-polygon on the bbox's pixel centers
    yy, xx = np.mgrid[miny:maxy + 1, minx:maxx + 1]
    px = xx + 0.5
    py = yy + 0.5
    inside = np.zeros(px.shape, dtype=bool)
    n = len(xs)
    for i in range(n):
        j = (i - 1) % n
        xi, yi, xj, yj = xs[i], ys[i], xs[j], ys[j]
        cond = ((yi > py) != (yj > py)) & \
               (px < (xj - xi) * (py - yi) / (yj - yi + 1e-12) + xi)
        inside ^= cond
    sel = np.argwhere(inside)
    if len(sel):
        sel = sel + np.array([miny, minx])
    return sel

def luma(x):
    return 0.299 * x[:, :, 0] + 0.587 * x[:, :, 1] + 0.114 * x[:, :, 2]

# the ctx: cell -> mesh hash
ctx = {}
for line in open(CTX):
    p = line.split("\t")
    if len(p) >= 4:
        ctx[(int(p[0]), int(p[1]), int(p[2]))] = p[3].strip().lstrip("q")

out = []
for stem, col, row, name, ae in FUNNEL_CELLS:
    bx, by = cell_block(col, row)
    h = ctx.get((bx, by, 9))
    if h is None:
        print("no ctx mesh for", stem, (bx, by))
        continue
    mesh = [l.rstrip("\n") for l in open(f"{QUADS}/{h}.tsv")
            if l.strip() and not l.startswith("#")]
    a = np.array(Image.open(f"{BASE}/{stem}_truth.png").convert("RGB")).astype(float)
    b = np.array(Image.open(f"{BASE}/{stem}_ours.png").convert("RGB")).astype(float)
    d = np.abs(a - b).sum(axis=2)
    la, lb = luma(a), luma(b)
    bluesky = ((b[:, :, 2] > b[:, :, 0] + 30) & (b[:, :, 2] > 200)) | \
              ((a[:, :, 2] > a[:, :, 0] + 30) & (a[:, :, 2] > 200))
    content = ~bluesky & (la > 10) & (lb > 10)
    div = content & (d >= 8)
    deep = div & (la < 80) & (lb > 55)
    box, sx, sy = crop_box(bx, by)
    rows_out = []
    for n, l in enumerate(mesh):
        c = l.split("\t")
        if len(c) < 23:
            continue
        vs = [(float(c[3 + i * 5]), float(c[4 + i * 5]), float(c[5 + i * 5]))
              for i in range(4)]
        pix = rasterize([project(v[0], v[1], v[2], bx, by) for v in vs], box)
        if not len(pix):
            rows_out.append((n, 0, 0, None, None))
            continue
        ys, xs = pix[:, 0], pix[:, 1]
        div_sel = div[ys, xs]
        deep_sel = deep[ys, xs]
        rgb = [float(c[23 + i]) for i in range(12)]
        mean = sum(rgb) / 12
        lbv, lsv = c[-2], c[-1]
        r = None
        if deep_sel.sum() >= 15:
            rat = (a[ys, xs][deep_sel] + 0.5) / (b[ys, xs][deep_sel] + 0.5)
            r = [round(float(np.median(rat[:, 0])), 3),
                 round(float(np.median(rat[:, 1])), 3),
                 round(float(np.median(rat[:, 2])), 3)]
        rows_out.append((n, int(len(pix)), int(deep_sel.sum()), mean,
                         (lbv, lsv), r,
                         round(float(la[ys, xs][deep_sel].mean()), 1) if deep_sel.sum() else None,
                         round(float(lb[ys, xs][deep_sel].mean()), 1) if deep_sel.sum() else None))
    out.append({"stem": stem, "state": name, "ae": ae, "block": [bx, by],
                "hash": h, "rows": rows_out})
    print(f"== {stem} {name} block=({bx},{by}) hash={h}")
    for rr in rows_out:
        if rr[1] == 0:
            continue
        n, npix, ndeep, mean, light, r, lt, lo = rr
        print(f"  row{n:>2} pix={npix:>4} deep={ndeep:>4} rgbmean={mean if mean is not None else '-':>5} "
              f"light={light} ratio={r} t={lt} o={lo}")

json.dump(out, open("/tmp/gv45/projection-attribution.json", "w"), indent=1)
print("saved /tmp/gv45/projection-attribution.json")
