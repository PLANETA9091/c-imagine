#!/usr/bin/env python3
"""Native terrain nearest-texel experiment for deliberately matched mipmap=0 clients.

Only the terrain shader is changed, not the models, source textures, camera,
test geometry, thresholds, or target lighting. It is not a production
mipmap/anisotropy compatibility implementation.
"""
import argparse
import hashlib
import json
from pathlib import Path
import zipfile

TERRAIN = "assets/minecraft/shaders/core/terrain.fsh"
LEGACY_TERRAIN = "assets/minecraft/shaders/core/rendertype_solid.fsh"
MODERN = "(UseRgss == 1 ? sampleRGSS(Sampler0, texCoord0, 1.0f / TextureSize) : sampleNearest(Sampler0, texCoord0, 1.0f / TextureSize))"
NEAREST0 = "texelFetch(Sampler0, clamp(ivec2(floor(texCoord0 * vec2(textureSize(Sampler0, 0)))), ivec2(0), textureSize(Sampler0, 0) - ivec2(1)), 0)"


def sha(path, alg="sha256"):
    h = hashlib.new(alg)
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024*1024), b""):
            h.update(chunk)
    return h.hexdigest()


def require_mip_zero(path):
    settings = [x for x in path.read_text().splitlines() if x.startswith("mipmapLevels:")]
    if settings != ["mipmapLevels:0"]:
        raise ValueError(f"{path.name}: test requires explicitly pinned mipmapLevels:0")


def build(source, client, legacy_client, truth_options, target_options, out):
    require_mip_zero(truth_options)
    require_mip_zero(target_options)
    with zipfile.ZipFile(client) as z:
        old = z.read(TERRAIN).decode()
    with zipfile.ZipFile(legacy_client) as z:
        legacy = z.read(LEGACY_TERRAIN).decode()
    if old.count(MODERN) != 1 or "texture(Sampler0, texCoord0)" not in legacy:
        raise ValueError("unexpected source/target shader sampling law")
    replacement = old.replace(MODERN, NEAREST0).encode()
    out.mkdir(parents=True, exist_ok=True)
    pack = out/"pack.zip"
    if pack.resolve() == source.resolve():
        raise ValueError("cannot overwrite source pack")
    with zipfile.ZipFile(source) as src:
        names=src.namelist()
        if len(set(names)) != len(names) or TERRAIN in names:
            raise ValueError("duplicate resources or existing terrain shader")
        with zipfile.ZipFile(pack,"w",zipfile.ZIP_DEFLATED) as dst:
            for n in names:
                dst.writestr(n,src.read(n))
            dst.writestr(TERRAIN,replacement)
    receipt={"schema":"legacy-terrain-sampling-experiment-v1",
             "scope":"test-only terrain nearest texel sampling, mipmap=0",
             "source_pack_sha256":sha(source),"client_sha256":sha(client),
             "legacy_client_sha256":sha(legacy_client),
             "truth_options_sha256":sha(truth_options),"target_options_sha256":sha(target_options),
             "pack_sha256":sha(pack),"pack_sha1":sha(pack,"sha1"),
             "added_shader":TERRAIN,"added_shader_sha256":hashlib.sha256(replacement).hexdigest()}
    (out/"pack.sha1").write_text(receipt["pack_sha1"]+"\n")
    (out/"shader-experiment-receipt.json").write_text(json.dumps(receipt,indent=2)+"\n")
    return receipt


def main():
    p=argparse.ArgumentParser(description=__doc__)
    for n in ("source","client","legacy-client","truth-options","target-options","out"):
        p.add_argument("--"+n,type=Path,required=True)
    a=p.parse_args()
    print(json.dumps(build(a.source,a.client,a.legacy_client,a.truth_options,a.target_options,a.out),indent=2))

if __name__=="__main__":
    main()
