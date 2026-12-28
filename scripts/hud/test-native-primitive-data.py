#!/usr/bin/env python3
"""Verify the shipped source-geometry atlas, not a rendered screenshot."""
import argparse
import collections
import io
import json
import math
import struct
import zipfile
from pathlib import Path
from PIL import Image


def main():
    parser=argparse.ArgumentParser()
    for name in ["source","receipt","pack"]:parser.add_argument(name,type=Path)
    parser.add_argument("--native-shadow",action="store_true")
    args=parser.parse_args()
    original={r['sample']:r for l in args.source.read_text().splitlines() if (r:=json.loads(l))['type']=='frame'}
    merged={r['sample']:r for l in args.receipt.read_text().splitlines() if (r:=json.loads(l))['type']=='frame'}
    with zipfile.ZipFile(args.pack) as z:
        data=Image.open(io.BytesIO(z.read("assets/c-imagine/textures/effect/ponder_primitives.png"))).convert("RGBA").tobytes()
        def u(i):return struct.unpack_from("<I",data,i*4)[0]
        def f(i):return struct.unpack_from("<f",data,i*4)[0]
        def triangle(i):
            return u(i),tuple((f(i+1+4*k),f(i+2+4*k),f(i+3+4*k),
                              *data[(i+4+4*k)*4:(i+5+4*k)*4]) for k in range(3))
        checked=0;max_tile=0
        for sample,source in original.items():
            dest=merged[sample];cols=math.ceil(source["guiWidth"]/16);rows=math.ceil(source["guiHeight"]/16)
            expected=[[] for _ in range(cols*rows)]
            for b in source["nativeGuiDraws"]["primitives"]:
                verts=b["vertices"]
                flags=int(b["depthTest"])
                min_z=min(v[2] for v in verts)
                if args.native_shadow and min_z<0:
                    import numpy as np
                    dm=b['drawTransform'];matrix=np.array(dm['projection']).reshape(4,4,order='F') @ np.array(dm['modelView']).reshape(4,4,order='F')
                    projected=[]
                    for x,y,depth,*rgba in verts:
                        q=matrix@np.array([x,y,depth,1.]);assert abs(q[3]-1)<1e-6
                        projected.append([(q[0]+1)*source['guiWidth']/2,(1-q[1])*source['guiHeight']/2,q[2],*rgba])
                    verts=projected;flags|=2
                elif min_z<300:continue
                for i in range(0,len(verts),4):
                    for sequence in [(0,1,2),(2,3,0)]:
                        corners=[verts[i+j] for j in sequence]
                        t=(flags,tuple((*[struct.unpack("<f",struct.pack("<f",v))[0]for v in c[:3]],*c[3:])for c in corners))
                        x1=max(0,math.floor(min(v[0]for v in corners)/16));x2=min(cols-1,math.floor(max(v[0]for v in corners)/16))
                        y1=max(0,math.floor(min(v[1]for v in corners)/16));y2=min(rows-1,math.floor(max(v[1]for v in corners)/16))
                        for y in range(y1,y2+1):
                            for x in range(x1,x2+1):expected[y*cols+x].append(t)
            for cell,draws in enumerate(expected):
                ptr=u(dest["nativePrimitiveTable"]+cell);count=u(ptr)
                actual=[triangle(u(ptr+i+1)) for i in range(count)]
                if actual!=draws:raise AssertionError(f"source draw order/vertices lost sample {sample} tile {cell}")
                max_tile=max(max_tile,count);checked+=1
            effect=json.loads(z.read("assets/c-imagine/post_effect/"+dest["nativePrimitiveEffect"].split(":",1)[1]+".json"))
            assert effect["passes"][2]["uniforms"]["PonderPrimitiveConfig"][1]["value"]==dest["nativePrimitiveTable"]
        print(f"exact decoded source geometry across {len(original)} frames, {checked} ordered tile lists; max {max_tile} triangles/tile")


if __name__=="__main__":main()
