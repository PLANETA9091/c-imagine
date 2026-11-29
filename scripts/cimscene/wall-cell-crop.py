#!/usr/bin/env python3
"""The wall item-cell crop for ONE item (the gallery-diff.py crop_cell math,
verbatim constants) — the wall-vs-GUI pose forensics for black_sandstone."""
import pathlib
import sys

import numpy as np
from PIL import Image

RUN = pathlib.Path("/home/z/my-project/scratch/run75011")
W, H = 1280, 720
VF = 70.0
F = (H / 2.0) / __import__("math").tan(__import__("math").radians(VF / 2.0))
CAM_X = 0.5
EYE_Y = -58.38
DIST = 8.5
CELL_PX = F / DIST
PITCH = 1
GALLERY_X0 = -5
GALLERY_Y0 = -60


def crop_cell(im, x, y):
    sx = W / 2.0 - F * (x + 0.5 - CAM_X) / DIST
    sy = H / 2.0 - F * (y + 0.5 - EYE_Y) / DIST
    half = CELL_PX * 0.92 * PITCH / 2.0
    box = (int(sx - half), int(sy - half), int(sx + half), int(sy + half))
    return im[box[1]:box[3], box[0]:box[2]], box


def main():
    # black_sandstone wall item cell: x=0, y=-60 (the p0 manifest row 1)
    truth = np.asarray(Image.open(RUN / "truthshots0/gal-i-biomesoplenty0.png").convert("RGB")).astype(np.int64)
    ours = np.asarray(Image.open(RUN / "oursshots0/ours-shots/ours-gal-i-biomesoplenty0.png").convert("RGB")).astype(np.int64)
    outdir = RUN / "crops"
    outdir.mkdir(exist_ok=True)
    t, tb = crop_cell(truth, 0, -60)
    o, _ = crop_cell(ours, 0, -60)
    ae = int(np.abs(t - o).sum())
    print(f"wall item cell black_sandstone: box={tb} ae={ae} (the join measured 2887 at its own alignment)")
    Image.fromarray(t.astype(np.uint8)).resize((216, 216), Image.NEAREST).save(outdir / "wall-truth-black_sandstone.png")
    Image.fromarray(o.astype(np.uint8)).resize((216, 216), Image.NEAREST).save(outdir / "wall-ours-black_sandstone.png")
    # edge energies for the pose read
    def edge_energy(a):
        return int(np.abs(np.diff(a.astype(float), axis=1)).sum()
                   + np.abs(np.diff(a.astype(float), axis=0)).sum())
    print(f"edges truth={edge_energy(t)} ours={edge_energy(o)}")


if __name__ == "__main__":
    sys.exit(main())
