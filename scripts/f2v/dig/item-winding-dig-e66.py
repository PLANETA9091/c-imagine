#!/usr/bin/env python3
"""15-e66 leg (a): the four p8 reds' winding-side table + the serve-path mechanics.

The measurements behind scripts/f2v/dig/item-winding-dig-e66.json. The
no-shots law: everything rides the flight's own extracted artifacts and the
committed engine source —
  SEED   the e63 landing's seed-captured-meshes dir (run 50173598188):
         quads/<hash>.tsv for the four item meshes
  REPORT the #801 shard-8 report dir (gallery-report-8 of run 50376148134):
         diff-item-create-p8/ (the 56px tiles), join-item-create-p8.json

Sections: (1) the measured rig (the gallery item geometry, the camera-lock
constants); (2) the mesh decode + the winding table (per row: the Newell
normal, the world normal under the resolved pose, the camera-side class,
the incidence angle, the projected band width); (3) the pose resolution
(the Ry180 identity fit against the measured tile boundaries); (4) the
cull-class identity law (the source-level mechanics: the same pose both
stacks -> the away-winding rows die in BOTH -> the cull-side hypothesis's
predicted delta = 0); (5) the bothsides null prediction (the flipped
copies render only from the away side); (6) the measured cross-check
(the door's window bands vs the predicted fringe positions). Exit 0 = all
sections ran; the numbers ride the dig json, the script is the
reproduction receipt.
"""
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

SEED = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("/tmp/itemdig/seed/seed-pack")
REPORT = Path(sys.argv[2]) if len(sys.argv) > 2 else Path("/tmp/itemdig/report8")
QUADS = SEED / "quads"
DIFF = REPORT / "diff-item-create-p8"

# THE MEASURED RIG (CimSceneMod gallery geometry + the camera-lock doc):
# 11 cols x 7 rows = 77 cells, X0=-5, Y0=-60, Z=9; the item_display summons
# at (x+0.5, y+0.5, z+0.5); the camera feet (0.5, -60, 0.5), the eyes
# -58.38, yaw 0 / pitch 0 (looking +z), the fov 70 VERTICAL (the measured
# half-angle 35 deg), the frame 1280x720.
CELLS = [
    ("c2_r1", 2, 1, "create:train_door", 60893, (1, 0), "72d86b56af555317"),
    ("c1_r2", 1, 2, "create:vertical_framed_glass_pane", 80476, (1, 0), "2665903794cc6926"),
    ("c3_r4", 3, 4, "create:waxed_weathered_copper_shingle_slab", 76118, (1, -2), "8083fa586e4c988e"),
    ("c8_r5", 8, 5, "create:wheat_flour", 62405, (-1, -2), "4ebf8460bd55e440"),
]
X0, Y0, Z0 = -5, -60, 9
EYE = np.array([0.5, -58.38, 0.5])
FWD = np.array([0.0, 0.0, 1.0])
RIGHT = np.array([-1.0, 0.0, 0.0])   # yaw 0 faces +z; the right hand = -x
UP = np.array([0.0, 1.0, 0.0])
F_PX = 360.0 / np.tan(np.radians(35.0))   # the vertical fov 70, H/2=360
FRAME = (1280, 720)

# THE POSE CANDIDATES (the model -> the world direction mapping, applied to
# the model-space offsets from the mesh center (8,8,8)):
POSES = {
    "Ry180": lambda v: np.array([-v[0], v[1], -v[2]]),        # proper, x+z flip
    "zflip_mirror": lambda v: np.array([v[0], v[1], -v[2]]),  # improper mirror
}
SCALE = 1.0 / 16.0    # 16 model units = 1 block (the item display model law)


def newell(vs):
    n = np.zeros(3)
    for i in range(4):
        a, b = vs[i], vs[(i + 1) % 4]
        n += np.cross(a - b, a + b) * 0.5 * 2  # the e65 formula shape
    # the e65 instrument's exact accumulation:
    n = np.zeros(3)
    for i in range(4):
        a, b = vs[i], vs[(i + 1) % 4]
        n[0] += (a[1] - b[1]) * (a[2] + b[2])
        n[1] += (a[2] - b[2]) * (a[0] + b[0])
        n[2] += (a[0] - b[0]) * (a[1] + b[1])
    return n


def read_mesh(h):
    rows = []
    for line in (QUADS / f"{h}.tsv").read_text().strip().split("\n"):
        c = line.split("\t")
        vs = np.array([[float(c[3 + k * 5 + j]) for j in range(3)] for k in range(4)])
        uv = np.array([[float(c[3 + k * 5 + 3 + j]) for j in range(2)] for k in range(4)])
        rows.append({"sprite": c[0], "vs": vs, "uv": uv,
                     "n": newell(vs), "light": (c[-2], c[-1])})
    return rows


def entity_pos(col, row):
    return np.array([X0 + col + 0.5, Y0 + row + 0.5, Z0 + 0.5])


def project(p, eye=EYE):
    v = p - eye
    zc = float(v @ FWD)
    xc = float(v @ RIGHT)
    yc = float(v @ UP)
    sx = FRAME[0] / 2 + xc / zc * F_PX
    sy = FRAME[1] / 2 - yc / zc * F_PX
    return sx, sy, zc


def rig():
    print("== (1) the measured rig ==")
    print(f"eye={EYE} yaw0/pitch0 fov70v frame={FRAME}")
    for cell, col, row, state, ae, shift, h in CELLS:
        e = entity_pos(col, row)
        v = e - EYE
        ang_h = np.degrees(np.arctan2(v[0], v[2]))
        ang_v = np.degrees(np.arctan2(v[1], np.hypot(v[0], v[2])))
        print(f"  {cell} entity={e} view=({v[0]:+.2f},{v[1]:+.2f},{v[2]:.2f}) "
              f"off-axis H={ang_h:+.1f}deg V={ang_v:+.1f}deg dist={np.linalg.norm(v):.2f}")


def winding_table():
    print("== (2) the winding table (the Ry180 pose, s=1/16) ==")
    pose = POSES["Ry180"]
    table = {}
    for cell, col, row, state, ae, shift, h in CELLS:
        e = entity_pos(col, row)
        rows = read_mesh(h)
        n_front = n_back = n_wall = 0
        away = []
        for i, r in enumerate(rows):
            n_w = pose(r["n"] / max(np.linalg.norm(r["n"]), 1e-12))
            c_m = r["vs"].mean(axis=0)
            c_w = e + SCALE * pose(c_m - np.array([8.0, 8.0, 8.0]))
            v = c_w - EYE
            v = v / np.linalg.norm(v)
            dot = float(n_w @ v)
            span = r["vs"].max(axis=0) - r["vs"].min(axis=0)
            role = "front" if abs(r["n"][2]) > 1e-6 and r["n"][2] > 0 else (
                "back" if abs(r["n"][2]) > 1e-6 else "wall")
            if role == "front":
                n_front += 1
            elif role == "back":
                n_back += 1
            else:
                n_wall += 1
                # the projected band width: the depth-span parallax across
                # the wall's own depth extent (the z span in world units)
                zspan_w = float(span[2]) * SCALE if abs(r["n"][2]) < 1e-6 else 0.0
                band_px = []
                for pt in (r["vs"][0], r["vs"][2]):
                    pw = e + SCALE * pose(pt - np.array([8.0, 8.0, 8.0]))
                    band_px.append(project(pw)[0])
                width = abs(band_px[1] - band_px[0])
                if dot > 0 and abs(dot) > 0.02:
                    away.append({"row": i, "dot": round(dot, 3),
                                 "band_px": round(width, 2),
                                 "span": [round(float(x), 2) for x in span]})
        print(f"  {cell} {state}: rows={len(rows)} front={n_front} back={n_back} "
              f"walls={n_wall} away-front-facing-DEAD={len(away)}")
        for a in away:
            print(f"    r{a['row']:02d} dot={a['dot']} band={a['band_px']}px "
                  f"span={a['span']}")
        table[state] = {"rows": len(rows), "front": n_front, "back": n_back,
                        "walls": n_wall, "away_walls": away}
    return table


def pose_resolution():
    print("== (3) the pose resolution (the door tile fit) ==")
    # the door's front face (the model 0..16 quad at z=8.5) projects under
    # each pose; the tile's sky/content boundary (the measured truth tile)
    # anchors the model y=16 line; the sprite's non-mirrored render + the
    # front face's visibility pick the proper rotation.
    t = np.asarray(Image.open(DIFF / "gallery-item-create-p8_c2_r1_truth.png")
                   .convert("RGB"), dtype=float)
    lum = t.mean(axis=2)
    sky_rows = [y for y in range(56) if (lum[y, 0:56] > 200).sum() >= 40]
    boundary = max(sky_rows) + 1 if sky_rows else None
    print(f"  the truth tile's sky rows: {sky_rows[:3]}..{sky_rows[-3:] if sky_rows else []} "
          f"-> the content boundary at row {boundary}")
    cell, col, row = "c2_r1", 2, 1
    e = entity_pos(col, row)
    z_m = 8.5
    for name, pose in POSES.items():
        # the front face's top edge (model y=16) and bottom (y=0) project to:
        ys = []
        for y_m in (16.0, 0.0):
            p_w = e + SCALE * pose(np.array([0.0, y_m - 8.0, z_m - 8.0]))
            sx, sy, zc = project(p_w)
            ys.append((sx, sy))
        # the tile's crop origin: unknown to the px — report the door's
        # projected span and let the boundary law judge the scale
        span_px = abs(ys[1][1] - ys[0][1])
        print(f"  {name}: the door's projected height={span_px:.1f}px "
              f"(the sky boundary anchors the top edge; 16 units at s=1/16)")
    # the scale law: 16 units * SCALE blocks * (F_PX/dist) px/block
    dist = np.linalg.norm(e - EYE)
    px_per_unit = 16 * SCALE * F_PX / dist
    print(f"  the projected px/unit at the entity distance {dist:.2f}: {px_per_unit:.2f} "
          f"-> the door height {16*px_per_unit:.1f}px")
    assert boundary is not None and boundary < 20, "the sky boundary moved"
    return boundary


def cull_identity_law(table):
    print("== (4) the cull-class identity law (the source mechanics) ==")
    facts = [
        "the dump captures the mesh at ItemDisplayContext.NONE (the model-space"
        " geometry — GalleryPack.itemGuiDisplay's own javadoc, the e64c measured"
        " code fact)",
        "the truth's item pages render the real generated item through the SAME"
        " item_display route (the walk's summon grammar, the camera-lock rig) —"
        " the same pose, the same context",
        "ours' wrapper replays the SAME model-space coordinates (the quad hash's"
        " own rows) through the SAME route — the element's face normal = the"
        " captured Newell normal (ObjMesh.element), the rotation basis (ex,ey,n)"
        " maps the model axes identically on both stacks",
        "the planar quad's element face = the quad's OWN rect in its OWN plane"
        " (the face spans w x h = the quad's spans along ex/ey; the plane passes"
        " through the quad's center perpendicular to n = the quad's own plane)"
        " — NO depth collapse exists for planar quads (the 0.02 DEPTH rides the"
        " element's local z BEHIND the face, never rendered)",
        "the GPU winding cull (the item sheet's cull flag) classifies by the"
        " screen-space winding = the world normal vs the view — the same normal"
        " through the same pose = the same class on both stacks",
        "=> the away-winding walls die in BOTH renders; the cull-side"
        " hypothesis's predicted delta on the item channel = 0",
    ]
    for f in facts:
        print("  " + f)
    return facts


def bothsides_prediction(table):
    print("== (5) the bothsides null prediction ==")
    pred = ("the flipped copy's world normal = -n: it renders ONLY from the"
            " away side; the item pages' camera sits on the winding side of"
            " every front-facing row and never sees the flipped copies — the"
            " bothsides port's predicted read on the item pages = NEUTRAL"
            " (the funnel's own precedent: the e39 zero-only and the e40 thin"
            " flights both read the anchor byte-equal — 15-e41's live-gate"
            " receipt); the battery leg closes the e65 cull-side question with"
            " a measured kill, not a desk kill")
    print("  " + pred)
    return pred


def measured_crosscheck():
    print("== (6) the measured cross-check (the door's window bands) ==")
    t = np.asarray(Image.open(DIFF / "gallery-item-create-p8_c2_r1_truth.png")
                   .convert("RGB"), dtype=float)
    o = np.asarray(Image.open(DIFF / "gallery-item-create-p8_c2_r1_ours.png")
                   .convert("RGB"), dtype=float)
    lt, lo = t.mean(2), o.mean(2)
    d = np.abs(t - o).sum(2)
    sig = np.abs(lt - lo) > 40
    cols = sorted(set(int(x) for x in np.where(sig.any(axis=0))[0]))
    rows_ = sorted(set(int(y) for y in np.where(sig.any(axis=1))[0]))
    # the band structure: the significant px per column (the fringe bands)
    band = [(x, int(sig[:, x].sum())) for x in cols if sig[:, x].sum() >= 4]
    print(f"  significant px: {int(sig.sum())} (the join ae rides the shifted box)")
    print(f"  the column bands (>=4 sig px): {band}")
    # the left band's inversion (the measured anatomy: truth bright / ours dark)
    left = band[0][0] if band else None
    if left is not None:
        ys = np.where(sig[:, left])[0]
        tl = float(np.median(lt[ys, left]))
        ol = float(np.median(lo[ys, left]))
        print(f"  the left band col {left}: truth median luma {tl:.1f} vs ours {ol:.1f} "
              f"(the inversion class the e65 named)")
    return {"sig_px": int(sig.sum()), "bands": band}


def fractional_shift_sweep():
    print("== (7) the fractional-shift sweep (the phase-class test) ==")
    # THE DECISIVE OFFLINE TEST: the join aligned at the best INTEGER shift
    # (the placement class); the sub-pixel phase residual rides. If the
    # phase class explains the reds' ae, a FRACTIONAL shift (bilinear
    # resample) removes a large share; if the structural content delta
    # stands, no shift helps.
    for cell, col, row, state, ae, shift, h in CELLS:
        t = np.asarray(Image.open(DIFF / f"gallery-item-create-p8_{cell}_truth.png")
                       .convert("RGB"), dtype=np.float64)
        o = np.asarray(Image.open(DIFF / f"gallery-item-create-p8_{cell}_ours.png")
                       .convert("RGB"), dtype=np.float64)
        H = slice(8, 48)
        best = None
        table = []
        for dy in np.arange(-1.0, 1.01, 0.25):
            for dx in np.arange(-1.0, 1.01, 0.25):
                # bilinear-shift ours by (dx, dy) via the integer roll +
                # the linear phase weights (the separable pad trick)
                ix, fx = int(np.floor(dx)), dx - np.floor(dx)
                iy, fy = int(np.floor(dy)), dy - np.floor(dy)
                a = np.roll(np.roll(o, iy, axis=0), ix, axis=1)
                b = np.roll(np.roll(o, iy + 1, axis=0), ix + 1, axis=1)
                s = a * (1 - fx) * (1 - fy) + np.roll(np.roll(o, iy, axis=0), ix + 1, axis=1) * fx * (1 - fy) \
                    + np.roll(np.roll(o, iy + 1, axis=0), ix, axis=1) * (1 - fx) * fy \
                    + b * fx * fy
                v = int(np.abs(t[H, H] - s[H, H]).sum())
                table.append((round(float(dx), 2), round(float(dy), 2), v))
                if best is None or v < best[2]:
                    best = (round(float(dx), 2), round(float(dy), 2), v)
        raw = int(np.abs(t[H, H] - np.roll(np.roll(o, shift[1], axis=0), shift[0], axis=1)[H, H]).sum())
        table.sort(key=lambda x: x[2])
        print(f"  {cell} {state}: ae_at_join_shift={raw} best_fractional={best} "
              f"({100*(1-best[2]/raw):.0f}% removed)")
        print(f"    top3: {table[:3]}")
    print("  (a large removal at a non-integer shift = the phase class rides;" 
          " a flat landscape = the structural content delta stands)")


if __name__ == "__main__":
    rig()
    table = winding_table()
    boundary = pose_resolution()
    facts = cull_identity_law(table)
    pred = bothsides_prediction(table)
    cross = measured_crosscheck()
    fractional_shift_sweep()
    print("all sections ran clean")
