#!/usr/bin/env python3
"""15-e30i THE WORLD-VISIBLE FRAME LAW — the loading-overlay detector.

#727's receipt: the walk's first pages (create-p15/p31 on shard 15) shot the
MoJANG LOADING OVERLAY, not the world. The measured chain:

  19:01:53 client joins; 19:01:54 the pack reload starts (64s on the runner)
  19:02:58 f2v pack: status cimviewer=SUCCESSFULLY_LOADED   <- the gate fired
  +8s sleep -> 19:03:10 the walk's first tp; the first page's settle loop
  accepts the overlay as "settled" (two identical frames — the overlay is
  perfectly static, and the 14-dz light poke cannot change it), so the real
  shot rode the overlay. The world's first frame landed ~19:03:2x (p47 clean).

The overlay fingerprint (measured on the real #727 frames, ours-gal-p-
create15.png / -t0 / -t1, 92.8% of pixels EXACTLY (239,50,61) + the white
logo/progress bar): the Mojang overlay is a FLAT FILL — its dominant
exact-color share dwarfs every honest world frame (the sky's gradient and
the wall's textures keep the real frames' exact share <= ~15% per color).

The detector (leg-agnostic — the same class exists on the truth 1.21.1
client and the sm lane's client):
  CONTENT  exit 0  : mojang_red < 0.5 AND max-exact-color share < 0.97
  OVERLAY  exit 2  : otherwise (a flat fill = not world content)

Exit 2 covers both the red overlay and the all-flat frame (a camera buried
in one block = the same garbage shot class).

--selftest builds the four synthetic frames (the overlay, the sky+wall world
frame, the all-flat gray, the real-frame histogram of the e27 clean p15) and
asserts the verdict of each.
"""

import sys
from collections import Counter

from PIL import Image

MOJANG_RED = (239, 50, 61)
RED_SHARE_MAX = 0.5   # the overlay's own signature share (measured 0.928)
FLAT_SHARE_MAX = 0.97  # any single flat fill above this = not world content


def frame_verdict(path):
    im = Image.open(path).convert("RGB")
    n = im.width * im.height
    counts = Counter(im.getdata())
    red = counts.get(MOJANG_RED, 0) / n
    flat = counts.most_common(1)[0][1] / n
    ok = red < RED_SHARE_MAX and flat < FLAT_SHARE_MAX
    return ok, red, flat


def main():
    quiet = "--quiet" in sys.argv
    paths = [a for a in sys.argv[1:] if not a.startswith("--")]
    if "--selftest" in sys.argv:
        return selftest()
    if not paths:
        print("usage: overlay-check.py [--quiet] <frame.png>")
        return 3
    ok, red, flat = frame_verdict(paths[0])
    if quiet:
        if not ok:
            return 2
        return 0
    print(f"frame {paths[0]}: "
          + ("CONTENT" if ok else "OVERLAY/FLAT")
          + f" (mojang_red={red:.3f} flat={flat:.3f})")
    return 0 if ok else 2


def selftest():
    import pathlib
    import tempfile

    import numpy as np

    tmp = pathlib.Path(tempfile.mkdtemp(prefix="overlay-check-"))
    fails = []

    # (a) the #727 overlay: the flat red field + the white logo block
    a = np.zeros((720, 1280, 3), np.uint8)
    a[:, :] = MOJANG_RED
    a[300:420, 300:980] = (255, 255, 255)   # the logo band
    a[620:640, 240:1040] = (255, 255, 255)  # the progress bar
    Image.fromarray(a).save(tmp / "overlay.png")

    # (b) the honest world frame: the sky gradient + a varied wall
    rng = np.random.default_rng(7)
    b = np.zeros((720, 1280, 3), np.uint8)
    for y in range(720):
        b[y, :, :] = (177 - y // 40, 206 - y // 60, 255)  # the sky gradient
    wall = rng.integers(60, 220, (420, 1280, 3), dtype=np.uint8)
    b[300:, :, :] = wall
    Image.fromarray(b).save(tmp / "world.png")

    # (c) the all-flat gray (the camera buried in one block)
    c = np.zeros((720, 1280, 3), np.uint8)
    c[:, :, :] = (125, 125, 125)
    Image.fromarray(c).save(tmp / "flat.png")

    # (d) the e27 clean p15's histogram law: the sky ~13% + the textured wall
    d = b.copy()
    d[300:, :, :] = rng.integers(100, 160, (420, 1280, 3), dtype=np.uint8)
    Image.fromarray(d).save(tmp / "reallike.png")

    cases = [("overlay.png", False), ("world.png", True),
             ("flat.png", False), ("reallike.png", True)]
    for name, want_ok in cases:
        ok, red, flat = frame_verdict(tmp / name)
        tag = "OK" if ok == want_ok else "FAIL"
        print(f"selftest {name}: {'CONTENT' if ok else 'OVERLAY/FLAT'}"
              f" (mojang_red={red:.3f} flat={flat:.3f}) want="
              f"{'CONTENT' if want_ok else 'OVERLAY'} -> {tag}")
        if ok != want_ok:
            fails.append(name)
    if fails:
        print("selftest FAILED:", fails)
        return 1
    print("overlay-check selftest: 4/4 OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
