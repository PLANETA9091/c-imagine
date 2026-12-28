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
DRY_RESERVED = ",".join(f"{key}=false" for key in (*FACES,"waterlogged"))
TRANSPORT_MODEL = {"textures":{"particle":"cim-mining:block/partial_input"},"elements":[]}
TRANSPORT_MARKER = {"version":2,"transport":"sculk_vein","faces":0,"waterlogged":False,"collision":False,"particle":"standalone-model"}
LEGACY_MARKER = {"version":1,"transport":"sculk_vein","faces":0,"collision":False}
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
        rows=stock["multipart"]; reserved=[r for r in rows if r.get("when")==NO_FACES]
        if len(reserved)!=6 or "variants" in stock:raise ValueError("unexpected source multipart fallback")
        normal=[r for r in rows if r not in reserved]
        legacy={"multipart":normal+[{"when":NO_FACES,"apply":{"model":"cim-mining:block/partial_input"}}]}
        # 26.3 MultiPartModel shares the particle material of its FIRST selector
        # across all states, even if the selector does not match that state.
        # The original multipart must remain exactly intact for real sculk.
        # BlockStateModelDispatcher first instantiates variants, then inserts
        # multipart with putIfAbsent; reserve the dry zero-face state as a
        # genuinely standalone model, not as one more multipart selector.
        patched={**stock,"variants":{DRY_RESERVED:{"model":"cim-mining:block/partial_input"}}}
        names=set(src.namelist())
        reserved_paths={STATE,MODEL,TEXTURE,MARKER}
        upgrade=bool(reserved_paths&names)
        if upgrade:
            if not reserved_paths<=names or json.loads(src.read(STATE))!=legacy or json.loads(src.read(MODEL))!=TRANSPORT_MODEL or src.read(TEXTURE)!=transparent_png() or json.loads(src.read(MARKER))!=LEGACY_MARKER:
                raise ValueError("unknown reserved asset conflict; not a certified v1 input pack")
        for bits in itertools.product(("false","true"),repeat=7):
            values=dict(zip((*FACES,"waterlogged"),bits))
            key=",".join(f"{k}={v}" for k,v in values.items())
            if key==DRY_RESERVED:continue
            assert key not in patched["variants"]
            assert [r for r in rows if matches(r,values)]==[r for r in patched["multipart"] if matches(r,values)]
        dump=lambda obj:json.dumps(obj,separators=(",",":"))
        with zipfile.ZipFile(a.output,"w",compression=zipfile.ZIP_DEFLATED) as out:
            for info in src.infolist():
                if info.filename not in reserved_paths:out.writestr(info,src.read(info))
            out.writestr(STATE,dump(patched))
            out.writestr(MODEL,dump(TRANSPORT_MODEL))
            out.writestr(TEXTURE,transparent_png())
            out.writestr(MARKER,dump(TRANSPORT_MARKER))
    print("127/127 other states retain original multipart dispatch; dry zero-face standalone transparent particle model")
if __name__=="__main__":main()
