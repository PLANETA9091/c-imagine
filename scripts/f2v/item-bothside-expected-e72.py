#!/usr/bin/env python3
"""15-e72 THE ITEM-CHANNEL BOTHSIDES PORT — the pre-registration's expected reads
(the committed instrument, the lab's scripts/f2v/item-bothside-expected-e72.py).

Replicates GalleryPack.bothSideZeroPlanes's selector EXACTLY (the Java
semantics, the e39/e40 machinery) over the four p8 item meshes (the battery's
measured class) from the #801 seed dump, and verifies the item fixture's
expected rows BEFORE CI (the e39b lesson: the fixture pins ride CI compile —
the pin errors die locally here first).

Sections:
  (1) the winding table cross-check vs the e66 receipt (door 6/14, pane
      13/26, slab 2/4, flour 14/24 away-windings — the local dump must match);
  (2) the selector's flip set per mesh (the port's pre-registered receipt:
      the flip counts, the thin axis, the boundary/interior law);
  (3) the flip-set x away-winding overlap (the null prediction's quantitative
      form: how many flipped copies face the page camera);
  (4) the item fixture replica (the Java selftest's expected rows asserted
      here first).
"""

import sys
from pathlib import Path

import numpy as np

QUADS = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("/home/z/my-project/work/e71/seed/scenes/quads")
                                 # the #801 seed dump (the e63 landing's artifact 17172426932, byte-identical across the e65/e66/e71 consumers)

# the battery's measured class (the four p8 item reds, the e65 dig's CELLS)
CELLS = [
    ("c2_r1", "create:train_door", 60893, "72d86b56af555317"),
    ("c1_r2", "create:vertical_framed_glass_pane", 80476, "2665903794cc6926"),
    ("c3_r4", "create:waxed_weathered_copper_shingle_slab", 76118, "8083fa586e4c988e"),
    ("c8_r5", "create:wheat_flour", 62405, "4ebf8460bd55e440"),
]
E66_AWAY = {"create:train_door": 6, "create:vertical_framed_glass_pane": 13,
            "create:waxed_weathered_copper_shingle_slab": 2, "create:wheat_flour": 14}
E66_WALLS = {"create:train_door": 14, "create:vertical_framed_glass_pane": 26,
             "create:waxed_weathered_copper_shingle_slab": 4, "create:wheat_flour": 24}

# the e66 rig (item-winding-dig-e66.py's own constants)
X0, Y0, Z0 = -5, -60, 9
EYE = np.array([0.5, -58.38, 0.5])
POSE = lambda v: np.array([-v[0], v[1], -v[2]])   # Ry180, the e66-resolved pose
SCALE = 1.0 / 16.0
DEPLANE_THIN_DIM = 0.15


def newell(vs):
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
        rows.append({"sprite": c[0], "cols": c, "vs": vs, "n": newell(vs)})
    return rows


def entity_pos(state):
    col, row = {"create:train_door": (2, 1),
                "create:vertical_framed_glass_pane": (1, 2),
                "create:waxed_weathered_copper_shingle_slab": (3, 4),
                "create:wheat_flour": (8, 5)}[state]
    return np.array([X0 + col + 0.5, Y0 + row + 0.5, Z0 + 0.5])


def selector(rows):
    """The EXACT replica of GalleryPack.bothSideZeroPlanes's selector."""
    bbox = None
    for r in rows:
        c = r["cols"]
        if len(c) < 23:
            continue
        for i in range(4):
            x, y, z = float(c[3 + i * 5]), float(c[4 + i * 5]), float(c[5 + i * 5])
            if bbox is None:
                bbox = [x, x, y, y, z, z]
            else:
                bbox[0] = min(bbox[0], x); bbox[1] = max(bbox[1], x)
                bbox[2] = min(bbox[2], y); bbox[3] = max(bbox[3], y)
                bbox[4] = min(bbox[4], z); bbox[5] = max(bbox[5], z)
    out_idx = []       # (row_idx, flipped?)
    for idx, r in enumerate(rows):
        c = r["cols"]
        if len(c) < 23:
            out_idx.append((idx, False))
            continue
        try:
            vs = [[float(c[3 + i * 5 + j]) for j in range(3)] for i in range(4)]
            numeric = True
        except ValueError:
            numeric = False
        span = [0.0, 0.0, 0.0]
        if numeric:
            for k in range(3):
                lo = hi = vs[0][k]
                for i in range(1, 4):
                    lo = min(lo, vs[i][k]); hi = max(hi, vs[i][k])
                span[k] = hi - lo
        k = 0 if span[0] <= span[1] else 1
        lo = hi = vs[0][k]
        for i in range(1, 4):
            lo = min(lo, vs[i][k]); hi = max(hi, vs[i][k])
        boundary = bbox is None or lo <= bbox[k * 2] + 1e-9 or hi >= bbox[k * 2 + 1] - 1e-9
        if (not numeric
                or min(span[0], min(span[1], span[2])) >= DEPLANE_THIN_DIM
                or boundary
                or (span[2] <= span[0] and span[2] <= span[1])):
            out_idx.append((idx, False))
        else:
            out_idx.append((idx, True))
    return out_idx, bbox


def away_winding(state, rows):
    """The e66 winding-side law: the away-winding walls at the page camera."""
    e = entity_pos(state)
    away = []
    for i, r in enumerate(rows):
        n = r["n"]
        n_w = POSE(n / max(np.linalg.norm(n), 1e-12))
        c_m = r["vs"].mean(axis=0)
        c_w = e + SCALE * POSE(c_m - np.array([8.0, 8.0, 8.0]))
        v = c_w - EYE
        v = v / np.linalg.norm(v)
        dot = float(n_w @ v)
        span = r["vs"].max(axis=0) - r["vs"].min(axis=0)
        is_wall = not (abs(r["n"][2]) > 1e-6)
        if is_wall and dot > 0 and abs(dot) > 0.02:
            away.append(i)
    return away


def flip_algebra(cols):
    """The EXACT replica of the flip: the vertex groups swap whole."""
    c = list(cols)
    for i in range(4):
        src = 3 + (3 - i) * 5
        dst = 3 + i * 5
        for col in range(5):
            c[dst + col] = cols[src + col]
    return c


def section_1_2_3():
    print("== (1)+(2)+(3) the winding cross-check + the selector's flip set ==")
    ok = True
    for cell, state, ae, h in CELLS:
        rows = read_mesh(h)
        out_idx, bbox = selector(rows)
        flips = [i for i, f in out_idx if f]
        away = away_winding(state, rows)
        walls = [i for i, r in enumerate(rows) if abs(r["n"][2]) <= 1e-6]
        front = [i for i, r in enumerate(rows) if r["n"][2] > 1e-6]
        back = [i for i, r in enumerate(rows) if r["n"][2] < -1e-6]
        e66_ok = len(away) == E66_AWAY[state] and len(walls) == E66_WALLS[state]
        ok = ok and e66_ok
        print(f"  {cell} {state}: rows={len(rows)} front={len(front)} back={len(back)} "
              f"walls={len(walls)} away={len(away)} (the e66 receipt "
              f"{E66_AWAY[state]}/{E66_WALLS[state]}) -> {'MATCH' if e66_ok else 'MISMATCH'}")
        print(f"    bbox={[round(v, 4) for v in bbox] if bbox else None}")
        print(f"    the selector's flip set: {len(flips)} row(s) -> {flips}")
        for i in flips:
            r = rows[i]
            span = r["vs"].max(axis=0) - r["vs"].min(axis=0)
            k = 0 if span[0] <= span[1] else 1
            print(f"      r{i:02d} {r['sprite']} thin={'xy'[k]} span="
                  f"[{span[0]:.4g},{span[1]:.4g},{span[2]:.4g}]")
        overlap = sorted(set(flips) & set(away))
        # the null prediction's quantitative form: the flips whose OWN winding
        # is away die at the page camera; their flipped copies face the camera
        # (the potentially-visible class) — the flip's winding side per row
        facing = [i for i in flips if i in away]
        hidden = [i for i in flips if i not in away]
        print(f"    the flip x away overlap: {len(facing)} away-winding flips "
              f"(the copies face the page camera) {overlap}")
        print(f"    the winding-side flips (the copies never visible): {len(hidden)}")
    print(f"  THE E66 CROSS-CHECK: {'ALL MATCH' if ok else 'MISMATCH — the dump differs'}")
    return ok


def fixture_rows():
    """The item fixture's rows (the Java selftest's mesh), the door's classes."""
    def row(sprite, vs):
        sb = [sprite, "1", "-1"]
        for v in vs:
            sb += [f"{v[0]:g}", f"{v[1]:g}", f"{v[2]:g}", f"{v[3]:g}", f"{v[4]:g}"]
        sb += ["1.0"] * 12 + ["1.000000"] * 4 + ["cutout", "0", "15"]
        return sb

    # the front face (z-const 8.5, the proven-live class)
    front = row("create:item/train_door",
                [[0, 0, 8.5, 0.0156, 0.0156], [16, 0, 8.5, 15.9844, 0.0156],
                 [16, 16, 8.5, 15.9844, 15.9844], [0, 16, 8.5, 0.0156, 15.9844]])
    # the back face (z-const 7.5)
    back = row("create:item/train_door",
               [[16, 0, 7.5, 15.9844, 0.0156], [0, 0, 7.5, 0.0156, 0.0156],
                [0, 16, 7.5, 0.0156, 15.9844], [16, 16, 7.5, 15.9844, 15.9844]])
    # the window cutout's left wall (x-const 5, interior, the flip class)
    xwall = row("create:item/train_door",
                [[5, 4.99, 8.5, 6, 10], [5, 4.99, 7.5, 6, 11],
                 [5, 10, 7.5, 11, 11], [5, 10, 8.5, 11, 10]])
    # the window cutout's top wall (y-const 10, interior, the flip class)
    ywall = row("create:item/train_door",
                [[5, 10, 8.5, 6, 10], [10, 10, 8.5, 11, 10],
                 [10, 10, 7.5, 11, 11], [5, 10, 7.5, 6, 11]])
    # the outline strip (x-const 0, the bbox boundary, the proven-live class)
    boundary = row("create:item/train_door",
                   [[0, 0, 8.5, 0, 0], [0, 0, 7.5, 0, 1],
                    [0, 16, 7.5, 1, 15], [0, 16, 8.5, 0, 16]])
    return [front, back, xwall, ywall, boundary]


def section_4():
    print("== (4) the item fixture replica (the Java pin's expected rows) ==")
    rows = fixture_rows()
    comment = "# cimscene native mesh v1"
    mesh = [comment] + rows
    out_idx, _ = selector([{"cols": r, "vs": np.array([[float(r[3 + k * 5 + j])
                                                        for j in range(3)] for k in range(4)]),
                            "sprite": r[0], "n": newell(np.array(
                                [[float(r[3 + k * 5 + j]) for j in range(3)] for k in range(4)]))}
                           for r in rows])
    # expected: front(0) verbatim, back(1) verbatim, xwall(2) flip, ywall(3)
    # flip, boundary(4) verbatim -> out = comment + front + back + xwall own
    # + xwall flip + ywall own + ywall flip + boundary = 8 rows
    expected = [comment, rows[0], rows[1], rows[2], flip_algebra(rows[2]),
                rows[3], flip_algebra(rows[3]), rows[4]]
    got = [comment if i == "comment" else rows[i] for i, f in out_idx
           for i in ([i] if not f else [i])]
    # rebuild exactly like the Java: each row in order, flipped rows followed
    # by their flipped copy
    rebuilt = [comment]
    for i, f in out_idx:
        rebuilt.append(rows[i])
        if f:
            rebuilt.append(flip_algebra(rows[i]))
    checks = [
        ("the row algebra 1+1+2+2+1+1 = 8 rows", len(rebuilt) == 8),
        ("the comment rides verbatim", rebuilt[0] == comment),
        ("the front face rides byte-identical", rebuilt[1] == rows[0]),
        ("the back face rides byte-identical", rebuilt[2] == rows[1]),
        ("the x-wall's own row rides in place", rebuilt[3] == rows[2]),
        ("the y-wall's own row rides in place", rebuilt[5] == rows[3]),
        ("the boundary wall rides verbatim (present)",
         any(r == rows[4] for r in rebuilt)),
        ("the flipped copies land after their own rows",
         rebuilt[4] == expected[4] and rebuilt[6] == expected[6]),
        ("the receipt's flip count = 2",
         sum(1 for _, f in out_idx if f) == 2),
    ]
    ok = True
    for name, passed in checks:
        ok = ok and passed
        print(f"  [{'OK' if passed else 'FAIL'}] {name}")
    # the flip algebra's properties on the x-wall (the vertex groups swap
    # whole, every column rides its vertex, the scalars byte-kept)
    fc = flip_algebra(rows[2])
    xc = rows[2]
    tail = fc[0] == xc[0] and fc[1] == xc[1] and fc[2] == xc[2] and \
        fc[-3] == xc[-3] and fc[-2] == xc[-2] and fc[-1] == xc[-1]
    swapped = all(fc[3 + i * 5 + col] == xc[3 + (3 - i) * 5 + col]
                  for i in range(4) for col in range(5))
    print(f"  [{'OK' if tail and swapped else 'FAIL'}] the flip swaps the vertex "
          f"groups whole and keeps the scalar columns")
    ok = ok and tail and swapped
    # the position set byte-equal (the same plane), the Newell normal flips
    vs_f = np.array([[float(fc[3 + k * 5 + j]) for j in range(3)] for k in range(4)])
    vs_x = np.array([[float(xc[3 + k * 5 + j]) for j in range(3)] for k in range(4)])
    n_f, n_x = newell(vs_f), newell(vs_x)
    same_plane = np.allclose(np.sort(vs_f.round(9), axis=0),
                             np.sort(vs_x.round(9), axis=0))
    norm_f, norm_x = np.linalg.norm(n_f), np.linalg.norm(n_x)
    flipped_n = norm_f > 0 and norm_x > 0 and np.allclose(
        n_f / norm_f, -n_x / norm_x, atol=1e-9)
    print(f"  [{'OK' if same_plane else 'FAIL'}] the flipped copy's position set "
          f"byte-equal (the same plane)")
    print(f"  [{'OK' if flipped_n else 'FAIL'}] the flipped copy's Newell normal "
          f"flips sign ({np.round(n_f / max(norm_f, 1e-12), 3)} vs "
          f"{np.round(n_x / max(norm_x, 1e-12), 3)})")
    ok = ok and same_plane and flipped_n
    return ok


if __name__ == "__main__":
    s123 = section_1_2_3()
    s4 = section_4()
    print(f"\nTHE EXPECTED-RECEIPT BATTERY: sections 1-3 {'OK' if s123 else 'FAIL'}, "
          f"section 4 {'OK' if s4 else 'FAIL'}")
    sys.exit(0 if (s123 and s4) else 1)
