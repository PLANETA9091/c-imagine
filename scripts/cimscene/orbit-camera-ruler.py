#!/usr/bin/env python3
"""Independent optical calibration for the two real orbit clients.

Fixture (not a mod model or resource-pack approximation):
  setblock -3 -58 40 minecraft:red_concrete
  setblock  3 -58 40 minecraft:lime_concrete
  tp cimviewer 0.50 -60.00 32.00 0 0
  projected eye=(0.50,-58.38,32.00), 1280x720, vertical FOV=70°.

Capture actual world frames with F1, fixed noon, weather clear, no dynamic
FOV effect or view bob. This tests the projection independently of the
models and reports concrete-face RGB separately. Do not warp/rescale the
model screenshots to pass the ruler. No calibration receipt = no optical
calibration proof. A successful ruler is not a renderer acceptance score.
"""
import argparse
import hashlib
import json
import math
from pathlib import Path

import numpy as np
from PIL import Image

W, H = 1280, 720
EYE = (.5, -58.38, 32.)
F = H / 2 / math.tan(math.radians(35))
MARKERS = {"red": (-3, -58, 40), "lime": (3, -58, 40)}
TOLERANCE_PX = 2.0


def project(p):
    x, y, z = (p[i] - EYE[i] for i in range(3))
    return W / 2 - F * x / z, H / 2 - F * y / z


def expected_box(block):
    corners = [project(tuple(block[i] + v[i] for i in range(3)))
               for v in [(x, y, z) for x in (0, 1)
                         for y in (0, 1) for z in (0, 1)]]
    return [min(p[0] for p in corners), min(p[1] for p in corners),
            max(p[0] for p in corners), max(p[1] for p in corners)]


def measure(path):
    im = Image.open(path).convert("RGB")
    if im.size != (W, H):
        raise ValueError(f"{path}: unexpected frame size {im.size}")
    a = np.asarray(im, dtype=np.int16)
    r, g, b = [a[:, :, i] for i in range(3)]
    result = {"frame_sha256": hashlib.sha256(Path(path).read_bytes()).hexdigest(),
              "markers": {}}
    for name, pos in MARKERS.items():
        # Broad search of the entire upper half, not only expected pixels.
        # These saturated concrete colors are distinct from the known blue
        # sky and grass; anything else painted in these colors fails the
        # bounding-box test instead of being silently discarded.
        mask = ((r > 1.5 * g + 10) & (r > 1.5 * b + 10) if name == "red"
                else (g > 1.2 * r + 10) & (g > 1.5 * b + 10))
        mask[H//2:] = False
        yy, xx = np.nonzero(mask)
        exp = expected_box(pos)
        record = {"expected_bbox": exp, "pixels": int(len(xx))}
        if len(xx) < 200:
            record.update({"ok": False, "reason": "missing-marker"})
        else:
            # use exclusive upper edges, i.e. actual pixel coverage box
            measured = [int(xx.min()), int(yy.min()),
                        int(xx.max()+1), int(yy.max()+1)]
            err = max(abs(a-b) for a,b in zip(exp,measured))
            # Compare a small interior patch of the front face; no alpha,
            # luma hypothesis, alignment, or fitted color normalization.
            sx, sy = project((pos[0]+.5, pos[1]+.5, pos[2]))
            patch = a[round(sy)-8:round(sy)+8,round(sx)-8:round(sx)+8]
            record.update({"observed_bbox": measured, "max_edge_error_px": err,
                           "ok": err <= TOLERANCE_PX,
                           "front_median_rgb": np.median(patch,axis=(0,1)).tolist()})
        result["markers"][name] = record
    result["ok"] = all(m["ok"] for m in result["markers"].values())
    return result


def compare(truth, ours):
    t, o = measure(truth), measure(ours)
    pairs = {}
    for name in MARKERS:
        a, b = t["markers"][name], o["markers"][name]
        pair = {"ok": False}
        if "observed_bbox" in a and "observed_bbox" in b:
            d = max(abs(x-y) for x,y in zip(a["observed_bbox"], b["observed_bbox"]))
            pair.update({"max_pair_edge_delta_px": d,
                         "ok": a["ok"] and b["ok"] and d <= TOLERANCE_PX,
                         "front_median_rgb_abs_delta": [abs(x-y) for x,y in zip(
                             a["front_median_rgb"], b["front_median_rgb"])]})
        pairs[name] = pair
    return {"schema": "orbit-camera-ruler-v1", "truth": t, "ours": o,
            "pairs": pairs, "projection_ok": t["ok"] and o["ok"] and
            all(p["ok"] for p in pairs.values()),
            "scope": "camera projection only; RGB shown without correction"}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--truth", required=True)
    p.add_argument("--ours", required=True)
    p.add_argument("--out", required=True)
    args = p.parse_args()
    report = compare(args.truth,args.ours)
    Path(args.out).write_text(json.dumps(report,indent=2,sort_keys=True)+"\n")
    print("orbit-camera-ruler:", "PASS" if report["projection_ok"] else "FAIL")
    return 0 if report["projection_ok"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
