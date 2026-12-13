#!/usr/bin/env python3
"""15-e51: THE BLOCK-LIGHT AXIS TEST - the .light pairs at RED vs GREEN cells
for cage + palm_door + a control green family."""
import json, re, sys, glob, os
sys.path.insert(0, "/home/z/my-project/scripts")

MESH = "/tmp/gv50/meshes/seed-pack"

def cells_for(fam, shard_dirs):
    out = []
    for d in shard_dirs:
        for jf in sorted(glob.glob(f"/tmp/gv50/{d}/join-*p*.json")):
            base = os.path.basename(jf)
            if not base.startswith(f"join-{fam}-"):
                continue
            j = json.load(open(jf))
            for r in j.get("rows", []):
                if r.get("verdict") in ("RED", "GREEN") and fam.split("-")[0] in r.get("state", ""):
                    r["_shard"] = d
                    out.append(r)
    return out

def pair_at(r):
    pg = r["page"]
    ctx = f"{MESH}/scenes/{pg}.ctx.tsv"
    light = f"{MESH}/scenes/{pg}.light"
    if not os.path.exists(ctx):
        return None
    lines = open(ctx).read().splitlines()
    idx = r["row"] + r["col"]
    if idx >= len(lines):
        return None
    x, y, z, h = lines[idx].split("\t")
    for ln in open(light):
        c = ln.split("\t")
        if len(c) >= 5 and c[0] == x and c[1] == y and c[2] == z:
            return (int(c[3]), int(c[4]))
    return None

shard_dirs = ["report0", "report7", "report8", "report9"]
for fam, pat in (("supplementaries", "cage"), ("biomesoplenty", "palm_door")):
    rows = cells_for(fam, shard_dirs)
    rows = [r for r in rows if pat in r["state"]]
    stats = {}
    for r in rows:
        p = pair_at(r)
        if p is None: continue
        stats.setdefault(r["verdict"], []).append(p)
    print(f"== {pat}:")
    for v in ("RED", "GREEN"):
        ps = stats.get(v, [])
        if not ps: continue
        blocks = sorted(p[0] for p in ps)
        print(f"  {v} n={len(ps)} block-light distribution: {blocks}")
