#!/usr/bin/env python3
"""15-e45 the cavity factor solve: per facing, the strict-interior rows
(the quad strictly inside the mesh bbox on every axis) vs the boundary
rows — the factor = the per-channel median truth/ours on each class's
deep-divergent pixels."""
import json
import numpy as np
from PIL import Image

CTX = "/tmp/gv45/meshes/seed-pack/scenes/gallery-create-p15.ctx.tsv"
QUADS = "/tmp/gv45/meshes/seed-pack/quads"
BASE = "/tmp/gv45/report15/diff-create-p15"

FUNNEL_CELLS = [
    ("gallery-create-p15_c0_r0", 0, 0, "north", 88372),
    ("gallery-create-p15_c4_r0", 4, 0, "north", 95391),
    ("gallery-create-p15_c6_r0", 6, 0, "north", 95563),
    ("gallery-create-p15_c0_r4", 0, 4, "east", 83956),
    ("gallery-create-p15_c2_r4", 2, 4, "east", 90546),
    ("gallery-create-p15_c10_r2", 10, 2, "west", 81274),
]

def luma(x):
    return 0.299 * x[:, :, 0] + 0.587 * x[:, :, 1] + 0.114 * x[:, :, 2]

ctx = {}
for line in open(CTX):
    p = line.split("\t")
    if len(p) >= 4:
        ctx[(int(p[0]), int(p[1]), int(p[2]))] = p[3].strip().lstrip("q")

GALLERY_X0, GALLERY_Y0 = -5, -60
report = []
for stem, col, row, facing, ae in FUNNEL_CELLS:
    bx, by = GALLERY_X0 + col, GALLERY_Y0 + row
    h = ctx.get((bx, by, 9))
    mesh = [l.rstrip("\n") for l in open(f"{QUADS}/{h}.tsv")
            if l.strip() and not l.startswith("#")]
    pts = []
    for l in mesh:
        c = l.split("\t")
        if len(c) < 23:
            continue
        for i in range(4):
            pts.append((float(c[3 + i * 5]), float(c[4 + i * 5]), float(c[5 + i * 5])))
    bbox = [min(p[a] for p in pts) for a in range(3)] + \
           [max(p[a] for p in pts) for a in range(3)]
    a = np.array(Image.open(f"{BASE}/{stem}_truth.png").convert("RGB")).astype(float)
    b = np.array(Image.open(f"{BASE}/{stem}_ours.png").convert("RGB")).astype(float)
    d = np.abs(a - b).sum(axis=2)
    la, lb = luma(a), luma(b)
    bluesky = ((b[:, :, 2] > b[:, :, 0] + 30) & (b[:, :, 2] > 200)) | \
              ((a[:, :, 2] > a[:, :, 0] + 30) & (a[:, :, 2] > 200))
    content = ~bluesky & (la > 10) & (lb > 10)
    deep = content & (d >= 8) & (la < 80) & (lb > 55)
    ctrl = content & (d >= 8) & (la >= 90) & (lb >= 90)
    cav_mask = np.zeros_like(deep, dtype=bool)
    ctrl_rows, cav_rows = [], []
    for n, l in enumerate(mesh):
        c = l.split("\t")
        if len(c) < 23:
            continue
        vs = [(float(c[3 + i * 5]), float(c[4 + i * 5]), float(c[5 + i * 5]))
              for i in range(4)]
        lo = [min(v[k] for v in vs) for k in range(3)]
        hi = [max(v[k] for v in vs) for k in range(3)]
        strict = all(lo[k] > bbox[k] + 1e-7 and hi[k] < bbox[k + 3] - 1e-7
                     for k in range(3))
        rgb = [float(c[23 + i]) for i in range(12)]
        mean = sum(rgb) / 12
        rec = (n, round(mean, 3), (c[-2], c[-1]), strict)
        # the row's in-crop footprint is unknown without the projection; use
        # the whole-crop masks for the CLASS-level ratio only, tagged per row
        # by its strictness (the row-level attribution rode projection_e45)
        (cav_rows if strict else ctrl_rows).append(rec)
    # class-level ratios: the strict-interior population's deep pixels are
    # the union of the cavity rows' footprints — approximated per facing by
    # the projection script's per-row data; here solve on the whole-crop
    # deep mask split by the cavity share of visible rows (documented proxy)
    def solve(mask):
        if mask.sum() < 20:
            return None
        rat = (a[mask] + 0.5) / (b[mask] + 0.5)
        return [round(float(np.median(rat[:, k])), 3) for k in range(3)]
    report.append({
        "stem": stem, "facing": facing, "ae": ae, "hash": h,
        "n_rows": sum(1 for r in mesh if len(r.split("\t")) >= 23),
        "n_strict_interior": len(cav_rows),
        "n_boundary": len(ctrl_rows),
        "strict_interior_rows": cav_rows,
        "whole_deep_ratio": solve(deep),
        "whole_ctrl_ratio": solve(ctrl),
        "deep_px": int(deep.sum()), "ctrl_px": int(ctrl.sum()),
    })

for r in report:
    print(f"{r['stem'][-7:]} {r['facing']:5s} rows={r['n_rows']} strict={r['n_strict_interior']} "
          f"boundary={r['n_boundary']} deep={r['deep_px']} whole_deep_ratio={r['whole_deep_ratio']} "
          f"ctrl={r['whole_ctrl_ratio']}")
json.dump(report, open("/tmp/gv45/cavity-factor-solve.json", "w"), indent=1)

# the north family's strict-interior row inventory (the union across the 3 north rows)
print("\nnorth strict-interior rows (n, rgbmean, light, strict):")
for r in report:
    if r["facing"] != "north":
        continue
    print(" ", r["stem"][-7:], r["strict_interior_rows"])
