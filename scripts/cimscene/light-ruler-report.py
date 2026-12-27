#!/usr/bin/env python3
"""Compare raw measured light response on ordinary real vanilla blocks.

Require verified native frame receipts and same seven physical conditions.
Use the optical ruler to verify noon camera placement. Color differences
are reported, not normalized. This is diagnostic evidence, not a model
parity score or proof of arbitrary light states.
"""
import argparse
import hashlib
import importlib.util
import json
import pathlib

import numpy as np
from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
def load(name, file):
    spec = importlib.util.spec_from_file_location(name,HERE/file)
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m

ruler = load("camera_ruler","orbit-camera-ruler.py")
capture = load("light_capture","light-ruler-capture.py")


def load_receipt(directory, stack):
    r=json.loads((directory/"light-receipt.json").read_text())
    if r["stack"] != stack or r["schema"]!="native-light-ruler-v1":
        raise ValueError(f"{directory}: wrong stack or schema")
    rows={}
    expected={name:(tick,level) for name,tick,level in capture.CONDITIONS}
    for rec in r["frames"]:
        n=rec["condition"]
        if n not in expected or n in rows or (rec["time"],rec["light"])!=expected[n]:
            raise ValueError("unexpected, duplicate or wrong physical condition")
        path=directory/(n+".png")
        if rec["file"]!=path.name or hashlib.sha256(path.read_bytes()).hexdigest()!=rec["frame_sha256"]:
            raise ValueError(f"unverified frame {path}")
        rows[n]=path
    if set(rows)!=set(expected):
        raise ValueError(f"incomplete conditions {set(expected)-set(rows)}")
    return rows


def compare(truth, ours):
    t,o=load_receipt(truth,"truth"),load_receipt(ours,"ours")
    optical=ruler.compare(t["day"],o["day"])
    if not optical["projection_ok"]:
        raise ValueError("noon optical calibration failed")
    out={"schema":"native-light-ruler-report-v1","projection":optical,"conditions":{}}
    for name,tick,level in capture.CONDITIONS:
        frames=[]
        for path in (t[name],o[name]):
            im=Image.open(path).convert("RGB")
            if im.size!=(ruler.W,ruler.H):
                raise ValueError(f"wrong frame dimensions: {path}")
            frames.append(np.asarray(im,dtype=np.int16))
        markers={}
        for color,pos in ruler.MARKERS.items():
            sx,sy=ruler.project((pos[0]+.5,pos[1]+.5,pos[2]))
            # Fixed 16x16 patch within the actual front face, no alignment.
            x,y=round(sx),round(sy)
            a,b=[f[y-8:y+8,x-8:x+8] for f in frames]
            med=[np.median(v,axis=(0,1)) for v in (a,b)]
            markers[color]={"truth_median_rgb":med[0].tolist(),"ours_median_rgb":med[1].tolist(),
                            "signed_median_delta":(med[1]-med[0]).tolist(),
                            "raw_mean_abs_channel_delta":float(np.abs(a-b).mean())}
        out["conditions"][name]={"time":tick,"light":level,"markers":markers}
    return out


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--truth",type=pathlib.Path,required=True)
    p.add_argument("--ours",type=pathlib.Path,required=True)
    p.add_argument("--out",type=pathlib.Path,required=True)
    args=p.parse_args()
    report=compare(args.truth,args.ours)
    args.out.write_text(json.dumps(report,indent=2,sort_keys=True)+"\n")
    for n,r in report["conditions"].items():
        print(n, {k:v["signed_median_delta"] for k,v in r["markers"].items()})

if __name__=="__main__":
    main()
