#!/usr/bin/env python3
"""THE SLOT CROP FORENSICS (the e293 named byte-level comparison, stage 1).

Crops the same inventory slot from BOTH legs' shots (the run-75011 shard-0
bop p0 page), measures the per-pixel structure, and saves the crops so the
POSE hypothesis (ours = the identity flat display vs truth = the vanilla
block-item iso [30,225,0]x0.625) can be SEEN, not argued.
"""
import json
import pathlib
import sys

import numpy as np
from PIL import Image

RUN = pathlib.Path("/home/z/my-project/scratch/run75011")
W, H = 1280, 720
PANEL_W, PANEL_H = 176, 166
SLOT_PITCH, SLOT_SIZE = 18, 16
HOTBAR_Y = 142
MAIN_ROWS_Y = (84, 102, 120)
GUI_SCALE = 3
X0 = (W - PANEL_W * GUI_SCALE) // 2   # 376 — the CI default (no --x0)
Y0 = (H - PANEL_H * GUI_SCALE) // 2   # 111


def slot_box(slot):
    if slot.startswith("inventory."):
        idx = int(slot.split(".")[1])
        ry, col = MAIN_ROWS_Y[idx // 9], idx % 9
    else:
        idx = int(slot.split(".")[1])
        ry, col = HOTBAR_Y, idx
    cx = X0 + (8 + col * SLOT_PITCH + SLOT_SIZE // 2) * GUI_SCALE
    cy = Y0 + (ry + SLOT_SIZE // 2) * GUI_SCALE
    half = SLOT_SIZE * GUI_SCALE * 0.92 / 2
    return (int(cx - half), int(cy - half), int(cx + half), int(cy + half))


def crop(img, box):
    return img[box[1]:box[3], box[0]:box[2]]


def main():
    truth = np.asarray(Image.open(RUN / "truthshots0/gal-inv-biomesoplenty0.png").convert("RGB")).astype(np.int64)
    ours = np.asarray(Image.open(RUN / "oursshots0/ours-shots/ours-gal-inv-biomesoplenty0.png").convert("RGB")).astype(np.int64)
    print("shot sizes:", truth.shape, ours.shape)
    outdir = RUN / "crops"
    outdir.mkdir(exist_ok=True)
    for slot in ("hotbar.5", "inventory.19", "inventory.2"):
        box = slot_box(slot)
        t = crop(truth, box)
        o = crop(ours, box)
        ae = int(np.abs(t - o).sum())
        # the per-channel means (the e292 scalar shape check)
        tm = t.reshape(-1, 3).mean(axis=0).round(1)
        om = o.reshape(-1, 3).mean(axis=0).round(1)
        # the edge-energy profile: |dx|+|dy| gradient sums (iso has MORE
        # internal edges than a flat sprite)
        def edge_energy(a):
            gx = np.abs(np.diff(a.astype(float), axis=1)).sum()
            gy = np.abs(np.diff(a.astype(float), axis=0)).sum()
            return int(gx + gy)
        print(f"{slot}: box={box} ae={ae} means truth={tm} ours={om} "
              f"edges truth={edge_energy(t)} ours={edge_energy(o)}")
        Image.fromarray(t.astype(np.uint8)).resize((176, 176), Image.NEAREST).save(outdir / f"truth-{slot}.png")
        Image.fromarray(o.astype(np.uint8)).resize((176, 176), Image.NEAREST).save(outdir / f"ours-{slot}.png")
    print("crops -> ", outdir)


if __name__ == "__main__":
    sys.exit(main())
