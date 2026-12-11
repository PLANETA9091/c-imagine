#!/usr/bin/env python3
"""15-e35 THE DISCRIMINATOR DIG, LEG 3: the enclosure feature.

THE HYPOTHESIS (the dig's legs 1-2 named the correlates but not the law):
the belt funnel's dying chamber planes are CLOSED-CAVITY planes — each
perpendicular plane connects two rendered z-const plates (the tube's
front/back), and the mesh encloses the plane on all four sides (the
tube's own walls). The living machines' interior planes (the water
wheel's spokes, the cogwheels' hubs) sit in OPEN structure. The client's
replay may kill the enclosed-cavity planes while rendering the open ones.

THE FEATURE per interior perpendicular plane: how many of its four
edges are buttressed by a neighboring coplanar-family row (for an
x-const plane: y-const rows at its y0/y1 overlapping in z, z-const rows
at its z0/z1 overlapping in y). 4/4 = ENCLOSED (the cavity class);
less = open structure.

THE READ: the enclosure distribution per cohort (DYING vs the living
41-col sample), plus the per-state enclosed share.
"""
import collections
import os
import sys

quads = sys.argv[1] if len(sys.argv) > 1 else "/tmp/gv35/meshes/seed-pack/quads"
dig = sys.argv[2] if len(sys.argv) > 2 else "/tmp/gv35/dig/interior-rows.tsv"
EPS = 0.01


def read_tsv(path):
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.rstrip("\n")
            if line and not line.startswith("#"):
                yield line.split("\t")


def verts(r):
    return [(float(r[3 + i * 5]), float(r[3 + i * 5 + 1]), float(r[3 + i * 5 + 2]))
            for i in range(4)]


def spans(vs):
    return [max(v[k] for v in vs) - min(v[k] for v in vs) for k in range(3)]


def overlaps(a0, a1, b0, b1):
    return min(a1, b1) - max(a0, b0) > EPS


def plane_index(rows):
    """(x-const, y-const, z-const) flat planes as (fixed, lo, hi, other_lo, other_hi)."""
    xq, yq, zq = [], [], []
    for r in rows:
        if len(r) < 23:
            continue
        try:
            vs = verts(r)
        except ValueError:
            continue
        sp = spans(vs)
        if min(sp) >= 1e-6:
            continue
        k = sp.index(min(sp))
        lo = [min(v[k2] for v in vs) for k2 in range(3)]
        hi = [max(v[k2] for v in vs) for k2 in range(3)]
        rec = (lo[k], lo[k], hi[k], lo[(k + 1) % 3], hi[(k + 1) % 3],
               lo[(k + 2) % 3], hi[(k + 2) % 3])
        (xq if k == 0 else yq if k == 1 else zq).append(rec)
    return xq, yq, zq


def enclosed_count(vs, k, xq, yq, zq):
    """For an x/y-const plane, count its four buttressed edges."""
    lo = [min(v[i] for v in vs) for i in range(3)]
    hi = [max(v[i] for v in vs) for i in range(3)]
    c = lo[k]
    if k == 0:  # x-const: spans z x y; edges at y0,y1 (y-const) and z0,z1 (z-const)
        edges = [
            ("y0", yq, lo[1], hi[2], lo[1]),
            ("y1", yq, hi[1], hi[2], lo[1]),
            ("z0", zq, lo[2], lo[1], hi[1]),
            ("z1", zq, hi[2], lo[1], hi[1]),
        ]
    else:       # y-const: spans x x z; edges at x0,x1 (x-const) and z0,z1 (z-const)
        edges = [
            ("x0", xq, lo[0], hi[2], lo[0]),
            ("x1", xq, hi[0], hi[2], lo[0]),
            ("z0", zq, lo[2], lo[0], hi[0]),
            ("z1", zq, hi[2], lo[0], hi[0]),
        ]
    got = 0
    for _name, q, fixed, olo, ohi in edges:
        for (fc, flo, fhi, alo, ahi, blo, bhi) in q:
            if abs(fc - fixed) <= EPS and overlaps(alo, ahi, olo, ohi) \
                    and overlaps(blo, bhi, min(lo[(k + 1) % 3], lo[(k + 2) % 3]),
                                 max(hi[(k + 1) % 3], hi[(k + 2) % 3])):
                got += 1
                break
    return got


def main():
    # the cohort's meshes from the dig TSV
    mesh_cohort = {}
    for parts in read_tsv(dig):
        mesh_cohort.setdefault(parts[3], parts[1])
    out = collections.defaultdict(collections.Counter)
    state_enc = collections.defaultdict(lambda: [0, 0])
    n_done = 0
    for qh, coh in sorted(mesh_cohort.items()):
        path = os.path.join(quads, f"{qh}.tsv")
        if not os.path.isfile(path):
            continue
        rows = list(read_tsv(path))
        try:
            xq, yq, zq = plane_index(rows)
        except ValueError:
            continue
        for r in rows:
            if len(r) < 23:
                continue
            try:
                vs = verts(r)
            except ValueError:
                continue
            sp = spans(vs)
            if min(sp) >= 1e-6:
                continue
            k = sp.index(min(sp))
            if k == 2:
                continue
            lo = [min(v[i] for v in vs) for i in range(3)]
            hi = [max(v[i] for v in vs) for i in range(3)]
            b_lo = min(min(v[k] for v in verts(rr)) for rr in rows
                       if len(rr) >= 23)
            # interior test (the dig's own law, recomputed cheaply): skip
            # boundary planes — recompute the mesh bbox properly
            bbox = None
            for rr in rows:
                if len(rr) < 23:
                    continue
                try:
                    rvs = verts(rr)
                except ValueError:
                    continue
                for (x, y, z) in rvs:
                    if bbox is None:
                        bbox = [x, x, y, y, z, z]
                    else:
                        bbox[0] = min(bbox[0], x); bbox[1] = max(bbox[1], x)
                        bbox[2] = min(bbox[2], y); bbox[3] = max(bbox[3], y)
                        bbox[4] = min(bbox[4], z); bbox[5] = max(bbox[5], z)
            if bbox is None:
                continue
            blo, bhi = bbox[k * 2], bbox[k * 2 + 1]
            if lo[k] <= blo + 1e-9 or hi[k] >= bhi - 1e-9:
                continue
            enc = enclosed_count(vs, k, xq, yq, zq)
            out[coh][enc] += 1
            st = None
            state_enc.setdefault(qh, [0, 0])
            state_enc[qh][0] += enc
            state_enc[qh][1] += 1
        n_done += 1
    print(f"meshes scanned: {n_done}")
    print("\n== THE ENCLOSURE FEATURE (buttressed edges of 4) ==")
    for coh, cc in out.items():
        n = sum(cc.values())
        full = cc[4]
        print(f"  {coh:10s} n={n:7d}  enclosed(4/4): {full} ({full / n:.1%})  " +
              "  ".join(f"{k}/4:{v} ({v / n:.1%})" for k, v in sorted(cc.items())))
    # the funnel states' own read
    print("\n== THE FUNNEL MESHES (the DYING cohort's enclosed share) ==")
    fn = 0
    fe = 0
    for qh, coh in mesh_cohort.items():
        if coh != "DYING":
            continue
        e, t = state_enc.get(qh, [0, 0])
        fn += t
        fe += e
    if fn:
        print(f"  DYING rows={fn} mean-enclosed={fe / fn:.2f}")


if __name__ == "__main__":
    main()
