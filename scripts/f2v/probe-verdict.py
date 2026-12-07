#!/usr/bin/env python3
"""15-e14 THE SIGN-PROBE VERDICT (report-only, never a gate).

Reads the probe band shot (the 15-e14 harness probe: seven hanging-sign
mesh variations placed by gallery-farmersdelight-p999) and measures the
ABOVE-BOARD dark presence per cell — the chain-arch pixels the class loses.

The receipt: diag-probe-sign.json — per variant the board blob's geometry,
the above-board dark pixel count, and the PRESENT/ABSENT verdict, plus the
class table (which variation restores the chains = the mechanism's name).

Usage:
  probe-verdict.py --shot probe-sign.png --manifest gallery-farmersdelight-p999.tsv
                   [--out diag-probe-sign.json]

The cell location is content-calibrated (no rig constants): the boards are
the seven large dark blobs; the cells sort left-to-right matching the
manifest's ascending x. The above-board band = the blob's top edge minus
0.75 of the blob's height (the chains region y10..16 = 0.6 of the block
above the board top y10, padded).
"""
import argparse
import json
import sys

from PIL import Image

VARIANTS = ["ctl", "zbox", "yin", "uvfull", "uvopaque", "down", "xshift"]

# the sky test: the wall band's background (the walk's sky + the room's
# light blue) — a pixel is "content" when it is not sky-blue and not the
# white wall glow
def is_dark(px):
    r, g, b = px[0], px[1], px[2]
    # sky: strong blue dominance (b > r + 30 and b > 170)
    if b > 170 and b > r + 30:
        return False
    # light gray/white glow
    if r > 200 and g > 200 and b > 200:
        return False
    return (r + g + b) / 3 < 150


def blobs(mask, min_px=200):
    """4-connected components of the dark mask, as bounding boxes."""
    h = len(mask)
    w = len(mask[0])
    seen = [[False] * w for _ in range(h)]
    out = []
    for y0 in range(h):
        for x0 in range(w):
            if not mask[y0][x0] or seen[y0][x0]:
                continue
            stack = [(x0, y0)]
            seen[y0][x0] = True
            xs, ys, n = [x0], [y0], 0
            while stack:
                x, y = stack.pop()
                n += 1
                xs.append(x); ys.append(y)
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < w and 0 <= ny < h and mask[ny][nx] and not seen[ny][nx]:
                        seen[ny][nx] = True
                        stack.append((nx, ny))
            if n >= min_px:
                out.append({
                    "px": n,
                    "x0": min(xs), "x1": max(xs),
                    "y0": min(ys), "y1": max(ys),
                })
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--shot", required=True)
    ap.add_argument("--manifest", required=True)
    ap.add_argument("--out", default="diag-probe-sign.json")
    ap.add_argument("--min-px", type=int, default=400)
    args = ap.parse_args()

    im = Image.open(args.shot).convert("RGB")
    w, h = im.size
    px = im.load()
    mask = [[is_dark(px[x, y]) for x in range(w)] for y in range(h)]

    bs = [b for b in blobs(mask, args.min_px) if b["y1"] - b["y0"] > 40]
    bs.sort(key=lambda b: b["x0"])
    if len(bs) != 7:
        print(f"probe-verdict: WARNING {len(bs)} board blobs found (want 7) — "
              f"the receipt names them, the verdict stays honest", file=sys.stderr)

    receipt = {
        "shot": args.shot,
        "size": [w, h],
        "blobs": len(bs),
        "cells": [],
        "class": None,
    }
    for i, b in enumerate(bs[:7]):
        name = VARIANTS[i] if i < len(VARIANTS) else f"cell{i}"
        bh = b["y1"] - b["y0"]
        # the above-board band: STRICTLY ABOVE the board's top edge (the
        # chains arch rides y0-1 .. y0-0.75*bh; the board's own rows never
        # enter the count)
        ya = max(0, b["y0"] - int(bh * 0.75))
        yb = b["y0"]
        xa0 = max(0, b["x0"])
        xa1 = min(w, b["x1"])
        dark = sum(1 for y in range(ya, yb) for x in range(xa0, xa1) if mask[y][x])
        present = dark >= 25
        receipt["cells"].append({
            "variant": name,
            "board": {"x0": b["x0"], "x1": b["x1"], "y0": b["y0"], "y1": b["y1"], "px": b["px"]},
            "above_band_rows": [ya, yb],
            "above_dark_px": dark,
            "verdict": "PRESENT" if present else "ABSENT",
        })

    vc = {c["variant"]: c["verdict"] for c in receipt["cells"]}
    receipt["class"] = {
        "ctl": vc.get("ctl"),
        "named": [k for k, v in vc.items() if k != "ctl" and v == "PRESENT"],
        "still_absent": [k for k, v in vc.items() if k != "ctl" and v == "ABSENT"],
    }
    with open(args.out, "w") as f:
        json.dump(receipt, f, indent=1)
    print(f"probe-verdict: {args.out}")
    for c in receipt["cells"]:
        print(f"  {c['variant']:8s} {c['verdict']:7s} above_dark={c['above_dark_px']}")
    print(f"  class: ctl={vc.get('ctl')} restored={receipt['class']['named']} "
          f"still_absent={receipt['class']['still_absent']}")


if __name__ == "__main__":
    main()
