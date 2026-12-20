#!/usr/bin/env python3
"""15-e67 THE ITEM-CHANNEL SAMPLING BATTERY'S OFFLINE AE JUDGE — the ae per
the ladder's own law (the e66 next-legs pre-registration's judge leg;
widened 15-e70 by the ramp-alignment battery's own arm table).

THE LAW (the e52 discipline verbatim): the probe crops re-diff against the
flight's own truth crops through THE JOIN'S OWN CODE imported verbatim
(gallery-diff.py's crop_cell + best_ae — zero port drift). The truth crops
ride the flight's own report artifact (gallery-report-8's
diff-item-create-p8/<cell>_truth.png — the join's own crop of the truth
shot); the probe crops ride the ours s0 probe step's shots
(probe-item-<mesh>-<variant>-a1.png, the stable pair-diff quadruplet a1/a2
display-present, b1/b2 after the kill — the e30l protocol).

THE READ (per mesh, per variant):
  ae        best_ae(truth_crop, probe_crop) — the join's own
            hypothesis-set metric (raw / median-normalised / mode / fit,
            the min() law); the shift + the luma flags ride along.
  self_ae   best_ae(a1_crop, a2_crop) — the pair stability (a large
            self_ae names the time-varying cell honestly).
  own_px    |a1 - b1| dark-delta presence — the display's own pixels (the
            background pair names the honestly-empty shots).

THE VERDICT: per mesh the variants ranked by ae; the class receipt names
whether a route moved the cell (the sampling class lands) and which route
carries it (the face-tile / the screen-density / the mip-class), or the
ctl-equivalence (the staging's own bias = the standing read, the channel
dead on this axis). The judge NEVER gates — the battery is report-only.

Usage:
  item-sampling-verdict-e67.py --shots <dir> --truth-crops <dir> \
      [--diff-dir diff-item-create-p8] --out <json> [--selftest]

  --shots       the ours s0 probe shots dir (the ours-shots artifact)
  --truth-crops the extracted report dir carrying diff-item-create-p8/
                (the gallery-report-8 artifact's join crops)
"""
import argparse
import importlib.util
import json
import os
import sys

import numpy as np
from PIL import Image

# THE JOIN'S OWN CODE (the e52 zero-port-drift law): gallery-diff.py
# imported verbatim from the repo tree relative to this script.
_HERE = os.path.dirname(os.path.abspath(__file__))
_GD = os.path.join(_HERE, "..", "cimscene", "gallery-diff.py")
_spec = importlib.util.spec_from_file_location("gallery_diff_join", _GD)
gd = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(gd)

# THE FOUR P8 ITEM REDS (the e66 dig's own CELLS table — the same table
# item-sampling-probe-e67.py stages; the ae values ride #801 attempt 2)
CELLS = [
    ("c2r1", 2, 1, "create:train_door", 60893, "72d86b56af555317"),
    ("c1r2", 1, 2, "create:vertical_framed_glass_pane", 80476, "2665903794cc6926"),
    ("c3r4", 3, 4, "create:waxed_weathered_copper_shingle_slab", 76118, "8083fa586e4c988e"),
    ("c8r5", 8, 5, "create:wheat_flour", 62405, "4ebf8460bd55e440"),
]
# 15-e70 THE WIDENING: the ramp arm (the corrected screen-scale bake) joins
# the table; the old six re-ride as the byte-identity control.
VARIANTS = ["ctl", "ftile", "sdens4", "mip2", "bilin57", "bilin64", "ramp"]


def shot_crop(path, col, row):
    """The probe shot through the join's own crop law (the wall-plane
    projection — the item pages ride the same crop law as the blocks, the
    e66 rig)."""
    im = gd.load(path)
    crop, box = gd.crop_cell(im, col, row)
    return crop, box


def report_crop(truth_dir, diff_dir, cell):
    """The flight's own truth crop (the join's own saved crop — no
    re-cropping, zero drift). The report's cell naming:
    gallery-item-create-p8_c2_r1_truth.png."""
    c = cell  # c2r1 -> c2_r1
    named = f"gallery-item-create-p8_{c[0]}{c[1]}_{c[2]}{c[3]}_truth.png"
    p = os.path.join(truth_dir, diff_dir, named)
    if not os.path.isfile(p):
        return None, named
    im = Image.open(p).convert("RGB")
    return np.asarray(im).astype(np.int64), named


def own_px(a1, b1):
    """The display's own pixels: the dark-delta count on the a1/b1 pair
    (the funnel battery's presence law)."""
    d = np.abs(a1.astype(np.int64) - b1.astype(np.int64)).sum(axis=2)
    return int((d > 30).sum())


def judge(shots, truth_dir, diff_dir):
    out = {"battery": "15-e67 item-channel sampling",
           "judge": "gallery-diff best_ae imported verbatim (the e52 law)",
           "cells": {}, "missing": []}
    for cell, col, row, state, standing, mesh in CELLS:
        tc, named = report_crop(truth_dir, diff_dir, cell)
        if tc is None:
            out["missing"].append(named)
            continue
        per = {"state": state, "standing_ae": standing, "truth_crop": named,
               "variants": {}}
        for v in VARIANTS:
            name = f"{mesh}-{v}"
            a1p = os.path.join(shots, f"probe-item-{name}-a1.png")
            a2p = os.path.join(shots, f"probe-item-{name}-a2.png")
            b1p = os.path.join(shots, f"probe-item-{name}-b1.png")
            if not os.path.isfile(a1p):
                out["missing"].append(os.path.basename(a1p))
                continue
            a1, box = shot_crop(a1p, col, row)
            rec = {"box": list(box)}
            if tc.shape != a1.shape:
                rec["error"] = f"crop shape {a1.shape} vs truth {tc.shape}"
            else:
                res = gd.best_ae(tc, a1)
                rec["ae"] = res["v"]
                rec["shift"] = [res["dx"], res["dy"]]
                rec["luma_flags"] = {k: res[k] for k in
                                     ("luma_norm", "luma_mode", "luma_fit")}
                rec["luma_scale"] = res["luma_scale"]
                rec["delta_vs_standing"] = int(res["v"]) - standing
                if os.path.isfile(a2p):
                    a2, _ = shot_crop(a2p, col, row)
                    rec["self_ae"] = gd.best_ae(a1, a2)["v"]
                if os.path.isfile(b1p):
                    b1, _ = shot_crop(b1p, col, row)
                    rec["own_px"] = own_px(a1, b1)
            per["variants"][v] = rec
        ranked = sorted(((vv["ae"], vn) for vn, vv in per["variants"].items()
                         if "ae" in vv))
        per["ranking"] = [{"variant": vn, "ae": ae} for ae, vn in ranked]
        per["winner"] = ranked[0][1] if ranked else None
        out["cells"][cell] = per
    # the class receipt: any route beating ctl by >10% of the standing ae
    moves = []
    for cell, per in out["cells"].items():
        ctl = per["variants"].get("ctl", {}).get("ae")
        for vn, vv in per["variants"].items():
            if vn == "ctl" or "ae" not in vv or ctl is None:
                continue
            if vv["ae"] < ctl * 0.9:
                moves.append(f"{cell}/{vn}: ae {ctl} -> {vv['ae']}")
    out["class_receipt"] = {
        "routes_beating_ctl_by_10pct": moves,
        "landing": ("the sampling class lands on: " + ", ".join(moves))
                   if moves else
                   "no route moved any cell beyond 10% of ctl — the sampling "
                   "class reads DEAD on the item channel at this staging "
                   "(the honest null: the ae rides the channel the variants "
                   "cannot reach — the receipt names the next dig's axis)",
    }
    return out


def selftest():
    import tempfile
    tmp = tempfile.mkdtemp(prefix="iprobe-verdict-")
    # a synthetic truth crop + the probe shots through the REAL crop law:
    # a 1280x720 canvas, the cell (2,1) painted with a known tile
    rng = np.random.default_rng(7)
    truth_tile = rng.integers(0, 255, (56, 56, 3), dtype=np.int64)

    def canvas_at(col, row, tile, dx=0, dy=0):
        im = np.zeros((720, 1280, 3), dtype=np.int64)
        crop, box = gd.crop_cell(im, col, row)
        h, w = tile.shape[:2]
        # paint the tile shifted inside the crop box (the shift = the
        # display's own placement rounding)
        x0 = box[0] + dx
        y0 = box[1] + dy
        im[y0:y0 + h, x0:x0 + w] = tile
        return im

    t_im = canvas_at(2, 1, truth_tile)
    t_pil = Image.fromarray(t_im.astype(np.uint8))
    t_pil.save(os.path.join(tmp, "probe-item-72d86b56af555317-ctl-a1.png"))
    t_pil.save(os.path.join(tmp, "probe-item-72d86b56af555317-ctl-a2.png"))
    Image.fromarray(np.zeros((720, 1280, 3), dtype=np.uint8)).save(
        os.path.join(tmp, "probe-item-72d86b56af555317-ctl-b1.png"))
    # the sdens4 variant: the SAME tile (a perfect-ae stand-in) — the judge
    # must read ae 0 + own_px 56x56
    t_pil.save(os.path.join(tmp, "probe-item-72d86b56af555317-sdens4-a1.png"))
    # the report crops dir: the join's own crop of the same canvas
    crop, _ = gd.crop_cell(t_im, 2, 1)
    os.makedirs(os.path.join(tmp, "diff-item-create-p8"))
    Image.fromarray(crop.astype(np.uint8)).save(
        os.path.join(tmp, "diff-item-create-p8",
                     "gallery-item-create-p8_c2_r1_truth.png"))
    out = judge(tmp, tmp, "diff-item-create-p8")
    c = out["cells"]["c2r1"]
    assert c["variants"]["ctl"]["ae"] == 0, c["variants"]["ctl"]
    assert c["variants"]["ctl"]["own_px"] > 3000, c["variants"]["ctl"]
    assert c["variants"]["ctl"]["self_ae"] == 0
    assert c["variants"]["sdens4"]["ae"] == 0
    assert "ftile" in out["missing"][0], out["missing"]
    assert c["winner"] in ("ctl", "sdens4")
    # the shift search: a +2px-shifted tile still aligns to ae 0
    s_im = canvas_at(2, 1, truth_tile, dx=2)
    Image.fromarray(s_im.astype(np.uint8)).save(
        os.path.join(tmp, "probe-item-72d86b56af555317-mip2-a1.png"))
    out2 = judge(tmp, tmp, "diff-item-create-p8")
    assert out2["cells"]["c2r1"]["variants"]["mip2"]["ae"] == 0, \
        out2["cells"]["c2r1"]["variants"]["mip2"]
    print("item-sampling-verdict-e67 selftest: ALL OK")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--shots", default=None)
    ap.add_argument("--truth-crops", default=None)
    ap.add_argument("--diff-dir", default="diff-item-create-p8")
    ap.add_argument("--out", default=None)
    ap.add_argument("--selftest", action="store_true")
    a = ap.parse_args()
    if a.selftest:
        selftest()
        return
    if not a.shots or not a.truth_crops or not a.out:
        ap.error("--shots, --truth-crops and --out are required without --selftest")
    out = judge(a.shots, a.truth_crops, a.diff_dir)
    with open(a.out, "w") as f:
        json.dump(out, f, indent=1)
    print(json.dumps(out["class_receipt"], indent=1))
    for cell, per in out["cells"].items():
        rank = " ".join(f"{r['variant']}={r['ae']}" for r in per["ranking"])
        print(f"  {cell} ({per['state']}, standing {per['standing_ae']}): {rank}")


if __name__ == "__main__":
    main()
