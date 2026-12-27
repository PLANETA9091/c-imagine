#!/usr/bin/env python3
"""Replay measured native source RPM samples on vanilla's model-space probe.

This tests the display rotation path with real source input. It deliberately
does not claim source/target phase lock, whole-scene equality, or automatic
runtime bridge support.
"""
import argparse
import importlib.util
import json
import os
import re
from pathlib import Path
import subprocess
import time
spec=importlib.util.spec_from_file_location("orbit_walk",Path(__file__).with_name("orbit-walk.py"))
ow=importlib.util.module_from_spec(spec);spec.loader.exec_module(ow)


DEFAULT_MODEL="create:shaft[axis=x,waterlogged=false]#qf8d0a3175db61654"


def spawned_model(response,expected):
    m=re.search(r"spawned native shaft cmd=([0-9]+(?:\.[0-9]+)?) model=(create:shaft\[axis=x,waterlogged=false\]#q[0-9a-f]{16})",response)
    if not m or m.group(2)!=expected:
        raise RuntimeError("actual target spawn model is missing or differs from expected native capture")
    return m.group(2),float(m.group(1))


def capture(transport,source,out,expected_model=DEFAULT_MODEL):
    display=os.environ.get("DISPLAY","")
    if display!=":77":raise ValueError("use isolated private virtual X display")
    _,host,port,pw=transport.split(":",3)
    if host not in ("127.0.0.1","localhost") or int(port)!=25596:raise ValueError("isolated local Paper required")
    s=json.loads(source.read_text())
    if s["schema"]!="native-create-shaft-motion-v1" or s["shaft"]!=[32,-57,9] or s["axis"]!="x":
        raise ValueError("unexpected native source fixture")
    if [c["condition"] for c in s["clips"]]!=["unpowered","powered","stopped"]:
        raise ValueError("unexpected native conditions")
    for clip in s["clips"]:
        if ow.sha(source.parent/clip["file"])!=clip["sha256"] or clip["speed_before"]!=clip["speed_after"]:
            raise ValueError("source observations incomplete or unstable")
    if s["clips"][0]["speed_before"]!=0 or s["clips"][1]["speed_before"]==0 or s["clips"][2]["speed_before"]!=0:
        raise ValueError("source did not demonstrate stop/run/stop")
    send=lambda cmd:ow.rcon_cmd(host,int(port),pw,cmd)
    out.mkdir(parents=True,exist_ok=True)
    records=[]
    root=Path(__file__).resolve().parents[2]
    send("gamemode spectator cimviewer")
    tp,_=ow.teleport_pose(s["camera"],s["yaw"],s["pitch"])
    if "Teleported" not in send("tp cimviewer %.2f %.2f %.2f %.1f %.1f"%tp):
        raise RuntimeError("native target camera not confirmed")
    time.sleep(5)
    result=send("cim gallerykinetic-probe spawn")
    try:
        model,cmd=spawned_model(result,expected_model)
        for clip in s["clips"]:
            label=clip["condition"];rpm=clip["speed_before"]
            response=send(f"cim gallerykinetic-probe speed {rpm}")
            if "accepted source speed=" not in response:raise RuntimeError("native speed sample rejected")
            time.sleep(3)
            subprocess.run(["bash",str(root/"scripts/visual/world-shot.sh"),str(out/(label+".png"))],cwd=root,check=True)
            gt0=send("time query gametime")
            path=out/(label+".mkv")
            subprocess.run(["ffmpeg","-v","error","-nostdin","-y","-f","x11grab","-video_size","1280x720","-framerate","20",
                            "-i",display,"-t","3","-an","-threads","2","-c:v","ffv1",str(path)],check=True)
            gt1=send("time query gametime")
            records.append({"condition":label,"source_speed":rpm,
                            "game_time_before":gt0.strip(),"game_time_after":gt1.strip(),
                            "file":path.name,"sha256":ow.sha(path),"preview_sha256":ow.sha(out/(label+".png"))})
        receipt={"schema":"vanilla-create-shaft-motion-probe-v1","stack":"ours",
                 "source_receipt_sha256":ow.sha(source),"model":model,"cmd":cmd,
                 "shaft":s["shaft"],"axis":s["axis"],"camera":s["camera"],"yaw":s["yaw"],"pitch":s["pitch"],
                 "scope":"measured source RPM replay; phase/shading/automatic bridge unverified","clips":records}
        (out/"motion-receipt.json").write_text(json.dumps(receipt,indent=2)+"\n")
        print("VANILLA_SHAFT_MOTION_COMPLETE",[(r["condition"],r["source_speed"]) for r in records])
    finally:
        send("cim gallerykinetic-probe stop")


def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("--transport",required=True);p.add_argument("--source",type=Path,required=True);p.add_argument("--out",type=Path,required=True)
    p.add_argument("--expected-model",default=DEFAULT_MODEL)
    a=p.parse_args();capture(a.transport,a.source,a.out,a.expected_model)
if __name__=="__main__":main()
