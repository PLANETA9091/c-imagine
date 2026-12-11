#!/usr/bin/env python3
"""15-e15 THE SIGN-PROBE VERDICT v2 — THE STABLE PAIR-DIFF BATTERY.

The fcd7eff flight (47896830940) measured the v1 wide-band instrument DEAD,
three independent ways:

  1. six of the seven variant meshes are CHAINS-ONLY (derive_variants
     rebuilds zbox/yin/uvfull/uvopaque/down/xshift from the chain quads
     alone — no board geometry), so the v1 seven-board-blob law had nothing
     to find in six of the seven cells;
  2. the band's gray floor (lum ~123 < 150) rode is_dark and merged the
     whole lower half into one 431k-px blob (blobs=1 — the ground), with
     the low cells' boards merged INTO it (4-connected);
  3. the two sky arches — the chains RENDERING, the alpha family measured
     innocent at the wide vantage — were 269/344 px, under the 400-px
     component floor.

The v2 instrument rides the per-variant pages (sign-probe.py writes
scenes/gallery-farmersdelight-p991..p997, ONE cell row + its own vantage
line each) and measures each variant in ISOLATION with the STABLE
PAIR-DIFF: two shots with the display present (a1, a2) and TWO after the
kill (b1, b2 — the second background frame is the arriving-mob law: a
wanderer can WALK INTO the frame after the kill and its body reads as
'content appeared' against two identical display shots; a real background
pixel holds still between b1 and b2, a wanderer does not). A pixel is the
display's own content when it moves against b1 in BOTH display shots,
holds still between them, AND the background holds still between b1 and
b2:

    stable(px) = dmax(a1,b1) > D_OUT  and  dmax(a2,b1) > D_OUT
                 and dmax(a1,a2) <= D_STILL  and  dmax(b1,b2) <= D_STILL
                 and not in the moving-things halo (the a1-vs-a2 motion,
                 dilated MOVING_HALO — a slow drift's own self-overlap
                 sliver rides 'still' and must be swallowed by the halo)

The static world (the band floor, the wall, the sky) cancels; drifting
clouds and flickering flames move between a1 and a2 and cancel; the
display's render is pinned (the plugin's first-frame law, the brightness
override written only when the sample moved) — only the sign survives.
The aimed cell's content is the ONLY display in frame (the per-variant
pages' isolation law), so the largest stable component IS the variant's
sign, wherever it sits in the frame.

The per-variant verdict: PRESENT iff the largest stable component carries
>= MIN_CONTENT px. The ctl sub-measure names the class itself: ctl's
stable silhouette spans the FULL mesh (the board y 0..10 + the chains
y 10..16); the ARCH ZONE = the silhouette's top CHAIN_FRAC rows (the
mesh's own geometry law: the chains ride the top 6/16 of the block) —
ctl_arch PRESENT iff that zone holds >= MIN_CONTENT stable px. The class
expects ctl_arch ABSENT (the board renders, the chains die).

Usage:
  probe-verdict.py --scenes srv-wall/c-imagine/scenes --shots ours-shots
                   [--wide ours-shots/probe-sign.png] [--out diag-probe-sign.json]

  reads scenes/gallery-farmersdelight-p99<N>.tsv (N=1..7) for the variant
  name + cell + vantage, and ours-shots/probe-sign-<variant>-a1.png /
  -a2.png / -b1.png / -b2.png for the quadruplets. --wide rides the
  wide-band manual frame into the receipt (recorded, never parsed).

Selftest: --selftest builds seven synthetic triplets (sky gradient + a
gray wall + a drifting cloud + a flickering flame + a wanderer; the chain
arch drawn into a1/a2 for the restoring variants, the board-only silhouette
for ctl) and asserts the class receipt names exactly the drawn set.
--selftest --family funnel rides the same core on the FUNNEL-SLOT battery
(15-e30l): the funnel silhouette drawn with the slot's dark column for the
restoring variants, the brass slot for the still-absent set; the SLOT DARK
measure (the stable pixels whose display-present color rides dark) is the
e30k verifier's battery form.
"""
import argparse
import glob
import json
import os
import shutil
import sys

from PIL import Image, ImageDraw

VARIANTS = ["ctl", "zbox", "yin", "uvfull", "uvopaque", "down", "xshift", "uvstrip", "uvrow", "uvtile", "uvdot",
            "zminus", "zfront", "zback", "uvstretch"]
PAGE0 = 990
# 15-e30l THE FUNNEL-SLOT BATTERY (the same stable pair-diff core, the
# funnel family): the belt funnel's slot planes die on 26.3 (the #728/#729
# class — the slot renders brass, the ae flight-deterministic 88366);
# funnel-probe.py derives the twelve variants into the create ns pages
# p1007..p1018, the shots ride probe-funnel-<variant>-*.png, and the
# per-variant measure gains the SLOT DARK count: the stable pixels whose
# DISPLAY-PRESENT color rides dark (is_dark on a1/a2) — the slot's dark
# column visible in the ours crop, the e30k verifier's battery form. ctl
# expects the brass slot (the class reproduces: dark ABSENT); a restoring
# variant's slot renders dark (dark PRESENT, >= MIN_SLOT).
FUNNEL_VARIANTS = ["ctl", "zbox", "boxzero", "boxthin", "uvfull", "uvopaque", "deep", "zedge",
                   "v2proud", "boxslab", "uvstretch", "bothsides"]
FUNNEL_PAGE0 = 1006
FUNNEL_NS = "create"
FUNNEL_STEM = "probe-funnel"
# the slot-dark gate: the slot spans ~1000 px at the per-variant vantage
# when alive; the shell's own dark texture seams ride ~tens (the #728
# witness's own share) — MIN_SLOT separates the restored column from the
# seams. The receipt names the measured values; the flight's read compares
# every variant against ctl's OWN dark baseline.
MIN_SLOT = 100
# the slot's own darkness law (the funnel family): the witness's measured
# colors — the dark slot interior rides lum ~42-90, the brass body lum
# ~120-170 (the #728 crop's own averages (40,42,44) vs (136,143,138)) —
# the e14 is_dark threshold (150) cannot separate brass from dark (the
# brass rides under it too), so the funnel family reads the slot's own
# measured boundary: the slot-dark = the stable pixel whose display-present
# color carries lum < SLOT_DARK_LUM.
SLOT_DARK_LUM = 110


def is_slot_dark(px):
    r, g, b = px[0], px[1], px[2]
    return (r + g + b) / 3 < SLOT_DARK_LUM
# the stability constants: a display pixel must move STRONGLY against the
# post-kill background in both display shots (D_OUT) and hold still between
# them (D_STILL). The gray band floor (lum ~123) moves ~0 between shots —
# never stable-diff; the chain slate (lum ~35) against the sky (lum ~200)
# moves ~165 — always stable-diff.
D_OUT = 12
D_STILL = 8
# the moving-things halo (dilation rounds around every a1-vs-a2 motion
# pixel): swallows a slow mover's self-overlap sliver (the synthetic cloud
# drifts 2 px/frame and leaked a 50-px connected strip)
MOVING_HALO = 3
MIN_CONTENT = 25
# the wide-row law: the board's rows carry >= WIDE_FRAC of the silhouette's
# max row width (the board 14 mesh px vs the chains' descent 2..8 px and the
# bar's 12 px — the bar rides 0.857 >= WIDE_FRAC: it is ABOVE the board's
# contiguous band, so the bottom-up scan stops at the chains' thin rows
# before it ever reaches the bar).
WIDE_FRAC = 0.5
# the buried-camera guard: the fcd7eff first flight's lesson (the synthetic
# void band shot one full-dark frame). a1 dark-dominated => the camera rode
# inside geometry; the receipt names BURIED and the verdict stays honest.
BURIED_RATIO = 0.9


def dmax(p, q):
    d0 = p[0] - q[0]
    if d0 < 0:
        d0 = -d0
    d1 = p[1] - q[1]
    if d1 < 0:
        d1 = -d1
    d2 = p[2] - q[2]
    if d2 < 0:
        d2 = -d2
    return max(d0, d1, d2)


def is_dark(px):
    r, g, b = px[0], px[1], px[2]
    if b > 170 and b > r + 30:
        return False
    if r > 200 and g > 200 and b > 200:
        return False
    return (r + g + b) / 3 < 150


def largest_component(mask):
    """The largest 4-connected component of the mask, as
    (px_count, bbox{x0,x1,y0,y1}) or (0, None)."""
    h = len(mask)
    w = len(mask[0]) if h else 0
    seen = [[False] * w for _ in range(h)]
    best_n, best_box = 0, None
    for y0 in range(h):
        row = mask[y0]
        for x0 in range(w):
            if not row[x0] or seen[y0][x0]:
                continue
            stack = [(x0, y0)]
            seen[y0][x0] = True
            n = 0
            xs_min = xs_max = x0
            ys_min = ys_max = y0
            while stack:
                x, y = stack.pop()
                n += 1
                if x < xs_min:
                    xs_min = x
                if x > xs_max:
                    xs_max = x
                if y < ys_min:
                    ys_min = y
                if y > ys_max:
                    ys_max = y
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < w and 0 <= ny < h and mask[ny][nx] and not seen[ny][nx]:
                        seen[ny][nx] = True
                        stack.append((nx, ny))
            if n > best_n:
                best_n = n
                best_box = {"x0": xs_min, "x1": xs_max, "y0": ys_min, "y1": ys_max}
    return best_n, best_box


def dilate(mask, r):
    """r rounds of 4-neighborhood growth (the exclusion halo)."""
    h = len(mask)
    w = len(mask[0]) if h else 0
    for _ in range(r):
        grow = [[False] * w for _ in range(h)]
        for y in range(h):
            for x in range(w):
                if mask[y][x]:
                    grow[y][x] = True
                    if x > 0:
                        grow[y][x - 1] = True
                    if x < w - 1:
                        grow[y][x + 1] = True
                    if y > 0:
                        grow[y - 1][x] = True
                    if y < h - 1:
                        grow[y + 1][x] = True
        mask = grow
    return mask


def stable_mask(a1, a2, b1, b2):
    """The display's own pixels: strong movement against b1 in BOTH display
    shots, stillness between them, the background still between b1 and b2
    (the arriving-mob law), AND outside the moving-things halo — the halo
    unions BOTH pairs' motion (a1-vs-a2 and b1-vs-b2), dilated MOVING_HALO.
    Each pair's own self-overlap rides 'still' and leaks: the synthetic
    cloud's a1∩a2 body rode stable against the post-kill sky, and the
    wanderer's b1∩b2 body rode stable against two identical display shots
    (its body walked INTO frame after the kill) — a 32-px connected strip
    each. The dilation swallows every overlap sliver; the display's content
    is static and never generates motion in either pair."""
    w, h = a1.size
    p1, p2, q1, q2 = a1.load(), a2.load(), b1.load(), b2.load()
    moving_a = [[dmax(p1[x, y], p2[x, y]) > D_STILL for x in range(w)] for y in range(h)]
    moving_b = [[dmax(q1[x, y], q2[x, y]) > D_STILL for x in range(w)] for y in range(h)]
    halo = dilate(moving_a, MOVING_HALO)
    halo_b = dilate(moving_b, MOVING_HALO)
    for y in range(h):
        for x in range(w):
            if halo_b[y][x]:
                halo[y][x] = True
    mask = [[False] * w for _ in range(h)]
    for y in range(h):
        for x in range(w):
            if halo[y][x]:
                continue
            va1, va2, vb1, vb2 = p1[x, y], p2[x, y], q1[x, y], q2[x, y]
            if (dmax(va1, vb1) > D_OUT and dmax(va2, vb1) > D_OUT
                    and dmax(va1, va2) <= D_STILL and dmax(vb1, vb2) <= D_STILL):
                mask[y][x] = True
    return mask


def measure_variant(a1_path, a2_path, b1_path, b2_path, slot=False):
    """One variant's quadruplet -> the receipt cell. Never raises: an
    unreadable leg names itself (the honest receipt) and the verdict falls
    to ABSENT. slot=True (the funnel family) adds the SLOT DARK count: the
    stable pixels whose display-present color rides dark (is_dark on a1) —
    the slot's dark column visible in the ours crop, the e30l verifier."""
    cell = {"a1": os.path.basename(a1_path), "a2": os.path.basename(a2_path),
            "b1": os.path.basename(b1_path), "b2": os.path.basename(b2_path)}
    try:
        a1 = Image.open(a1_path).convert("RGB")
        a2 = Image.open(a2_path).convert("RGB")
        b1 = Image.open(b1_path).convert("RGB")
        b2 = Image.open(b2_path).convert("RGB")
    except Exception as e:  # the missing-leg law: name it, never gate
        cell.update({"error": f"unreadable quadruplet: {e}", "verdict": "ABSENT",
                     "stable_px": 0, "largest": 0})
        return cell
    if len({a1.size, a2.size, b1.size, b2.size}) != 1:
        cell.update({"error": f"size mismatch {a1.size}/{a2.size}/{b1.size}/{b2.size}",
                     "verdict": "ABSENT", "stable_px": 0, "largest": 0})
        return cell
    w, h = a1.size
    p1 = a1.load()
    dark = sum(1 for y in range(0, h, 4) for x in range(0, w, 4) if is_dark(p1[x, y]))
    ratio = dark / ((w // 4 + 1) * (h // 4 + 1))
    cell["dark_ratio"] = round(ratio, 3)
    if ratio >= BURIED_RATIO:
        cell.update({"verdict": "BURIED", "stable_px": 0, "largest": 0,
                     "note": "a1 dark-dominated — the camera rode inside geometry"})
        return cell
    mask = stable_mask(a1, a2, b1, b2)
    n = sum(1 for row in mask for v in row if v)
    big, box = largest_component(mask)
    cell.update({"stable_px": n, "largest": big, "bbox": box})
    cell["verdict"] = "PRESENT" if big >= MIN_CONTENT else "ABSENT"
    if slot:
        dark_px = sum(1 for y in range(h) for x in range(w)
                      if mask[y][x] and is_slot_dark(p1[x, y]))
        cell["slot_dark_px"] = dark_px
        cell["slot"] = "PRESENT" if dark_px >= MIN_SLOT else "ABSENT"
        # the v2 verifier (the e30n pre-registration): the dark must be
        # LOCALIZED — the opening region (the mask bbox's bins 3-8 of 16)
        # carries the restored column; the below-mouths share (bins 11-13,
        # the e30n read: the boxes' faces rendering where NOTHING is
        # coplanar) can never masquerade as a restore. The 16-bin profile
        # rides the receipt so the flight's read can re-window without a
        # re-render.
        y0, y1 = box["y0"], box["y1"]
        hgt = max(1, y1 - y0 + 1)
        bins = [0] * 16
        for y in range(y0, y1 + 1):
            b = min(15, (y - y0) * 16 // hgt)
            bins[b] += sum(1 for x in range(w) if mask[y][x] and is_slot_dark(p1[x, y]))
        cell["slot_dark_bins"] = bins
        cell["opening_dark"] = sum(bins[3:9])    # the pre-registered opening region
        cell["below_dark"] = sum(bins[11:14])    # the e30n below-mouths region
    return cell


def ctl_arch(cell):
    """ctl's arch zone: the stable rows ABOVE the board's own top edge. The
    board = the LOWEST contiguous band of wide rows (>= WIDE_FRAC of the
    silhouette's max row width), scanned from the silhouette's bottom — the
    law survives both live outcomes: with the arch dead the silhouette IS
    the board (the zone starts at its own top: empty); with the arch alive
    the chains' thin rows (and the wide but thin BAR rows above them) sit
    above the board's band and land in the zone. The mesh's geometry backs
    the law: the board spans mesh y 0..10, the chains y 10..16 — the
    silhouette's lowest wide mass is the board in both worlds."""
    if cell.get("verdict") != "PRESENT" or not cell.get("mask"):
        return {"arch_px": 0, "verdict": "ABSENT"}
    mask = cell.pop("mask")
    box = cell["bbox"]
    wmax = 0
    widths = {}
    for y in range(box["y0"], box["y1"] + 1):
        w_row = sum(1 for x in range(box["x0"], box["x1"] + 1) if mask[y][x])
        widths[y] = w_row
        if w_row > wmax:
            wmax = w_row
    wide = max(1, int(wmax * WIDE_FRAC))
    board_top = box["y1"] + 1
    for y in range(box["y1"], box["y0"] - 1, -1):
        if widths[y] >= wide:
            board_top = y
        else:
            break
    ya, yb = box["y0"], board_top
    n = sum(1 for y in range(ya, yb) for x in range(box["x0"], box["x1"] + 1) if mask[y][x])
    return {"arch_rows": [ya, yb], "board_top": board_top,
            "arch_px": n,
            "verdict": "PRESENT" if n >= MIN_CONTENT else "ABSENT"}


def read_probe_page(scenes_dir, page, family="sign"):
    """One per-variant page -> (variant, cell(x,y,z), vantage str)."""
    ns = FUNNEL_NS if family == "funnel" else "farmersdelight"
    path = os.path.join(scenes_dir, f"gallery-{ns}-p{page}.tsv")
    if not os.path.isfile(path):
        return None
    vantage = None
    row = None
    for line in open(path, encoding="utf-8"):
        line = line.rstrip("\n")
        if line.startswith("# vantage:"):
            vantage = line.split(":", 1)[1].strip()
        elif line.startswith("cell"):
            parts = line.split("\t")
            row = (int(parts[1]), int(parts[2]), int(parts[3]), parts[4])
    if row is None:
        return None
    state = row[3]
    marker = "#qfprobe_" if family == "funnel" else "#qprobe_"
    variant = state.split(marker)[-1].split("[")[0] if marker in state else None
    return {"variant": variant, "cell": row[:3], "state": state,
            "vantage": vantage, "page": page, "path": path}


def run_battery(scenes_dir, shots_dir, wide=None, family="sign"):
    variants = FUNNEL_VARIANTS if family == "funnel" else VARIANTS
    page0 = FUNNEL_PAGE0 if family == "funnel" else PAGE0
    stem_name = FUNNEL_STEM if family == "funnel" else "probe-sign"
    cells = []
    ctl_cell = None
    for i, name in enumerate(variants):
        page = read_probe_page(scenes_dir, page0 + 1 + i, family)
        if page is None or page["variant"] != name:
            cells.append({"variant": name, "page": page0 + 1 + i,
                          "error": "the per-variant page is missing or mismatched",
                          "verdict": "ABSENT", "stable_px": 0, "largest": 0})
            continue
        stem = os.path.join(shots_dir, f"{stem_name}-{name}")
        cell = measure_variant(f"{stem}-a1.png", f"{stem}-a2.png", f"{stem}-b1.png", f"{stem}-b2.png",
                               slot=(family == "funnel"))
        cell["variant"] = name
        cell["page"] = page["page"]
        cell["cell"] = page["cell"]
        cell["vantage"] = page["vantage"]
        if name == "ctl":
            # keep the mask aside for the arch zone (the sign class sub-measure)
            try:
                a1 = Image.open(f"{stem}-a1.png").convert("RGB")
                a2 = Image.open(f"{stem}-a2.png").convert("RGB")
                b1 = Image.open(f"{stem}-b1.png").convert("RGB")
                b2 = Image.open(f"{stem}-b2.png").convert("RGB")
                if len({a1.size, a2.size, b1.size, b2.size}) == 1 and cell.get("verdict") == "PRESENT":
                    cell["mask"] = stable_mask(a1, a2, b1, b2)
            except Exception:
                pass
            ctl_cell = cell
        cells.append(cell)
    receipt = {
        "instrument": ("15-e30l funnel-slot stable pair-diff battery (a1/a2 - b; "
                       "the per-variant pages' isolation law, the slot-dark measure)")
                      if family == "funnel" else
                      "15-e15 stable pair-diff battery (a1/a2 - b; the "
                      "per-variant pages' isolation law)",
        "family": family,
        "shots_dir": shots_dir,
        "scenes_dir": scenes_dir,
        "wide_manual_frame": os.path.basename(wide) if wide else None,
        "cells": cells,
    }
    if ctl_cell is not None:
        if family == "funnel":
            # the funnel class sub-measure rides the cell itself (the slot
            # dark count was measured in measure_variant — no mask rewalk).
            # the v2 read (e30n): the opening_dark localization — the
            # variant-vs-ctl delta INSIDE the opening region (bins 3-8 of
            # the mask bbox), never the below-mouths share (reported
            # separately, never summed into the verdict)
            receipt["class"] = {
                "ctl": ctl_cell.get("verdict"),
                "ctl_slot": {"dark_px": ctl_cell.get("slot_dark_px", 0),
                             "verdict": ctl_cell.get("slot", "ABSENT")},
                "ctl_dark_baseline": ctl_cell.get("slot_dark_px", 0),
                "ctl_opening_dark": ctl_cell.get("opening_dark", 0),
                "ctl_below_dark": ctl_cell.get("below_dark", 0),
                "opening_dark": {c["variant"]: c.get("opening_dark", 0) for c in cells
                                 if c["variant"] != "ctl" and c.get("verdict") == "PRESENT"},
                "below_dark": {c["variant"]: c.get("below_dark", 0) for c in cells
                               if c["variant"] != "ctl" and c.get("verdict") == "PRESENT"},
                "named": [c["variant"] for c in cells
                          if c["variant"] != "ctl" and c.get("verdict") == "PRESENT"
                          and c.get("slot") == "PRESENT"],
                "restored_dark": {c["variant"]: c.get("slot_dark_px", 0) for c in cells
                                  if c["variant"] != "ctl" and c.get("slot") == "PRESENT"},
                "still_absent": [c["variant"] for c in cells
                                 if c["variant"] != "ctl"
                                 and (c.get("verdict") != "PRESENT" or c.get("slot") != "PRESENT")],
            }
        else:
            # the ctl silhouette = the FULL mesh (board + chains); the arch zone
            # = its top CHAIN_FRAC rows. NOTE: ctl's mask rides the cell dict —
            # pop it through ctl_arch (it pops its own copy)
            arch = ctl_arch(ctl_cell)
            receipt["class"] = {
                "ctl": ctl_cell.get("verdict"),
                "ctl_arch": arch,
                "named": [c["variant"] for c in cells
                          if c["variant"] != "ctl" and c.get("verdict") == "PRESENT"],
                "still_absent": [c["variant"] for c in cells
                                 if c["variant"] != "ctl" and c.get("verdict") != "PRESENT"],
            }
    else:
        receipt["class"] = {"ctl": None, "ctl_arch": None, "ctl_slot": None,
                            "named": [], "still_absent": [],
                            "note": "the ctl triplet never arrived"}
    return receipt


def selftest():
    """The discrimination: seven synthetic triplets — the chain arch drawn
    into a1/a2 for zbox/yin/uvopaque/xshift (the restoring set), the
    board-only silhouette for ctl (the class: the arch zone dead), NOTHING
    for uvfull/down (the still-absent set). The noise laws ride: a drifting
    cloud, a flickering flame, a gray wall, a wandering mob."""
    tmp = "/tmp/probe-verdict-selftest"
    os.makedirs(f"{tmp}/scenes", exist_ok=True)
    os.makedirs(f"{tmp}/shots", exist_ok=True)
    W, H = 640, 360
    restoring = {"zbox", "yin", "uvopaque", "xshift"}
    absent_new = {"uvstrip", "uvrow", "uvtile", "uvdot", "zminus", "zfront", "zback", "uvstretch"}
    for i, name in enumerate(VARIANTS):
        page = f"{tmp}/scenes/gallery-farmersdelight-p{PAGE0 + 1 + i}.tsv"
        x, y, z = -5 + 2 * i, -59, 9
        with open(page, "w", encoding="utf-8") as f:
            f.write(f"# vantage: {x + (1.5 if name == 'xshift' else 0.5):g} {y + 1} {z - 8}\n")
            f.write(f"cell\t{x}\t{y}\t{z}\tfarmersdelight:probe_{name}"
                    f"[attached=true,rotation=0,waterlogged=false]#qprobe_{name}\t0\t0\n")

        def base(frame):
            im = Image.new("RGB", (W, H), (150, 190, 240))
            d = ImageDraw.Draw(im)
            d.rectangle([0, 300, W, H], fill=(123, 123, 114))     # the gray wall/floor
            d.ellipse([frame * 2, 20, frame * 2 + 60, 45], fill=(235, 235, 235))  # the cloud
            cx = W // 2 + (frame % 2) * 3                          # the flame flickers
            d.rectangle([cx - 2, 280, cx + 2, 300], fill=(90, 60, 30))
            d.ellipse([cx - 4, 270, cx + 4, 282], fill=(250, 180, 60))
            mx = 40 + frame * 5                                    # the wanderer
            d.rectangle([mx, 285, mx + 10, 300], fill=(60, 50, 45))
            return im, d

        def draw_arch(d, sx0, sx1):
            """The chain arch as the captured tile carries it: the wide top
            bar + the thin descending sides + the arch outline."""
            d.line([sx0 + 15, 288, sx1 - 15, 288], fill=(40, 40, 50), width=3)  # the bar
            d.line([sx0 + 15, 288, sx0 + 15, 299], fill=(40, 40, 50), width=2)  # the left descent
            d.line([sx1 - 15, 288, sx1 - 15, 299], fill=(40, 40, 50), width=2)  # the right
            d.arc([sx0 + 25, 288, sx1 - 25, 312], 180, 360, fill=(40, 40, 50), width=2)

        # the sign's frame anchor: centered, the content 300..330 px tall
        sx0, sx1 = W // 2 - 50, W // 2 + 50
        # a1
        im, d = base(0)
        if name == "ctl":
            d.rectangle([sx0, 300, sx1, 330], fill=(95, 70, 41))   # the board only
        elif name in restoring:
            draw_arch(d, sx0, sx1)
        im.save(f"{tmp}/shots/probe-sign-{name}-a1.png")
        # a2 (the display pinned: identical content, the noise moves)
        im, d = base(1)
        if name == "ctl":
            d.rectangle([sx0, 300, sx1, 330], fill=(95, 70, 41))
        elif name in restoring:
            draw_arch(d, sx0, sx1)
        im.save(f"{tmp}/shots/probe-sign-{name}-a2.png")
        # b1 (the kill: no display content) + b2 (the arriving-mob law: the
        # background must hold still between the two kill shots)
        im, d = base(2)
        im.save(f"{tmp}/shots/probe-sign-{name}-b1.png")
        im, d = base(3)
        im.save(f"{tmp}/shots/probe-sign-{name}-b2.png")

    receipt = run_battery(f"{tmp}/scenes", f"{tmp}/shots")
    vc = {c["variant"]: c.get("verdict") for c in receipt["cells"]}
    assert vc["ctl"] == "PRESENT", vc  # ctl's board renders (the class: the board lives)
    arch = receipt["class"]["ctl_arch"]
    assert arch["verdict"] == "ABSENT", arch  # the class: the arch zone dead on ctl
    assert arch["arch_px"] == 0, arch
    for name in restoring:
        assert vc[name] == "PRESENT", (name, vc)
    for name in ("uvfull", "down") + tuple(sorted(absent_new)):
        assert vc[name] == "ABSENT", (name, vc)
    assert receipt["class"]["named"] == ["zbox", "yin", "uvopaque", "xshift"], receipt["class"]
    assert receipt["class"]["still_absent"] == [v for v in VARIANTS[1:] if v not in restoring], receipt["class"]
    # the arch-alive ctl (the class-died scenario): the same board + the arch
    # drawn above it — the zone law must now name PRESENT
    for frame, fname in ((0, "a1"), (1, "a2")):
        im, d = base(frame)
        d.rectangle([sx0, 300, sx1, 330], fill=(95, 70, 41))
        draw_arch(d, sx0, sx1)
        im.save(f"{tmp}/shots/probe-sign-ctl-{fname}.png")
    receipt4 = run_battery(f"{tmp}/scenes", f"{tmp}/shots")
    ccell4 = next(c for c in receipt4["cells"] if c["variant"] == "ctl")
    assert ccell4["verdict"] == "PRESENT", ccell4
    arch4 = receipt4["class"]["ctl_arch"]
    assert arch4["verdict"] == "PRESENT", arch4  # the zone catches the drawn arch
    assert arch4["arch_px"] >= MIN_CONTENT, arch4
    # restore the board-only ctl (the class state) for the remaining asserts
    for frame, fname in ((0, "a1"), (1, "a2")):
        im, d = base(frame)
        d.rectangle([sx0, 300, sx1, 330], fill=(95, 70, 41))
        im.save(f"{tmp}/shots/probe-sign-ctl-{fname}.png")
    # the missing-leg law: an absent triplet names itself, never raises
    os.remove(f"{tmp}/shots/probe-sign-yin-a2.png")
    receipt2 = run_battery(f"{tmp}/scenes", f"{tmp}/shots")
    ycell = next(c for c in receipt2["cells"] if c["variant"] == "yin")
    assert ycell.get("verdict") == "ABSENT" and "error" in ycell, ycell
    # the buried guard: a full-dark a1 names BURIED
    Image.new("RGB", (W, H), (10, 10, 10)).save(f"{tmp}/shots/probe-sign-ctl-a1.png")
    # rebuild the whole set (the ctl tamper above rode one file)
    receipt3 = run_battery(f"{tmp}/scenes", f"{tmp}/shots")
    ccell = next(c for c in receipt3["cells"] if c["variant"] == "ctl")
    assert ccell.get("verdict") == "BURIED", ccell
    print("probe-verdict selftest: ALL OK (discrimination, missing legs, buried guard)")


def selftest_funnel():
    """The funnel family's discrimination (15-e30l, the v2 verifier riding
    15-e30o): twelve synthetic quadruplets — the funnel silhouette drawn into
    a1/a2 for every variant; the slot's DARK column drawn only for the
    restoring set (zbox, boxzero, boxthin, v2proud, boxslab — the box-law
    route: the e34 witness measured the boxes rendering the dark column,
    the e35 slab leg pre-registers the same route at the faithful depth;
    bothsides — the e37 winding-side route: the flipped copies render the
    away-winding rows from the walk's vantage at the plane's own position),
    the brass slot for the still-absent set (ctl reproduces the class,
    uvfull/uvopaque/deep/zedge ride the controls, uvstretch rides UNMEASURED
    until its flight — the honest default). The v2 verifier reads
    the dark's LOCALIZATION: the opening region (bins 3-8 of the mask
    bbox's 16-bin profile) carries the restore, the below-mouths share
    (bins 11-13) reported separately. The same noise laws ride: the
    drifting cloud, the flickering flame, the wandering mob."""
    tmp = "/tmp/probe-verdict-selftest-funnel"
    shutil.rmtree(tmp, ignore_errors=True)
    os.makedirs(f"{tmp}/scenes", exist_ok=True)
    os.makedirs(f"{tmp}/shots", exist_ok=True)
    W, H = 640, 360
    restoring = {"zbox", "boxzero", "boxthin", "v2proud", "boxslab", "bothsides"}
    for i, name in enumerate(FUNNEL_VARIANTS):
        page = f"{tmp}/scenes/gallery-{FUNNEL_NS}-p{FUNNEL_PAGE0 + 1 + i}.tsv"
        x, y, z = -5 + 2 * i, -60, 9
        with open(page, "w", encoding="utf-8") as f:
            f.write(f"# vantage: {x + 0.5:g} {y + 1} {z - 8}\n")
            f.write(f"cell\t{x}\t{y}\t{z}\t{FUNNEL_NS}:funnelprobe_{name}"
                    f"[facing=north,powered=false,shape=retracted,waterlogged=false]"
                    f"#qfprobe_{name}\t0\t0\n")

        def base(frame):
            im = Image.new("RGB", (W, H), (150, 190, 240))
            d = ImageDraw.Draw(im)
            d.rectangle([0, 300, W, H], fill=(123, 123, 114))     # the gray wall/floor
            d.ellipse([frame * 2, 20, frame * 2 + 60, 45], fill=(235, 235, 235))  # the cloud
            cx = W // 2 + (frame % 2) * 3                          # the flame flickers
            d.rectangle([cx - 2, 280, cx + 2, 300], fill=(90, 60, 30))
            d.ellipse([cx - 4, 270, cx + 4, 282], fill=(250, 180, 60))
            mx = 40 + frame * 5                                    # the wanderer
            d.rectangle([mx, 285, mx + 10, 300], fill=(60, 50, 45))
            return im, d

        # the funnel's frame anchor: a brass silhouette 90x120 centered;
        # the slot = the 36x44 dark column in its lower half (the witness's
        # own geometry: the vertical opening rides the body's center)
        fx0, fx1 = W // 2 - 45, W // 2 + 45
        fy0, fy1 = 200, 320
        sx0, sx1 = W // 2 - 18, W // 2 + 18
        sy0, sy1 = 240, 300
        for fname, frame in (("a1", 0), ("a2", 1)):
            im, d = base(frame)
            d.rectangle([fx0, fy0, fx1, fy1], fill=(136, 143, 138))   # the brass shell
            if name in restoring:
                d.rectangle([sx0, sy0, sx1, sy1], fill=(40, 42, 44))  # the dark slot
            im.save(f"{tmp}/shots/{FUNNEL_STEM}-{name}-{fname}.png")
        for fname, frame in (("b1", 2), ("b2", 3)):
            im, d = base(frame)
            im.save(f"{tmp}/shots/{FUNNEL_STEM}-{name}-{fname}.png")

    receipt = run_battery(f"{tmp}/scenes", f"{tmp}/shots", family="funnel")
    vc = {c["variant"]: c.get("verdict") for c in receipt["cells"]}
    sc = {c["variant"]: c.get("slot") for c in receipt["cells"]}
    od = {c["variant"]: c.get("opening_dark") for c in receipt["cells"]}
    bins = {c["variant"]: c.get("slot_dark_bins") for c in receipt["cells"]}
    # the profile accounts the total: bins sum == slot_dark_px everywhere
    for name, bb in bins.items():
        assert sum(bb) == next(c for c in receipt["cells"]
                               if c["variant"] == name)["slot_dark_px"], (name, bb)
    assert vc["ctl"] == "PRESENT", vc   # ctl's shell renders (the class: the body lives)
    assert sc["ctl"] == "ABSENT", sc    # the class: the slot rides brass (dark ABSENT)
    assert receipt["class"]["ctl_slot"]["dark_px"] < MIN_SLOT, receipt["class"]
    for name in restoring:
        assert vc[name] == "PRESENT" and sc[name] == "PRESENT", (name, vc, sc)
        # the v2 verifier: the dark lands INSIDE the opening region
        assert od[name] >= MIN_SLOT, (name, od)
    for name in ("uvfull", "uvopaque", "deep", "zedge", "uvstretch"):
        assert sc[name] == "ABSENT", (name, sc)
    assert receipt["class"]["named"] == sorted(restoring, key=FUNNEL_VARIANTS.index), \
        receipt["class"]
    assert receipt["class"]["still_absent"] == [v for v in FUNNEL_VARIANTS[1:] if v not in restoring], \
        receipt["class"]
    # the slot-alive ctl (the class-died scenario): the same shell + the dark
    # slot drawn — the slot measure must now name PRESENT
    for fname, frame in (("a1", 0), ("a2", 1)):
        im, d = base(frame)
        d.rectangle([fx0, fy0, fx1, fy1], fill=(136, 143, 138))
        d.rectangle([sx0, sy0, sx1, sy1], fill=(40, 42, 44))
        im.save(f"{tmp}/shots/{FUNNEL_STEM}-ctl-{fname}.png")
    receipt4 = run_battery(f"{tmp}/scenes", f"{tmp}/shots", family="funnel")
    ccell4 = next(c for c in receipt4["cells"] if c["variant"] == "ctl")
    assert ccell4["verdict"] == "PRESENT", ccell4
    assert ccell4["slot"] == "PRESENT" and ccell4["slot_dark_px"] >= MIN_SLOT, ccell4
    # restore the brass-slot ctl (the class state) for the remaining asserts
    for fname, frame in (("a1", 0), ("a2", 1)):
        im, d = base(frame)
        d.rectangle([fx0, fy0, fx1, fy1], fill=(136, 143, 138))
        im.save(f"{tmp}/shots/{FUNNEL_STEM}-ctl-{fname}.png")
    # the missing-leg law: an absent triplet names itself, never raises
    os.remove(f"{tmp}/shots/{FUNNEL_STEM}-boxthin-a2.png")
    receipt2 = run_battery(f"{tmp}/scenes", f"{tmp}/shots", family="funnel")
    bcell = next(c for c in receipt2["cells"] if c["variant"] == "boxthin")
    assert bcell.get("verdict") == "ABSENT" and "error" in bcell, bcell
    # the buried guard: a full-dark a1 names BURIED
    Image.new("RGB", (W, H), (10, 10, 10)).save(f"{tmp}/shots/{FUNNEL_STEM}-ctl-a1.png")
    receipt3 = run_battery(f"{tmp}/scenes", f"{tmp}/shots", family="funnel")
    ccell = next(c for c in receipt3["cells"] if c["variant"] == "ctl")
    assert ccell.get("verdict") == "BURIED", ccell
    print("probe-verdict funnel selftest: ALL OK (slot discrimination, missing legs, buried guard)")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--scenes", default="srv-wall/c-imagine/scenes",
                    help="the dir carrying the per-variant pages")
    ap.add_argument("--shots", default="ours-shots",
                    help="the dir carrying probe-sign/probe-funnel-<variant>-a1/a2/b1/b2.png")
    ap.add_argument("--wide", default=None,
                    help="the wide-band manual frame (recorded, never parsed)")
    ap.add_argument("--out", default="diag-probe-sign.json")
    ap.add_argument("--family", default="sign", choices=["sign", "funnel"],
                    help="the battery family (sign = the 15-e14 chain planes, "
                         "funnel = the 15-e30l slot planes)")
    ap.add_argument("--selftest", action="store_true")
    args = ap.parse_args()
    if args.selftest:
        if args.family == "funnel":
            selftest_funnel()
        else:
            selftest()
        return
    receipt = run_battery(args.scenes, args.shots, args.wide, args.family)
    with open(args.out, "w") as f:
        json.dump(receipt, f, indent=1)
    print(f"probe-verdict ({args.family}): {args.out}")
    for c in receipt["cells"]:
        line = (f"  {c['variant']:8s} {c.get('verdict', '?'):7s} "
                f"stable={c.get('stable_px', 0):>6} largest={c.get('largest', 0):>6}")
        if "slot_dark_px" in c:
            line += f" slot_dark={c['slot_dark_px']:>5} slot={c.get('slot', '?')}"
        if "bbox" in c and c["bbox"]:
            b = c["bbox"]
            line += f" bbox=({b['x0']},{b['y0']})-({b['x1']},{b['y1']})"
        if "error" in c:
            line += f" [{c['error']}]"
        print(line)
    cl = receipt.get("class", {})
    if args.family == "funnel":
        slot = cl.get("ctl_slot") or {}
        print(f"  class: ctl={cl.get('ctl')} ctl_slot={slot.get('verdict')} "
              f"(dark_px={slot.get('dark_px')}) restored={cl.get('named')} "
              f"still_absent={cl.get('still_absent')}")
    else:
        arch = cl.get("ctl_arch") or {}
        print(f"  class: ctl={cl.get('ctl')} ctl_arch={arch.get('verdict')} "
              f"(arch_px={arch.get('arch_px')}) restored={cl.get('named')} "
              f"still_absent={cl.get('still_absent')}")


if __name__ == "__main__":
    main()
