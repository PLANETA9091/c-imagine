#!/usr/bin/env python3
"""15-e45 the cavity-shade route's local algebra receipt: a faithful Python
mirror of GalleryPack.cavityShadePlanes (the strict-interior test, the
fullbright line, the (15,15) law, the per-channel scale, the %.3f format),
run against (a) the fixture mesh (the same asserts the Java selftest
carries) and (b) the REAL anchor/pushing/pulling meshes (the expected live
scaled-row census)."""
import json

K = [0.347, 0.427, 0.687]

def jfmt(x):
    # Java String.format("%.3f") = RoundingMode.HALF_UP; the fixture's
    # values sit far from any tie, so Python's round-half-even agrees here
    s = f"{x:.3f}"
    return s

def cavity_shade(rows, warnings):
    bbox = None
    for line in rows:
        c = line.split("\t")
        if len(c) < 23:
            continue
        try:
            for i in range(4):
                x = float(c[3 + i * 5]); y = float(c[4 + i * 5]); z = float(c[5 + i * 5])
                if bbox is None:
                    bbox = [x, x, y, y, z, z]
                # every vertex of every row feeds the extent (the Java fix)
                bbox = [min(bbox[0], x), max(bbox[1], x), min(bbox[2], y),
                        max(bbox[3], y), min(bbox[4], z), max(bbox[5], z)]
        except ValueError:
            pass
    if bbox is None:
        return rows
    out = []
    scaled = 0
    for line in rows:
        c = line.split("\t")
        if len(c) < 35:
            out.append(line)
            continue
        try:
            vs = [(float(c[3 + i * 5]), float(c[4 + i * 5]), float(c[5 + i * 5])) for i in range(4)]
            rgb = [float(c[23 + i]) for i in range(12)]
        except ValueError:
            out.append(line)
            continue
        strict = all(bbox[2 * k] + 1e-7 < v[k] < bbox[2 * k + 1] - 1e-7
                     for v in vs for k in range(3))
        if not strict:
            out.append(line)
            continue
        mean = sum(rgb) / 12.0
        if mean >= 0.995:
            out.append(line)
            continue
        if len(c) in (41, 42) and c[-2].strip() == "15" and c[-1].strip() == "15":
            out.append(line)
            continue
        r = c[:]
        for v in range(4):
            for ch in range(3):
                val = max(0.0, min(1.0, rgb[v * 3 + ch] * K[ch]))
                r[23 + v * 3 + ch] = jfmt(val)
        out.append("\t".join(r))
        scaled += 1
    if scaled:
        warnings.append(f"cavityshade: {scaled}/{len(rows)} rows scaled")
    return out

# ---------- (a) the fixture asserts ----------
def colored_row(sprite, verts, r, g, b, lb, ls):
    p = [sprite, "1", "-1"]
    for v in verts:
        p += [str(v[0]), str(v[1]), str(v[2]), str(v[3]), str(v[4])]
    for _ in range(4):
        p += [str(r), str(g), str(b)]
    p += ["1.000000"] * 4
    p += ["cutout", lb, ls]
    return "\t".join(p)

def legacy_row(sprite, verts):
    p = [sprite, "1", "-1"]
    for v in verts:
        p += [str(v[0]), str(v[1]), str(v[2]), str(v[3]), str(v[4])]
    return "\t".join(p)

failures = []
def expect(cond, msg):
    if not cond:
        failures.append(msg)

panelV = [[0, 0, 8, 0, 0], [16, 0, 8, 16, 0], [16, 6, 8, 16, 6], [0, 6, 8, 0, 6]]
boundary = colored_row("test:panel", panelV, 0.6, 0.6, 0.6, "0", "14")
cavity = colored_row("test:plate", [[4, 2, 13, 0, 0], [12, 2, 13, 8, 0],
                                    [12, 5, 13, 8, 3], [4, 5, 13, 0, 3]], 0.6, 0.6, 0.6, "0", "14")
fullbright = colored_row("test:art", [[4, 6, 13, 0, 0], [12, 6, 13, 8, 0],
                                      [12, 9, 13, 8, 3], [4, 9, 13, 0, 3]], 1.0, 1.0, 1.0, "0", "14")
fullbright_tail = colored_row("test:art2", [[4, 10, 13, 0, 0], [12, 10, 13, 8, 0],
                                            [12, 12, 13, 8, 3], [4, 12, 13, 0, 3]], 0.6, 0.6, 0.6, "15", "15")
legacy = legacy_row("test:legacy", [[4, 13, 14, 0, 0], [12, 13, 14, 8, 0],
                                    [12, 14, 14, 8, 3], [4, 14, 14, 0, 3]])
mesh = ["# cimscene native mesh v1", boundary, cavity, fullbright, fullbright_tail, legacy]
warn = []
out = cavity_shade(mesh, warn)
expect(len(out) == len(mesh), f"fixture: row count {len(out)}")
expect(out[0] == mesh[0], "fixture: comment verbatim")
expect(out[1] == mesh[1], "fixture: boundary byte-identical")
cc = out[2].split("\t")
expect(len(cc) == 42, f"fixture: arity {len(cc)}")
expect(cc[23] == "0.208" and cc[24] == "0.256" and cc[25] == "0.412",
       f"fixture: scale got {cc[23]}/{cc[24]}/{cc[25]}")
expect(cc[32] == "0.208" and cc[33] == "0.256" and cc[34] == "0.412", "fixture: last vertex")
expect(cc[35] == "1.000000" and cc[39] == "cutout" and cc[40] == "0" and cc[41] == "14",
       f"fixture: tail ride {cc[35]}/{cc[39]}/{cc[40]}/{cc[41]}")
expect(out[3] == mesh[3], "fixture: fullbright byte-identical")
expect(out[4] == mesh[4], "fixture: (15,15) byte-identical")
expect(out[5] == mesh[5], "fixture: legacy byte-identical")
expect(len(warn) == 1, f"fixture: receipt {warn}")
out2 = cavity_shade(mesh, [])
expect(out2 == out, "fixture: deterministic")

# ---------- (b) the REAL meshes: the expected live scaled-row census ----------
CTX = "/tmp/gv45/meshes/seed-pack/scenes/gallery-create-p15.ctx.tsv"
ctx = {}
for line in open(CTX):
    p = line.split("\t")
    if len(p) >= 4:
        ctx[(int(p[0]), int(p[1]), int(p[2]))] = p[3].strip().lstrip("q")

G0, Y0 = -5, -60
print("== the real north meshes' expected scaled-row census ==")
for stem, col, row, name in [
        ("anchor north retracted", 0, 0, "north retracted"),
        ("north pushing", 4, 0, "north pushing"),
        ("north pulling", 6, 0, "north pulling")]:
    bx, by = G0 + col, Y0 + row
    h = ctx[(bx, by, 9)]
    rows = [l.rstrip("\n") for l in open(f"/tmp/gv45/meshes/seed-pack/quads/{h}.tsv")
            if l.strip() and not l.startswith("#")]
    warn = []
    out = cavity_shade(rows, warn)
    n_scaled = sum(1 for a, b in zip(rows, out) if a != b)
    n_fullbright = 0
    n_legacy = sum(1 for l in rows if len(l.split("\t")) < 35)
    print(f"{name:18s} hash={h[:8]} rows={len(rows)} scaled={n_scaled} legacy={n_legacy} "
          f"warn={warn}")

print("\nFAILURES:", len(failures))
for f in failures:
    print(" -", f)
print("ALGEBRA", "ALL OK" if not failures else "BROKEN")
