#!/usr/bin/env python3
"""Measure genuine vanilla reference blocks under day/night/block lighting.

Run only on an isolated local gallery server and viewer under Xvfb. The
same two concrete blocks used by the optical ruler are rendered under
fixed time/light states. No pack models, sRGB adjustment, image normalization,
or fitted color values. Physical light source blocks are transparent and
removed afterward. A receipt records actual RCON command responses and
raw screenshot hashes.
"""
import argparse
import hashlib
import json
import pathlib
import subprocess
import sys
import time

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parents[1]
# Marker front-face adjacent positions are invisible Minecraft light blocks.
CONDITIONS = [
    ("day", 6000, 0), ("sunset", 12000, 0), ("night", 18000, 0),
    ("night-block4", 18000, 4), ("night-block8", 18000, 8),
    ("night-block12", 18000, 12), ("night-block15", 18000, 15),
]
MARKERS = [(-3, -58, 40, "red_concrete"), (3, -58, 40, "lime_concrete")]


def capture(host, port, password, out, stack):
    if host not in ("127.0.0.1", "localhost"):
        raise ValueError("the ruler may only use an isolated loopback server")
    out.mkdir(parents=True, exist_ok=True)
    records = []
    def send(command):
        p = subprocess.run([sys.executable,str(HERE/"rcon.py"),host,str(port),password,command],
                           capture_output=True,text=True,timeout=30,check=True)
        return p.stdout
    setup = [
        "gamemode spectator cimviewer",
        "forceload add -16 16 16 48",
        "gamerule doDaylightCycle false" if stack == "truth" else "gamerule minecraft:advance_time false",
        "gamerule doWeatherCycle false" if stack == "truth" else "gamerule minecraft:advance_weather false",
        "weather clear",
        "tp cimviewer 0.50 -60.00 32.00 0 0",
    ]
    setup_responses = [{"command":c,"response":send(c)} for c in setup]
    if "Teleported" not in setup_responses[-1]["response"]:
        raise RuntimeError("reference camera did not teleport")
    try:
        for x,y,z,name in MARKERS:
            response = send(f"setblock {x} {y} {z} minecraft:{name}")
            if "Changed the block" not in response:
                # The exact block can already exist after a prior run;
                # query it rather than silently accept an unknown response.
                proof = send(f"execute if block {x} {y} {z} minecraft:{name}")
                if "Test passed" not in proof:
                    raise RuntimeError(f"marker placement failed: {response} {proof}")
        for name,tick,level in CONDITIONS:
            commands = [f"time set {tick}"]
            for x,y,z,_ in MARKERS:
                block = f"minecraft:light[level={level}]" if level else "minecraft:air"
                commands.append(f"setblock {x} {y} {z-1} {block}")
            responses = [{"command":c,"response":send(c)} for c in commands]
            time_response = responses[0]["response"]
            if "Set" not in time_response and f"already set to {tick} tick" not in time_response:
                raise RuntimeError(f"time update not confirmed: {responses[0]}")
            for x,y,z,_ in MARKERS:
                b = f"minecraft:light[level={level}]" if level else "minecraft:air"
                p = send(f"execute if block {x} {y} {z-1} {b}")
                if "Test passed" not in p:
                    raise RuntimeError(f"light block state unverified: {p}")
            time.sleep(6)
            frame = out/(name+".png")
            subprocess.run(["bash",str(ROOT/"scripts/visual/world-shot.sh"),str(frame.resolve())],
                           cwd=ROOT,check=True)
            records.append({"condition":name,"time":tick,"light":level,"file":frame.name,
                            "frame_sha256":hashlib.sha256(frame.read_bytes()).hexdigest(),
                            "responses":responses})
    finally:
        for x,y,z,_ in MARKERS:
            send(f"setblock {x} {y} {z-1} minecraft:air")
            send(f"setblock {x} {y} {z} minecraft:air")
        send("time set 6000")
    receipt = {"schema":"native-light-ruler-v1","stack":stack,
               "setup":setup_responses,"frames":records}
    (out/"light-receipt.json").write_text(json.dumps(receipt,sort_keys=True,indent=2)+"\n")
    print(f"light-ruler: {len(records)} actual frames, {stack}")


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--rcon",required=True)
    p.add_argument("--out",type=pathlib.Path,required=True)
    p.add_argument("--stack",choices=("truth","ours"),required=True)
    args=p.parse_args()
    host,port,password=args.rcon.split(":",2)
    capture(host,port,password,args.out,args.stack)

if __name__=="__main__":
    main()
