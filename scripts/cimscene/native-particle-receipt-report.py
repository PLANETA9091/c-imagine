#!/usr/bin/env python3
"""Verify the real embedded Create motor's *event receipt*, not particle pixels."""
import argparse
import hashlib
import json
from pathlib import Path
import math

MARKER = "native-kinetic-layer particle-receipt "

def read_events(log):
    events = []
    for line in log.splitlines():
        if MARKER not in line:
            continue
        fields = line.split(MARKER,1)[1].split("\t",11)
        if len(fields)!=12 or fields[0]!="particle" or fields[2] not in ("true","false"):
            raise ValueError("malformed native particle receipt")
        x,y,z = map(float,fields[3:6])
        dx,dy,dz,speed = map(float,fields[7:11])
        if not all(map(math.isfinite,(x,y,z,dx,dy,dz,speed))):
            raise ValueError("nonfinite particle receipt")
        events.append(dict(recipient=fields[1],force=fields[2]=="true",
                           origin=[x,y,z],count=int(fields[6]),delta=[dx,dy,dz],speed=speed,
                           options=json.loads(fields[11])))
    return events

def verify(log,motion):
    if "tick failed" in log or "native-kinetic-layer failed" in log:
        raise ValueError("real embedded tick failed")
    clips=motion["clips"]
    if [c["condition"] for c in clips]!=["unpowered","powered","stopped"]:
        raise ValueError("missing actual motor cycle")
    for clip,rpm,ticked in zip(clips,(0,16,0),(2,3,2)):
        for phase in ("before_native","after_native"):
            s=clip[phase]
            if (s["rpm"],s["ticked"],s["incomplete_ticks"])!=(rpm,ticked,0):
                raise ValueError("native incomplete tick or speed mismatch")
        if clip["after_native"]["samples"]<=clip["before_native"]["samples"]:
            raise ValueError("native sampling did not progress")
    events=read_events(log)
    rotation=[e for e in events if e["options"].get("type")=="create:rotation_indicator"]
    if not rotation:
        raise ValueError("no actual Create event receipt")
    for e in rotation:
        if (e["recipient"],e["force"],e["origin"],e["count"],e["delta"],e["speed"])!=(
                "*",False,[31.5,-56.5,9.5],20,[0.,0.,0.],1.):
            raise ValueError("native emission envelope differs")
        # Expected values from native Create 6.0.10 motor's own kinetic handler and codec.
        options=e["options"]
        if options != {"type":"create:rotation_indicator","axis":"x","color":2293538,
                       "life_span":10,"speed":10.0,"radius1":0.75,"radius2":0.65}:
            raise ValueError("native rotation indicator codec mismatch")
    return {"scope":"embedded Create motor event received by Paper; no custom particle visual delivery claimed",
            "visual_parity":False,"events":events,"rotation_events":len(rotation),
            "requested_rotation_particles":sum(e["count"] for e in rotation),
            "native_max_incomplete_ticks":max(c[p]["incomplete_ticks"] for c in clips for p in ("before_native","after_native"))}

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--log",required=True,type=Path)
    parser.add_argument("--motion",required=True,type=Path)
    parser.add_argument("--out",required=True,type=Path)
    args=parser.parse_args()
    log=args.log.read_bytes()
    motion=args.motion.read_bytes()
    result=verify(log.decode(errors="replace"),json.loads(motion))
    result.update(log_sha256=hashlib.sha256(log).hexdigest(),
                  motion_receipt_sha256=hashlib.sha256(motion).hexdigest())
    args.out.write_text(json.dumps(result,indent=2)+"\n")
    print(json.dumps(result))
if __name__=="__main__":
    main()
