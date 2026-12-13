#!/usr/bin/env python3
"""15-e51 leg 1: palm_door population + certified-mirror dissection (measure-only, no push)."""
import glob
import json
import os
import re
import statistics
import sys

import numpy as np

sys.path.insert(0, "/home/z/my-project/scripts")
from cage_ae_mirror_e50 import best_ae, load, MARGIN

FAM = "palm_door"
rows = []
for d in ("report0", "report7", "report8", "report9"):
    for jf in sorted(glob.glob(f"/tmp/gv50/{d}/join-biomesoplenty-p*.json")):
        j = json.load(open(jf))
        for r in j.get("rows", []):
            if FAM in r.get("state", "") and r.get("verdict") in ("RED", "GREEN"):
                r["_shard"] = d
                rows.append(r)
reds = [r for r in rows if r["verdict"] == "RED"]
greens = [r for r in rows if r["verdict"] == "GREEN"]
print(f"palm_door join rows: {len(rows)} RED {len(reds)} GREEN {len(greens)}")
if reds:
    aes = [r["ae"] for r in reds]
    print(f"RED ae n={len(aes)} min={min(aes)} max={max(aes)} mean={statistics.mean(aes):.0f} median={statistics.median(aes):.0f}")
# axes
from collections import Counter
ax = Counter()
for r in reds:
    m = re.match(r"biomesoplenty:palm_door\[([^\]]*)\]", r["state"])
    if m:
        ax[tuple(sorted(tuple(kv.split("=")) for kv in m.group(1).split(",")))] += 1
print("distinct red states:", len(ax))
for k, c in sorted(ax.items(), key=lambda x: -x[1])[:6]:
    print("  ", dict(k), c)
# dissection
out = []
for r in rows:
    pg = r["page"]
    base = f"/tmp/gv50/{r['_shard']}/diff-{pg.replace('gallery-', '')}/{pg}_c{r['col']}_r{r['row']}"
    if not os.path.exists(base + "_truth.png"):
        continue
    t, o = load(base + "_truth.png"), load(base + "_ours.png")
    m = best_ae(t, o)
    sc = m["luma_scale"] if m["luma_norm"] else 1.0
    oo = np.roll(np.roll(np.clip(o * sc, 0, 255), m["dy"], axis=0), m["dx"], axis=1)
    d = t[MARGIN:-MARGIN, MARGIN:-MARGIN] - oo[MARGIN:-MARGIN, MARGIN:-MARGIN]
    tl = t[MARGIN:-MARGIN, MARGIN:-MARGIN].mean(axis=2)
    ad = np.abs(d).sum(axis=2)
    rec = {"state": r["state"], "v": r["verdict"], "ae_join": r["ae"], "ae_mirror": m["v"],
           "dx": m["dx"], "dy": m["dy"], "scale": m["luma_scale"], "norm": m["luma_norm"],
           "crop": base, "shard": r["_shard"]}
    for bn, bm in (("dark<30", tl < 30), ("mid30-80", (tl >= 30) & (tl < 80)),
                   ("hi80-150", (tl >= 80) & (tl < 150)), ("top>=150", tl >= 150)):
        rec[bn] = (int(bm.sum()), round(float(ad[bm].sum()), 0)) if bm.sum() else (0, 0.0)
    out.append(rec)
mism = [x for x in out if abs(x["ae_mirror"] - x["ae_join"]) > 2]
print(f"mirror: {len(out)} crops, mismatches {len(mism)}")
json.dump(out, open("/tmp/gv50/palm_dissection.json", "w"), indent=1)
# bands over REDs
sel = [x for x in out if x["v"] == "RED"]
if sel:
    tot = sum(x[b][1] for x in sel for b in ("dark<30", "mid30-80", "hi80-150", "top>=150"))
    for bn in ("dark<30", "mid30-80", "hi80-150", "top>=150"):
        n = sum(x[bn][0] for x in sel); a = sum(x[bn][1] for x in sel)
        if n:
            print(f"  {bn:10s} px={n:6d} ae={a:9.0f} ae/px={a / n:6.1f} share={100 * a / max(1, tot):.1f}%")
