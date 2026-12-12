#!/usr/bin/env python3
"""15-e45 the AO-factor solve: per-channel truth/ours ratio on the funnel
rows' deep-shade population (the census's dark region) + the shell control.
The population laws:
  deep-shade: divergent (|d|>=8 sum-ch), truth luma < 80, ours luma > 55,
              both legs non-sky content (tint-calibrate's blue-sky drop)
  control:    divergent pixels with truth luma >= 90 (the shell/mouth band)
"""
import json, os
import numpy as np
from PIL import Image

BASE = "/tmp/gv45/report15/diff-create-p15"
FUNNEL = [
    ("gallery-create-p15_c0_r0", 88372, "north retracted (ANCHOR)"),
    ("gallery-create-p15_c4_r0", 95391, "north pushing"),
    ("gallery-create-p15_c6_r0", 95563, "north pulling"),
    ("gallery-create-p15_c0_r4", 83956, "east pushing"),
    ("gallery-create-p15_c2_r4", 90546, "east pulling"),
    ("gallery-create-p15_c10_r2", 81274, "west retracted"),
]

def luma(x):
    return 0.299 * x[:, :, 0] + 0.587 * x[:, :, 1] + 0.114 * x[:, :, 2]

rows_out = []
for stem, ae, name in FUNNEL:
    a = np.array(Image.open(f"{BASE}/{stem}_truth.png").convert("RGB")).astype(float)
    b = np.array(Image.open(f"{BASE}/{stem}_ours.png").convert("RGB")).astype(float)
    # the winning normalization is per-row; for the RATIO the raw pair is the
    # honest population (the normalizations are global scales, and the ratio
    # is computed per-pixel so a global scale cancels in the median anyway
    # only if applied to ours first — the verdict's own winner rides:
    # north rows fit k~0.63-0.66 means ours must DROP ~35%; the raw ratio
    # already carries that need. Use the RAW pair — the k_ao applies on top
    # of the replayed captured shade exactly like the fit/mode would).
    d = np.abs(a - b).sum(axis=2)
    la, lb = luma(a), luma(b)
    bluesky = ((b[:, :, 2] > b[:, :, 0] + 30) & (b[:, :, 2] > 200)) | \
              ((a[:, :, 2] > a[:, :, 0] + 30) & (a[:, :, 2] > 200))
    content = ~bluesky & (la > 10) & (lb > 10)
    deep = content & (d >= 8) & (la < 80) & (lb > 55)
    ctrl = content & (d >= 8) & (la >= 90) & (lb >= 90)
    out = {"stem": stem, "ae": ae, "state": name,
           "deep_px": int(deep.sum()), "ctrl_px": int(ctrl.sum())}
    for tag, mask in (("deep", deep), ("ctrl", ctrl)):
        if mask.sum() >= 20:
            rat = (a[mask] + 0.5) / (b[mask] + 0.5)
            out[tag] = {
                "median_r": round(float(np.median(rat[:, 0])), 3),
                "median_g": round(float(np.median(rat[:, 1])), 3),
                "median_b": round(float(np.median(rat[:, 2])), 3),
                "luma_truth_mean": round(float(la[mask].mean()), 1),
                "luma_ours_mean": round(float(lb[mask].mean()), 1),
                "ratio_luma": round(float(la[mask].mean() / lb[mask].mean()), 3),
            }
        else:
            out[tag] = None
    rows_out.append(out)

print(json.dumps(rows_out, indent=1))
med = [r["deep"]["ratio_luma"] for r in rows_out if r.get("deep")]
print("deep-population luma ratios:", med)
print("family median ratio:", round(float(np.median(med)), 3))
ctrl = [r["ctrl"]["ratio_luma"] for r in rows_out if r.get("ctrl")]
print("control (shell) ratios:", ctrl)
json.dump(rows_out, open("/tmp/gv45/ao-factor-solve.json", "w"), indent=1)
