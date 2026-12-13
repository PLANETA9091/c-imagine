#!/usr/bin/env python3
"""15-e51 leg 1d: the precise texel map - correlate the palm sprite against the
truth crop, classify hole/weave/frame pixels, split the delta per class."""
import json, sys
import numpy as np
from PIL import Image
Image.MAX_IMAGE_PIXELS = None
sys.path.insert(0, "/home/z/my-project/scripts")
from cage_ae_mirror_e50 import load, MARGIN

a = np.asarray(Image.open('/tmp/gv50/report0/atlas-dump-263/minecraft_textures_atlas_blocks.png_0.png'))
SPRITES = {
    "bottom": (a[2606:2622, 3186:3202], "half=lower"),  # palm_door_bottom
    "top": (a[2066:2082, 3204:3220], "half=upper"),     # palm_door_top
}

def map_sprite(tl, s_range=(3.2, 4.4), step=0.05):
    """The crop is INSIDE the face: correlate the 56x55 crop against the
    upscaled sprite (~16*s px), searching the crop's offset inside it."""
    H, W = tl.shape
    best = (None, -2)
    s = s_range[0]
    while s <= s_range[1]:
        bs = max(1, int(round(s)))
        px = 16 * bs
        up = np.kron(sluma, np.ones((bs, bs)))[:px, :px]
        if up.shape[0] < H or up.shape[1] < W:
            s += step; continue
        for oy in range(0, up.shape[0] - H + 1):
            for ox in range(0, up.shape[1] - W + 1):
                win = up[oy:oy+H, ox:ox+W]
                c = np.corrcoef(win.ravel(), tl.ravel())[0, 1]
                if c > best[1]:
                    best = ((s, bs, ox, oy, (px, px)), c)
        s += step
    return best

recs = [r for r in json.load(open("/tmp/gv50/palm_dissection.json")) if r and r["v"] == "RED"]
recs.sort(key=lambda r: -r["ae_join"])
tot = {"hole": [0, 0.0], "weave": [0, 0.0], "frame": [0, 0.0]}
for r in recs[:6]:
    sprite, _tag = next(v for v in SPRITES.values() if v[1] in r["state"]) if False else (None, None)
    key = "top" if "half=upper" in r["state"] else "bottom"
    sprite, _tag = SPRITES[key]
    sluma = sprite[..., :3].astype(float).mean(axis=2)
    salpha = sprite[..., 3]
    p = r["crop"]
    t, o = load(p + "_truth.png"), load(p + "_ours.png")
    sc = r["scale"] if r["norm"] else 1.0
    oo = np.roll(np.roll(np.clip(o * sc, 0, 255), r["dy"], axis=0), r["dx"], axis=1)
    d3 = (t - oo)[MARGIN:-MARGIN, MARGIN:-MARGIN]
    tl = t[MARGIN:-MARGIN, MARGIN:-MARGIN].mean(axis=2)
    (s, bs, ox, oy, shape), c = map_sprite(tl)
    # classify per pixel: the texel index = ((y+oy_crop) // bs) where oy offsets
    # the crop inside the upscaled sprite; the crop's pixel (y) sees the sprite
    # texel ((oy + y) // bs, (ox + x) // bs)
    H, W = tl.shape
    hole_m = np.zeros((H, W), bool); frame_m = np.zeros((H, W), bool); weave_m = np.zeros((H, W), bool)
    tex_y = (np.arange(H) + oy) // bs
    tex_x = (np.arange(W) + ox) // bs
    for y in range(H):
        ty = tex_y[y]
        if ty > 15: continue
        for x in range(W):
            tx = tex_x[x]
            if tx > 15: continue
            if salpha[ty, tx] < 8:
                hole_m[y, x] = True
            elif sluma[ty, tx] >= 135:
                frame_m[y, x] = True
            else:
                weave_m[y, x] = True
    ad = np.abs(d3).sum(axis=2)
    line = f"{r['state'][30:]:60s} corr={c:.3f} s={s:.2f}"
    for nm, m in (("hole", hole_m), ("weave", weave_m), ("frame", frame_m)):
        n = int(m.sum())
        tot[nm][0] += n; tot[nm][1] += float(ad[m].sum())
        line += f" {nm}={n}({ad[m].mean() if n else 0:.0f}/px)"
    rgbm_h = d3[hole_m].mean(axis=0).round(1) if hole_m.sum() else "-"
    print(line, " holeRGB:", rgbm_h)
print("TOTALS:", {k: (v[0], round(v[1] / max(1, v[0]), 1)) for k, v in tot.items()})
