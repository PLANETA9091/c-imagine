#!/usr/bin/env python3
"""Plan exact per-light-pair display groups from native model captures.

No picture data or guessed brightness values. A cell can use the uniform
partition only if *every* captured polygon has one constant light pair.
Inter-vertex gradients, unknown tails, and empty meshes stay explicit.
The output is a diagnostic/implementation plan, not a rendered parity result.
"""
import argparse
from collections import Counter, defaultdict
import hashlib
import json
from pathlib import Path
import re


def state_key(state):
    base, _, props = state.lower().partition("[")
    return base + ("[" + ",".join(sorted(props.rstrip("]").split(","))) + "]" if props else "")


def light_pairs(row):
    """Match the native QuadDump row shapes; never mistake vertex 3 for vertex 0."""
    cols = row.split("\t")
    shape = len(cols)
    if shape in (39, 40):
        return None
    if shape not in (41, 42, 47, 48):
        raise ValueError(f"unknown native row shape {shape}")
    named = shape in (42, 48)
    if named and cols[39] not in ("solid", "cutout", "translucent"):
        raise ValueError("unknown captured material")
    tail = [int(x) for x in cols[40 if named else 39:]]
    if any(not 0 <= x <= 15 for x in tail):
        raise ValueError("invalid native light nibble")
    pairs = list(zip(tail[::2], tail[1::2]))
    if len(pairs) == 1:
        pairs *= 4
    return pairs


def partition(rows):
    groups = defaultdict(list)
    gradients, unknown = [], []
    if rows == ["# cimscene native empty mesh v1"]:
        return {"empty": True, "row_count": 0, "groups": {}, "gradients": [], "unknown": []}
    if not rows:
        raise ValueError("empty capture file without native empty-mesh marker")
    for idx, row in enumerate(rows):
        if not row:
            raise ValueError("blank native capture row")
        pairs = light_pairs(row)
        if pairs is None:
            unknown.append(idx)
        elif len(set(pairs)) != 1:
            gradients.append(idx)
        else:
            groups[f"{pairs[0][0]}/{pairs[0][1]}"].append(idx)
    all_rows = [i for g in groups.values() for i in g] + gradients + unknown
    assert sorted(all_rows) == list(range(len(rows))), "partition lost or duplicated a polygon"
    return {"empty": False, "row_count": len(rows), "groups": dict(sorted(groups.items())),
            "gradients": gradients, "unknown": unknown}


def build(manifest, ctx_file, quad_dir, field_file):
    cells = {}
    for row in manifest.read_text().splitlines():
        p = row.split("\t")
        if p[0] != "cell" or p[1] == "x":
            continue
        coord = tuple(map(int, p[1:4]))
        if coord in cells:
            raise ValueError(f"duplicate manifest cell {coord}")
        cells[coord] = state_key(p[4])
    if not cells:
        raise ValueError("no actual manifest cells")
    ctx = {}
    for row in ctx_file.read_text().splitlines():
        x,y,z,key = row.split("\t")
        coord = (int(x),int(y),int(z))
        if coord in ctx or not re.fullmatch(r"q[0-9a-f]+",key):
            raise ValueError("duplicate or invalid native context")
        ctx[coord] = key[1:]
    if set(cells) != set(ctx):
        raise ValueError("native context does not exactly cover manifest cells")
    bindings = set()
    for row in (quad_dir/"rows.tsv").read_text().splitlines():
        state, marker, digest = row.partition("#q")
        if not marker:
            raise ValueError("invalid native capture binding")
        bindings.add((state_key(state),digest))
    field = {}
    if field_file:
        for row in field_file.read_text().splitlines()[1:]:
            x,y,z,b,s = map(int,row.split("\t"))
            if (x,y,z) in field or not (0 <= b <= 15 and 0 <= s <= 15):
                raise ValueError("invalid or duplicate field record")
            field[x,y,z] = (b,s)
    results, census = [], defaultdict(Counter)
    for coord, state in sorted(cells.items()):
        h = ctx[coord]
        if (state,h) not in bindings:
            raise ValueError(f"context {coord} not bound to native state {state}#{h}")
        data = (quad_dir/(h+".tsv")).read_bytes()
        plan = partition(data.decode().splitlines())
        f = census[state.split("[")[0]]
        f["cells"] += 1
        f["rows"] += plan["row_count"]
        f["uniform_rows"] += sum(map(len,plan["groups"].values()))
        f["gradient_rows"] += len(plan["gradients"])
        f["unknown_rows"] += len(plan["unknown"])
        f["mixed_uniform_cells"] += len(plan["groups"]) > 1 and not (plan["gradients"] or plan["unknown"])
        if plan["groups"]:
            f["dominant_pin_mismatched_rows"] += sum(map(len,plan["groups"].values())) - max(map(len,plan["groups"].values()))
        x,y,z = coord
        front = field.get((x,y,z-1))
        if field_file and front is None:
            raise ValueError(f"missing front-air source field for {coord}")
        if front is not None:
            f["front_pin_mismatched_rows"] += sum(len(v) for k,v in plan["groups"].items() if k != f"{front[0]}/{front[1]}")
        results.append({"coordinate":coord,"state":state,"native_hash":h,
                        "source_sha256":hashlib.sha256(data).hexdigest(),"front_air":front,**plan})
    return {"schema":"native-light-partition-v1",
            "scope":"native capture partition only; no rendering, animation or parity claim",
            "cells":len(cells),"families":dict(census),"plans":results}


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--manifest",type=Path,required=True)
    p.add_argument("--ctx",type=Path,required=True)
    p.add_argument("--quads",type=Path,required=True)
    p.add_argument("--field",type=Path)
    p.add_argument("--out",type=Path,required=True)
    a=p.parse_args()
    r=build(a.manifest,a.ctx,a.quads,a.field)
    a.out.write_text(json.dumps(r,indent=2,sort_keys=True)+"\n")
    print(json.dumps({k:v for k,v in r.items() if k != "plans"},indent=2))


if __name__=="__main__":
    main()
