#!/usr/bin/env python3
"""15-e65 leg (a): the four p8 reds' item-sprite tile anatomy instrument.

The measurements behind scripts/f2v/dig/item-sprite-dig-e65.json. The
no-shots law: everything rides the flight's own extracted artifacts —
  REPORT  the shard-8 report dir (gallery-report-8 of run 50376148134):
          diff-item-create-p8/ + atlas-dump-263/
  SEED    the e63 landing's seed-captured-meshes dir (run 50173598188):
          quads/items.tsv, quads/sprite-aliases.tsv, quads/textures/, quads/
  JAR     the ladder lock's create jar (the texel ground truth)

Sections: (1) the tile anatomy per red (the join's own luma law, the
gain-fit sweep, the per-channel medians, the significant-px class);
(2) the texel chain (the captured textures vs the jar, zero-shift);
(3) the 26.3 atlas-dump png-vs-index offset census (the (1,1) convention);
(4) the mesh decode (the extruded-panel structure, the light pins, the
Newell windings). Exit code 0 = all sections ran; the numbers ride the
dig json, the script is the reproduction receipt.
"""
import io
import sys
import zipfile
from pathlib import Path

import numpy as np
from PIL import Image

Image.MAX_IMAGE_PIXELS = None

REPORT = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("/tmp/report8")
SEED = Path(sys.argv[2]) if len(sys.argv) > 2 else Path("/tmp/seedx/seed-pack")
JAR = Path(sys.argv[3]) if len(sys.argv) > 3 else Path("/tmp/jars/create.jar")
DIFF = REPORT / "diff-item-create-p8"
ATLAS_DIR = REPORT / "atlas-dump-263"
QUADS = SEED / "quads"

MARGIN = 8
GATE = 60000
CELLS = [
    ("c2_r1", "create:train_door", 60893, (1, 0), "72d86b56af555317"),
    ("c1_r2", "create:vertical_framed_glass_pane", 80476, (1, 0), "2665903794cc6926"),
    ("c3_r4", "create:waxed_weathered_copper_shingle_slab", 76118, (1, -2), "8083fa586e4c988e"),
    ("c8_r5", "create:wheat_flour", 62405, (-1, -2), "4ebf8460bd55e440"),
]
CAPTURED_SPRITES = [
    ("create:item/train_door", "8ccfc0cec1e255ad", "assets/create/textures/item/train_door.png"),
    ("create:item/wheat_flour", "bd44928c80f55aa8", "assets/create/textures/item/wheat_flour.png"),
    ("create:block/palettes/vertical_framed_glass", "ecddb3c76c84c9c8",
     "assets/create/textures/block/palettes/vertical_framed_glass.png"),
]


def tile_pair(cell):
    t = np.asarray(Image.open(DIFF / f"gallery-item-create-p8_{cell}_truth.png").convert("RGB"), dtype=np.float64)
    o = np.asarray(Image.open(DIFF / f"gallery-item-create-p8_{cell}_ours.png").convert("RGB"), dtype=np.float64)
    return t, o


def anatomy():
    print("== (1) the tile anatomy ==")
    for cell, state, ae, (dx, dy), _ in CELLS:
        t, o = tile_pair(cell)
        os_ = np.roll(np.roll(o, dy, axis=0), dx, axis=1)
        H = slice(MARGIN, -MARGIN)
        tC, oC = t[H, H], os_[H, H]
        lt, lo = tC.mean(axis=2), oC.mean(axis=2)
        mask = (lt < 200) & (lo < 200)
        scale = np.median(lt[mask]) / np.median(lo[mask])
        sig = np.abs(lt - lo) > 40
        raw = int(np.abs(tC - oC).sum())
        best_s, best_v = 1.0, raw
        for s in np.arange(0.80, 1.45, 0.01):
            v = int(np.abs(tC - np.clip(oC * s, 0, 255)).sum())
            if v < best_v:
                best_s, best_v = float(s), v
        chans = [np.median(lt[px] / lo[px]) for px in
                 [mask & (oC[..., ch] > 25) for ch in range(3)] if int(px.sum()) > 40]
        print(f"{cell} {state}: ae={ae} tile_raw={raw} median_scale={scale:.3f} "
              f"sig_px={int(sig.sum())} best_gain={best_v}@{best_s:.2f} "
              f"({100*(1-best_v/raw):.0f}%) chans=" + "/".join(f"{c:.3f}" for c in chans))
        if cell in ("c2_r1", "c1_r2"):
            assert raw == ae, f"{cell}: tile ae {raw} != join ae {ae} (the box law moved)"
        else:
            print(f"  (the tile box differs from the join's on this cell — the c3,r4 tile "
                  f"= the terrain/sky boundary band, the c8,r5 shift absorbs part)")


def texel_chain():
    print("== (2) the texel chain (captured vs jar) ==")
    z = zipfile.ZipFile(JAR)
    for name, h, jar_path in CAPTURED_SPRITES:
        o = np.asarray(Image.open(QUADS / "textures" / f"{h}.png").convert("RGBA"), dtype=np.int16)
        j = np.asarray(Image.open(io.BytesIO(z.read(jar_path))).convert("RGBA"), dtype=np.int16)
        d = int(np.abs(o - j)[..., :3].sum())
        print(f"{name}: shape {o.shape[:2]} vs {j.shape[:2]} zero-shift rgb-sum delta={d}")
        assert o.shape == j.shape and d == 0, f"{name}: the captured texture diverges from the jar"


def atlas_offset_census():
    print("== (3) the 26.3 atlas-dump png-vs-index offset census ==")
    atlas = Image.open(ATLAS_DIR / "minecraft_textures_atlas_items.png_0.png").convert("RGBA")
    z = zipfile.ZipFile(JAR)
    idx = {}
    for line in open(ATLAS_DIR / "minecraft_textures_atlas_items.png.txt"):
        p = line.strip().split("\t")
        if len(p) == 5 and p[0].startswith("create:item/"):
            d = dict(kv.split("=") for kv in p[1:])
            idx[p[0]] = (int(d["x"]), int(d["y"]))
    hist = {}
    tested = 0
    for name, (x, y) in sorted(idx.items()):
        path = f"assets/create/textures/item/{name.split('/')[-1]}.png"
        if path not in z.namelist():
            continue
        jar = np.asarray(Image.open(io.BytesIO(z.read(path))).convert("RGBA"), dtype=np.int16)
        if jar.shape[:2] != (16, 16):
            continue
        ours = np.asarray(atlas.crop((x, y, x + 16, y + 16)), dtype=np.int16)
        best = None
        for dy in (-1, 0, 1):
            for dx in (-1, 0, 1):
                d = int(np.abs(ours - np.roll(np.roll(jar, dy, 0), dx, 1))[..., :3].sum())
                if best is None or d < best[0]:
                    best = (d, dx, dy)
        hist.setdefault(best[1:], []).append(best[0])
        tested += 1
        if tested >= 40:
            break
    for k, v in sorted(hist.items()):
        print(f"shift {k}: x{len(v)} sprites, byte-exact {sum(1 for d in v if d == 0)}")
    assert list(hist) == [(1, 1)], f"the dump offset census moved: {list(hist)}"


def mesh_decode():
    print("== (4) the mesh decode (the extruded-panel structure) ==")
    zns = {}
    for cell, state, _, _, h in CELLS:
        rows = (QUADS / f"{h}.tsv").read_text().strip().split("\n")
        front = back = flat = 0
        lights = set()
        for line in rows:
            c = line.split("\t")
            vs = np.array([[float(c[3 + k * 5 + j]) for j in range(3)] for k in range(4)])
            n = np.zeros(3)
            for i in range(4):
                a, b = vs[i], vs[(i + 1) % 4]
                n[0] += (a[1] - b[1]) * (a[2] + b[2])
                n[1] += (a[2] - b[2]) * (a[0] + b[0])
                n[2] += (a[0] - b[0]) * (a[1] + b[1])
            if abs(n[2]) > 1e-9:
                front += n[2] > 0
                back += n[2] < 0
            else:
                flat += 1
            lights.add((c[-2], c[-1]))
        zns[state] = (len(rows), front, back, flat)
        print(f"{state}: {len(rows)} rows, front(+z) {front} back(-z) {back} walls {flat}, "
              f"light pins {sorted(lights)}")
        assert lights == {("15", "15")}, f"{state}: the light pins moved"


if __name__ == "__main__":
    anatomy()
    texel_chain()
    atlas_offset_census()
    mesh_decode()
    print("all sections ran clean")
