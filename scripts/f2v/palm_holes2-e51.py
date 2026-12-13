#!/usr/bin/env python3
"""15-e51 leg 2a-v2: the definitive behind-content attribution on the palm holes.

Stage 0 (zero-cost): the atlas sprite's own baked under-color at its alpha-0
texels. If the pack renders the sprite's alpha-0 RGB instead of cutting the
fragment, ours' hole color = that under-color (constant), while the truth's
holes show the wall backdrop through the hole.

Stage 1: the precise face mapping (bs=4, full step-1 offset search, corr>=0.45)
on ALL open=false RED rows; per-crop hole colors truth vs ours: within-crop
std, cross-crop std, unique-color counts, and the distance from ours' hole
color to the sprite under-color / black / white / the truth's own backdrop.
"""
import json, sys
import numpy as np
from PIL import Image
Image.MAX_IMAGE_PIXELS = None
sys.path.insert(0, "/home/z/my-project/scripts")
from cage_ae_mirror_e50 import load, MARGIN

a = np.asarray(Image.open('/tmp/gv50/report0/atlas-dump-263/minecraft_textures_atlas_blocks.png_0.png'))
SPRITES = {
    "bottom": a[2606:2622, 3186:3202],
    "top": a[2066:2082, 3204:3220],
}

print("== stage 0: the sprite's baked under-color at its alpha-0 texels ==")
UNDER = {}
for k, sp in SPRITES.items():
    h = sp[..., 3] < 8
    rgb = sp[..., :3].astype(float)[h]
    sluma = sp[..., :3].astype(float).mean(axis=2)
    weave = (sp[..., 3] >= 8) & (sluma < 135)
    frame = (sp[..., 3] >= 8) & (sluma >= 135)
    UNDER[k] = rgb.mean(axis=0) if h.sum() else None
    print(f"{k}: holes {int(h.sum())}/256 under-mean {rgb.mean(axis=0).round(1)} "
          f"min {rgb.min(axis=0)} max {rgb.max(axis=0)} | "
          f"weave-mean {sp[..., :3][weave].mean(axis=0).round(1)} "
          f"frame-mean {sp[..., :3][frame].mean(axis=0).round(1)}")

def map_full(tl, sluma, bs=4):
    px = 16 * bs
    up = np.kron(sluma, np.ones((bs, bs)))[:px, :px]
    H, W = tl.shape
    best = None
    if up.shape[0] < H or up.shape[1] < W:
        return None
    for oy in range(0, up.shape[0] - H + 1):
        for ox in range(0, up.shape[1] - W + 1):
            win = up[oy:oy + H, ox:ox + W]
            c = np.corrcoef(win.ravel(), tl.ravel())[0, 1]
            if best is None or c > best[0]:
                best = (c, bs, ox, oy)
    return best

# argv: verdict filter (RED|GREEN) + selection (all|closed|top6)
VF = sys.argv[1] if len(sys.argv) > 1 else "RED"
SEL = sys.argv[2] if len(sys.argv) > 2 else "closed"
recs = [r for r in json.load(open("/tmp/gv50/palm_dissection.json")) if r and r["v"] == VF]
if SEL == "closed":
    recs = [r for r in recs if "open=false" in r["state"]]
if SEL == "top6":
    recs = recs[:6]
recs.sort(key=lambda r: -r["ae_join"])
print(f"\n== stage 1: {len(recs)} {VF} rows ({SEL}) ==")
rows_T, rows_O = [], []
uniq_T, uniq_O = [], []
print(f"{'state':46s} {'corr':>5} {'holes':>5} {'Tstd':>11} {'Ostd':>11} "
      f"{'Tmean':>15} {'Omean':>15} {'nT':>3} {'nO':>3}")
for r in recs:
    key = "top" if "half=upper" in r["state"] else "bottom"
    sp = SPRITES[key]
    sluma = sp[..., :3].astype(float).mean(axis=2)
    salpha = sp[..., 3]
    t, o = load(r["crop"] + "_truth.png"), load(r["crop"] + "_ours.png")
    sc = r["scale"] if r["norm"] else 1.0
    oo = np.roll(np.roll(np.clip(o * sc, 0, 255), r["dy"], axis=0), r["dx"], axis=1)
    tl = t[MARGIN:-MARGIN, MARGIN:-MARGIN].mean(axis=2)
    m = map_full(tl, sluma)
    if m is None or m[0] < 0.45:
        print(f"{r['state'][30:76]:46s} {m[0] if m else 0:5.2f}  SKIP low-corr")
        continue
    c, bs, ox, oy = m
    H, W = tl.shape
    tex_y = (np.arange(H) + oy) // bs
    tex_x = (np.arange(W) + ox) // bs
    hole = np.zeros((H, W), bool)
    for y in range(H):
        ty = tex_y[y]
        if ty > 15: continue
        for x in range(W):
            tx = tex_x[x]
            if tx > 15: continue
            if salpha[ty, tx] < 8: hole[y, x] = True
    if hole.sum() < 40:
        print(f"{r['state'][30:76]:46s} {c:5.2f} {int(hole.sum()):5d} SKIP few-holes")
        continue
    th = t[MARGIN:-MARGIN, MARGIN:-MARGIN][hole]
    oh = oo[MARGIN:-MARGIN, MARGIN:-MARGIN][hole]
    rows_T.append(th.mean(axis=0)); rows_O.append(oh.mean(axis=0))
    uniq_T.append(len(np.unique(th.round(0), axis=0)))
    uniq_O.append(len(np.unique(oh.round(0), axis=0)))
    print(f"{r['state'][30:76]:46s} {c:5.2f} {int(hole.sum()):5d} "
          f"{str(th.std(axis=0).round(1)):>11} {str(oh.std(axis=0).round(1)):>11} "
          f"{str(th.mean(axis=0).round(1)):>15} {str(oh.mean(axis=0).round(1)):>15} "
          f"{uniq_T[-1]:>3} {uniq_O[-1]:>3}")

if rows_O:
    T = np.array(rows_T); O = np.array(rows_O)
    print("\n== attribution ==")
    print("cross-crop hole-color std: truth", T.std(axis=0).round(1), " ours", O.std(axis=0).round(1))
    print("mean hole color: truth", T.mean(axis=0).round(1), " ours", O.mean(axis=0).round(1))
    print("delta (truth-ours):", (T - O).mean(axis=0).round(1))
    ub = UNDER["bottom"]
    if ub is not None:
        print(f"sprite under-color: {ub.round(1)} | |ours-under| = {np.abs(O.mean(axis=0) - ub).round(1)} "
              f"| |ours-truth| = {np.abs(O.mean(axis=0) - T.mean(axis=0)).round(1)}")
    print(f"unique hole colors per crop (mean): truth {np.mean(uniq_T):.0f}  ours {np.mean(uniq_O):.0f}")
