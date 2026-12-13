#!/usr/bin/env python3
"""15-e51 leg 1c: palm_door delta split by the sprite alpha map (holes vs weave vs frame)."""
import json, sys
import numpy as np
from PIL import Image
Image.MAX_IMAGE_PIXELS = None
sys.path.insert(0, "/home/z/my-project/scripts")
from cage_ae_mirror_e50 import load, MARGIN

a = np.asarray(Image.open('/tmp/gv50/report0/atlas-dump-263/minecraft_textures_atlas_blocks.png_0.png'))
sprite = a[2606:2622, 3186:3202]  # palm_door_bottom
alpha = sprite[..., 3]
holes = alpha < 8  # the see-through weave holes
recs = [r for r in json.load(open("/tmp/gv50/palm_dissection.json")) if r and r["v"] == "RED"]
recs.sort(key=lambda r: -r["ae_join"])

print(f"sprite: holes {int(holes.sum())}/256 texels")
print(f"{'state':64s} {'ae':>7} {'hole_ae/px':>10} {'weave_ae/px':>11} {'frame_ae/px':>11} {'hole_dRGB':>16}")
for r in recs[:8]:
    p = r["crop"]
    t, o = load(p + "_truth.png"), load(p + "_ours.png")
    sc = r["scale"] if r["norm"] else 1.0
    oo = np.roll(np.roll(np.clip(o * sc, 0, 255), r["dy"], axis=0), r["dx"], axis=1)
    d3 = (t - oo)[MARGIN:-MARGIN, MARGIN:-MARGIN]
    ad = np.abs(d3).sum(axis=2)
    tl = t[MARGIN:-MARGIN, MARGIN:-MARGIN].mean(axis=2)
    # the face occupies the crop centre; map the 16x16 sprite onto the face span.
    # the face ~ the crop's inner 40px window maps to the 16 texels; nearest-neighbour
    # classification: sample the sprite at (row % 16, col % 16) per pixel is wrong (the
    # face is ~60px not 40) — instead classify by structure: the frame = the bright
    # columns (tl>=150), the weave = the rest; the holes = the sprite's alpha map
    # resampled to the crop via the face span found from the truth's own frame edges.
    # HONEST proxy: frame = tl>=150; the remainder = weave+holes; the holes' share
    # comes from the sprite (33%) scaled by the weave area.
    frame = tl >= 150
    rest = ~frame
    hole_share = holes.sum() / 256.0
    hole_px = rest.sum() * hole_share
    weave_px = rest.sum() * (1 - hole_share)
    rgbm = d3[rest].mean(axis=0).round(1)
    print(f"{r['state']:64s} {r['ae_join']:7d} {ad[rest].sum() / max(1, hole_px):10.1f} {ad[rest].sum() / max(1, weave_px):11.1f} {ad[frame].sum() / max(1, frame.sum()):11.1f} {str(rgbm):>16}")
