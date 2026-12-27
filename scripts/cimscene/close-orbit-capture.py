#!/usr/bin/env python3
"""Additional actual close-range captures of named native gallery cells.

Preserves ordinary page/orbit gates. Does not stage a different object,
modify backdrop or replace anything with a screenshot. Fresh page proof
and model-centered exact poses are recorded for diagnostic comparison.
"""
import argparse
import importlib.util
import json
import os
from pathlib import Path
import subprocess
import time

spec=importlib.util.spec_from_file_location("orbit_walk",Path(__file__).with_name("orbit-walk.py"))
ow=importlib.util.module_from_spec(spec);spec.loader.exec_module(ow)
ANGLES=[("front",0,0),("right",35,0),("left",-35,0),("rear",180,0),("up",35,-15)]
RADIUS=2.7


def capture(manifest, stack, transport, cells, out):
    if not os.environ.get("DISPLAY"):raise ValueError("private virtual display required")
    _,host,port,pw=transport.split(":",3)
    send=lambda cmd:ow.rcon_cmd(host,int(port),pw,cmd)
    rows,_=ow.read_manifest(str(manifest))
    by_coord={(int(r["x"]),int(r["y"]),int(r["z"])):r["state"].lower() for r in rows}
    if not cells or len(set(cells))!=len(cells) or any(c not in by_coord for c in cells):
        raise ValueError("cells must identify distinct existing native manifest rows")
    out.mkdir(parents=True,exist_ok=True)
    receipt=ow.stage_page(manifest,stack,send)
    receipt["schema"]="close-orbit-scene-v1"
    receipt["radius"]=RADIUS
    frames=[]
    root=Path(__file__).resolve().parents[2]
    time.sleep(8)
    for cell in cells:
        center=tuple(v+.5 for v in cell)
        for label,yaw,pitch in ANGLES:
            eye=ow.camera_position(center,yaw,pitch,RADIUS)
            tp,eye=ow.teleport_pose(eye,yaw,pitch)
            response=send("tp cimviewer %.2f %.2f %.2f %.1f %.1f"%tp)
            if "Teleported" not in response:raise RuntimeError("native camera teleport not confirmed")
            time.sleep(5)
            name="cell_"+"_".join(map(str,cell))+"_"+label+".png"
            path=out/name
            subprocess.run(["bash",str(root/"scripts/visual/world-shot.sh"),str(path.resolve())],cwd=root,check=True)
            frames.append({"cell":cell,"state":by_coord[cell],"angle":label,"camera":eye,
                           "yaw":yaw,"pitch":pitch,"file":name,"sha256":ow.sha(path)})
    if receipt["manifest_sha256"]!=ow.sha(manifest):raise RuntimeError("manifest changed")
    receipt["frames"]=frames
    (out/"close-orbit-receipt.json").write_text(json.dumps(receipt,indent=2)+"\n")
    print("CLOSE_ORBIT_COMPLETE",stack,len(frames))


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--manifest",type=Path,required=True)
    p.add_argument("--stack",choices=["truth","ours"],required=True)
    p.add_argument("--transport",required=True)
    p.add_argument("--cell",action="append",required=True,help="x,y,z")
    p.add_argument("--out",type=Path,required=True)
    a=p.parse_args()
    capture(a.manifest,a.stack,a.transport,[tuple(map(int,c.split(","))) for c in a.cell],a.out)
if __name__=="__main__":main()
