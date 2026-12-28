#!/usr/bin/env python3
"""Bind actual GUI render calls to observed native model-space item meshes.

Source GUI and source geometry runs must match the exact native story
sample/projection. No screen pixels, visual matching, or guessed positions.
Merge already-emitted GUI models into an independent private pack namespace.
"""
import argparse
import collections
import hashlib
import json
import math
from pathlib import Path
import zipfile


def read(path):
    return [json.loads(line) for line in path.read_text().splitlines()]


def item_candidates(frame):
    out=[]
    if "nativeSubjectItem" in frame:out.append(frame["nativeSubjectItem"])
    for w in frame.get("nativeChrome",{}).get("widgets",[]):
        e=w.get("element",{})
        if "nativeGuiItem" in e:out.append(e["nativeGuiItem"])
    return out


def bind(frame,actual,model_manifest):
    native=frame["nativeGuiDraws"]
    if native["status"]!="observed" or native["overflow"]:
        raise ValueError("actual GUI draw stream incomplete")
    candidates=collections.defaultdict(dict)
    for item in item_candidates(frame):
        mesh=item["geometry"]
        if mesh["status"]!="captured" or mesh["unresolved"]:
            raise ValueError("unresolved source item geometry")
        k=mesh["mesh"];raw=(actual/(k+".tsv")).read_bytes()
        if hashlib.sha256(raw).hexdigest()!=k or len(raw.splitlines())!=mesh["quads"]:
            raise ValueError("actual source item geometry digest or face count mismatch")
        if k not in model_manifest or model_manifest[k]["elements"]!=mesh["quads"]:
            raise ValueError("native GUI model missing or faces lost")
        if model_manifest[k]["modelScale"]!=1:
            raise ValueError("source GUI item normalization not handled")
        signature=(item["item"],item["gui3d"],item["usesBlockLight"])
        candidates[signature][k]=item
    parts=[]
    for d in native["draws"]:
        signature=(d["item"],d["gui3d"],d["usesBlockLight"])
        matches=candidates[signature]
        if len(matches)!=1:raise ValueError("actual GUI draw has ambiguous/unobserved geometry")
        k=next(iter(matches))
        matrix=d["matrix"]
        if len(matrix)!=16 or not all(math.isfinite(x) for x in matrix) or matrix[15]!=1:
            raise ValueError("invalid actual GUI draw matrix")
        if d["packedLight"]!=15728880:raise ValueError("unhandled native GUI light")
        parts.append({"item":d["item"],"mesh":k,"matrix":matrix,"count":d["count"],
                      "model":"c-imagine:ponder_gui/"+k,"faces":model_manifest[k]["elements"],
                      "usesBlockLight":d["usesBlockLight"]})
    return parts


def merge_receipt(geometry,gui,actual,model_manifest,output):
    a=read(geometry);b=read(gui);manifest=json.loads(model_manifest.read_text())["models"]
    frames=[r for r in b if r["type"]=="frame"]
    by_sample={r["sample"]:r for r in frames}
    if len(by_sample)!=len(frames):raise ValueError("duplicate GUI source sample")
    index=next(r for r in b if r["type"]=="index")
    index_parts=bind(index,actual,manifest)
    count=faces=0
    for frame in a:
        if frame["type"]=="index":
            frame["nativeGuiOverlay"]=index_parts
            frame["nativeGuiDraws"]=index["nativeGuiDraws"]
            frame["nativeGuiChrome"]=index["nativeChrome"]
        if frame["type"]!="frame":continue
        other=by_sample.pop(frame["sample"])
        for k in ["scene","tick","guiWidth","guiHeight","nativeGuiTransform","nativeProjectionBasis","title"]:
            if frame[k]!=other[k]:raise ValueError("source GUI/geometry run differs: "+k)
        if frame.get("nativeGuiOverlay") is not None:raise ValueError("output already merged")
        frame["nativeGuiOverlay"]=bind(other,actual,manifest)
        frame["nativeGuiDraws"]=other["nativeGuiDraws"]
        # Preserve the primary capture's chrome/opacity timeline. Its
        # emitted art was built against that exact run; the secondary
        # GUI draw/geometry observations have their own native chrome.
        frame["nativeGuiChrome"]=other["nativeChrome"]
        count+=len(frame["nativeGuiOverlay"])
        faces+=sum(x["faces"] for x in frame["nativeGuiOverlay"])
    if by_sample or count==0:raise ValueError("nonmatching or vacuous native GUI frames")
    output.write_text("".join(json.dumps(r,separators=(",",":"))+"\n" for r in a))
    return {"actual_index_draws":len(index_parts),"actual_tutorial_draws":count,
            "actual_tutorial_face_observations":faces}


def zip_entries(path):
    with zipfile.ZipFile(path) as z:return {i.filename:z.read(i) for i in z.infolist() if not i.is_dir()}


def merge_pack(base,original_base,gui_pack,output):
    old=zip_entries(base);origin=zip_entries(original_base);gui=zip_entries(gui_pack)
    if any(gui.get(k)!=v for k,v in origin.items()):raise ValueError("source GUI pack changed base")
    merged=dict(old);added=shared=0
    for key,value in gui.items():
        if key in origin:continue
        renamed=key.replace("/ponder_entity/","/ponder_gui/")
        if renamed.endswith(".json"):
            value=value.replace(b"c-imagine:ponder_entity/",b"c-imagine:ponder_gui/").replace(
                b"c-imagine:block/ponder_entity/",b"c-imagine:block/ponder_gui/")
        if renamed in merged:
            if merged[renamed]!=value:raise ValueError("private GUI asset collision: "+renamed)
            shared+=1;continue
        if not renamed.startswith("assets/c-imagine/"):raise ValueError("non-private GUI asset")
        merged[renamed]=value;added+=1
    assert all(merged[k]==v for k,v in old.items())
    with zipfile.ZipFile(output,"w",compression=zipfile.ZIP_DEFLATED) as z:
        for path,data in sorted(merged.items()):z.writestr(path,data)
    return {"added_private_gui_assets":added,"shared_exact_assets":shared,"base_assets_preserved":len(old)}


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    for name in ["geometry_receipt","gui_receipt","actual_gui_meshes","gui_model_manifest","merged_receipt","base_pack","original_base_pack","gui_pack","merged_pack","report"]:
        p.add_argument(name,type=Path)
    a=p.parse_args()
    if a.base_pack.resolve()==a.merged_pack.resolve() or a.merged_receipt.resolve() in (a.geometry_receipt.resolve(),a.gui_receipt.resolve()):raise ValueError("independent output required")
    result=merge_receipt(a.geometry_receipt,a.gui_receipt,a.actual_gui_meshes,a.gui_model_manifest,a.merged_receipt)
    result.update(merge_pack(a.base_pack,a.original_base_pack,a.gui_pack,a.merged_pack))
    result["target_render_measured"]=False
    a.report.write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
