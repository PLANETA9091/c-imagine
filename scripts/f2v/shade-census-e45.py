#!/usr/bin/env python3
"""15-e45 leg-5 shade census v2: replicate the verdict's best_ae pipeline
exactly on the report-15 diff crops, match rows to gate.json reds by ae,
then produce the winning-transform residual spatial + luma map per row.
"""
import json, glob, os, sys
import numpy as np
from PIL import Image

BASE = "/tmp/gv45/report15"
OUT = "/tmp/gv45/shade-census-v2.json"
ALIGN = 6
ALIGN_MARGIN = 8
PAGES = sys.argv[1:] if len(sys.argv) > 1 else ["diff-create-p15"]

gate = json.load(open(os.path.join(BASE, "gate.json")))
gate_rows = []
for r in gate.get("reds", []):
    name, _, ae = r.rpartition(" ae=")
    gate_rows.append({"name": name, "ae": int(ae)})


def peak(x):
    h, edges = np.histogram(x, bins=np.arange(0, 209, 8))
    k = np.convolve(h, [1.0, 2.0, 1.0], mode="same")
    i = int(k.argmax())
    a_, b_, c_ = float(k[max(i - 1, 0)]), float(k[i]), float(k[min(i + 1, len(k) - 1)])
    denom = a_ - 2.0 * b_ + c_
    off = 0.0
    if abs(denom) > 1e-9:
        off = max(-0.5, min(0.5, 0.5 * (a_ - c_) / denom))
    return float(edges[i] + 4.0 + off * 8.0)


def normalize_luma(a, b):
    la = a.mean(axis=2); lb = b.mean(axis=2)
    m = (la < 200) & (lb < 200)
    if int(m.sum()) < 50:
        return b, 1.0
    am = float(np.median(la[m])); bm = float(np.median(lb[m]))
    if bm < 1.0:
        return b, 1.0
    scale = max(0.6, min(1.6, am / bm))
    return np.clip(b * scale, 0, 255), scale


def normalize_luma_mode(a, b):
    la = a.mean(axis=2); lb = b.mean(axis=2)
    m = (la < 200) & (lb < 200)
    if int(m.sum()) < 50:
        return b, 1.0
    mt = peak(la[m]); mo = peak(lb[m])
    if mo < 1.0:
        return b, 1.0
    scale = max(0.6, min(1.6, mt / mo))
    return np.clip(b * scale, 0, 255), scale


def aligned_ae(a, b, margin=ALIGN_MARGIN):
    bestv = None; best = (0, 0)
    aa = a[margin:-margin, margin:-margin]
    for dy in range(-ALIGN, ALIGN + 1):
        for dx in range(-ALIGN, ALIGN + 1):
            oo = np.roll(np.roll(b, dy, axis=0), dx, axis=1)
            v = int(np.abs(aa - oo[margin:-margin, margin:-margin]).sum())
            if bestv is None or v < bestv:
                bestv, best = v, (dx, dy)
    return bestv, best[0], best[1]


def fit_ae(a, b, margin=ALIGN_MARGIN):
    bestv = None; best = (0, 0)
    for dy in range(-ALIGN, ALIGN + 1):
        for dx in range(-ALIGN, ALIGN + 1):
            oo = np.roll(np.roll(b, dy, axis=0), dx, axis=1)
            t = a[margin:-margin, margin:-margin].astype(np.float64)
            o = oo[margin:-margin, margin:-margin].astype(np.float64)
            tl = t.mean(axis=2).ravel(); ol = o.mean(axis=2).ravel()
            if ol.std() < 1.0 or tl.std() < 1.0:
                continue
            A = np.stack([ol, np.ones_like(ol)], axis=1)
            coef, *_ = np.linalg.lstsq(A, tl, rcond=None)
            k, c = float(coef[0]), float(coef[1])
            if not (0.5 <= k <= 2.0 and -60.0 <= c <= 60.0):
                continue
            of = np.clip(o * k + c, 0, 255)
            v = int(np.abs(t - of).sum())
            if bestv is None or v < bestv:
                bestv, best = v, (dx, dy)
    if bestv is None:
        return None, 0, 0, None, None
    return bestv, best[0], best[1], None, None


def best_ae_full(a, b):
    """Replicate best_ae but return the winning transform details."""
    v_raw, dxr, dyr = aligned_ae(a, b)
    cn, scale_n = normalize_luma(a, b)
    v_norm, dxn, dyn = aligned_ae(a, cn)
    cm, scale_m = normalize_luma_mode(a, b)
    v_mode, dxm, dym = aligned_ae(a, cm)
    vf, dxf, dyf, _, _ = fit_ae(a, b)
    best = dict(hyp="raw", v=v_raw, dx=dxr, dy=dyr, scale=1.0, kc=None)
    if v_norm < best["v"]:
        best = dict(hyp="norm", v=v_norm, dx=dxn, dy=dyn, scale=scale_n, kc=None)
    if v_mode < best["v"]:
        best = dict(hyp="mode", v=v_mode, dx=dxm, dy=dym, scale=scale_m, kc=None)
    if vf is not None and vf < best["v"]:
        best = dict(hyp="fit", v=vf, dx=dxf, dy=dyf, scale=None, kc=None)
    return best


def fit_coeffs_at(a, b, dx, dy, margin=ALIGN_MARGIN):
    oo = np.roll(np.roll(b, dy, axis=0), dx, axis=1)
    t = a[margin:-margin, margin:-margin].astype(np.float64)
    o = oo[margin:-margin, margin:-margin].astype(np.float64)
    tl = t.mean(axis=2).ravel(); ol = o.mean(axis=2).ravel()
    A = np.stack([ol, np.ones_like(ol)], axis=1)
    coef, *_ = np.linalg.lstsq(A, tl, rcond=None)
    return float(coef[0]), float(coef[1])


def transformed_ours(a, b, win):
    """Apply the winning hypothesis's transform to ours (b) and return
    the transformed ours aligned to truth (shifted by dx,dy), margin-cropped."""
    dy, dx = win["dy"], win["dx"]
    if win["hyp"] == "norm":
        bb, _ = normalize_luma(a, b)
    elif win["hyp"] == "mode":
        bb, _ = normalize_luma_mode(a, b)
    elif win["hyp"] == "fit":
        k, c = fit_coeffs_at(a, b, dx, dy)
        bb = np.clip(b.astype(np.float64) * k + c, 0, 255)
        win["kc"] = (round(k, 4), round(c, 2))
    else:
        bb = b.astype(np.float64)
    oo = np.roll(np.roll(bb, dy, axis=0), dx, axis=1)
    m = ALIGN_MARGIN
    aa = a[m:-m, m:-m].astype(np.float64)
    o2 = oo[m:-m, m:-m].astype(np.float64)
    return aa, o2


def luma(x):
    return 0.299 * x[:, :, 0] + 0.587 * x[:, :, 1] + 0.114 * x[:, :, 2]


result = {"pages": {}}
unmatched = []
for page in PAGES:
    pdir = os.path.join(BASE, page)
    cells = {}
    for f in sorted(glob.glob(os.path.join(pdir, "*_ours.png"))):
        stem = os.path.basename(f)[:-len("_ours.png")]
        truth_f = os.path.join(pdir, stem + "_truth.png")
        if not os.path.exists(truth_f):
            continue
        a = np.array(Image.open(truth_f).convert("RGB"))  # truth = a
        b = np.array(Image.open(f).convert("RGB"))        # ours = b
        win = best_ae_full(a, b)
        gmatch = next((g for g in gate_rows if g["ae"] == win["v"]), None)
        aa, o2 = transformed_ours(a, b, win)
        resid = np.abs(aa - o2).sum(axis=2)
        mask = resid >= 8
        la, lo = luma(aa), luma(o2)
        h, w = resid.shape
        tiles = []
        for ty in range(0, h, 8):
            row = []
            for tx in range(0, w, 8):
                mm = mask[ty:ty+8, tx:tx+8]
                row.append({
                    "resid": int(resid[ty:ty+8, tx:tx+8].sum()),
                    "npx": int(mm.sum()),
                    "luma_ours": round(float(lo[ty:ty+8, tx:tx+8][mm].mean()), 1) if mm.any() else None,
                    "luma_truth": round(float(la[ty:ty+8, tx:tx+8][mm].mean()), 1) if mm.any() else None,
                })
            tiles.append(row)
        cell = {
            "ae": win["v"],
            "hyp": win["hyp"], "dx": win["dx"], "dy": win["dy"],
            "scale": win["scale"], "kc": win.get("kc"),
            "gate_row": gmatch["name"] if gmatch else None,
            "div_px": int(mask.sum()),
            "mean_luma_ours_all": round(float(lo.mean()), 2),
            "mean_luma_truth_all": round(float(la.mean()), 2),
            "mean_luma_ours_mask": round(float(lo[mask].mean()), 2) if mask.any() else None,
            "mean_luma_truth_mask": round(float(la[mask].mean()), 2) if mask.any() else None,
            "dark_lt100_ours": int((lo < 100).sum()),
            "dark_lt100_truth": int((la < 100).sum()),
            "dark_lt64_ours": int((lo < 64).sum()),
            "dark_lt64_truth": int((la < 64).sum()),
            "ours_brighter_mask_px": int(((lo - la) > 10)[mask].sum()) if mask.any() else 0,
            "truth_brighter_mask_px": int(((la - lo) > 10)[mask].sum()) if mask.any() else 0,
            "tiles_5x5": tiles,
        }
        cells[stem] = cell
        if not gmatch:
            unmatched.append((stem, win["v"]))
    result["pages"][page] = cells

json.dump(result, open(OUT, "w"), indent=1)

for page, cells in result["pages"].items():
    print(f"== {page} ==")
    for stem, c in sorted(cells.items(), key=lambda kv: -kv[1]["ae"]):
        print(f"{stem:34s} ae={c['ae']:>7d} {c['hyp']:4s} d=({c['dx']},{c['dy']}) "
              f"sc={c['scale']} kc={c['kc']} divpx={c['div_px']:>4d} "
              f"maskLuma o/t={c['mean_luma_ours_mask']}/{c['mean_luma_truth_mask']} "
              f"bright-ours-px={c['ours_brighter_mask_px']} bright-truth-px={c['truth_brighter_mask_px']} "
              f"dark<100 o/t={c['dark_lt100_ours']}/{c['dark_lt100_truth']} "
              f"{(c['gate_row'] or '?')[:60]}")
tot = sum(len(v) for v in result["pages"].values())
mat = sum(1 for v in result["pages"].values() for c in v.values() if c["gate_row"])
print(f"matched {mat}/{tot}; unmatched: {unmatched[:5]}")
