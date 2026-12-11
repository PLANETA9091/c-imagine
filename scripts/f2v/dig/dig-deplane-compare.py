#!/usr/bin/env python3
"""15-e35 THE DISCRIMINATOR DIG, LEG 2: the cohort comparison.

Reads the interior-rows.tsv the leg-1 scan wrote and computes, per cohort,
the feature distributions + the separation reads:

  - the tile alpha inside the row's uv window (the e21 law's own axis):
    the opaque-texel share buckets (fully transparent, mixed, fully opaque)
  - the material column (the render layer)
  - the c2 column (the capture's own flag column)
  - the thin axis (x vs y)
  - the normalized plane position (the thin axis' center in the mesh bbox)
  - the other-axes boundary touch count (0 = fully enclosed, the interior
    law's own axis at the other axes)
  - the light columns (block/sky light at capture)
  - the shade/alpha columns
  - the sprite families (the top sprites per cohort)

Each feature reads as: the dying cohort's distribution vs the living one —
a discriminator must be ~1.0 on DYING and ~0.0 on LIVING (or the inverse),
anything riding ~equal on both is NOT the discriminator.
"""
import collections
import sys

TSV = sys.argv[1] if len(sys.argv) > 1 else "/tmp/gv35/dig/interior-rows.tsv"

rows = []
with open(TSV, encoding="utf-8") as f:
    hdr = f.readline().rstrip("\n").split("\t")
    for line in f:
        parts = line.rstrip("\n").split("\t")
        if len(parts) == len(hdr):
            rows.append(dict(zip(hdr, parts)))
print(f"rows: {len(rows)}")

COHORTS = ["DYING", "RED-OTHER", "LIVING"]


def bucket(frac_rows, fn):
    out = {}
    for c in COHORTS:
        sub = [r for r in rows if r["cohort"] == c]
        n = len(sub)
        if not n:
            out[c] = {"n": 0}
            continue
        counts = collections.Counter(fn(r) for r in sub)
        out[c] = {"n": n,
                  **{k: f"{v} ({v / n:.1%})" for k, v in counts.most_common(8)}}
    return out


def alpha_share(r):
    tot, op = r.get("alpha_total", ""), r.get("alpha_opaque", "")
    if tot == "" or op == "":
        return "no-tile"
    tot, op = int(tot), int(op)
    if op == 0:
        return "fully-transparent"
    if op == tot:
        return "fully-opaque"
    s = op / tot
    if s >= 0.95:
        return "mostly-opaque(95+)"
    if s >= 0.5:
        return "mixed(50-95)"
    return "mostly-transparent(<50)"


print("\n== THE TILE ALPHA INSIDE THE ROW'S UV WINDOW (the e21 axis) ==")
for c, d in bucket(rows, alpha_share).items():
    print(f"  {c:10s} n={d.pop('n'):7d}  {d}")

print("\n== THE MATERIAL COLUMN ==")
for c, d in bucket(rows, lambda r: r["mat"]).items():
    print(f"  {c:10s} n={d.pop('n'):7d}  {d}")

print("\n== THE C2 COLUMN ==")
for c, d in bucket(rows, lambda r: r["c2"]).items():
    print(f"  {c:10s} n={d.pop('n'):7d}  {d}")

print("\n== THE THIN AXIS ==")
for c, d in bucket(rows, lambda r: r["axis"]).items():
    print(f"  {c:10s} n={d.pop('n'):7d}  {d}")

print("\n== THE OTHER-AXES BOUNDARY TOUCH (0=fully enclosed) ==")
for c, d in bucket(rows, lambda r: r["other_touch"]).items():
    print(f"  {c:10s} n={d.pop('n'):7d}  {d}")


def norm_bucket(r):
    p = float(r["norm_pos"])
    if p <= 0.1 or p >= 0.9:
        return "edge(<=10%)"
    if p <= 0.25 or p >= 0.75:
        return "near-edge(10-25%)"
    if 0.4 <= p <= 0.6:
        return "center(40-60%)"
    return "mid"


print("\n== THE NORMALIZED PLANE POSITION (the thin axis in the mesh bbox) ==")
for c, d in bucket(rows, norm_bucket).items():
    print(f"  {c:10s} n={d.pop('n'):7d}  {d}")

print("\n== THE LIGHT COLUMNS (block/sky) ==")
for c, d in bucket(rows, lambda r: f'{r["light0"]}/{r["light1"]}').items():
    print(f"  {c:10s} n={d.pop('n'):7d}  {d}")

print("\n== THE SHADE COLUMN MIN ==")
for c, d in bucket(rows, lambda r: round(float(r["shade_min"]), 2) if r["shade_min"] else "?").items():
    print(f"  {c:10s} n={d.pop('n'):7d}  {d}")

print("\n== THE TOP SPRITES PER COHORT ==")
for c in COHORTS:
    sub = [r for r in rows if r["cohort"] == c]
    fam = collections.Counter(
        "/".join(r["sprite"].replace("~", "").split(":")[-1].split("/")[:3])
        for r in sub)
    print(f"  {c:10s} n={len(sub):7d}  top: {fam.most_common(10)}")

print("\n== THE ALPHA-COLUMN MIN (the row's own alpha) ==")
for c, d in bucket(rows, lambda r: "1.0" if float(r["alpha_min"] or 1) >= 1.0 else "<1.0").items():
    print(f"  {c:10s} n={d.pop('n'):7d}  {d}")

# the joint read: the alpha bucket x the cohort, as percentages, with the
# funnel's own share under each bucket
print("\n== THE SEPARATION MATRIX: alpha bucket x cohort (row % within cohort) ==")
mat = collections.defaultdict(collections.Counter)
for r in rows:
    mat[alpha_share(r)][r["cohort"]] += 1
for b, cc in sorted(mat.items(), key=lambda kv: -sum(kv[1].values())):
    tot = {c: sum(v.values()) for c, v in
           ((c, collections.Counter()) for c in COHORTS)}
    tot = {c: sum(1 for r in rows if r["cohort"] == c) for c in COHORTS}
    print(f"  {b:24s} " + "  ".join(
        f"{c}:{cc[c] / tot[c]:6.1%}" for c in COHORTS))
