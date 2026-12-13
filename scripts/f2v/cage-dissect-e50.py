#!/usr/bin/env python3
"""15-e50 THE CAGE DISSECTION INSTRUMENT — the supplementaries:cage family's
structural read (the baked-edge phase lottery).

Pipeline (each stage named, each receipt printed):
  1. POPULATION    — the family's rows off the landing flight's verdict +
                     join reports (47 RED / 17 GREEN / 64 skipped; the ae
                     64520..146149, mean 98327, median 91287; facing=north
                     RED at EVERY light level — the gate straddle, the
                     defect uniform, the axes NOT the mechanism).
  2. AE MIRROR     — the byte-exact reproduction of gallery-diff.py's
                     best_ae (raw + the joint-luma normalisation over the
                     +-6 shift at the 8px border margin) on the flight's own
                     crops; the receipt = the join's ae value reproduced
                     exactly (103879 / shift [1,-1] / scale 0.96 on the
                     sample row).
  3. BAND DISSECT  — the ae mass per truth-luma band: the top band
                     (luma>=150) carries 40.8% of the ae at 168.5 ae/px
                     (the bright edge lines), the mid band (30-80) 47.9%
                     at 42.8 ae/px over 69% of the window (the fog floor).
  4. BAR PROFILE   — the per-bar signed deltas alternate sign across the
                     bars (+69/-44/+34/-69/+171/-170 on the sample) with
                     some bars byte-matched (+-2) — the per-cell phase.
  5. FOG TEST      — the background delta's highpass vs lowpass energy:
                     the hp dominates (57.9 vs 46.5 at light 0) — the fog
                     rides texel-scale noise, not a smooth grade.
  6. GLOW AXIS     — the truth's background luma is FLAT (~52-70) across
                     the whole light_level ladder — the cage's own emission
                     axis does NOT drive the crop's background; the glow
                     hypothesis REFUTED.
  7. LIGHT REPLICA — the .light pair at each cage cell vs both legs' bar
                     brightness: the same world cell (0,-60,9) with the
                     same pair (8,15) carries ae 65253..137522 across four
                     states; the light replication is faithful, the ae
                     variance rides the phase, not the light.
  8. THE LAW       — THE BAKED-EDGE PHASE LOTTERY: the capture bakes the
                     truth's own rasterized sub-pixel wall-edge lines into
                     the tile (the cage's 0.04-unit walls render as 1px
                     bright lines in the truth's frame at ~200-212 luma,
                     saturated); the entity transform re-samples them at
                     the replay's own phase per cell — ours' line
                     brightness swings 93..213 per cell; every wall edge
                     flips its nearest texel per cell; the 0.04-unit walls
                     straddle the fragment grid (0.15px rendered width).
                     Three standing laws converge: the e47 wrong-surface
                     law (a sprite bake hits the whole face), the e48
                     sheet-display indirection (the mask cannot name which
                     sheet texels render which crop pixels), the e49 phase
                     lottery (a 1e-3px vertex-path difference flips the
                     nearest texel at boundary fragments). The cage adds
                     its own aggravation: the bright lines ride IN the
                     tile (the capture's own rasterization), so the
                     bake-and-replay route carries the defect itself.
                     STRUCTURAL for the display path; no tile/bake route
                     repairs it; the fix would need the render's own
                     frame calibration.

Usage:
  python3 cage-dissect-e50.py <verdict-dir> <shard-report-dirs...>
  (verdict-dir = the unpacked gallery-verdict artifact; shard-report-dirs =
   the unpacked gallery-report-{7,8,9} artifacts; crops read from the
   diff-* dirs inside them.)
"""
import glob
import json
import os
import re
import statistics
import sys

import numpy as np
from PIL import Image

ALIGN = 6
MARGIN = 8


# ---- stage 2: the certified best_ae mirror (gallery-diff.py byte-exact) ----

def aligned_ae(a, b, margin=MARGIN):
    best = (None, 0, 0)
    bestv = None
    for dy in range(-ALIGN, ALIGN + 1):
        for dx in range(-ALIGN, ALIGN + 1):
            oo = np.roll(np.roll(b, dy, axis=0), dx, axis=1)
            v = int(np.abs(a[margin:-margin, margin:-margin]
                           - oo[margin:-margin, margin:-margin]).sum())
            if bestv is None or v < bestv:
                bestv, best = v, (dx, dy)
    return bestv, best[0], best[1]


def normalize_luma(a, b):
    la = a.mean(axis=2)
    lb = b.mean(axis=2)
    m = (la < 200) & (lb < 200)
    if int(m.sum()) < 50:
        return b, 1.0
    am = float(np.median(la[m]))
    bm = float(np.median(lb[m]))
    if bm < 1.0:
        return b, 1.0
    scale = max(0.6, min(1.6, am / bm))
    return np.clip(b * scale, 0, 255), scale


def best_ae(a, b):
    v_raw, dxr, dyr = aligned_ae(a, b)
    cn, scale_n = normalize_luma(a, b)
    v_norm, dxn, dyn = aligned_ae(a, cn)
    best = (v_raw, dxr, dyr, False, scale_n)
    if v_norm < best[0]:
        best = (v_norm, dxn, dyn, True, scale_n)
    v, dx, dy, nu, sc = best
    return {"v": int(v), "dx": int(dx), "dy": int(dy), "luma_norm": nu,
            "luma_scale": round(float(sc), 3)}


def load(p):
    return np.asarray(Image.open(p).convert("RGB")).astype(int)


# ---- stage 1: population ----

def population(shard_dirs):
    rows = []
    for d in shard_dirs:
        for jf in sorted(glob.glob(os.path.join(d, "join-supplementaries-p*.json"))):
            j = json.load(open(jf))
            for r in j.get("rows", []):
                if "cage" in r.get("state", "") and r.get("verdict") in ("RED", "GREEN"):
                    r["_shard"] = os.path.basename(d)
                    rows.append(r)
    reds = [r for r in rows if r["verdict"] == "RED"]
    greens = [r for r in rows if r["verdict"] == "GREEN"]
    aes = [r["ae"] for r in reds]
    print(f"population: {len(rows)} rows, RED {len(reds)} GREEN {len(greens)}")
    if aes:
        print(f"  RED ae n={len(aes)} min={min(aes)} max={max(aes)} "
              f"mean={statistics.mean(aes):.0f} median={statistics.median(aes):.0f}")
    north_red = [r for r in reds if "facing=north" in r["state"]]
    lvs = sorted(int(re.search(r"light_level=(\d+)", r["state"]).group(1)) for r in north_red)
    print(f"  facing=north RED light ladder: {lvs}")
    return rows


def crop_path(r):
    pg = r["page"]
    return os.path.join(os.path.dirname(jf_root(r)), f"diff-{pg.replace('gallery-', '')}",
                        f"{pg}_c{r['col']}_r{r['row']}")


def jf_root(r):
    return r["_shard"]


# ---- stage 3/4: band dissect + bar profile ----

def dissect(rows, shard_root):
    out = []
    for r in rows:
        pg = r["page"]
        base = os.path.join(shard_root, r["_shard"], f"diff-{pg.replace('gallery-', '')}",
                            f"{pg}_c{r['col']}_r{r['row']}")
        tp, op = base + "_truth.png", base + "_ours.png"
        if not os.path.exists(tp):
            continue
        t, o = load(tp), load(op)
        m = best_ae(t, o)
        sc = m["luma_scale"] if m["luma_norm"] else 1.0
        oo = np.roll(np.roll(np.clip(o * sc, 0, 255), m["dy"], axis=0), m["dx"], axis=1)
        d = t[MARGIN:-MARGIN, MARGIN:-MARGIN] - oo[MARGIN:-MARGIN, MARGIN:-MARGIN]
        tl = t[MARGIN:-MARGIN, MARGIN:-MARGIN].mean(axis=2)
        ad = np.abs(d).sum(axis=2)
        rec = {"state": r["state"], "v": r["verdict"], "ae_join": r["ae"],
               "ae_mirror": m["v"], "dx": m["dx"], "dy": m["dy"], "scale": m["luma_scale"],
               "norm": m["luma_norm"], "crop": tp[:-10]}
        for bn, bm in (("dark<30", tl < 30), ("mid30-80", (tl >= 30) & (tl < 80)),
                       ("hi80-150", (tl >= 80) & (tl < 150)), ("top>=150", tl >= 150)):
            rec[bn] = (int(bm.sum()), round(float(ad[bm].sum()), 0)) if bm.sum() else (0, 0.0)
        out.append(rec)
    return out


def bands(recs):
    ok = [r for r in recs if r]
    reds = [r for r in ok if r["v"] == "RED"]
    tot = sum(r[b][1] for r in reds for b in ("dark<30", "mid30-80", "hi80-150", "top>=150"))
    print(f"band dissect over {len(reds)} RED rows:")
    for bn in ("dark<30", "mid30-80", "hi80-150", "top>=150"):
        n = sum(r[bn][0] for r in reds)
        a = sum(r[bn][1] for r in reds)
        if n:
            print(f"  {bn:10s} px={n:7d} ae={a:10.0f} ae/px={a / n:6.1f} share={100 * a / max(1, tot):.1f}%")


def bar_profile(recs, n=3):
    from scipy.signal import convolve2d
    print("bar profile (per-bar signed mean delta, truth vs scaled-ours):")
    for r in recs[:n]:
        if not r:
            continue
        t, o = load(r["crop"] + "_truth.png"), load(r["crop"] + "_ours.png")
        sc = r["scale"] if r["norm"] else 1.0
        oo = np.roll(np.roll(np.clip(o * sc, 0, 255), r["dy"], axis=0), r["dx"], axis=1)
        dc = (t - oo).sum(axis=2)[MARGIN:-MARGIN, MARGIN:-MARGIN]
        tl = t[MARGIN:-MARGIN, MARGIN:-MARGIN].mean(axis=2)
        bright = (tl < 60).mean(axis=0) < 0.5
        runs = []
        i = 0
        while i < len(bright):
            if bright[i]:
                j = i
                while j < len(bright) and bright[j]:
                    j += 1
                runs.append((i, j)); i = j
            else:
                i += 1
        deltas = [round(float(dc[:, a:b].mean()), 1) for a, b in runs]
        print(f"  {r['state']} bars={len(runs)} widths={[b - a for a, b in runs]} deltas={deltas}")


# ---- stage 5/6/7: fog, glow, light replication ----

def fog_glow_light(recs, mesh_dir):
    from scipy.signal import convolve2d
    print(f"{'state':62s} {'ae':>7} {'world':>15s} {'pair':>7} {'Tbar':>6} {'Obar':>6} {'bg_hp':>6} {'bg_lo':>6} {'bgRGB':>18}")
    for r in sorted([x for x in recs if x], key=lambda x: x["ae_join"]):
        pg = r["crop"].split("/")[-1].rsplit("_c", 1)[0]
        col = int(r["crop"].rsplit("_c", 1)[1].split("_")[0])
        row = int(r["crop"].rsplit("_r", 1)[1].split("_")[0])
        ctx = os.path.join(mesh_dir, "scenes", pg + ".ctx.tsv")
        light = os.path.join(mesh_dir, "scenes", pg + ".light")
        if not os.path.exists(ctx):
            continue
        lines = open(ctx).read().splitlines()
        idx = row + col
        if idx >= len(lines):
            continue
        x, y, z, h = lines[idx].split("\t")
        pair = None
        for ln in open(light):
            c = ln.split("\t")
            if len(c) >= 5 and c[0] == x and c[1] == y and c[2] == z:
                pair = (int(c[3]), int(c[4])); break
        t, o = load(r["crop"] + "_truth.png"), load(r["crop"] + "_ours.png")
        sc = r["scale"] if r["norm"] else 1.0
        oo = np.roll(np.roll(np.clip(o * sc, 0, 255), r["dy"], axis=0), r["dx"], axis=1)
        d3 = (t - oo)[MARGIN:-MARGIN, MARGIN:-MARGIN]
        tl = t[MARGIN:-MARGIN, MARGIN:-MARGIN].mean(axis=2)
        bar = tl >= 110
        bg = ~bar
        if bar.sum() < 10 or bg.sum() < 30:
            continue
        dsum = d3.sum(axis=2) * bg
        lo = convolve2d(dsum, np.ones((3, 3)) / 9.0, mode="same", boundary="symm")
        hp = dsum - lo
        rgbm = d3[bg].mean(axis=0).round(1)
        print(f"{r['state']:62s} {r['ae_join']:7d} ({x:>3},{y:>4},{z:>2}) {str(pair):>7} "
              f"{tl[bar].mean():6.1f} {oo[MARGIN:-MARGIN, MARGIN:-MARGIN].mean(axis=2)[bar].mean():6.1f} "
              f"{np.abs(hp)[bg].mean():6.1f} {np.abs(lo)[bg].mean():6.1f} {str(rgbm):>18}")


def main():
    args = sys.argv[1:]
    if len(args) < 2:
        print(__doc__)
        sys.exit(2)
    verdict_dir, shard_roots = args[0], args[1:]
    # shard dirs: the unpacked gallery-report-N dirs
    shard_dirs = []
    for root in shard_roots:
        shard_dirs += sorted(glob.glob(os.path.join(root, "join-supplementaries-p*.json"))) and [root]
    rows = population(shard_roots)
    # shard tag per row already set; dissection needs per-row shard root
    shard_root = os.path.dirname(os.path.dirname(shard_roots[0])) if False else None
    # resolve crops: rows carry _shard = basename of the report dir
    recs = []
    for r in rows:
        pg = r["page"]
        for root in shard_roots:
            cand = os.path.join(root, f"diff-{pg.replace('gallery-', '')}",
                                f"{pg}_c{r['col']}_r{r['row']}_truth.png")
            if os.path.exists(cand):
                t, o = load(cand[:-10] + "_truth.png"), load(cand[:-10] + "_ours.png")
                m = best_ae(t, o)
                sc = m["luma_scale"] if m["luma_norm"] else 1.0
                oo = np.roll(np.roll(np.clip(o * sc, 0, 255), m["dy"], axis=0), m["dx"], axis=1)
                d = t[MARGIN:-MARGIN, MARGIN:-MARGIN] - oo[MARGIN:-MARGIN, MARGIN:-MARGIN]
                tl = t[MARGIN:-MARGIN, MARGIN:-MARGIN].mean(axis=2)
                ad = np.abs(d).sum(axis=2)
                rec = {"state": r["state"], "v": r["verdict"], "ae_join": r["ae"],
                       "ae_mirror": m["v"], "dx": m["dx"], "dy": m["dy"],
                       "scale": m["luma_scale"], "norm": m["luma_norm"],
                       "crop": cand[:-10]}
                for bn, bm in (("dark<30", tl < 30), ("mid30-80", (tl >= 30) & (tl < 80)),
                               ("hi80-150", (tl >= 80) & (tl < 150)), ("top>=150", tl >= 150)):
                    rec[bn] = (int(bm.sum()), round(float(ad[bm].sum()), 0)) if bm.sum() else (0, 0.0)
                recs.append(rec)
                break
    mism = [x for x in recs if abs(x["ae_mirror"] - x["ae_join"]) > 2]
    print(f"ae mirror: {len(recs)} crops, mismatches vs join: {len(mism)}")
    bands(recs)
    bar_profile(recs, n=3)
    if len(args) >= 3:
        fog_glow_light(recs, args[2])
    else:
        fog_glow_light(recs, os.environ.get("CAGE_MESH_DIR", "/tmp/gv50/meshes/seed-pack"))
    print(__doc__.split("Usage:")[0].split("  8. THE LAW")[1].strip()[:1200])


if __name__ == "__main__":
    main()
