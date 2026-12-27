#!/usr/bin/env python3
"""Resolve source model inheritance for private tutorial item carriers.

The original 1.21.1 parent graph is read from the installed source assets,
rather than asking the newer vanilla client to resolve a potentially changed
parent. Neighbor-only cullface metadata is removed from standalone carriers;
the scene depth test, not a guessed cull rule, determines their visibility.
This is a geometry candidate until measured on both clients.
"""
import argparse
import hashlib
import json
from pathlib import Path
import zipfile


def location(value, default="minecraft"):
    if ":" in value:
        return value.split(":",1)
    return default,value


def resolve(ref, lookup, chain=()):
    if ref in chain or len(chain)>32:
        raise ValueError(f"source parent graph cycle/depth: {ref}")
    ns,name=location(ref)
    raw=json.loads(lookup(f"assets/{ns}/models/{name}.json"))
    parent=raw.get("parent")
    merged=resolve(":".join(location(parent,ns)),lookup,(*chain,ref)) if parent else {}
    textures={**merged.get("textures",{}),**raw.get("textures",{})}
    display={**merged.get("display",{}),**raw.get("display",{})}
    result={**merged,**raw,"textures":textures,"display":display}
    result.pop("parent",None)
    return result


def texture_binding(name,textures):
    seen=set()
    while name.startswith("#"):
        key=name[1:]
        if key in seen or key not in textures:
            raise ValueError(f"unresolved source texture {name}")
        seen.add(key);name=textures[key]
    return name


def build(base, requirements, output, report, jars):
    with zipfile.ZipFile(base) as z:
        entries={n:z.read(n) for n in z.namelist() if not n.endswith("/")}
    baseline=dict(entries)
    wrappers=json.loads(requirements.read_text())["wrappers"]
    if not wrappers:
        raise ValueError("no original source parent models")
    sources=[zipfile.ZipFile(p) for p in jars]
    try:
        index=[set(z.namelist()) for z in sources]
        def lookup(name):
            # Source archives are the authority; the existing pack may also
            # contain a copy, but never override source with a newer parent.
            matches={z.read(name) for z,names in zip(sources,index) if name in names}
            if len(matches)==1:return next(iter(matches))
            if len(matches)>1:raise ValueError(f"ambiguous source {name}")
            if name in entries:return entries[name]
            raise ValueError(f"missing original model {name}")
        results=[]
        for item,expected in wrappers.items():
            if not item.startswith("assets/c-imagine/items/") or json.loads(entries[item])!=expected:
                raise ValueError("not a private exact source wrapper")
            ref=expected["model"]["model"]
            actual=resolve(ref,lookup)
            if not actual.get("elements"):raise ValueError(f"no actual source elements: {ref}")
            count=0;culled=0
            for el in actual["elements"]:
                for face in el["faces"].values():
                    count+=1
                    tex=texture_binding(face["texture"],actual["textures"])
                    tn,tp=location(tex,location(ref)[0])
                    texture_path=f"assets/{tn}/textures/{tp}.png"
                    if texture_path not in entries:
                        # Refuse a global vanilla texture replacement. Source
                        # art for a standalone carrier must already be hosted.
                        raise ValueError(f"unhosted original texture {tex}")
                    if "cullface" in face:
                        culled+=1
                        del face["cullface"]
            for field,value in actual["textures"].items():
                texture_binding(value,actual["textures"])
            key=hashlib.sha256(json.dumps(actual,sort_keys=True).encode()).hexdigest()[:24]
            model=f"c-imagine:ponder_resolved/{key}"
            path=f"assets/c-imagine/models/ponder_resolved/{key}.json"
            entries[path]=json.dumps(actual,separators=(",",":")).encode()
            entries[item]=json.dumps({"model":{"type":"minecraft:model","model":model}},
                                     separators=(",",":")).encode()
            results.append({"original":ref,"resolved":model,"elements":len(actual["elements"]),
                            "faces":count,"removed_neighbor_cullface_metadata":culled})
    finally:
        for z in sources:z.close()
    changed={k for k,v in baseline.items() if entries[k]!=v}
    if changed!=set(wrappers):raise AssertionError("unapproved pack mutation")
    with zipfile.ZipFile(output,"w",compression=zipfile.ZIP_DEFLATED) as z:
        for name,value in sorted(entries.items()):
            z.writestr(zipfile.ZipInfo(name,date_time=(1980,1,1,0,0,0)),value,compress_type=zipfile.ZIP_DEFLATED)
    report.write_text(json.dumps({"models":results,"target_render_measured":False},indent=2))
    print(report.read_text())


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("base",type=Path);p.add_argument("requirements",type=Path)
    p.add_argument("output",type=Path);p.add_argument("report",type=Path)
    p.add_argument("jars",nargs="+",type=Path)
    a=p.parse_args();build(a.base,a.requirements,a.output,a.report,a.jars)
