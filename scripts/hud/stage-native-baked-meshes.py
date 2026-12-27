#!/usr/bin/env python3
"""Stage observed real baked source meshes into the private model pack input."""
import argparse
import collections
import hashlib
import json
import math
from pathlib import Path
import shutil


def stage(receipt, actual, output, report):
    statuses=collections.Counter()
    by_state=collections.defaultdict(set)
    meshes={}
    geometry={}
    for line in receipt.read_text().splitlines():
        row=json.loads(line)
        for e in row.get("elements",[]):
            for block in e.get("blocks",[]):
                if "nativeBakedMeshError" in block:
                    raise ValueError(f"source baked mesh failed: {block['nativeBakedMeshError']}")
                m=block.get("nativeBakedMesh")
                if not m:continue
                statuses[m["status"]]+=1
                if m["status"]=="empty":
                    if m["mesh"] or m["quads"] or m["unresolved"]:raise ValueError("invalid native empty")
                    continue
                if m["status"]!="captured" or m["unresolved"]:
                    raise ValueError(f"unresolved real native geometry {m}")
                key=m["mesh"]
                data=(actual/(key+".tsv")).read_bytes()
                if hashlib.sha256(data).hexdigest()!=key or len(data.splitlines())!=m["quads"]:
                    raise ValueError("native baked receipt/content mismatch")
                if not data:raise ValueError("empty native baked mesh")
                if key not in geometry:
                    sprites=set();normals=[];vertex_count=0
                    for row_bytes in data.decode().splitlines():
                        fields=row_bytes.split("\t")
                        if len(fields)<35 or fields[1] not in ("0","1"):
                            raise ValueError(f"{key}: malformed native face")
                        numbers=[float(v) for v in fields[3:35]]
                        if not all(math.isfinite(v) for v in numbers):
                            raise ValueError(f"{key}: nonfinite native vertex")
                        vertices=[tuple(float(fields[3+5*i+j]) for j in range(3)) for i in range(4)]
                        a=[vertices[1][i]-vertices[0][i] for i in range(3)]
                        b=[vertices[2][i]-vertices[0][i] for i in range(3)]
                        cross=(a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0])
                        length=math.sqrt(sum(v*v for v in cross))
                        if length<1e-8:raise ValueError(f"{key}: degenerate native face")
                        normals.append([round(v/length,5) for v in cross])
                        sprites.add(fields[0]);vertex_count+=4
                    geometry[key]={"faces":m["quads"],"vertices":vertex_count,
                                   "sprites":sorted(sprites),"face_normals":normals}
                by_state[block["state"]].add(key)
                meshes[key]=data
    if not meshes:raise ValueError("no actual baked model geometry")
    output.mkdir(parents=True,exist_ok=True)
    for k,data in meshes.items():
        dest=output/(k+".tsv")
        if dest.exists() and dest.read_bytes()!=data:raise ValueError("source geometry identity collision")
        dest.write_bytes(data)
    if (actual/"textures").is_dir():
        shutil.copytree(actual/"textures",output/"textures",dirs_exist_ok=True)
    if (actual/"sprite-aliases.tsv").is_file():
        shutil.copyfile(actual/"sprite-aliases.tsv",output/"sprite-aliases.tsv")
    result={"observation_status":dict(statuses),"unique_baked_meshes":len(meshes),
            "unique_native_faces":sum(len(b.splitlines()) for b in meshes.values()),
            "actual_states":{k:len(v) for k,v in by_state.items()},"geometry":geometry,
            "target_render_measured":False}
    report.write_text(json.dumps(result,indent=2))
    print(report.read_text())


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("receipt",type=Path);p.add_argument("actual",type=Path)
    p.add_argument("output",type=Path);p.add_argument("report",type=Path)
    a=p.parse_args();stage(a.receipt,a.actual,a.output,a.report)
