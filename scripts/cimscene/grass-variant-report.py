#!/usr/bin/env python3
"""Independent background diagnostic: compare native grass model variant RNG.

This is not a parity gate, not a screen-fitted texture, and never modifies a
resource pack. The flat fixture's grass block Y and camera are supplied from
native scene data. The old/new rules are from the respective clients' block
position seed and weighted-model selection bytecode.
"""
import argparse
from collections import Counter
import importlib.util
import io
import json
from pathlib import Path
import zipfile

import numpy as np
from PIL import Image

spec=importlib.util.spec_from_file_location("orbit_join",Path(__file__).with_name("orbit-join.py"))
oj=importlib.util.module_from_spec(spec);spec.loader.exec_module(oj)


def signed(n,bits):
    n &= (1<<bits)-1
    return n-(1<<bits) if n&(1<<(bits-1)) else n


def position_seed(x,y,z):
    mixed=signed(x*3129871,32)^(z*116129781)^y
    return signed(mixed*mixed*42317861+mixed*11,64)>>16


def variants(x,y,z):
    # Source WeightedBakedModel: abs((int) nextLong()) % totalWeight.
    # Target WeightedList: nextInt(totalWeight). Both have four equal
    # rotations on grass and the same LegacyRandomSource seed.
    mask=(1<<48)-1
    state=(position_seed(x,y,z)^0x5deece66d)&mask
    state=(state*0x5deece66d+11)&mask
    modern=state>>46
    state=(state*0x5deece66d+11)&mask
    old=signed(state>>16,32)
    # Java Math.abs(Integer.MIN_VALUE) remains negative; remainder by 4
    # is zero, so Python abs makes the same result for this specific lane.
    return abs(old)%4,modern


def diagnose(truth, target, legacy_client, terrain_y, wall, angle, y0=500):
    t=oj.load_shots(truth)[wall][angle]; o=oj.load_shots(target)[wall][angle]
    if t["cam"] != o["cam"] or t["yaw"] != o["yaw"] or t["pitch"] != o["pitch"]:
        raise ValueError("background diagnosis requires matched native poses")
    a,b=[np.asarray(Image.open(q["file"]).convert("RGB")).astype(float) for q in (t,o)]
    if a.shape != b.shape or a.shape[:2] != (oj.H,oj.W):
        raise ValueError("native frame dimensions differ")
    with zipfile.ZipFile(legacy_client) as z:
        tex=np.asarray(Image.open(io.BytesIO(z.read("assets/minecraft/textures/block/grass_block_top.png"))).convert("RGB")).mean(2)
    if tex.shape!=(16,16):raise ValueError("unexpected source sprite shape")
    f,r,u=map(np.asarray,oj.camera_basis(t["yaw"],t["pitch"]))
    Y,X=np.mgrid[y0:oj.H,0:oj.W]
    ray=f[None,None,:]-(X[:,:,None]+.5-oj.W/2)*r[None,None,:]/oj.F-(Y[:,:,None]+.5-oj.H/2)*u[None,None,:]/oj.F
    if np.any(ray[:,:,1]>=0):raise ValueError("ground diagnostic strip contains sky-facing rays")
    ground=np.asarray(t["cam"])+(terrain_y+1-t["cam"][1])/ray[:,:,1,None]*ray
    coord=np.floor(ground[:,:,[0,2]]).astype(int)
    uv=np.floor((ground[:,:,[0,2]]-coord)*16).astype(int).clip(0,15)
    counts=Counter(); rows=[]
    for x,z in sorted(set(map(tuple,coord.reshape(-1,2)))):
        mask=(coord[:,:,0]==x)&(coord[:,:,1]==z)
        if mask.sum()<80:continue
        samples=[im[y0:][mask] for im in (a,b)]
        if any(((s[:,1]>s[:,0])&(s[:,1]>s[:,2])).mean()<.98 for s in samples):continue
        i,j=uv[mask].T
        predictions=[np.rot90(tex,k)[j,i] for k in range(4)]
        observed=[s.mean(1) for s in samples]
        scores=[[np.corrcoef(s,v)[0,1] if np.std(v)>1e-6 and np.std(s)>1e-6 else 0 for v in predictions] for s in observed]
        best=[int(np.argmax(q)) for q in scores]
        if min(max(q) for q in scores)<=.72:continue
        # The blockstate's positive Y rotation is the opposite sign to
        # numpy's image-array rotation around the top-down sprite.
        predicted=[(-v)%4 for v in variants(int(x),terrain_y,int(z))]
        counts["reliable"]+=1
        counts["different"]+=best[0]!=best[1]
        counts["source_rule_matches"]+=best[0]==predicted[0]
        counts["target_rule_matches"]+=best[1]==predicted[1]
        rows.append({"x":int(x),"y":terrain_y,"z":int(z),
                     "inferred_texture_orientations":best,"predicted":predicted,
                     "correlations":[float(max(q)) for q in scores]})
    return {"schema":"grass-variant-background-diagnostic-v1",
            "scope":"observed native terrain only; no model gate changed",
            "angle":angle,"terrain_y":terrain_y,"counts":dict(counts),"rows":rows}


def main():
    p=argparse.ArgumentParser(description=__doc__)
    for n in ("truth","target","legacy-client","out"):p.add_argument("--"+n,type=Path,required=True)
    p.add_argument("--terrain-y",type=int,required=True)
    p.add_argument("--wall",default="create-p0");p.add_argument("--angle",default="yaw+35")
    a=p.parse_args(); r=diagnose(a.truth,a.target,a.legacy_client,a.terrain_y,a.wall,a.angle)
    a.out.write_text(json.dumps(r,indent=2)+"\n")
    print(json.dumps({k:v for k,v in r.items() if k!="rows"},indent=2))
if __name__=="__main__":main()
