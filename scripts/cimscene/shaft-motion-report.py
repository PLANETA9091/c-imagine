#!/usr/bin/env python3
"""Measure actual native video liveness for the captured shaft probe.

Compare stop/run/stop at a common model-centred ROI. Do not frame-align,
adjust the clips, infer source speed from pixels, or count this as exact
phase/shading/whole-scene parity.
"""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import subprocess

import numpy as np

spec=importlib.util.spec_from_file_location("oj",Path(__file__).with_name("orbit-join.py"))
oj=importlib.util.module_from_spec(spec);spec.loader.exec_module(oj)


def sha(path):
    h=hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda:f.read(1024*1024),b""):h.update(chunk)
    return h.hexdigest()


def read_roi(path,roi):
    x,y,w,h=roi
    p=subprocess.run(["ffmpeg","-v","error","-nostdin","-i",str(path),"-vf",f"crop={w}:{h}:{x}:{y}",
                      "-f","rawvideo","-pix_fmt","rgb24","-threads","1","-"],
                     stdout=subprocess.PIPE,check=True)
    data=np.frombuffer(p.stdout,dtype=np.uint8)
    if not len(data) or len(data)%(w*h*3):raise ValueError("invalid native video frame payload")
    return data.reshape(-1,h,w,3)


def roi_for(receipt):
    # Central half-block of the actual shaft; not the motor or the adjoining
    # shaft end. Fixed physical dimensions covering the rotated square.
    c=np.asarray(receipt["shaft"])+.5
    points=[oj.project(receipt["camera"],receipt["yaw"],receipt["pitch"],c+np.asarray([dx,dy,dz]))
            for dx in (-.22,.22) for dy in (-.28,.28) for dz in (-.28,.28)]
    x0=max(0,int(np.floor(min(p[0] for p in points))));x1=min(oj.W,int(np.ceil(max(p[0] for p in points))))
    y0=max(0,int(np.floor(min(p[1] for p in points))));y1=min(oj.H,int(np.ceil(max(p[1] for p in points))))
    # ffmpeg crop aligns chroma to even coordinates on some input formats.
    return (x0//2*2,y0//2*2,(x1-x0)//2*2,(y1-y0)//2*2)


def measure(frames):
    f=frames.astype(np.int16)
    delta=np.abs(np.diff(f,axis=0))
    different=np.any(delta>0,axis=3)
    # Gray shaft and green terrain have distinct chroma; this is only an
    # independent video-liveness signal, not a parity mask or acceptance.
    gray=(np.max(f,axis=3)-np.min(f,axis=3)<24)&(np.mean(f,axis=3)>35)
    areas=gray.sum(axis=(1,2))
    changes=np.mean(different,axis=(1,2))
    def autocorrelate(series):
        signals={}
        if np.std(series)>1e-6:
            sig=(series-series.mean())/series.std()
            for lag in range(10,min(30,len(sig)-5)):
                if np.std(sig[:-lag])>1e-6 and np.std(sig[lag:])>1e-6:
                    signals[str(lag)]=float(np.corrcoef(sig[:-lag],sig[lag:])[0,1])
        return signals
    # Distinct diagnostic of square geometric recurrence: remove luminance
    # from the low-chroma classifier so darkening cannot make the gray
    # material's silhouette appear to vanish. Still report the original
    # thresholded signal above to expose actual lighting regressions.
    chroma_areas=(np.max(f,axis=3)-np.min(f,axis=3)<24).sum(axis=(1,2))
    return {"frames":len(f),"consecutive_rgb_mae":float(delta.mean()),
            "changing_frame_fraction":float(np.mean(changes>.001)),
            "changed_pixel_fraction":float(changes.mean()),
            "gray_area_min":int(areas.min()),"gray_area_max":int(areas.max()),
            "gray_area_std":float(areas.std()),"area_autocorrelation_lags":autocorrelate(areas),
            "chroma_only_area_min":int(chroma_areas.min()),"chroma_only_area_max":int(chroma_areas.max()),
            "chroma_only_autocorrelation_lags":autocorrelate(chroma_areas)}


def build(truth,ours,out):
    tpath=truth/"motion-receipt.json";opath=ours/"motion-receipt.json"
    t=json.loads(tpath.read_text());o=json.loads(opath.read_text())
    if o["source_receipt_sha256"]!=sha(tpath):raise ValueError("target source receipt mismatch")
    for k in ("shaft","camera","yaw","pitch","axis"):
        if t[k]!=o[k]:raise ValueError("motion fixture/camera mismatch")
    roi=roi_for(t);r={"schema":"native-shaft-motion-liveness-v1","roi":roi,
                     "scope":"observed native stop/run/stop and source speed replay; no phase/surface/whole-scene parity claim","stacks":{}}
    for stack,root,rec in (("truth",truth,t),("ours",ours,o)):
        r["stacks"][stack]={}
        for c in rec["clips"]:
            path=root/c["file"]
            if sha(path)!=c["sha256"]:raise ValueError("native video changed")
            speed=c["speed_before"] if stack=="truth" else c["source_speed"]
            source_speed=next(x["speed_before"] for x in t["clips"] if x["condition"]==c["condition"])
            if speed!=source_speed:raise ValueError("replayed speed differs from observed native speed")
            r["stacks"][stack][c["condition"]]={"source_speed":speed,**measure(read_roi(path,roi))}
    speed=t["clips"][1]["speed_before"]
    r["source_rate_degrees_per_tick"]=speed*3/10
    r["theoretical_square_silhouette_period_seconds"]=90/(abs(speed)*6)
    out.write_text(json.dumps(r,indent=2)+"\n")
    for stack,v in r["stacks"].items():
        for label,s in v.items():print(stack,label,{k:v for k,v in s.items() if not k.endswith("autocorrelation_lags")})
    return r


def main():
    p=argparse.ArgumentParser(description=__doc__)
    for n in ("truth","ours","out"):p.add_argument("--"+n,type=Path,required=True)
    a=p.parse_args();build(a.truth,a.ours,a.out)
if __name__=="__main__":main()
