#!/usr/bin/env python3
"""Verify the opt-in native-light pilot's emitted geometry and native spawn receipt.

Not a pixel judge: run orbit-join.py separately against both actual clients.
"""
import argparse
from collections import Counter
import json
from pathlib import Path
import re
import zipfile


PART = "#lightpart:"


def verify(plan, resolved, pack, log):
    rows = {}
    cmds = set()
    for line in resolved.read_text().splitlines():
        if not line or line.startswith("#"):
            continue
        row = line.split("\t")
        key = row[0].lower()
        if key in rows or float(row[1]) in cmds:
            raise ValueError("duplicate resolved state or CMD")
        rows[key] = row
        cmds.add(float(row[1]))
    expected = {}
    runtime_expected = Counter()
    for p in plan["plans"]:
        if p["gradients"] or p["unknown"] or p["empty"]:
            raise ValueError("unsupported source capture in uniform-light trial")
        parent = p["state"] + "#q" + p["native_hash"]
        for pair in p["groups"]:
            key=parent+PART+pair.replace("/",":")
            expected[key]=tuple(map(int,pair.split("/")))
            runtime_expected[tuple(p["coordinate"]),key,pair] += 1
    actual = {k:tuple(map(int,row[6:8])) for k,row in rows.items() if PART in k}
    if actual != expected:
        raise ValueError("resolved light companion bindings do not match native plan")
    with zipfile.ZipFile(pack) as z:
        def geometry(row):
            ns, name = row[2].split(":",1)
            model = json.loads(z.read(f"assets/{ns}/models/{name}.json"))
            def signature(e):
                physical = {k:v for k,v in e.items() if k != "faces"}
                # Atlas repacking changes the texture reference and UV window,
                # not the direction or other face metadata.
                physical["faces"] = {direction:{k:v for k,v in face.items() if k not in ("texture","uv")}
                                     for direction,face in e.get("faces",{}).items()}
                return json.dumps(physical,sort_keys=True)
            return Counter(signature(e) for e in model["elements"])
        polygons = 0
        for parent in sorted({k.split(PART)[0] for k in expected}):
            source=geometry(rows[parent])
            group=sum((geometry(rows[k]) for k in expected if k.startswith(parent+PART)),Counter())
            if source != group:
                raise ValueError(f"group geometry changed for {parent}")
            polygons += sum(source.values())
    runtime_actual=Counter()
    for line in log.read_text().splitlines():
        match = re.search(r"cell (-?\d+),(-?\d+),(-?\d+),\S+ native-light-part state=(\S+) cmd=\S+ pin=(\d+/\d+)",line)
        if match:
            *xyz,state,pair=match.groups()
            runtime_actual[tuple(map(int,xyz)),state.lower(),pair] += 1
    if runtime_actual != runtime_expected:
        raise ValueError("runtime group receipt differs from source plan")
    return {"schema":"native-light-render-receipt-v1","cells":len(plan["plans"]),
            "groups":len(actual),"native_spawns":sum(runtime_actual.values()),
            "unchanged_polygon_geometry":polygons,
            "scope":"exact group identity, light pin and physical elements only; not pixel parity"}


def main():
    p=argparse.ArgumentParser(description=__doc__)
    for name in ("plan","resolved","pack","log","out"):
        p.add_argument("--"+name,type=Path,required=True)
    a=p.parse_args()
    result=verify(json.loads(a.plan.read_text()),a.resolved,a.pack,a.log)
    a.out.write_text(json.dumps(result,indent=2,sort_keys=True)+"\n")
    print(json.dumps(result,indent=2))

if __name__=="__main__":
    main()
