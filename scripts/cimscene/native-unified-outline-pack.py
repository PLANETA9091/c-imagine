#!/usr/bin/env python3
"""Opt-in normal selection line replacement: discard exactly the default
vanilla black 40% selection color; the authoritative native shape renderer
provides both source and vanilla geometry. Other line colors unchanged."""
import argparse,json
from pathlib import Path
from zipfile import ZipFile,ZIP_DEFLATED
p=argparse.ArgumentParser()
for n in ("base","client","output"):p.add_argument(n,type=Path)
a=p.parse_args()
SHADER="assets/minecraft/shaders/core/rendertype_lines.fsh"
MARKER="assets/cimhud/unified-outlines.json"
with ZipFile(a.base) as src, ZipFile(a.client) as native:
 if a.base.resolve()==a.output.resolve() or SHADER in src.namelist() or MARKER in src.namelist():raise ValueError("reserved asset collision")
 shader=native.read(SHADER).decode()
 old="void main() {"
 assert shader.count(old)==1
 patched=shader.replace(old,old+"""
    // CIM provides the genuine source/vanilla selection geometry.
    // Do not suppress differently colored auxiliary/debug line geometry.
    if (all(equal(ivec4(round(vertexColor * 255.0)), ivec4(0,0,0,102)))) discard;
""")
 with ZipFile(a.output,"w",ZIP_DEFLATED) as out:
  for i in src.infolist():out.writestr(i,src.read(i))
  out.writestr(SHADER,patched)
  out.writestr(MARKER,json.dumps({"version":1,"normal_black_outline":True,"replacement":"native voxel edges"}))
print("Added only normal selection shader and marker; previous pack untouched.")
