#!/usr/bin/env python3
"""15-e48 THE LEG-7 ROUTE SIMULATOR (the route-vs-population gap instrument).

The e47 judge measured the e46 regional bake changing ZERO census pixels
(the factor's own population: truth<80, ours>55, divergent) and worsening
129 matched pixels. The e46 instrument predicted fixed=525/broken=9 — its
mask model said the bake WOULD reach the census texels. THE GAP: the
instrument models the mask per cavity row; the ROUTE adds gates the
instrument never modeled (strictlyInside, the vertex-color mean filter,
the (15,15) light skip, planarUvFit's residual law, the per-texel world
x/y box test). This simulator applies the ROUTE's gates byte-faithfully
(the Java algorithm mirrored line-for-line) and cross-maps:

 1. per mesh row: which gate passes/fails, the route's masked texel count;
 2. the render back-map (the e46 camera law): per crop pixel the
    depth-sorted frontmost (row, texel) that renders it;
 3. the census pixels' rendering (row, texel) vs the route's mask — the
    route's census coverage (measured: 0);
 4. the 74 changed pixels' rendering (row, texel) — who actually baked.

Writes /tmp/gv45/regional-route-e48.json and prints the verdict.
"""
import json
import os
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
SPRITES = "/tmp/dl/create-x/assets/create/textures"
STEM = "gallery-create-p15_c0_r0"
COL, ROW = 0, 0
CAVITY_K = (0.347, 0.427, 0.687)


def cell_block(col, row):
    return (GALLERY_X0 + col, GALLERY_Y0 + row)


def crop_box(bx, by):
    sx = W / 2.0 - F * (bx + 0.5 - CAM_X) / (WALL_Z - CAM_Z)
    sy = H / 2.0 - F * (by + 0.5 - EYE_Y) / (WALL_Z - CAM_Z)
    half = (F / (WALL_Z - CAM_Z)) * 0.92 / 2.0
    return (int(sx - half), int(sy - half), int(sx + half), int(sy + half))


def project(lx, ly, lz, bx, by):
    wx = bx + lx / 16.0
    wy = by + ly / 16.0
    wz = WALL_Z + lz / 16.0
    d = wz - CAM_Z
    px = W / 2.0 - F * (wx - CAM_X) / d
    py = H / 2.0 - F * (wy - EYE_Y) / d
    return px, py


def rasterize(pts, box):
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


def parse_rows(mesh_path):
    rows = []
    for line in open(mesh_path):
        if not line.strip() or line.startswith("#"):
            continue
        c = line.rstrip("\n").split("\t")
        if len(c) < 23:
            continue
        r = {"sprite": c[0], "ncols": len(c), "raw": c}
        vs, uvs = [], []
        ok = True
        for i in range(4):
            try:
                vs.append((float(c[3 + i * 5]), float(c[4 + i * 5]), float(c[5 + i * 5])))
                uvs.append((float(c[6 + i * 5]), float(c[7 + i * 5])))
            except ValueError:
                ok = False
        r["vs"], r["uvs"], r["ok"] = vs, uvs, ok
        rows.append(r)
    return rows


def bbox_of(rows):
    bbox = None
    for r in rows:
        if not r.get("ok"):
            continue
        for v in r["vs"]:
            if bbox is None:
                bbox = [v[0], v[0], v[1], v[1], v[2], v[2]]
            bbox[0] = min(bbox[0], v[0]); bbox[1] = max(bbox[1], v[0])
            bbox[2] = min(bbox[2], v[1]); bbox[3] = max(bbox[3], v[1])
            bbox[4] = min(bbox[4], v[2]); bbox[5] = max(bbox[5], v[2])
    return bbox


def strictly_inside(vs, bbox):
    for v in vs:
        for k in range(3):
            if not (bbox[k * 2] + 1e-7 < v[k] < bbox[k * 2 + 1] - 1e-7):
                return False
    return True


def planar_uv_fit(vs, uvs, fix_axis):
    """The Java planarUvFit: the pair-based 2x2 solve + the <0.05 residual."""
    a_axis = 1 if fix_axis == 0 else 0
    b_axis = 1 if fix_axis == 2 else 2
    pairs = [(0, 1), (0, 2), (0, 3)]

    def residual(A):
        worst = 0.0
        for (x, y, z), (u, v) in zip(vs, uvs):
            w = [x, y, z]
            a = w[a_axis]
            b = w[b_axis]
            du = A[0][a_axis] * a + A[0][b_axis] * b + A[0][2] - u
            dv = A[1][a_axis] * a + A[1][b_axis] * b + A[1][2] - v
            worst = max(worst, abs(du), abs(dv))
        return worst

    for (i, j) in pairs:
        p, q = vs[i], vs[j]
        pu, qu = uvs[i], uvs[j]
        da = q[a_axis] - p[a_axis]
        db = q[b_axis] - p[b_axis]
        if abs(da * db) < 1e-12 and abs(da) + abs(db) < 1e-9:
            continue
        du = qu[0] - pu[0]
        dv = qu[1] - pu[1]
        if abs(da) > 1e-9 and abs(db) < 1e-9:
            m00, m10 = du / da, dv / da
            A = [[0.0] * 3, [0.0] * 3]
            A[0][a_axis] = m00
            A[1][a_axis] = m10
            A[0][2] = pu[0] - m00 * p[a_axis]
            A[1][2] = pu[1] - m10 * p[a_axis]
            if residual(A) < 0.05:
                return A
        elif abs(db) > 1e-9 and abs(da) < 1e-9:
            m01, m11 = du / db, dv / db
            A = [[0.0] * 3, [0.0] * 3]
            A[0][b_axis] = m01
            A[1][b_axis] = m11
            A[0][2] = pu[0] - m01 * p[b_axis]
            A[1][2] = pu[1] - m11 * p[b_axis]
            if residual(A) < 0.05:
                return A
        else:
            # the 2x2 from the pair's own two axes: du = m00*da + m01*db and
            # dv = m10*da + m11*db — one pair gives two equations, four
            # unknowns; the Java code falls to the lstsq-equivalent branch
            # (the pair + the verify). Solve the 2x2 least squares from all
            # four vertices, verify < 0.05.
            M, rhs = [], []
            for (x, y, z), (u, v) in zip(vs, uvs):
                w = [x, y, z]
                a, b = w[a_axis], w[b_axis]
                M.append([a, b, 1.0])
                rhs.append([u, v])
            M = np.array(M)
            rhs = np.array(rhs)
            try:
                sol, *_ = np.linalg.lstsq(M, rhs, rcond=None)
            except np.linalg.LinAlgError:
                continue
            # sol (3,2): M's columns (a,b,1) -> rhs's columns (u,v)
            A = [[sol[0, 0], sol[1, 0], sol[2, 0]],
                 [sol[0, 1], sol[1, 1], sol[2, 1]]]
            if residual(A) < 0.05:
                return A
    return None



def world_to_uv_affine(r):
    """(u,v) = A@[x,y,z] + b for a PLANAR quad (lstsq, residual < 0.05)."""
    if not r.get("ok"):
        return None
    M, rhs = [], []
    for (x, y, z), (u, v) in zip(r["vs"], r["uvs"]):
        M.append([x, y, z])
        rhs.append([u, v])
    M = np.array(M)
    rhs = np.array(rhs)
    try:
        sol, *_ = np.linalg.lstsq(M, rhs, rcond=None)
    except np.linalg.LinAlgError:
        return None
    resid = np.abs(M @ sol - rhs).max()
    if resid > 0.05:
        return None
    # sol (3,2): M's columns -> (u,v)
    return [[sol[0, 0], sol[1, 0], sol[2, 0]],
            [sol[0, 1], sol[1, 1], sol[2, 1]]]

def sprite_size(sprite):
    ref = sprite.split(":", 1)[1] if ":" in sprite else sprite
    p = os.path.join(SPRITES, ref + ".png")
    if not os.path.exists(p):
        return None
    im = Image.open(p).convert("RGBA")
    return np.array(im), im.size


def route_gates(r, bbox):
    """The route's gate chain, byte-faithful. Returns (verdict, detail)."""
    if not r.get("ok"):
        return ("skip", "vertices-unparseable")
    c = r["raw"]
    if len(c) < 35:
        return ("skip", "cols<35")
    vs = r["vs"]
    if not strictly_inside(vs, bbox):
        return ("skip", "not-strict-interior")
    rgb = []
    for i in range(12):
        try:
            rgb.append(float(c[23 + i]))
        except ValueError:
            return ("skip", "colors-unparseable")
    mean = sum(rgb) / 12.0
    if mean >= 0.995:
        return ("skip", "mean>=0.995")
    if len(c) in (41, 42) and c[-2].strip() == "15" and c[-1].strip() == "15":
        return ("skip", "light15,15")
    spans = []
    for k in range(3):
        lo = min(v[k] for v in vs)
        hi = max(v[k] for v in vs)
        spans.append(hi - lo)
    fix_axis = 0
    if spans[1] < spans[fix_axis]:
        fix_axis = 1
    if spans[2] < spans[fix_axis]:
        fix_axis = 2
    A = planar_uv_fit(vs, r["uvs"], fix_axis)
    if A is None:
        return ("skip", "planarUvFit:null")
    return ("ok", {"fix_axis": fix_axis, "A": A, "mean": round(mean, 3)})


def route_mask(r, gate, rects, img, size):
    """The route's per-texel world x/y box test (the mask law verbatim)."""
    w, h = size
    mask = np.zeros((h, w), dtype=bool)
    vs = r["vs"]
    fix_axis = gate["fix_axis"]
    a_axis = 1 if fix_axis == 0 else 0
    b_axis = 1 if fix_axis == 2 else 2
    A = np.array(gate["A"])
    for ty in range(h):
        for tx in range(w):
            u = (tx + 0.5) * 16.0 / w
            v = (ty + 0.5) * 16.0 / h
            du = u - A[0][2]
            dv = v - A[1][2]
            det = A[0][a_axis] * A[1][b_axis] - A[0][b_axis] * A[1][a_axis]
            if abs(det) < 1e-12:
                return None, 0
            ca = (A[1][b_axis] * du - A[0][b_axis] * dv) / det
            cb = (A[0][a_axis] * dv - A[1][a_axis] * du) / det
            world = [0.0, 0.0, 0.0]
            world[fix_axis] = vs[0][fix_axis]
            world[a_axis] = ca
            world[b_axis] = cb
            wx, wy = world[0], world[1]
            for rc in rects:
                if rc[0] - 1e-9 <= wx <= rc[1] + 1e-9 and rc[2] - 1e-9 <= wy <= rc[3] + 1e-9:
                    mask[ty][tx] = True
                    break
    return mask, int(mask.sum())


def pixel_to_uv(r, gate, px_world):
    """The world position on the row's plane -> (u,v) via the forward fit."""
    A = np.array(gate["A"])
    fix_axis = gate["fix_axis"]
    a_axis = 1 if fix_axis == 0 else 0
    b_axis = 1 if fix_axis == 2 else 2
    w = [px_world[0], px_world[1], px_world[2]]
    a, b = w[a_axis], w[b_axis]
    u = A[0][a_axis] * a + A[0][b_axis] * b + A[0][2]
    v = A[1][a_axis] * a + A[1][b_axis] * b + A[1][2]
    return u, v


def main():
    # the ctx binds (page, cell) -> mesh hash (the anchor's cell = c0/r0)
    ctx = open(CTX).read().splitlines()
    mesh_hash = ctx[ROW + COL].split("\t")[3].replace("q", "")
    mesh_path = os.path.join(QUADS, mesh_hash + ".tsv")
    rows = parse_rows(mesh_path)
    bbox = bbox_of(rows)
    bx, by = cell_block(COL, ROW)
    box = crop_box(bx, by)

    truth = np.asarray(Image.open(os.path.join(
        BASE, STEM + "_truth.png")).convert("RGB"), dtype=np.int16)
    ours = np.asarray(Image.open(os.path.join(
        BASE, STEM + "_ours.png")).convert("RGB"), dtype=np.int16)
    judge_ours = np.asarray(Image.open(os.path.join(
        "/tmp/gv47/r15j/diff-create-p15", STEM + "_ours.png")).convert("RGB"), dtype=np.int16)

    # the e46 mouth rect (re-derive: the plate's alpha texels through the
    # plate's own uv inverse — the instrument's law; reuse the committed
    # instrument's read verbatim instead, it is byte-stable)
    rects = [(2.489254045388514, 13.5107459546115, -2.5176556204779854, 9.505885206825997)]

    # 1. the route's gate chain per row
    gates = {}
    baked = {}
    for i, r in enumerate(rows):
        verdict, detail = route_gates(r, bbox)
        gates[i] = (verdict, detail)
        if verdict == "ok":
            sp = sprite_size(r["sprite"])
            if sp is None:
                gates[i] = ("skip", "sprite-missing")
                continue
            arr, size = sp
            mask, n = route_mask(r, detail, rects, arr, size)
            if mask is None:
                gates[i] = ("skip", "mask-det=0")
                n = 0
            baked[i] = {"mask": mask, "size": size, "ntex": n, "sprite": r["sprite"]}

    # 2. THE ALPHA-AWARE DEPTH-SORTED COVER per crop pixel: the camera ray
    # through the pixel hits each row's plane; the row renders the pixel
    # only where the hit TEXEL is opaque (alpha >= 8 — the cutout law);
    # the nearest rendering row wins. The e46 instrument's phantom: its
    # raster never read alpha, so the plate's hole "covered" the see-through
    # population and the prediction named pixels the render never shows.
    ch, cw = truth.shape[:2]
    x0, y0, x1, y1 = box
    cam = np.array([CAM_X, EYE_Y, CAM_Z])
    covers = np.full((ch, cw), -1, dtype=int)
    depth = np.full((ch, cw), -1e18, dtype=float)
    ptex = np.full((ch, cw, 3), -1, dtype=int)
    for i, r in enumerate(rows):
        if not r.get("ok"):
            continue
        pts = [project(v[0], v[1], v[2], bx, by) for v in r["vs"]]
        sel = rasterize(pts, box)
        if not len(sel):
            continue
        zs = [v[2] for v in r["vs"]]
        zmean = sum(zs) / len(zs)
        sp = sprite_size(r["sprite"])
        arr, size = (None, None) if sp is None else sp
        spans = []
        for k in range(3):
            lo = min(v[k] for v in r["vs"])
            hi = max(v[k] for v in r["vs"])
            spans.append(hi - lo)
        fix_axis = 0
        if spans[1] < spans[fix_axis]:
            fix_axis = 1
        if spans[2] < spans[fix_axis]:
            fix_axis = 2
        # the fit for the texel lookup: the route's A where it exists, the
        # lstsq affine otherwise (the render maps uv affinely regardless of
        # the route's own gates)
        gate_a = gates.get(i, ("", ""))[1] if gates.get(i) else ""
        A = gate_a["A"] if (gate_a and not isinstance(gate_a, str) and "A" in gate_a) \
            else world_to_uv_affine(r)
        if A is None:
            A = None
        # the mesh -> world law (the e46 camera's own placement):
        # wx = bx + lx/16, wy = by + ly/16, wz = WALL_Z + lz/16
        _poff = (bx, by, WALL_Z)[fix_axis]
        plane_world = _poff + r["vs"][0][fix_axis] / 16.0
        for (py, px) in sel:
            if not (0 <= px < cw and 0 <= py < ch):
                continue
            # the ray: the camera through the pixel to the wall plane
            d_wall = WALL_Z - CAM_Z
            wx_wall = CAM_X - (px + x0 - W / 2.0) * d_wall / F
            wy_wall = EYE_Y - (py + y0 - H / 2.0) * d_wall / F
            wp = np.array([wx_wall, wy_wall, WALL_Z])
            dvec = wp - cam
            denom = dvec[fix_axis]
            if abs(denom) < 1e-12:
                continue
            t = (plane_world - cam[fix_axis]) / denom
            if not (0.0 < t <= 3.0):
                continue  # the funnel rides up to ~1.2 blocks behind the wall plane
            hit = cam + t * dvec
            lx = (hit[0] - bx) * 16.0
            ly = (hit[1] - by) * 16.0
            lz = (hit[2] - WALL_Z) * 16.0
            texel = None
            if A is not None:
                a_axis = 1 if fix_axis == 0 else 0
                b_axis = 1 if fix_axis == 2 else 2
                w3 = [lx, ly, lz]
                a, b = w3[a_axis], w3[b_axis]
                Am = np.array(A)
                u = Am[0][a_axis] * a + Am[0][b_axis] * b + Am[0][2]
                v = Am[1][a_axis] * a + Am[1][b_axis] * b + Am[1][2]
                if arr is not None:
                    w_, h_ = size
                    tx = int(u * w_ / 16.0)
                    ty = int(v * h_ / 16.0)
                    if 0 <= tx < w_ and 0 <= ty < h_:
                        texel = (tx, ty)
                        if (arr[ty, tx, 3] if arr.ndim == 3 else 255) < 8:
                            texel = None  # the cutout discard: the pixel shows through
            if texel is None and arr is not None:
                continue  # the row's transparent texel never renders the pixel
            if covers[py, px] == -1 or zmean < depth[py, px]:
                covers[py, px] = i
                depth[py, px] = zmean
                ptex[py, px] = (texel[0], texel[1], 0) if texel else (-1, -1, 0)

    # 3. the populations and their rendering texels
    l0 = ours.mean(axis=2)
    lt = truth.mean(axis=2)
    divergent = np.abs(ours.astype(int) - truth.astype(int)).max(axis=2) > 0
    census = (lt < 80) & (l0 > 55) & divergent
    changed = np.abs(judge_ours.astype(int) - ours.astype(int)).max(axis=2) > 0

    census_hit = 0
    census_inside_mask = 0
    census_row_counts = {}
    census_cover_rows = {}
    for (py, px) in np.argwhere(census):
        i = covers[py, px]
        if i < 0:
            continue
        census_cover_rows[i] = census_cover_rows.get(i, 0) + 1
        if i not in baked or ptex[py, px, 0] < 0:
            continue
        census_hit += 1
        tx, ty = ptex[py, px, 0], ptex[py, px, 1]
        if baked[i]["mask"][ty, tx]:
            census_inside_mask += 1
            census_row_counts[i] = census_row_counts.get(i, 0) + 1
    changed_hit = 0
    changed_rows = {}
    changed_texels = set()
    for (py, px) in np.argwhere(changed):
        i = covers[py, px]
        if i < 0 or ptex[py, px, 0] < 0:
            continue
        changed_hit += 1
        changed_rows[i] = changed_rows.get(i, 0) + 1
        changed_texels.add((i, int(ptex[py, px, 0]), int(ptex[py, px, 1])))

    print("== the route's gate chain on the anchor mesh (%s) ==" % mesh_hash)
    for i, r in enumerate(rows):
        v, d = gates[i]
        if v == "ok":
            print(f"  row {i:2d} BAKE {r['sprite'].split('/')[-1]:22s} ntex={baked[i]['ntex']:4d} fixax={d['fix_axis']} mean={d['mean']}")
        else:
            print(f"  row {i:2d} skip {r['sprite'].split('/')[-1] if r.get('ok') else '?':22s} why={d}")
    print()
    print(f"census px: {int(census.sum())}, back-mapped: {census_hit}, inside the route's mask: {census_inside_mask}")
    print(f"  census px per baked row: {census_row_counts}")
    print(f"changed px: {int(changed.sum())}, back-mapped: {changed_hit}, per row: {changed_rows}")
    out = {
        "mesh": mesh_hash,
        "gates": {str(i): {"verdict": v[0], "why": v[1] if isinstance(v[1], str) else {"fix_axis": v[1]["fix_axis"], "mean": v[1]["mean"]},
                           "ntex": baked[i]["ntex"] if i in baked else 0}
                  for i, v in gates.items()},
        "census": {"total": int(census.sum()), "mapped": census_hit, "inside_mask": census_inside_mask,
                   "per_row": {str(k): v for k, v in census_row_counts.items()}},
        "changed": {"total": int(changed.sum()), "mapped": changed_hit,
                    "per_row": {str(k): v for k, v in changed_rows.items()}},
    }
    os.makedirs("/tmp/gv45", exist_ok=True)
    json.dump(out, open("/tmp/gv45/regional-route-e48.json", "w"), indent=1)
    print("saved /tmp/gv45/regional-route-e48.json")


if __name__ == "__main__":
    main()
