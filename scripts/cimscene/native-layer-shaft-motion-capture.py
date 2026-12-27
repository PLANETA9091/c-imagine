#!/usr/bin/env python3
"""Actual embedded Create motor/shaft -> vanilla display test.
Only adopts/removes real motor via the isolated layer command. RPM is read
from the actual saved native block entity by the server; no speed command.
"""
import argparse
import importlib.util
import json
import os
from pathlib import Path
import re
import subprocess
import time

spec=importlib.util.spec_from_file_location("motion",Path(__file__).with_name("vanilla-shaft-motion-capture.py"))
v=importlib.util.module_from_spec(spec);spec.loader.exec_module(v)
ow=v.ow
CMD="cim-gallery:cim gallerykinetic-layer"


def status(response):
    match=re.search(r"layer-running=(true|false) rpm=([-+0-9.eE]+) samples=(\d+) changes=(\d+) motor=(true|false)(?: ticked=(-?\d+) incomplete=(\d+))? failure=([^\r\n]*)",response)
    if not match or match[1]!="true" or match[8].strip():
        raise RuntimeError("actual embedded sample driver not running: "+response)
    return {"rpm":float(match[2]),"samples":int(match[3]),"changes":int(match[4]),"motor":match[5]=="true","ticked":int(match[6]) if match[6] is not None else None,"incomplete_ticks":int(match[7]) if match[7] is not None else None}


def fixture_status(response,powered):
    match=re.search(r"full-fixture=true clock=(\d+) center=([-+0-9.eE]+) neighbor=([-+0-9.eE]+) motor-speed=(absent|[-+0-9.eE]+) visible-parts=(\d+)",response)
    if not match:raise RuntimeError("actual complete fixture status absent: "+response)
    actual={"clock":int(match[1]),"center":float(match[2]),"neighbor":float(match[3]),"motor":None if match[4]=="absent" else float(match[4]),"visible_parts":int(match[5])}
    expected=(16.,16.,16.,4) if powered else (0.,0.,None,2)
    if tuple(actual[k] for k in ("center","neighbor","motor","visible_parts"))!=expected:
        raise RuntimeError("native full fixture state mismatch: "+str(actual))
    return actual

def capture(transport,source,out,expected,full_fixture=False):
    display=os.environ.get("DISPLAY","")
    if display!=":77":raise ValueError("use isolated private virtual X display")
    _,host,port,pw=transport.split(":",3)
    if host not in ("127.0.0.1","localhost") or int(port)!=25597:raise ValueError("isolated embedded server required")
    s=json.loads(source.read_text())
    if s["schema"]!="native-create-shaft-motion-v1" or s["shaft"]!=[32,-57,9] or s["axis"]!="x":
        raise ValueError("unexpected actual native truth fixture")
    # Use truth only to verify camera and expected observed result, NOT to
    # supply RPM to the server or choose an angular track.
    for c in s["clips"]:
        if ow.sha(source.parent/c["file"])!=c["sha256"]:raise ValueError("truth video hash mismatch")
    send=lambda cmd:ow.rcon_cmd(host,int(port),pw,cmd)
    if out.exists():raise ValueError("refuse overwrite previous evidence")
    out.mkdir(parents=True)
    records=[]
    orbit=[]
    root=Path(__file__).resolve().parents[2]
    send("gamemode spectator cimviewer")
    tp,_=ow.teleport_pose(s["camera"],s["yaw"],s["pitch"])
    if "Teleported" not in send("tp cimviewer %.2f %.2f %.2f %.1f %.1f"%tp):raise RuntimeError("native target camera missing")
    time.sleep(5)
    result=send(CMD+" spawn")
    try:
        model,cmd=v.spawned_model(result,expected)
        for label,motor,expected_speed in (("unpowered",False,0),("powered",True,None),("stopped",False,0)):
            if label!="unpowered":send(CMD+(" motor-on" if motor else " motor-off"))
            for _ in range(35):
                before=status(send(CMD+" status"))
                if before["motor"]==motor and (before["rpm"]!=0 if motor else before["rpm"]==expected_speed):break
                time.sleep(.5)
            else:raise RuntimeError("native layer speed did not respond to actual motor state")
            time.sleep(2)
            before=status(send(CMD+" status"))
            if before["rpm"]!=next(c["speed_before"] for c in s["clips"] if c["condition"]==label):
                raise RuntimeError("actual embedded state differs from real NeoForge truth")
            subprocess.run(["bash",str(root/"scripts/visual/world-shot.sh"),str(out/(label+".png"))],cwd=root,check=True)
            path=out/(label+".mkv")
            subprocess.run(["ffmpeg","-v","error","-nostdin","-y","-f","x11grab","-video_size","1280x720","-framerate","20",
                            "-i",display,"-t","3","-an","-threads","2","-c:v","ffv1",str(path)],check=True)
            after=status(send(CMD+" status"))
            fixture=fixture_status(send(CMD+" fixture-status"),motor) if full_fixture else None
            if before["rpm"]!=after["rpm"] or before["motor"]!=after["motor"] or after["samples"]<=before["samples"]:
                raise RuntimeError("actual layer samples stopped or changed")
            records.append({"condition":label,"source_speed":before["rpm"],"before_native":before,"after_native":after,
                            "file":path.name,"sha256":ow.sha(path),"preview_sha256":ow.sha(out/(label+".png")),"full_fixture":fixture})
            if full_fixture and motor:
                for view in s["powered_orbit"]:
                    if ow.sha(source.parent/view["file"])!=view["sha256"]:raise RuntimeError("native source orbit hash mismatch")
                    cmd_pose,_=ow.teleport_pose(view["camera"],view["yaw"],view["pitch"])
                    if "Teleported" not in send("tp cimviewer %.2f %.2f %.2f %.1f %.1f"%cmd_pose):raise RuntimeError("vanilla orbit camera refused")
                    time.sleep(2)
                    st=fixture_status(send(CMD+" fixture-status"),True)
                    shot=out/view["file"]
                    subprocess.run(["bash",str(root/"scripts/visual/world-shot.sh"),str(shot)],cwd=root,check=True)
                    orbit.append(dict(yaw=view["yaw"],pitch=view["pitch"],camera=view["camera"],file=shot.name,sha256=ow.sha(shot),full_fixture=st))
                if "Teleported" not in send("tp cimviewer %.2f %.2f %.2f %.1f %.1f"%tp):raise RuntimeError("camera reset failed")
        receipt={"schema":"vanilla-create-shaft-live-layer-v1","stack":"ours","source_receipt_sha256":ow.sha(source),
                 "model":model,"cmd":cmd,"shaft":s["shaft"],"axis":s["axis"],"camera":s["camera"],"yaw":s["yaw"],"pitch":s["pitch"],
                 "scope":"embedded Create adopt/tick/save/release motor state; no injected RPM; pilot not production phase, full-world or complete ticker parity",
                 "clips":records,"powered_orbit":orbit,"full_fixture":full_fixture}
        (out/"motion-receipt.json").write_text(json.dumps(receipt,indent=2)+"\n")
        print("NATIVE_EMBEDDED_LAYER_SHAFT_COMPLETE",[(c["condition"],c["source_speed"],c["after_native"]["samples"]) for c in records])
    finally:send(CMD+" stop")


def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("--transport",required=True)
    p.add_argument("--source",type=Path,required=True);p.add_argument("--out",type=Path,required=True);p.add_argument("--expected-model",required=True);p.add_argument("--full-fixture",action="store_true")
    a=p.parse_args();capture(a.transport,a.source,a.out,a.expected_model,a.full_fixture)
if __name__=="__main__":main()
