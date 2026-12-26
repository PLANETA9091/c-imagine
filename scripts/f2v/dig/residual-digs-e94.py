#!/usr/bin/env python3
"""15-e94 THE HONEST RESIDUAL MASS'S OWN DIGS — the mesh_red 49 per family,
measured offline on the e93 verification flight's own artifacts (the
no-shots law: the evidence rides the flight's downloaded shots + joins +
the seed meshes + the mod jars — never pixels of a new render).

THE REPLICATION LAW: the dig imports the join's OWN engine
(scripts/cimscene/gallery-diff.py — load/crop_cell/best_ae) so the
per-cell aes reproduce the join's numbers byte-exact; the profiles ride
the join's own best shift.

THE RESIDUAL MASS (the e93 flight receipt's own census, artifact re-read):
  create:chute 9            join-sm-create-p22 (s6)      render-level
  ae2:light_detector 9      join-sm-ae2-p22 (s6)        render-level
  supplementaries:rope 7    join-sm-supplementaries-p157 (s13)  render-level
  ae2:pattern_provider 7    join-sm-ae2-p22 (s6)        render-level
  ae2:chiseled_quartz_stairs 6  join-sm-ae2-p2 (s2)     render-level
  dynamictrees:warped_wart 5    p34 (s2) 3 + p35 (s3) 2  DEAL-DIVERGENCE
  farmersdelight:white_hanging_canvas_sign 4  p30 (s14) render-level
  ae2:molecular_assembler 2     join-sm-ae2-p22 (s6)    render-level

SECTIONS
  1  the red inventory: the 49 rows re-read off the pulled joins.
  2  the per-cell pixel dig: the join's own engine; the replicated ae
     byte-exact vs the join's, the delta band profile, the byte-match.
  3  the deal diff: the truth manifest vs the ours (pack/seed) manifest
     per hosting page — the deal-divergence cells named.
  4  the mesh read: the seed ctx's mesh hashes at the red cells, the
     quads TSV's quad count / textures.
  5  the verdict table (printed + the JSON receipt).

Usage:
  residual-digs-e94.py [--selftest]
Env: E94_WORK (default /home/z/my-project/work/e94).
"""
import argparse
import importlib.util
import json
import os
import sys
from collections import Counter

import numpy as np

WORK = os.environ.get("E94_WORK", "/home/z/my-project/work/e94")
JOINS = os.path.join(WORK, "artifacts/sm-joins")
SHOTS = os.path.join(WORK, "shots")
SEED = os.path.join(WORK, "seed/seed-pack")
REPO = os.environ.get("E94_REPO", "/home/z/my-project/repo")

_spec = importlib.util.spec_from_file_location(
    "gd", os.path.join(REPO, "scripts/cimscene/gallery-diff.py"))
gd = importlib.util.module_from_spec(_spec)
sys.modules["gd"] = gd
_spec.loader.exec_module(gd)
gd.PITCH = 2  # the sm lane's own pitch (the e93 dig's crop law)

HOSTS = [
    ("create:chute", 6, "create", 22),
    ("ae2:light_detector", 6, "ae2", 22),
    ("ae2:pattern_provider", 6, "ae2", 22),
    ("ae2:molecular_assembler", 6, "ae2", 22),
    ("ae2:chiseled_quartz_stairs", 2, "ae2", 2),
    ("dynamictrees:warped_wart", 2, "dynamictrees", 34),
    ("dynamictrees:warped_wart", 3, "dynamictrees", 35),
    ("supplementaries:rope", 13, "supplementaries", 157),
    ("farmersdelight:white_hanging_canvas_sign", 14, "farmersdelight", 30),
]

RESIDUAL_PREFIXES = ("chute[", "light_detector[", ":rope[", "pattern_provider[",
                     "chiseled_quartz_stairs[", "warped_wart[",
                     "white_hanging_canvas_sign[", "molecular_assembler[")


def load_manifest(path):
    cells = {}
    if not os.path.exists(path):
        return cells
    for line in open(path, encoding="utf-8", errors="replace"):
        c = line.rstrip("\n").split("\t")
        if c and c[0] == "cell" and len(c) >= 5 and c[1] not in ("x", "col"):
            cells[(c[1], c[2])] = c[4]
    return cells


def truth_manifest(shard, ns, page):
    root = os.path.join(WORK, "artifacts", f"wall-truth-meta-{shard}")
    if not os.path.isdir(root):
        return {}
    for dirpath, _dirs, files in os.walk(root):
        want = f"gallery-{ns}-p{page}.tsv"
        if want in files:
            return load_manifest(os.path.join(dirpath, want))
    return {}


def ours_manifest(shard, ns, page):
    return load_manifest(os.path.join(
        JOINS, f"s{shard}-manifests", f"gallery-ours-{ns}-p{page}-ours.tsv"))


def delta_profile(a, b, dx, dy):
    oo = np.roll(np.roll(b, dy, axis=0), dx, axis=1)
    d = np.abs(a - oo).sum(axis=2)
    h, w = d.shape
    m = gd.ALIGN_MARGIN
    core = d[m:h - m, m:w - m]
    tot = int(core.sum()) or 1
    rows_, cols_ = core.shape
    bands = [round(float(core[rows_ * i // 3: rows_ * (i + 1) // 3].sum()) / tot, 3)
             for i in range(3)]
    cols3 = [round(float(core[:, cols_ * i // 3: cols_ * (i + 1) // 3].sum()) / tot, 3)
             for i in range(3)]
    byte_ok = (np.abs(a[m:h - m, m:w - m] - oo[m:h - m, m:w - m]) <= 2).all(axis=2)
    return {"bands_v": bands, "bands_h": cols3,
            "byte_match": round(float(byte_ok.mean()), 3),
            "hot_px": int((core > 30).sum())}


def mesh_for_page(page_ns_page, x, y):
    ctx = os.path.join(SEED, "scenes", f"{page_ns_page}.ctx.tsv")
    if not os.path.exists(ctx):
        return []
    hits = []
    for line in open(ctx, encoding="utf-8", errors="replace"):
        c = line.rstrip("\n").split("\t")
        if len(c) >= 4 and c[0] == str(x) and c[1] == str(y):
            q = os.path.join(SEED, "f2v", "quads", c[3][1:] + ".tsv")
            if os.path.exists(q):
                hits.append(q)
    return hits


def mesh_stats(qpath):
    texs = Counter()
    n = 0
    xs_lo = ys_lo = zs_lo = 1e9
    xs_hi = ys_hi = zs_hi = -1e9
    for line in open(qpath, encoding="utf-8", errors="replace"):
        c = line.rstrip("\n").split("\t")
        if len(c) < 16:
            continue
        n += 1
        texs[c[0]] += 1
        vals = []
        for v in c[4:16]:
            try:
                vals.append(float(v))
            except ValueError:
                pass
        for i, v in enumerate(vals):
            if i % 3 == 0:
                xs_lo, xs_hi = min(xs_lo, v), max(xs_hi, v)
            elif i % 3 == 1:
                ys_lo, ys_hi = min(ys_lo, v), max(ys_hi, v)
            else:
                zs_lo, zs_hi = min(zs_lo, v), max(zs_hi, v)
    return {"quads": n, "textures": dict(texs.most_common(3)),
            "bbox": [round(xs_lo, 1), round(ys_lo, 1), round(zs_lo, 1),
                     round(xs_hi, 1), round(ys_hi, 1), round(zs_hi, 1)]}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--selftest", action="store_true")
    args = ap.parse_args()
    if args.selftest:
        # the crop law + the engine link: a synthetic shift must re-align,
        # and the crop must be the pitch-2 box (~111 px on the sm wall).
        im = np.zeros((gd.H, gd.W, 3), dtype=np.int64)
        cell, box = gd.crop_cell(im, 1, 1)
        assert 100 <= cell.shape[0] <= 115 and 100 <= cell.shape[1] <= 115, cell.shape
        a = np.zeros((56, 56, 3), dtype=np.int64)
        yy, xx = np.mgrid[0:56, 0:56]
        a[..., 0] = (xx * 3 + yy) % 256
        a[..., 1] = (xx * 5 + yy * 2) % 256
        b = np.roll(a, 1, axis=1)
        r = gd.aligned_ae(a, b)
        assert r[0] == 0 and r[1] == -1 and r[2] == 0, r
        print("selftest OK")
        return 0

    receipt = {"schema": "residual-digs-e94-v2", "engine": "gallery-diff.py imported",
               "families": []}
    for fam, shard, ns, page in HOSTS:
        jname = f"join-sm-{ns}-p{page}.s{shard}.json"
        jpath = os.path.join(JOINS, jname)
        if not os.path.exists(jpath):
            print(f"MISSING join {jname}")
            continue
        jd = json.load(open(jpath))
        prefix = fam + "["
        reds = [r for r in jd["residual_rows"]
                if str(r.get("state", "")).startswith(prefix)
                and r.get("verdict") == "RED"]
        tman = truth_manifest(shard, ns, page)
        oman = ours_manifest(shard, ns, page)
        only_t = sorted(set(tman) - set(oman))
        only_t_res = [tman[k] for k in only_t
                      if any(p in tman[k] for p in RESIDUAL_PREFIXES)]
        entry = {"family": fam, "join": jname, "reds": len(reds),
                 "deal_truth_only": only_t_res,
                 "deal_identical": len(only_t) == 0, "cells": []}
        tp = os.path.join(SHOTS, str(shard), "truth", f"gal-p-{ns}{page}.png")
        op = os.path.join(SHOTS, str(shard), "ours", f"ours-gal-p-{ns}{page}.png")
        timg = gd.load(tp) if os.path.exists(tp) else None
        oimg = gd.load(op) if os.path.exists(op) else None
        seen = set()
        n_exact = 0
        for r in reds:
            key = (r.get("col"), r.get("row"))
            cell_out = {"state": r["state"], "col": r.get("col"), "row": r.get("row"),
                        "join_ae": r.get("ae"), "join_shift": r.get("shift"),
                        "self_ae": r.get("self_ae")}
            if timg is not None and oimg is not None and key[0] is not None \
                    and key not in seen:
                seen.add(key)
                a, _ = gd.crop_cell(timg, r["col"], r["row"])
                b, _ = gd.crop_cell(oimg, r["col"], r["row"])
                rep = gd.best_ae(a, b)
                cell_out["replicated_ae"] = rep["v"]
                cell_out["shift"] = [rep["dx"], rep["dy"]]
                if rep["v"] == r.get("ae"):
                    n_exact += 1
                cell_out["profile"] = delta_profile(a, b, rep["dx"], rep["dy"])
                x = gd.GALLERY_X0 + r["col"] * gd.PITCH
                y = gd.GALLERY_Y0 + r["row"] * gd.PITCH
                meshes = []
                for dx in (0, 1):
                    for dy in (0, 1):
                        for q in mesh_for_page(f"gallery-{ns}-p{page}", x + dx, y + dy):
                            meshes.append(mesh_stats(q))
                if meshes:
                    cell_out["meshes"] = meshes
            entry["cells"].append(cell_out)
        entry["ae_byte_exact"] = n_exact
        receipt["families"].append(entry)
        n_rep = sum(1 for c in entry["cells"] if "replicated_ae" in c)
        deal = "DEAL-DIVERGENCE" if only_t_res else ("deal-identical" if entry["deal_identical"] else "deal-other-diff")
        print(f"{fam:44s} reds={entry['reds']} cells_dug={n_rep} "
              f"ae_exact={n_exact}/{n_rep} {deal}")
        for c in entry["cells"]:
            if "replicated_ae" not in c:
                continue
            prof = c["profile"]
            meshes = c.get("meshes", [])
            quads = "+".join(str(m["quads"]) for m in meshes) or "-"
            print(f"   c{c['col']}r{c['row']} ae {c['join_ae']}->{c['replicated_ae']} "
                  f"shift {c['shift']} match={prof['byte_match']} "
                  f"bands_v={prof['bands_v']} hot={prof['hot_px']} quads={quads}")

    out = os.path.join(WORK, "residual-digs-e94.json")
    json.dump(receipt, open(out, "w"), indent=1)
    print("receipt ->", out)
    return 0


if __name__ == "__main__":
    sys.exit(main())
