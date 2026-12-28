#!/usr/bin/env python3
"""Verify the shipped source-geometry atlas, not a rendered screenshot."""
import argparse
import collections
import io
import hashlib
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
    parser.add_argument("--native-text",action="store_true")
    args=parser.parse_args()
    original={r['sample']:r for l in args.source.read_text().splitlines() if (r:=json.loads(l))['type']=='frame'}
    merged={r['sample']:r for l in args.receipt.read_text().splitlines() if (r:=json.loads(l))['type']=='frame'}
    with zipfile.ZipFile(args.pack) as z:
        data=Image.open(io.BytesIO(z.read("assets/c-imagine/textures/effect/ponder_primitives.png"))).convert("RGBA").tobytes()
        def u(i):return struct.unpack_from("<I",data,i*4)[0]
        def f(i):return struct.unpack_from("<f",data,i*4)[0]
        page_hashes=[]
        if args.native_text:
            atlas=Image.open(io.BytesIO(z.read('assets/c-imagine/textures/effect/ponder_glyph_pages.png'))).convert('RGBA')
            for yy in range(0,atlas.height,256):
                for xx in range(0,atlas.width,256):
                    raw=atlas.crop((xx,yy,xx+256,yy+256)).tobytes();sha=hashlib.sha256(raw).hexdigest()
                    ref=args.source.with_name('native-font-pages').joinpath(sha+'.rgba')
                    if ref.is_file():assert ref.read_bytes()==raw
                    page_hashes.append(sha)
        def fp(v):return struct.unpack('<f',struct.pack('<f',v))[0]
        def triangle(i):
            flags=u(i);corners=tuple((f(i+1+4*k),f(i+2+4*k),f(i+3+4*k),
                              *data[(i+4+4*k)*4:(i+5+4*k)*4]) for k in range(3))
            result=(flags,corners)
            if args.native_text:
                result+=(tuple(f(i+13+k) for k in range(4)),)
                if flags&4:result+=(page_hashes[u(i+17)],tuple(f(i+18+k) for k in range(6)),tuple(tuple(data[(i+24+k)*4:(i+25+k)*4])for k in range(3)))
            return result
        checked=0;max_tile=0
        for sample,source in original.items():
            dest=merged[sample];cols=math.ceil(source["guiWidth"]/16);rows=math.ceil(source["guiHeight"]/16)
            expected=[[] for _ in range(cols*rows)]
            batches=list(source['nativeGuiDraws']['primitives'])
            if args.native_text:
                batches+=source['nativeGuiDraws']['textMeshReceipt']['batches'];batches.sort(key=lambda b:b['order'])
            for b in batches:
                verts=b["vertices"]
                flags=int(b["depthTest"])
                min_z=min(v[2] for v in verts)
                glyph=args.native_text and 'page' in b
                if glyph or (args.native_shadow and min_z<0):
                    import numpy as np
                    dm=b['drawTransform'];matrix=np.array(dm['projection']).reshape(4,4,order='F') @ np.array(dm['modelView']).reshape(4,4,order='F')
                    projected=[]
                    for x,y,depth,*rgba in verts:
                        q=matrix@np.array([x,y,depth,1.]);assert abs(q[3]-1)<1e-6
                        projected.append([(q[0]+1)*source['guiWidth']/2,(1-q[1])*source['guiHeight']/2,depth if glyph else q[2],*rgba])
                    verts=projected;flags|=4 if glyph else 2
                elif min_z<300:continue
                clip=[0.,0.,float(source['guiWidth']),float(source['guiHeight'])]
                if args.native_text and b['drawState']['scissor']:
                    bx,by,bw,bh=b['drawState']['scissorBox'];vx,vy,vw,vh=b['drawTransform']['viewport']
                    clip=[(bx-vx)/vw*source['guiWidth'],(vy+vh-by-bh)/vh*source['guiHeight'],(bx+bw-vx)/vw*source['guiWidth'],(vy+vh-by)/vh*source['guiHeight']]
                for i in range(0,len(verts),4):
                    for sequence in [(0,1,2),(2,3,0)]:
                        corners=[verts[i+j] for j in sequence]
                        t=(flags,tuple((*[fp(v)for v in c[:3]],*c[3:7])for c in corners))
                        if args.native_text:
                            t+=(tuple(fp(v)for v in clip),)
                            if glyph:t+=(b['page']['sha256'],tuple(fp(v)for c in corners for v in c[7:9]),tuple(tuple(c[11:15])for c in corners))
                        x1=max(0,math.floor(max(clip[0],min(v[0]for v in corners))/16));x2=min(cols-1,math.floor(min(clip[2],max(v[0]for v in corners))/16))
                        y1=max(0,math.floor(max(clip[1],min(v[1]for v in corners))/16));y2=min(rows-1,math.floor(min(clip[3],max(v[1]for v in corners))/16))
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
