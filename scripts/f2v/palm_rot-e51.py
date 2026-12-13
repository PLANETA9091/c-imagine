#!/usr/bin/env python3
"""15-e51 leg 2b: the open-face rotation audit.

For EVERY RED row (open and closed), map BOTH the truth crop and the aligned
ours crop against 8 sprite variants: rot90 k=0..3 x mirror/no-mirror, bs=4,
full step-1 offset search. Reports:
  - the winning variant + corr per side per row;
  - the T->O orientation match per row;
  - grouped by open state and facing: where ours' orientation diverges from
    truth's, the rotation class is named; rows where even truth's corr < 0.4
    are counted as unresolvable (the visible surface is not the full face).
"""
import json, re, sys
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

def variants(sluma):
    out = {}
    for k in range(4):
        r = np.rot90(sluma, k)
        out[f"k{k}n"] = r
        out[f"k{k}m"] = np.fliplr(r)
    return out

def map_best(tl, vlist, bs=4):
    px = 16 * bs
    H, W = tl.shape
    best = None
    for name, img in vlist.items():
        up = np.kron(img, np.ones((bs, bs)))[:px, :px]
        if up.shape[0] < H or up.shape[1] < W:
            continue
        for oy in range(0, up.shape[0] - H + 1):
            for ox in range(0, up.shape[1] - W + 1):
                win = up[oy:oy + H, ox:ox + W]
                c = np.corrcoef(win.ravel(), tl.ravel())[0, 1]
                if best is None or c > best[0]:
                    best = (c, name, ox, oy)
    return best

recs = [r for r in json.load(open("/tmp/gv50/palm_dissection.json")) if r]
recs.sort(key=lambda r: -r["ae_join"])
print(f"{'state':52s} {'Tbest':>9} {'cT':>5} {'Obest':>9} {'cO':>5} match")
groups = {}
for r in recs:
    key = "top" if "half=upper" in r["state"] else "bottom"
    sp = SPRITES[key]
    vl = variants(sp[..., :3].astype(float).mean(axis=2))
    t, o = load(r["crop"] + "_truth.png"), load(r["crop"] + "_ours.png")
    sc = r["scale"] if r["norm"] else 1.0
    oo = np.roll(np.roll(np.clip(o * sc, 0, 255), r["dy"], axis=0), r["dx"], axis=1)
    tl = t[MARGIN:-MARGIN, MARGIN:-MARGIN].mean(axis=2)
    ol = oo[MARGIN:-MARGIN, MARGIN:-MARGIN].mean(axis=2)
    bt = map_best(tl, vl)
    bo = map_best(ol, vl)
    if bt is None or bo is None:
        print(f"{r['state'][30:82]:52s} MAP-FAIL")
        continue
    mt = f"{bt[1]} {bt[0]:.2f}"
    mo = f"{bo[1]} {bo[0]:.2f}"
    match = "SAME" if bt[1] == bo[1] else "DIFF"
    m = re.match(r"biomesoplenty:palm_door\[([^\]]*)\]", r["state"])
    kv = dict(tuple(kv.split("=")) for kv in m.group(1).split(",")) if m else {}
    g = (kv.get("open", "?"), kv.get("facing", "?"))
    groups.setdefault(g, []).append((bt[1], bo[1], bt[0], bo[0]))
    print(f"{r['state'][30:82]:52s} {mt:>9} {mo:>9} {match}")

print("\n== grouped (open, facing): n, truth-variant mode, ours-variant mode, SAME count ==")
for g, rs in sorted(groups.items()):
    tv = [x[0] for x in rs]; ov = [x[1] for x in rs]
    mode = lambda lst: max(set(lst), key=lst.count)
    same = sum(1 for x in rs if x[0] == x[1])
    ct = sum(1 for x in rs if x[2] < 0.4); co = sum(1 for x in rs if x[3] < 0.4)
    print(f"{str(g):22s} n={len(rs):2d} T-mode={mode(tv):4s} O-mode={mode(ov):4s} "
          f"SAME={same}/{len(rs)} low-corr T={ct} O={co}")
