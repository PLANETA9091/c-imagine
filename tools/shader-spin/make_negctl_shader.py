#!/usr/bin/env python3
"""Builds the negative-control shader for the test pack from the production item.vsh.

The production shader decodes only R = 0xE5. The negative control also decodes R = 0xE6 and
shifts the stream corner by one, so the offsets are assigned to the wrong corners. Both patches
must match exactly once, or the script fails.
usage: make_negctl_shader.py PRODUCTION_ITEM_VSH OUTPUT_ITEM_VSH
"""
import sys

src_path, out_path = sys.argv[1], sys.argv[2]
src = open(src_path, encoding="utf-8").read()
patches = [
    ("    if (cimR == 0xE5 && (cimG >> 4) == 0xA && cimAxis != 3) {",
     "    if ((cimR == 0xE5 || cimR == 0xE6) && (cimG >> 4) == 0xA && cimAxis != 3) {"),
    ("        int cimCorner = gl_VertexIndex & 3;\n",
     "        int cimCorner = gl_VertexIndex & 3;\n"
     "        if (cimR == 0xE6) {\n"
     "            cimCorner = (cimCorner + 1) & 3;\n"
     "        }\n"),
]
for old, new in patches:
    n = src.count(old)
    if n != 1:
        sys.exit(f"patch anchor found {n} times, expected 1: {old.strip()!r}")
    src = src.replace(old, new)
src = src.replace(
    "// Assumptions that are NOT handled",
    "// TEST PACK ONLY (negative control): decodes 0xE6 with the corner map shifted by one.\n"
    "// Assumptions that are NOT handled", 1)
open(out_path, "w", encoding="utf-8").write(src)
print("wrote", out_path)
