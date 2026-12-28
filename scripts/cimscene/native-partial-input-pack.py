#!/usr/bin/env python3
"""Reserve only the impossible, naturally unsustainable zero-face multiface state.

No legal vanilla sculk vein state or original material is changed. The new
model is an input transport only; actual mod geometry stays source-native.
"""
import argparse, itertools, json, zipfile
from pathlib import Path

STATE = "assets/minecraft/blockstates/sculk_vein.json"
MODEL = "assets/cim-mining/models/block/partial_input.json"
TEXTURE = "assets/cim-mining/textures/block/partial_input.png"
MARKER = "assets/cimhud/native-partial-input.json"
FACES = ("down","east","north","south","up","west")
NO_FACES = {k:"false" for k in FACES}
# Transparent PNG (RGBA 1x1); create via stdlib to avoid any image dependency.
def transparent_png():
    import struct,zlib
    def chunk(t,v):return struct.pack(">I",len(v))+t+v+struct.pack(">I",zlib.crc32(t+v)&0xffffffff)
    return b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",1,1,8,6,0,0,0))+chunk(b"IDAT",zlib.compress(b"\0"*5))+chunk(b"IEND",b"")

def matches(row,values):
    return all(values.get(k)==v for k,v in row.get("when",{}).items())

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("client",type=Path);parser.add_argument("base",type=Path);parser.add_argument("output",type=Path)
    a=parser.parse_args()
    if a.base.resolve()==a.output.resolve():raise ValueError("use a separate output")
    with zipfile.ZipFile(a.client) as native,zipfile.ZipFile(a.base) as src:
        stock=json.loads(native.read(STATE))
        if STATE in src.namelist() or MODEL in src.namelist() or MARKER in src.namelist():raise ValueError("already modified or reserved asset conflict")
        rows=stock["multipart"]; reserved=[r for r in rows if r.get("when")==NO_FACES]
        if len(reserved)!=6:raise ValueError("unexpected source multipart fallback")
        normal=[r for r in rows if r not in reserved]
        patched=normal+[{"when":NO_FACES,"apply":{"model":"cim-mining:block/partial_input"}}]
        for bits in itertools.product(("false","true"),repeat=6):
            if bits==("false",)*6:continue
            values=dict(zip(FACES,bits))
            assert [r for r in rows if matches(r,values)]==[r for r in patched if matches(r,values)]
        dump=lambda obj:json.dumps(obj,separators=(",",":"))
        with zipfile.ZipFile(a.output,"w",compression=zipfile.ZIP_DEFLATED) as out:
            for info in src.infolist():out.writestr(info,src.read(info))
            out.writestr(STATE,dump({"multipart":patched}))
            out.writestr(MODEL,dump({"textures":{"particle":"cim-mining:block/partial_input"},"elements":[]}))
            out.writestr(TEXTURE,transparent_png())
            out.writestr(MARKER,dump({"version":1,"transport":"sculk_vein","faces":0,"collision":False}))
    print("63/63 legal face combinations preserved; only impossible zero-face model reserved, 4 pack additions")
if __name__=="__main__":main()
