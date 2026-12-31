#!/usr/bin/env python3
"""Read only static numeric descriptor metadata emitted by the original installed
source native-method probe. No original implementation/assets are copied."""
import json,sys,pathlib,hashlib
if len(sys.argv)!=3:raise SystemExit('usage: extract_native_light_tables.py <native-light-operation-controls.jsonl> <native_light_tables.json>')
src,out=map(pathlib.Path,sys.argv[1:]);rows=[]
for line in src.open():
    r=json.loads(line)
    if r['kind']=='nativeAdjacency':
        face=r['face']
        assert face in ('down','up','north','south','west','east') and len(r['directions'])==4 and set(r['vertexRemap'])==set(range(4)) and len(r['weights'])==4 and all(len(w)==8 and all(0<=x<12 for x in w)for w in r['weights'])
        rows.append(r)
assert len(rows)==6 and len({r['face']for r in rows})==6
obj={'scope':'Static original installed native source runtime enum numeric descriptors; interoperability ABI facts only. No original implementation or assets.','nativeSourcePatchedClientJarSha256':'d0451b18ef65bad17170cebdee4684bbde840adc9161117bcfecd76cdc5390f2','tables':rows}
out.write_text(json.dumps(obj,indent=2)+'\n')
print(hashlib.sha256(out.read_bytes()).hexdigest())
