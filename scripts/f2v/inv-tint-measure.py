#!/usr/bin/env python3
"""THE INV-LANE TINT MEASUREMENT (the 14-e303 instrument).

Solves the per-channel truth/ours ratio for the diag-inv RED slots, from the
#659 screenshots, using the calibrated slot geometry (the CI's own default
inv-diff math) and tint-calibrate.py's solver (imported, not copied).

Mask design (GUI-specific, measured here): the slot crop's background is the
panel chrome — uniform gray, identical on both legs, ratio 1.0. The wall
lane's content_mask only kills blue sky + the luma window, so the gray votes
and drags the median toward 1.0. The GUI mask adds: pixels whose OURS value
is within TOL of the crop's modal color AND whose TRUTH is within TOL of the
TRUTH crop's modal color are background (the two legs' chrome matches; the
item sprite pixels deviate on at least one leg).

Usage: inv-tint-measure.py [--page ns:p ...] [--out report.json]
"""
import argparse
import json
import pathlib
import sys
from collections import Counter, defaultdict

import numpy as np
from PIL import Image

sys.path.insert(0, "/home/z/my-project/c-imagine/scripts/f2v")
import importlib.util as _ilu

_tc_path = pathlib.Path("/home/z/my-project/c-imagine/scripts/f2v/tint-calibrate.py")
_tc_spec = _ilu.spec_from_file_location("tint_calibrate", _tc_path)
tc = _ilu.module_from_spec(_tc_spec)
_tc_spec.loader.exec_module(tc)

LOW_SIGNAL = tc.LOW_SIGNAL
MIN_CONTENT_PX = 40

# the CI's inv-diff geometry (defaults: scale 3, centered panel)
W, H = 1280, 720
PANEL_W, PANEL_H = 176, 166
SLOT_PITCH, SLOT_SIZE = 18, 16
HOTBAR_Y, MAIN_ROWS_Y = 142, (84, 102, 120)
GUI_SCALE = 3
X0 = (W - PANEL_W * GUI_SCALE) // 2
Y0 = (H - PANEL_W * GUI_SCALE) // 2  # same math as inv-diff (panel height)
# inv-diff's y0 default: (H - PANEL_H*3)//2 — keep theirs
Y0 = (H - PANEL_H * GUI_SCALE) // 2

ROOT = pathlib.Path("/tmp/gal659")  # overridden by --root
REP = ROOT / "report-all"
META = ROOT / "meta-all"
SHOTS_T = ROOT / "truth-shots-0"
SHOTS_O = ROOT / "ours-shots-0/ours-shots"


def slot_boxes(gui_scale=GUI_SCALE, x0=X0, y0=Y0):
    boxes = []
    for ry in list(MAIN_ROWS_Y) + [HOTBAR_Y]:
        for c in range(9):
            cx = x0 + (8 + c * SLOT_PITCH + SLOT_SIZE // 2) * gui_scale
            cy = y0 + (ry + SLOT_SIZE // 2) * gui_scale
            half = SLOT_SIZE * gui_scale * 0.92 / 2
            boxes.append((int(cx - half), int(cy - half),
                          int(cx + half), int(cy + half)))
    return boxes


def slot_name(i):
    return f"inventory.{i}" if i < 27 else f"hotbar.{i - 27}"


def inv_manifest(ns, page):
    hits = sorted(META.glob(f"**/srv-wall/c-imagine/scenes/gallery-inv-{ns}-p{page}.tsv"))
    if not hits:
        return {}
    fill = {}
    for line in hits[0].read_text().splitlines()[1:]:
        if not line.strip():
            continue
        slot, item = line.split("\t")[:2]
        fill[slot] = item
    return fill


def gui_mask(ours: np.ndarray, truth: np.ndarray, tol=14):
    """Background = the GUI chrome: the panel/slot gray is a FIXED color
    (measured (136,136,136) across the inv pages — the slot sprite bg), so
    the mask is a fixed near-gray band, not a per-crop modal: the sprite-
    filling slots (bush/bramble_leaves) have the sprite as their modal color
    and a modal mask eats the subject."""
    gray_o = (np.abs(ours[..., 0] - ours[..., 1]) <= 6) \
        & (np.abs(ours[..., 1] - ours[..., 2]) <= 6) \
        & (ours[..., 0] >= 120) & (ours[..., 0] <= 152)
    gray_t = (np.abs(truth[..., 0] - truth[..., 1]) <= 6) \
        & (np.abs(truth[..., 1] - truth[..., 2]) <= 6) \
        & (truth[..., 0] >= 120) & (truth[..., 0] <= 152)
    return ~(gray_o | gray_t)


def solve(truth, ours, shift=(0, 0)):
    dx, dy = shift
    o = np.roll(np.roll(ours, -dy, axis=0), -dx, axis=1)
    m = gui_mask(o, truth)
    luma_ok = (o.mean(axis=2) >= LOW_SIGNAL) & (o.mean(axis=2) <= 250) \
        & (truth.mean(axis=2) >= LOW_SIGNAL) & (truth.mean(axis=2) <= 250)
    m &= luma_ok
    n = int(m.sum())
    if n < MIN_CONTENT_PX:
        return None
    with np.errstate(divide="ignore", invalid="ignore"):
        ratio = truth[m] / np.maximum(o[m], 1.0)
    r = np.nanmedian(ratio, axis=0)
    if not np.all(np.isfinite(r)) or np.any(r <= 0) or np.any(r > 4.0):
        return None
    luma = ratio.mean(axis=1)
    med = float(np.median(luma))
    mad = float(np.median(np.abs(luma - med)))
    return r, n, mad


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--page", action="append", default=[],
                    help="ns:p (repeatable); default = every diag-inv p0 page with shots")
    ap.add_argument("--root", default="/tmp/gal659",
                    help="the extraction root: report-all/ + meta-all/ + "
                         "truth-shots-0/ + ours-shots-0/ours-shots/ (the "
                         "#659 artifact layout)")
    ap.add_argument("--out", default="/tmp/gal659/inv-tint-measure.json")
    ap.add_argument("--floor", type=float, default=None,
                    help="the luma signal floor override (the dark-sprite "
                         "slots solve at 12; the default keeps the wall "
                         "lane's 40)")
    args = ap.parse_args()
    global REP, META, SHOTS_T, SHOTS_O
    ROOT = pathlib.Path(args.root)
    REP = ROOT / "report-all"
    META = ROOT / "meta-all"
    SHOTS_T = ROOT / "truth-shots-0"
    SHOTS_O = ROOT / "ours-shots-0/ours-shots"
    if args.floor is not None:
        global LOW_SIGNAL
        LOW_SIGNAL = args.floor

    pages = args.page or []
    if not pages:
        for f in sorted(REP.glob("diag-inv-*-p0.json")):
            pages.append(f.stem[len("diag-inv-"):-3])
    results = []
    for pg in pages:
        ns, page = pg.rsplit(":", 1) if ":" in pg else pg.rsplit("-", 1)
        tf = SHOTS_T / f"gal-inv-{ns}{page}.png"
        of = SHOTS_O / f"ours-gal-inv-{ns}{page}.png"
        if not tf.exists() or not of.exists():
            print(f"skip {ns} p{page}: shots missing ({tf.exists()=},{of.exists()=})")
            continue
        truth = np.asarray(Image.open(tf).convert("RGB")).astype(float)
        ours = np.asarray(Image.open(of).convert("RGB")).astype(float)
        fill = inv_manifest(ns, page)
        dj = json.loads((REP / f"diag-inv-{ns}-p{page}.json").read_text())
        if dj["verdict"] != "RED":
            print(f"{ns} p{page}: GREEN, skip")
            continue
        boxes = slot_boxes()
        for s in dj["slots"]:
            if s["verdict"] != "RED":
                continue
            i = int(s["slot"].split(".")[1])
            box = boxes[i]
            t = truth[box[1]:box[3], box[0]:box[2]]
            o = ours[box[1]:box[3], box[0]:box[2]]
            cal = s.get("calibration", {})
            shift = tuple(cal.get("best_shift") or (0, 0))
            sol = solve(t, o, (0, 0))
            sol_s = solve(t, o, shift) if shift != (0, 0) else None
            row = {
                "ns": ns, "page": page, "slot": s["slot"],
                "item": fill.get(s["slot"], "?UNFILLED?"), "ae": s["ae"],
                "ratio": [round(float(x), 4) for x in sol[0]] if sol else None,
                "n": sol[1] if sol else 0, "mad": round(sol[2], 4) if sol else None,
                "ratio_shift": [round(float(x), 4) for x in sol_s[0]] if sol_s else None,
                "n_shift": sol_s[1] if sol_s else 0,
                "mad_shift": round(sol_s[2], 4) if sol_s else None,
            }
            results.append(row)
            r = row["ratio"]
            print(f"{ns}:p{page} {s['slot']:>13} ae={s['ae']:>7} n={row['n']:>4} "
                  f"ratio={r} mad={row['mad']} item={row['item'][:40]}")
    out = pathlib.Path(args.out)
    out.write_text(json.dumps(results, indent=1))
    print(f"\n{len(results)} rows -> {out}")

    # the systemic check: median ratio across all solved rows
    sols = [r for r in results if r["ratio"]]
    if sols:
        arr = np.array([r["ratio"] for r in sols])
        med = np.median(arr, axis=0)
        print(f"=== median ratio over {len(sols)} solved RED slots: "
              f"R={med[0]:.4f} G={med[1]:.4f} B={med[2]:.4f} ===")
        # spread: per-item clustering
        by_item = defaultdict(list)
        for r in sols:
            by_item[r["item"]].append(r["ratio"])
        print("per-item medians (top 30 by rows):")
        for item, rs in sorted(by_item.items(), key=lambda kv: -len(kv[1]))[:30]:
            a = np.array(rs)
            m = np.median(a, axis=0)
            print(f"  {item[:48]:<50} n={len(rs)} R={m[0]:.3f} G={m[1]:.3f} B={m[2]:.3f}")


if __name__ == "__main__":
    sys.exit(main())
