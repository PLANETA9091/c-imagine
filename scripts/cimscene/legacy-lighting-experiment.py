#!/usr/bin/env python3
"""Build a test-only source-version lighting compatibility pack.

No image matching or model edits: all source pack entries are copied
verbatim; the only amendments are the actual 1.21.1 lightmap sample rule
and (combined mode) a reconstructed classic Overworld light response.
The shader uses actual runtime light values and effects. It is not a
general Nether/End or dynamic-light parity certification; never enable
it by default based on a single scene. The native light ruler and the
full model orbit must both be exercised.
"""
import argparse
import hashlib
import json
from pathlib import Path
import zipfile

HERE=Path(__file__).resolve().parent
SAMPLE="assets/minecraft/shaders/include/sample_lightmap.glsl"
LIGHT="assets/minecraft/shaders/core/lightmap.fsh"
CURRENT="(uv / 256.0) + 0.5 / 16.0"
LEGACY="uv / 256.0"


def filehash(path, algorithm="sha256"):
    h=hashlib.new(algorithm)
    with path.open("rb") as f:
        for chunk in iter(lambda:f.read(1024*1024),b""):
            h.update(chunk)
    return h.hexdigest()


def build(source, client, out, mode):
    if mode not in ("uv","combined"):
        raise ValueError(f"unknown experiment {mode}")
    with zipfile.ZipFile(client) as z:
        old=z.read(SAMPLE).decode()
        if old.count(CURRENT)!=1:
            raise ValueError("unexpected client shader contract; review instead of guessing")
        replacements={SAMPLE:old.replace(CURRENT,LEGACY).encode()}
    if mode=="combined":
        replacements[LIGHT]=(HERE/"fixtures/legacy-overworld-lightmap.fsh").read_bytes()
    out.mkdir(parents=True,exist_ok=True)
    pack=out/"pack.zip"
    if source.resolve()==pack.resolve():
        raise ValueError("source pack must not be overwritten")
    with zipfile.ZipFile(source) as src:
        names=src.namelist()
        if len(set(names))!=len(names):
            raise ValueError("source pack has duplicate resources")
        if set(replacements)&set(names):
            raise ValueError("source already overrides lighting shaders")
        with zipfile.ZipFile(pack,"w",zipfile.ZIP_DEFLATED) as dst:
            for n in names:
                dst.writestr(n,src.read(n))
            for n,data in replacements.items():
                dst.writestr(n,data)
    result={"schema":"legacy-lighting-experiment-v1","mode":mode,
            "source_pack_sha256":filehash(source),"client_jar_sha256":filehash(client),
            "pack_sha256":filehash(pack),"pack_sha1":filehash(pack,"sha1"),
            "scope":"test-only classic overworld light response; no model/texture edits",
            "added_shaders":{n:hashlib.sha256(v).hexdigest() for n,v in replacements.items()}}
    (out/"pack.sha1").write_text(result["pack_sha1"]+"\n")
    (out/"shader-experiment-receipt.json").write_text(json.dumps(result,indent=2,sort_keys=True)+"\n")
    return result


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--source",type=Path,required=True)
    p.add_argument("--client",type=Path,required=True)
    p.add_argument("--out",type=Path,required=True)
    p.add_argument("--mode",choices=("uv","combined"),required=True)
    a=p.parse_args()
    print(json.dumps(build(a.source,a.client,a.out,a.mode),indent=2))

if __name__=="__main__":
    main()
