#!/usr/bin/env python3
"""Real Create motor/shaft liveness fixture on the isolated NeoForge test world.

The motor connects via ordinary block updates; read the actual shaft Speed
NBT, never inject a fake speed into the shaft. Captures are source
observations only, not a vanilla-motion parity claim.
"""
import argparse
import importlib.util
import json
import os
from pathlib import Path
import re
import subprocess
import time

spec=importlib.util.spec_from_file_location("orbit_walk",Path(__file__).with_name("orbit-walk.py"))
ow=importlib.util.module_from_spec(spec);spec.loader.exec_module(ow)
SHAFT=(32,-57,9)
MOTOR=(31,-57,9)
NEIGHBOR=(33,-57,9)
CENTER=tuple(v+.5 for v in SHAFT)
YAW,PITCH,RADIUS=35,10,3.2


def pos(x):return " ".join(map(str,x))


def capture(transport,out,fixture_orbit=False):
    display=os.environ.get("DISPLAY","")
    if display!=":77":raise ValueError("use the dedicated private native test display :77")
    _,host,port,pw=transport.split(":",3)
    if host not in ("127.0.0.1","localhost") or int(port)!=25595:raise ValueError("use isolated local NeoForge test server")
    send=lambda cmd:ow.rcon_cmd(host,int(port),pw,cmd)
    out.mkdir(parents=True,exist_ok=True)
    records=[]
    orbit=[]
    def speed():
        response=send(f"data get block {pos(SHAFT)} Speed")
        nums=re.findall(r"(-?\d+(?:\.\d+)?)f\b",response)
        if not nums:raise RuntimeError("actual Create shaft Speed NBT missing")
        return float(nums[-1])
    def wait_speed(powered):
        for _ in range(35):
            s=speed()
            if (abs(s)>0.01)==powered:return s
            time.sleep(.5)
        raise RuntimeError(f"native shaft did not reach powered={powered}")
    def clip(label,powered):
        before=wait_speed(powered)
        root=Path(__file__).resolve().parents[2]
        subprocess.run(["bash",str(root/"scripts/visual/world-shot.sh"),str(out/(label+".png"))],cwd=root,check=True)
        gt0=send("time query gametime")
        path=out/(label+".mkv")
        subprocess.run(["ffmpeg","-v","error","-nostdin","-y","-f","x11grab","-video_size","1280x720","-framerate","20",
                        "-i",display,"-t","3","-an","-threads","2","-c:v","ffv1",str(path)],check=True)
        after=speed()
        gt1=send("time query gametime")
        if abs(before-after)>.01:raise RuntimeError("native shaft speed changed during capture")
        records.append({"condition":label,"speed_before":before,"speed_after":after,
                        "game_time_before":gt0.strip(),"game_time_after":gt1.strip(),
                        "file":path.name,"sha256":ow.sha(path),"preview_sha256":ow.sha(out/(label+".png"))})
    # This fixture uses previously reserved isolated air coordinates. Refuse
    # to overwrite unrelated test blocks, rather than editing a user's world.
    owned=[]
    def place(p,state):
        response=send(f"setblock {pos(p)} {state}")
        if "Changed the block" not in response:
            raise RuntimeError(f"native fixture placement failed: {p}")
        owned.append(p)
    try:
        eye=ow.camera_position(CENTER,YAW,PITCH,RADIUS)
        tp,eye=ow.teleport_pose(eye,YAW,PITCH)
        response=send("tp cimviewer %.2f %.2f %.2f %.1f %.1f"%tp)
        if "Teleported" not in response:raise RuntimeError("camera not confirmed")
        time.sleep(5)
        for p in (SHAFT,MOTOR,NEIGHBOR):
            response=send(f"execute if block {pos(p)} minecraft:air")
            if "Test passed" not in response:raise RuntimeError(f"fixture position not empty: {p}")
        for p in (SHAFT,NEIGHBOR):
            place(p,"create:shaft[axis=x,waterlogged=false]")
        time.sleep(6)
        clip("unpowered",False)
        place(MOTOR,"create:creative_motor[facing=east]")
        time.sleep(4)
        clip("powered",True)
        if fixture_orbit:
            # Independent views of the complete real motor+shaft fixture,
            # same physical pivot and poses on the vanilla comparison.
            for yaw in (35,125,215,305):
                pose=ow.camera_position(CENTER,yaw,18,4.5)
                cmd,pose=ow.teleport_pose(pose,yaw,18)
                if "Teleported" not in send("tp cimviewer %.2f %.2f %.2f %.1f %.1f"%cmd):
                    raise RuntimeError("native orbit failed")
                time.sleep(2)
                if wait_speed(True)!=16:raise RuntimeError("native source orbit motor changed")
                root=Path(__file__).resolve().parents[2]
                path=out/f"orbit-{yaw}.png"
                subprocess.run(["bash",str(root/"scripts/visual/world-shot.sh"),str(path)],cwd=root,check=True)
                orbit.append(dict(yaw=yaw,pitch=18,camera=pose,file=path.name,sha256=ow.sha(path)))
            if "Teleported" not in send("tp cimviewer %.2f %.2f %.2f %.1f %.1f"%tp):
                raise RuntimeError("native source camera reset failed")
        send(f"setblock {pos(MOTOR)} minecraft:air")
        time.sleep(4)
        clip("stopped",False)
        receipt={"schema":"native-create-shaft-motion-v1","stack":"truth",
                 "shaft":SHAFT,"motor":MOTOR,"axis":"x","camera":eye,
                 "yaw":YAW,"pitch":PITCH,"radius":RADIUS,
                 "source":"actual Create motor, connected shafts, actual persisted Speed NBT",
                 "clips":records,"powered_orbit":orbit}
        (out/"motion-receipt.json").write_text(json.dumps(receipt,indent=2)+"\n")
        print("NATIVE_SHAFT_MOTION_COMPLETE",[(r["condition"],r["speed_before"]) for r in records])
    finally:
        # Cleanup only the isolated positions this test owns.
        for p in reversed(owned):
            send(f"setblock {pos(p)} minecraft:air")


def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("--transport",required=True);p.add_argument("--out",type=Path,required=True);p.add_argument("--fixture-orbit",action="store_true")
    a=p.parse_args();capture(a.transport,a.out,a.fixture_orbit)
if __name__=="__main__":main()
