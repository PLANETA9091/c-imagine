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


def geometry_multiset(rows):
    """Keep texture, material, UVs and winding; permit cyclic vertex starts."""
    result=collections.Counter()
    for row in rows:
        f=row.rstrip("\n").split("\t")
        if len(f) not in (40,42,48):raise ValueError("invalid native section face")
        v=tuple(tuple(float(x) for x in f[3+i*5:8+i*5]) for i in range(4))
        result[(f[0],f[39],min(v[i:]+v[:i] for i in range(4)))]+=1
    return result


def stage(receipt, actual, output, report, post_shade=False):
    statuses=collections.Counter()
    sections={}
    validated_pairs=set()
    output.mkdir(parents=True,exist_ok=True)
    for line in receipt.read_text().splitlines():
        row=json.loads(line)
        for e in row.get("elements",[]):
            if "nativeSectionMeshError" in e:
                raise ValueError(f"source section failed: {e['nativeSectionMeshError']}")
            raw=e.get("nativeSectionMesh")
            if raw is None:continue
            if post_shade and ("nativeShadedSectionMeshError" in e or "nativeShadedSectionMesh" not in e):
                raise ValueError("missing actual post-shade source section")
            m=e["nativeShadedSectionMesh"] if post_shade else raw
            if m is None:continue
            statuses[m["status"]]+=1
            if len(e["nativeMeshOrigin"])!=3 or not all(isinstance(v,int) for v in e["nativeMeshOrigin"]):
                raise ValueError("invalid native section origin")
            if m["status"]=="empty":
                if m["mesh"] or m["unresolved"] or m["quads"]:raise ValueError("invalid empty native section")
                if post_shade and raw["status"]!="empty":raise ValueError("post-shade geometry lost")
                continue
            if m["status"]!="captured" or m["unresolved"]:raise ValueError("unresolved actual native section")
            key=m["mesh"]
            if post_shade:
                pair=(raw["mesh"],key)
                if raw["status"]!="captured" or raw["unresolved"] or raw["quads"]!=m["quads"]:
                    raise ValueError("post-shade source coverage differs")
                if pair not in validated_pairs:
                    before=(actual/(raw["mesh"]+".tsv")).read_bytes()
                    after=(actual/(key+".tsv")).read_bytes()
                    if hashlib.sha256(before).hexdigest()!=raw["mesh"] or hashlib.sha256(after).hexdigest()!=key:
                        raise ValueError("native post-shade digest mismatch")
                    br=before.decode().splitlines();ar=after.decode().splitlines()
                    if len(br)!=raw["quads"] or len(ar)!=m["quads"] or geometry_multiset(br)!=geometry_multiset(ar):
                        raise ValueError("post-shade positions, winding, texture, UV or material differ")
                    if any(row.split("\t")[1]!="0" for row in ar):
                        raise ValueError("native shaded stream requests duplicate diffuse light")
                    validated_pairs.add(pair)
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
    result={"sourceField":"nativeShadedSectionMesh" if post_shade else "nativeSectionMesh",
            "validated_geometry_pairs":len(validated_pairs),
            "observation_status":dict(statuses),"unique_sections":len(sections),
            "unique_source_faces":sum(s["faces"] for s in sections.values()),
            "unique_material_parts":len({p["mesh"] for s in sections.values() for p in s["parts"]}),
            "sections":sections,"target_render_measured":False}
    report.write_text(json.dumps(result,indent=2))
    print(json.dumps({k:v for k,v in result.items() if k!="sections"},indent=2))


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("receipt",type=Path);p.add_argument("actual",type=Path)
    p.add_argument("output",type=Path);p.add_argument("report",type=Path)
    p.add_argument("--post-shade",action="store_true")
    a=p.parse_args();stage(a.receipt,a.actual,a.output,a.report,a.post_shade)
