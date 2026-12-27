#!/usr/bin/env python3
"""Stage exact material-separated native Ponder section geometry.

Each source face is retained exactly once. Geometry is not synthesized from
block names, flattened from screen captures, or re-tessellated by a different
runtime. This stage only splits genuine source receipts by material.
"""
import argparse
import collections
import hashlib
import json
import math
from pathlib import Path
import shutil


def stage(receipt, actual, output, report):
    statuses=collections.Counter()
    sections={}
    output.mkdir(parents=True,exist_ok=True)
    for line in receipt.read_text().splitlines():
        row=json.loads(line)
        for e in row.get("elements",[]):
            if "nativeSectionMeshError" in e:
                raise ValueError(f"source section failed: {e['nativeSectionMeshError']}")
            m=e.get("nativeSectionMesh")
            if m is None:continue
            statuses[m["status"]]+=1
            if len(e["nativeMeshOrigin"])!=3 or not all(isinstance(v,int) for v in e["nativeMeshOrigin"]):
                raise ValueError("invalid native section origin")
            if m["status"]=="empty":
                if m["mesh"] or m["unresolved"] or m["quads"]:raise ValueError("invalid empty native section")
                continue
            if m["status"]!="captured" or m["unresolved"]:raise ValueError("unresolved actual native section")
            key=m["mesh"]
            if key in sections:continue
            data=(actual/(key+".tsv")).read_bytes()
            if hashlib.sha256(data).hexdigest()!=key:raise ValueError("native section digest mismatch")
            rows=data.decode().splitlines(keepends=True)
            if len(rows)!=m["quads"]:raise ValueError("native section face count mismatch")
            material_rows=collections.OrderedDict()
            for face in rows:
                fields=face.rstrip("\n").split("\t")
                if len(fields) not in (40,42,48) or fields[39] not in ("solid","cutout","translucent"):
                    raise ValueError("unknown source face material or format")
                if not all(math.isfinite(float(x)) for x in fields[3:39]):
                    raise ValueError("nonfinite native section face")
                material_rows.setdefault(fields[39],[]).append(face)
            parts=[]
            for material,group in material_rows.items():
                raw="".join(group).encode();h=hashlib.sha256(raw).hexdigest()
                dest=output/(h+".tsv")
                if dest.exists() and dest.read_bytes()!=raw:raise ValueError("native section identity collision")
                dest.write_bytes(raw)
                parts.append({"mesh":h,"material":material,"faces":len(group)})
            if sum(p["faces"] for p in parts)!=m["quads"]:raise ValueError("native source faces lost")
            sections[key]={"faces":m["quads"],"parts":parts}
    if not sections:raise ValueError("no actual native section geometry")
    if (actual/"textures").is_dir():
        shutil.copytree(actual/"textures",output/"textures",dirs_exist_ok=True)
    if (actual/"sprite-aliases.tsv").is_file():
        shutil.copyfile(actual/"sprite-aliases.tsv",output/"sprite-aliases.tsv")
    result={"observation_status":dict(statuses),"unique_sections":len(sections),
            "unique_source_faces":sum(s["faces"] for s in sections.values()),
            "unique_material_parts":len({p["mesh"] for s in sections.values() for p in s["parts"]}),
            "sections":sections,"target_render_measured":False}
    report.write_text(json.dumps(result,indent=2))
    print(json.dumps({k:v for k,v in result.items() if k!="sections"},indent=2))


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("receipt",type=Path);p.add_argument("actual",type=Path)
    p.add_argument("output",type=Path);p.add_argument("report",type=Path)
    a=p.parse_args();stage(a.receipt,a.actual,a.output,a.report)
