#!/usr/bin/env python3
"""Checks a capture.json from run-client.sh (real client). No third-party deps.

Checks:
  1. Block-model counts (states and quads) against the R1 headless numbers (cited, not re-run).
  2. Create shaft BER (real client, Flywheel off) against the baked shaft quads (axis=y, not waterlogged)
     rotated about the block's vertical axis by the captured Create angle. Sign and zero-angle controls.
  3. Squirrel counts (quads, vertices) against the R1 PoC numbers (72 quads, 288 vertices; inputs differ).
Usage: python3 -I compare.py <capture.json>
"""
import json
import math
import sys
from collections import Counter

R1_BLOCKS = {  # biomesoplenty:fir_planks, biomesoplenty:fir_fence, create:shaft (headless R1, 1.21.1)
    "biomesoplenty:fir_planks": (1, 6),
    "biomesoplenty:fir_fence": (32, 832),
    "create:shaft": (6, 36),
}


def key_of(quad_vertices):
    return tuple(sorted((round(x, 3), round(y, 3), round(z, 3), round(u, 3), round(v, 3))
                        for (x, y, z, u, v, *_rest) in quad_vertices))


def rotate_y(quad, deg):
    c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
    out = []
    for vtx in quad:
        x, y, z, u, v = vtx[:5]
        # same convention as solve_theta: angle = atan2(z, x) in the (x, z) plane
        xr = c * (x - 0.5) - s * (z - 0.5) + 0.5
        zr = s * (x - 0.5) + c * (z - 0.5) + 0.5
        out.append((xr, y, zr, u, v))
    return out


def solve_theta(baked_quads, ber_quads):
    """Rotation (deg, about the vertical axis through (0.5, 0.5)) mapping baked vertices to BER vertices.
    Vertices are paired by (y, u, v); rotation keeps y and UV."""
    def index(quads):
        idx = {}
        for q in quads:
            for vtx in q:
                x, y, z, u, v = vtx[:5]
                idx[(round(y, 4), round(u, 4), round(v, 4))] = (x - 0.5, z - 0.5)
        return idx
    a, b = index(baked_quads), index(ber_quads)
    sx = sy = 0.0
    n = 0
    for k, (xa, za) in a.items():
        if k not in b:
            continue
        xb, zb = b[k]
        ra, rb = math.hypot(xa, za), math.hypot(xb, zb)
        if ra < 1e-9 or rb < 1e-9:
            continue
        d = math.atan2(zb, xb) - math.atan2(za, xa)
        sx += math.cos(d)
        sy += math.sin(d)
        n += 1
    if n == 0:
        return None
    return math.degrees(math.atan2(sy, sx))


def match_count(a_keys, b_keys):
    return sum((Counter(a_keys) & Counter(b_keys)).values())


def main(path):
    d = json.load(open(path))
    ok = True
    if "error" in d:
        print("capture error:", d["error"])
        return 1
    print("block models (capture vs R1 headless counts, R1 not re-run here):")
    for bid, (n_states, n_quads) in R1_BLOCKS.items():
        b = d["block_models"][bid]
        states = b["states"]
        quads = sum(len(s["quads"]) for s in states)
        good = len(states) == n_states and quads == n_quads
        ok &= good
        print(f"  {bid}: states {len(states)} (R1 {n_states}), quads {quads} (R1 {n_quads}) -> {'OK' if good else 'DIFF'}")

    ber = d["ber_shaft"]
    baked = None
    for s in d["block_models"]["create:shaft"]["states"]:
        if "axis=y,waterlogged=false" in s["state"]:
            baked = s["quads"]
    baked_quads = [[tuple(v) for v in q["v"]] for q in baked]
    ber_quads = []
    for buf in ber["buffers"]:
        for q in buf["quads"]:
            ber_quads.append([tuple(v[:5]) for v in q])
    angle = ber["angle_before_deg"]
    print(f"BER shaft: speed {ber['speed']}, Create getAngleForBe {angle:.4f} deg (before) / {ber['angle_after_deg']:.4f} (after),"
          f" {len(ber_quads)} quads vs baked {len(baked_quads)} quads")
    theta = solve_theta(baked_quads, ber_quads)
    rigid = theta is not None and match_count([key_of(rotate_y(q, theta)) for q in baked_quads],
                                              list(Counter(key_of(q) for q in ber_quads).elements()))
    print(f"  rotation solved from UV-matched vertices: {theta:+.4f} deg (not equal to getAngleForBe)" if theta is not None
          else "  rotation: no UV match")
    results = {"solved": rigid if theta is not None else 0}
    target = Counter(key_of(q) for q in ber_quads)
    for label, deg in [("getAngleForBe +", angle), ("getAngleForBe -", -angle), ("zero (control)", 0.0)]:
        rotated = [key_of(rotate_y(q, deg)) for q in baked_quads]
        results[label] = match_count(rotated, list(target.elements()))
        print(f"  baked rotated by {label} ({deg:+.4f} deg): matched {results[label]}/{len(ber_quads)} quads")
    print(f"  BER == baked under solved rotation: {results['solved']}/{len(ber_quads)} quads")
    ber_ok = results["solved"] == len(ber_quads) == len(baked_quads) and results["zero (control)"] < len(ber_quads)
    ok &= ber_ok
    print(f"  -> {'OK' if ber_ok else 'DIFF'}")

    sq = d["squirrel"]
    sq_quads = sum(len(bf["quads"]) for bf in sq["buffers"])
    sq_verts = sum(bf["vertices"] for bf in sq["buffers"])
    sq_ok = sq_quads == 72 and sq_verts == 288
    print(f"squirrel: {sq_quads} quads, {sq_verts} vertices (R1 PoC 72/288; inputs differ, count check only) -> {'OK' if sq_ok else 'DIFF'}")
    ok &= sq_ok
    print("RESULT:", "PASS" if ok else "FAIL")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
