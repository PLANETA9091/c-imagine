#!/usr/bin/env python3
"""Compare original native stills on the physically shared middle shaft.
Source contains connected neighbor shafts; target is one captured model.
A source-geometry diagnostic excludes the neighbor and unmatched end caps,
never alters the full frame parity gate, and includes all rectangle pixels.
"""
import argparse
import importlib.util
import json
from pathlib import Path
import numpy as np
from PIL import Image

spec=importlib.util.spec_from_file_location("mask",Path(__file__).with_name("native-model-mask-report.py"))
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)


def build(truth,targets,quad,out):
    t=json.loads((truth/"motion-receipt.json").read_text())
    cell=np.array(t["shaft"]);mesh=[]
    if t["axis"]!="x":raise ValueError("this diagnostic is for native X shaft")
    for line in quad.read_text().splitlines():
        c=line.split("\t");v=np.array([float(x) for x in c[3:23]]).reshape(4,5)
        xyz=v[:,:3]/16+cell
        if np.ptp(xyz[:,0])<.9:continue
        xyz[:,0]=np.clip(xyz[:,0],cell[0]+.28,cell[0]+.72)
        mesh.append((tuple(cell),xyz,v[:,3:]/16,np.ones((4,4),dtype=np.uint8)*255,"solid"))
    if len(mesh)!=4:raise ValueError("not a native four-side shaft")
    mask,rect=m.source_mask(mesh,{"cell":t["shaft"],"camera":t["camera"],"yaw":t["yaw"],"pitch":t["pitch"]})
    x0,y0,x1,y1=rect
    interior=mask.copy();padded=np.pad(mask,1,constant_values=False)
    for dy,dx in ((0,1),(2,1),(1,0),(1,2)):
        interior &= padded[dy:dy+mask.shape[0],dx:dx+mask.shape[1]]
    def still(root,receipt):
        c=next(r for r in receipt["clips"] if r["condition"]=="unpowered")
        if c.get("speed_before",c.get("source_speed"))!=0:raise ValueError("not stationary")
        path=root/"unpowered.png"
        if m.oj.ow.sha(path)!=c["preview_sha256"]:raise ValueError("actual native screenshot changed")
        return np.asarray(Image.open(path).convert("RGB")).astype(np.int16)[y0:y1,x0:x1]
    a=still(truth,t)
    report={"scope":"native rest-only physical central shaft surfaces diagnostic, no changes to full gate",
            "source":truth.name,"roi":rect,"comparisons":{}}
    for target in targets:
        o=json.loads((target/"motion-receipt.json").read_text())
        if any(o[k]!=t[k] for k in ("shaft","camera","yaw","pitch","axis")):raise ValueError("camera or cell differs")
        delta=np.abs(a-still(target,o))
        report["comparisons"][target.name]={"model":m.metrics(delta,mask),"interior":m.metrics(delta,interior),
                                             "all":m.metrics(delta,np.ones_like(mask))}
    out.write_text(json.dumps(report,indent=2)+"\n")
    print(json.dumps(report,indent=2))


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--truth",type=Path,required=True)
    p.add_argument("--target",type=Path,action="append",required=True)
    p.add_argument("--quad",type=Path,required=True)
    p.add_argument("--out",type=Path,required=True)
    a=p.parse_args();build(a.truth,a.target,a.quad,a.out)
if __name__=="__main__":main()
