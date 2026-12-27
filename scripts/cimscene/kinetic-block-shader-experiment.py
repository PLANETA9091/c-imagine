#!/usr/bin/env python3
"""Isolated test-only shader for captured BLOCK geometry rendered as ItemDisplay.

Old block shader consumes captured vertex Color and lightmap, without a
second item diffuse multiply. This temporarily removes that multiply
globally in the test pack to diagnose the dynamic model's artificial
normal rotation. It is not safe for general items or production.
"""
import argparse
import hashlib
import json
from pathlib import Path
import zipfile

SHADER="assets/minecraft/shaders/core/item.vsh"
SOURCE="assets/minecraft/shaders/core/rendertype_solid.vsh"
OLD="vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, Normal, Color);"
CANDIDATE="vertexColor = Color;"


def digest(path,alg="sha256"):
    h=hashlib.new(alg)
    with path.open("rb") as f:
        for chunk in iter(lambda:f.read(1024*1024),b""):h.update(chunk)
    return h.hexdigest()


def build(pack,client,legacy,out):
    with zipfile.ZipFile(client) as z:base=z.read(SHADER).decode()
    with zipfile.ZipFile(legacy) as z:source=z.read(SOURCE).decode()
    if base.count(OLD)!=1 or "vertexColor = Color * minecraft_sample_lightmap" not in source:
        raise ValueError("unrecognized client/source shader law")
    # The target shader keeps its own lightmap multiply, not an extra one.
    repl=base.replace(OLD,CANDIDATE).encode()
    out.mkdir(parents=True,exist_ok=True)
    dstpath=out/"pack.zip"
    if dstpath.resolve()==pack.resolve():raise ValueError("refusing source overwrite")
    with zipfile.ZipFile(pack) as src:
        names=src.namelist()
        if SHADER in names or len(set(names))!=len(names):raise ValueError("existing override or duplicate resource")
        with zipfile.ZipFile(dstpath,"w",zipfile.ZIP_DEFLATED) as dst:
            for n in names:dst.writestr(n,src.read(n))
            dst.writestr(SHADER,repl)
    result={"schema":"kinetic-block-shader-experiment-v1","scope":"isolated global item diffuse bypass; not production",
            "source_pack_sha256":digest(pack),"client_sha256":digest(client),"legacy_client_sha256":digest(legacy),
            "pack_sha256":digest(dstpath),"pack_sha1":digest(dstpath,"sha1"),
            "added_shader":SHADER,"shader_sha256":hashlib.sha256(repl).hexdigest()}
    (out/"pack.sha1").write_text(result["pack_sha1"]+"\n")
    (out/"shader-experiment-receipt.json").write_text(json.dumps(result,indent=2)+"\n")
    return result


def main():
    p=argparse.ArgumentParser(description=__doc__)
    for n in ("pack","client","legacy","out"):p.add_argument("--"+n,type=Path,required=True)
    a=p.parse_args();print(json.dumps(build(a.pack,a.client,a.legacy,a.out),indent=2))
if __name__=="__main__":main()
