#!/usr/bin/env python3
"""15-e46 the REGIONAL attribution (the dig's leg 6 — the pre-registered
alpha-clipped sprite-region instrument).

The contested-row law (15-e45d): a row serving the slot's dark see-through
region AND the matched exterior face cannot ride a per-row multiplier. The
regional form: the factor bakes into the SPRITE REGION the slot's mouth
exposes — the mouth's own transparent texels = the cavity's visible window.

This instrument:
 1. row-census the funnel cells' captured meshes (front rows / strict
    interior rows, sprites, uv windows, light tails);
 2. read the funnel sprites' alpha maps (the create jar extract) — the
    mouth's transparent texels name the see-through window exactly;
 3. map the mouth texels through the front rows' uv -> world rects, then
    through each strict-interior row's uv -> that row's MOUTH-WINDOW
    texel mask (the orthographic-z extrusion; the camera sits 8.5 blocks
    off and the funnel 1 block deep — the parallax rides ~5.6% max, and
    the deep-population read below measures it);
 4. validate the mask against the render: rasterize each row's quad in the
    crop (the projection-attribution camera law), measure
      - recall: the deep pixels inside the window vs total deep,
      - the regional factor: per-channel median truth/ours on window&deep,
      - the exterior control: the ratio on the window-exterior deep pixels
        and on the matched (non-divergent) window pixels (must ride ~1.0
        — the contested-row law's own read).

Consumes the same baselines the e45 instruments ride:
  /tmp/gv45/meshes/seed-pack/scenes/gallery-create-p15.ctx.tsv
  /tmp/gv45/meshes/seed-pack/quads/<hash>.tsv
  /tmp/gv45/report15/diff-create-p15/<stem>_truth.png / _ours.png
  /tmp/dl/create-x/assets/create/textures/block/funnel/*.png
Writes /tmp/gv45/regional-attribution-e46.json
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
SPRITES = "/tmp/dl/create-x/assets/create/textures"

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


def luma(x):
    return 0.299 * x[:, :, 0] + 0.587 * x[:, :, 1] + 0.114 * x[:, :, 2]


def parse_rows(mesh_path):
    rows = []
    for line in open(mesh_path):
        if not line.strip() or line.startswith("#"):
            continue
        c = line.rstrip("\n").split("\t")
        if len(c) < 23:
            continue
        r = {"sprite": c[0], "shade": c[1], "tint": c[2], "ncols": len(c)}
        vs, uvs = [], []
        ok = True
        for i in range(4):
            try:
                vs.append((float(c[3 + i * 5]), float(c[4 + i * 5]), float(c[5 + i * 5])))
                uvs.append((float(c[6 + i * 5]), float(c[7 + i * 5])))
            except ValueError:
                ok = False
        r["vs"], r["uvs"], r["ok"] = vs, uvs, ok
        if ok:
            zs = [v[2] for v in vs]
            r["zmin"], r["zmax"] = min(zs), max(zs)
            r["zconst"] = (r["zmax"] - r["zmin"]) < 1e-6
            r["xspan"] = max(v[0] for v in vs) - min(v[0] for v in vs)
            r["yspan"] = max(v[1] for v in vs) - min(v[1] for v in vs)
            us = [u for u, _ in uvs]
            vv = [v for _, v in uvs]
            r["uwin"] = (min(us), min(vv), max(us), max(vv))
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


def strict_interior(r, bbox):
    if not r.get("ok"):
        return False
    for v in r["vs"]:
        for k in range(3):
            if not (bbox[k * 2] + 1e-7 < v[k] < bbox[k * 2 + 1] - 1e-7):
                return False
    return True


def load_alpha(sprite):
    ref = sprite.split(":", 1)[1] if ":" in sprite else sprite
    p = os.path.join(SPRITES, ref + ".png")
    if not os.path.exists(p):
        return None
    im = Image.open(p).convert("RGBA")
    a = np.array(im)[:, :, 3]
    return a < 8, im.size


def world_to_uv_affine(r):
    """(u,v) = A@[x,y,z] + b for a PLANAR quad (the captured uv is affine in
    the world position on the plane — z-const, x-const, y-const and the
    slanted tube walls all ride). Returns (Ainv2, off) mapping [x,y,z]-on-
    plane -> uv via the plane's own 2D frame, or None."""
    if not r.get("ok"):
        return None
    M = []
    rhs = []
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
    # sol (3,2): u = s0*x+s1*y+s2*z ; v = s3*x+s4*y+s5*z (column layout:
    # sol[i] = [du_i, dv_i]). uv = [du/dx dv/dx; du/dy dv/dy ...] — build the
    # 2x3 then solve uv from xyz through the plane's dominant axes.
    A = np.array([[sol[0, 0], sol[1, 0], sol[2, 0]],
                  [sol[0, 1], sol[1, 1], sol[2, 1]]])
    return A  # uv = A @ [x,y,z]


def texel_to_uv(tx, ty, size):
    """PNG texel (tx,ty) -> uv in the 0..16 sprite space (the capture's uv
    unit; a 32x32 png rides 2 texels per uv unit)."""
    w, h = size
    return tx * 16.0 / w, ty * 16.0 / h


def mouth_world_rects(front_rows, alpha_of):
    """The front rows' transparent texels INSIDE the row's own uv window ->
    world rects on the front plane (the mouth's own window). Texels outside
    the window belong to other quads of the same sprite — the affine
    extrapolation would name windows this quad never renders (the e46
    clip law). Each rect clamps to the row's own vertex extent."""
    out = []
    for r in front_rows:
        al = alpha_of(r["sprite"])
        if al is None:
            continue
        trans, size = al
        if not trans.any():
            continue
        A = world_to_uv_affine(r)
        if A is None:
            continue
        ys, xs = np.nonzero(trans)
        uc, vc = texel_to_uv(xs + 0.5, ys + 0.5, size)
        u0, v0, u1, v1 = r["uwin"]
        inw = (uc >= u0 - 1e-9) & (uc <= u1 + 1e-9) & (vc >= v0 - 1e-9) & (vc <= v1 + 1e-9)
        if not inw.any():
            continue
        uc, vc = uc[inw], vc[inw]
        # invert: uv -> plane coords. The plane frame: the quad's own axes.
        # Solve [u,v] = A@[x,y,z] with the plane's fixed coordinate: project
        # the quad's vertices to find which world axis is (near-)constant and
        # invert on the other two.
        vs = np.array(r["vs"])
        spans = vs.max(axis=0) - vs.min(axis=0)
        fixax = int(np.argmin(spans))
        free = [a for a in range(3) if a != fixax]
        fixed = float(vs[:, fixax].mean())
        A2 = A[:, free]          # uv = A2@[a,b] + A[:,fixax]*fixed
        off2 = A[:, fixax] * fixed
        A2inv = np.linalg.inv(A2)
        ab = A2inv @ (np.stack([uc, vc]) - off2[:, None])
        wx_full = np.zeros((3, ab.shape[1]))
        wx_full[free[0]] = ab[0]
        wx_full[free[1]] = ab[1]
        wx_full[fixax] = fixed
        # clamp to the row's own vertex extent on the free axes
        lo = vs.min(axis=0); hi = vs.max(axis=0)
        gx, gy = wx_full[free[0]], wx_full[free[1]]
        gx = np.clip(gx, lo[free[0]], hi[free[0]])
        gy = np.clip(gy, lo[free[1]], hi[free[1]])
        rect = {"sprite": r["sprite"], "z": float(vs[:, 2].mean()),
                "fixax": fixax,
                "texels": int(inw.sum()),
                "uwin": [round(x, 3) for x in r["uwin"]]}
        # the front rows ride z-const -> free = (x,y); name the rect in world axes
        rect["x0"], rect["x1"] = float(gx.min()), float(gx.max())
        rect["y0"], rect["y1"] = float(gy.min()), float(gy.max())
        rect["a0"], rect["a1"], rect["b0"], rect["b1"] = rect["x0"], rect["x1"], rect["y0"], rect["y1"]
        out.append(rect)
    return out


def sprite_mask_for(r, rects, alpha_of):
    """The row's sprite texel mask: texels whose 3D plane position (the uv
    inverse on the plane's own frame) falls inside any mouth rect's (x,y)
    footprint — the orthographic-z extrusion (the depth spread of this
    class rides 0.24-0.5 blocks against an 8.5-block camera throw: <=5%
    parallax, measured below against the deep population)."""
    A = world_to_uv_affine(r)
    if A is None:
        return None
    vs = np.array(r["vs"])
    spans = vs.max(axis=0) - vs.min(axis=0)
    fixax = int(np.argmin(spans))
    free = [a for a in range(3) if a != fixax]
    fixed = float(vs[:, fixax].mean())
    A2 = A[:, free]
    off2 = A[:, fixax] * fixed
    A2inv = np.linalg.inv(A2)
    al = alpha_of(r["sprite"])
    size = al[1] if al else (16, 16)
    w, h = size
    tx, ty = np.meshgrid(np.arange(w) + 0.5, np.arange(h) + 0.5)
    uc, vc = texel_to_uv(tx.ravel(), ty.ravel(), size)
    ab = A2inv @ (np.stack([uc, vc]) - off2[:, None])
    inside = np.zeros(w * h, dtype=bool)
    for rc in rects:
        # the rect's axes are the FRONT row's free axes — map to world (x,y)
        wxy = np.zeros((3, ab.shape[1]))
        wxy[free[0]] = ab[0]
        wxy[free[1]] = ab[1]
        wxy[fixax] = fixed
        gx, gy = wxy[0], wxy[1]
        m = (gx >= rc["x0"] - 1e-9) & (gx <= rc["x1"] + 1e-9) & \
            (gy >= rc["y0"] - 1e-9) & (gy <= rc["y1"] + 1e-9)
        inside |= m
    return inside.reshape(h, w)


def main():
    ctx = {}
    for line in open(CTX):
        p = line.split("\t")
        if len(p) >= 4:
            ctx[(int(p[0]), int(p[1]), int(p[2]))] = p[3].strip().lstrip("q")

    sprite_alphas = {}

    def alpha_of(sprite):
        if sprite not in sprite_alphas:
            sprite_alphas[sprite] = load_alpha(sprite)
        return sprite_alphas[sprite]

    report = []
    for stem, col, row, name, ae in FUNNEL_CELLS:
        bx, by = cell_block(col, row)
        h = ctx.get((bx, by, 9))
        if h is None:
            print("no ctx mesh for", stem)
            continue
        rows = parse_rows(f"{QUADS}/{h}.tsv")
        bbox = bbox_of(rows)
        # the front plane: the minimum z among the z-const BOUNDARY rows (the
        # funnel's south face toward the camera; the tube flanks reach z
        # further front but ride non-const — they are not the panel)
        zc_min = None
        for r in rows:
            if r.get("ok") and r.get("zconst") and not strict_interior(r, bbox):
                zc_min = r["zmin"] if zc_min is None else min(zc_min, r["zmin"])
        front, cavity = [], []
        for i, r in enumerate(rows):
            if not r.get("ok"):
                continue
            si = strict_interior(r, bbox)
            r["strict"] = si
            if si:
                cavity.append((i, r))
            elif r["zconst"] and zc_min is not None and abs(r["zmin"] - zc_min) < 1e-6:
                front.append((i, r))
        rects = mouth_world_rects([r for _, r in front], alpha_of)
        a = np.array(Image.open(f"{BASE}/{stem}_truth.png").convert("RGB")).astype(float)
        b = np.array(Image.open(f"{BASE}/{stem}_ours.png").convert("RGB")).astype(float)
        d = np.abs(a - b).sum(axis=2)
        la, lb = luma(a), luma(b)
        bluesky = ((b[:, :, 2] > b[:, :, 0] + 30) & (b[:, :, 2] > 200)) | \
                  ((a[:, :, 2] > a[:, :, 0] + 30) & (a[:, :, 2] > 200))
        content = ~bluesky & (la > 10) & (lb > 10)
        div = content & (d >= 8)
        deep = div & (la < 80) & (lb > 55)
        box = crop_box(bx, by)
        rows_out = []
        for i, r in cavity:
            pix = rasterize([project(v[0], v[1], v[2], bx, by) for v in r["vs"]], box)
            if not len(pix):
                rows_out.append({"row": i, "pix": 0})
                continue
            ys, xs = pix[:, 0], pix[:, 1]
            deep_sel = deep[ys, xs]
            ndeep = int(deep_sel.sum())
            mask = sprite_mask_for(r, rects, alpha_of)
            rec = {"row": i, "sprite": r["sprite"], "pix": int(len(pix)),
                   "deep": ndeep,
                   "mask_texels": int(mask.sum()) if mask is not None else None,
                   "z": r["zmin"]}
            if ndeep >= 5:
                # the report crops ride PRE-CUT 56x56 images — the rasterized
                # pixel coords are crop-local; the inverse projection needs the
                # box origin restored (the e45 instrument's own convention)
                zc = r["zmin"]
                dcam = WALL_Z + zc / 16.0 - CAM_Z
                pxf = box[0] + xs + 0.5
                pyf = box[1] + ys + 0.5
                # world -> the mesh's LOCAL TEXEL frame (x16; the mouth rects
                # ride the captured mesh's own units, 0..16 per block)
                wx = (CAM_X + (W / 2.0 - pxf) / F * dcam - bx) * 16.0
                wy = (EYE_Y + (H / 2.0 - pyf) / F * dcam - by) * 16.0
                inw = np.zeros(len(wx), dtype=bool)
                for rc in rects:
                    inw |= (wx >= rc["x0"] - 1e-9) & (wx <= rc["x1"] + 1e-9) & \
                           (wy >= rc["y0"] - 1e-9) & (wy <= rc["y1"] + 1e-9)
                sel_in = deep_sel & inw
                sel_out = deep_sel & ~inw
                rec["deep_in"] = int(sel_in.sum())
                rec["deep_out"] = int(sel_out.sum())
                if sel_in.sum() >= 5:
                    rat = (a[ys, xs][sel_in] + 0.5) / (b[ys, xs][sel_in] + 0.5)
                    rec["factor_in"] = [round(float(np.median(rat[:, k])), 3) for k in range(3)]
                    rec["t_luma_in"] = round(float(la[ys, xs][sel_in].mean()), 1)
                    rec["o_luma_in"] = round(float(lb[ys, xs][sel_in].mean()), 1)
                if sel_out.sum() >= 5:
                    rat = (a[ys, xs][sel_out] + 0.5) / (b[ys, xs][sel_out] + 0.5)
                    rec["factor_out"] = [round(float(np.median(rat[:, k])), 3) for k in range(3)]
                ctrl = content[ys, xs] & ~div[ys, xs] & inw
                if ctrl.sum() >= 5:
                    rat = (a[ys, xs][ctrl] + 0.5) / (b[ys, xs][ctrl] + 0.5)
                    rec["factor_ctrl"] = [round(float(np.median(rat[:, k])), 3) for k in range(3)]
            rows_out.append(rec)
        out = {"stem": stem, "state": name, "ae": ae, "hash": h,
               "zmin": float(zc_min) if zc_min is not None else None,
               "zmax": float(bbox[5]),
               "front_rows": [{"row": i, "sprite": r["sprite"], "z": r["zmin"],
                               "xspan": round(r["xspan"], 3), "yspan": round(r["yspan"], 3),
                               "uwin": [round(x, 3) for x in r["uwin"]]} for i, r in front],
               "mouth_rects": rects,
               "cavity_rows": rows_out,
               "n_cavity": len(cavity), "n_front": len(front)}
        report.append(out)
        print(f"== {stem} {name} ae={ae}")
        print(f"   front rows: {len(front)}, cavity rows: {len(cavity)}")
        for rc in rects:
            print(f"   MOUTH {rc['sprite']} z={rc['z']:.3f} "
                  f"x[{rc['x0']:.2f},{rc['x1']:.2f}] y[{rc['y0']:.2f},{rc['y1']:.2f}] texels={rc['texels']}")
        for rec in rows_out:
            if rec.get("pix", 0) == 0:
                continue
            print(f"   row{rec['row']:>3} z={rec.get('z',0):>7.3f} {rec.get('sprite','?')[:38]:38} "
                  f"pix={rec['pix']:>4} deep={rec.get('deep',0):>4} "
                  f"in={str(rec.get('deep_in','-')):>4} out={str(rec.get('deep_out','-')):>4} "
                  f"mtex={str(rec.get('mask_texels','-')):>3} "
                  f"fin={rec.get('factor_in')} fout={rec.get('factor_out')} fctrl={rec.get('factor_ctrl')}")

    json.dump(report, open("/tmp/gv45/regional-attribution-e46.json", "w"), indent=1)
    print("saved /tmp/gv45/regional-attribution-e46.json")
    # ---- the pixel-level frontmost prediction (the judge's own algebra) ----
    # for each crop pixel: the FRONTMOST cavity row covering it (min world
    # depth = min camera distance), that row's texel via the planar uv
    # inverse, the mask membership -> the predicted effect of the regional
    # bake (ours * K inside the mask): pixels_fixed (deep), pixels_broken
    # (matched), the predicted |truth-ours| delta sum.
    K = [0.347, 0.427, 0.687]
    pred_all = []
    for cell in report:
        stem = cell["stem"]
        col = int(stem.split("_c")[1].split("_")[0])
        rowi = int(stem.split("_r")[1])
        bx, by = cell_block(col, rowi)
        rows = parse_rows(f"{QUADS}/{cell['hash']}.tsv")
        bbox = bbox_of(rows)
        rects = cell["mouth_rects"]
        if not rects:
            pred_all.append({"stem": stem, "mouth": 0})
            continue
        a = np.array(Image.open(f"{BASE}/{stem}_truth.png").convert("RGB")).astype(float)
        b = np.array(Image.open(f"{BASE}/{stem}_ours.png").convert("RGB")).astype(float)
        la, lb = luma(a), luma(b)
        box = crop_box(bx, by)
        h48 = None
        covers = []  # (depth, rowidx, mask, A2inv stuff) per cavity row
        for i, r in enumerate(rows):
            if not r.get("ok") or not strict_interior(r, bbox):
                continue
            pix = rasterize([project(v[0], v[1], v[2], bx, by) for v in r["vs"]], box)
            if not len(pix):
                continue
            mask = sprite_mask_for(r, rects, alpha_of)
            if mask is None or not mask.any():
                continue
            A = world_to_uv_affine(r)
            vs = np.array(r["vs"])
            spans = vs.max(axis=0) - vs.min(axis=0)
            fixax = int(np.argmin(spans))
            free = [ax for ax in range(3) if ax != fixax]
            fixed = float(vs[:, fixax].mean())
            covers.append({"row": i, "pix": pix, "mask": mask, "A": A,
                           "fixax": fixax, "free": free, "fixed": fixed,
                           "zmean": float(vs[:, 2].mean()), "sprite": r["sprite"]})
        fixed_px = 0
        broken_px = 0
        delta = 0.0
        seen = np.zeros((56, 56), dtype=bool)
        for cv in sorted(covers, key=lambda c: c["zmean"]):
            ys, xs = cv["pix"][:, 0], cv["pix"][:, 1]
            fresh = ~seen[ys, xs]
            if not fresh.any():
                continue
            ys, xs = ys[fresh], xs[fresh]
            seen[ys, xs] = True
            # pixel -> uv -> texel on this row's plane
            zc = cv["zmean"]
            dcam = WALL_Z + zc / 16.0 - CAM_Z
            pxf = box[0] + xs + 0.5
            pyf = box[1] + ys + 0.5
            wx = (CAM_X + (W / 2.0 - pxf) / F * dcam - bx) * 16.0
            wy = (EYE_Y + (H / 2.0 - pyf) / F * dcam - by) * 16.0
            A2 = cv["A"][:, cv["free"]]
            off2 = cv["A"][:, cv["fixax"]] * cv["fixed"]
            # world (x,y,z on plane) -> uv
            wvec = np.zeros((3, len(xs)))
            wvec[cv["free"][0]] = wx
            wvec[cv["free"][1]] = wy
            wvec[cv["fixax"]] = cv["fixed"]
            uv = A2 @ wvec[cv["free"]] + off2[:, None]
            al = alpha_of(cv["sprite"])
            size = al[1] if al else (16, 16)
            w, h = size
            tx = np.clip((uv[0] * w / 16.0).astype(int), 0, w - 1)
            ty = np.clip((uv[1] * h / 16.0).astype(int), 0, h - 1)
            masked = cv["mask"][ty, tx]
            if not masked.any():
                continue
            mys, mxs = ys[masked], xs[masked]
            divm = ((np.abs(a - b).sum(axis=2) >= 8) & content
                    & ~bluesky)[mys, mxs]
            deepm = (divm & (la[mys, mxs] < 80) & (lb[mys, mxs] > 55))
            matchm = ~divm
            fixed_px += int(deepm.sum())
            broken_px += int(matchm.sum())
            tpx = a[mys, mxs]; opx = b[mys, mxs]
            knew = opx * np.array(K)
            delta += float((np.abs(tpx - knew).sum(axis=1)
                            - np.abs(tpx - opx).sum(axis=1)).sum())
        pred_all.append({"stem": stem, "mouth": len(rects),
                         "pixels_fixed": fixed_px, "pixels_broken": broken_px,
                         "predicted_delta": round(delta, 1)})
        print(f"PREDICT {stem}: fixed={fixed_px} broken={broken_px} "
              f"delta={delta:.0f} (negative = the ae improves)")
    out = json.load(open("/tmp/gv45/regional-attribution-e46.json"))
    for cell, pr in zip(out, pred_all):
        cell["frontmost_prediction"] = pr
    json.dump(out, open("/tmp/gv45/regional-attribution-e46.json", "w"), indent=1)
    print("saved /tmp/gv45/regional-attribution-e46.json")


if __name__ == "__main__":
    main()
