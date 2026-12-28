#!/usr/bin/env python3
"""Replay real GUI vertex primitives in a custom native post-effect.

The pack transports Float32 geometry, RGBA attributes and tile draw indices,
not a screenshot/image of the source GUI. Each source render snapshot gets
a chain referencing the shared geometry atlas. The packet supplies the
frame index by switching chain ID. Only actually observed positive-Z GUI
primitives are included by default; opt-in native shadow needs actual draw matrices.
"""
import argparse
import collections
import copy
import io
import json
import math
from pathlib import Path
import struct
import zipfile

from PIL import Image


def dataword(value):
    return struct.pack("<I",value)


def fword(value):
    return struct.pack("<f",value)


def source_rows(path):
    return [json.loads(x) for x in path.read_text().splitlines()]


def projected_shadow(vertices, transform, width, height):
    """Project real source positions using the observed native matrices (column major).
    Keep native NDC Z for the original LEQUAL depth ordering of background surfaces."""
    def mul(m,v):return [sum(m[j*4+i]*v[j] for j in range(4)) for i in range(4)]
    out=[]
    for x,y,z,*rgba in vertices:
        q=mul(transform['projection'],mul(transform['modelView'],[x,y,z,1.]))
        if not all(math.isfinite(n) for n in q) or abs(q[3]-1)>1e-6:
            raise ValueError('native shadow projection not affine')
        out.append([(q[0]+1)*width/2,(1-q[1])*height/2,q[2],*rgba])
    return out


def build(source,basepack,merged_receipt,output_pack,output_receipt,report,far,native_shadow=False):
    source_frames={r["sample"]:r for r in source_rows(source) if r["type"]=="frame"}
    primary=source_rows(merged_receipt)
    words=[];triangles={};bins={};tables={}
    observations=vertex_obs=0
    max_tile=0;pos_batches=0;shadow_batches=0
    dims=None
    def append(block):
        offset=len(words);words.extend(block);return offset
    for frame in primary:
        if frame["type"]!="frame":continue
        real=source_frames.pop(frame["sample"])
        for k in ["scene","tick","guiWidth","guiHeight","nativeGuiTransform","nativeProjectionBasis","title"]:
            if frame[k]!=real[k]:raise ValueError("native GUI source frame differs: "+k)
        native=real["nativeGuiDraws"]
        if native["status"]!="observed" or native["primitiveOverflow"]:
            raise ValueError("native GUI primitive receipt incomplete")
        width,height=real["guiWidth"],real["guiHeight"]
        if dims is None:dims=(width,height)
        elif dims!=(width,height):raise ValueError("native viewport changes require separate atlas")
        cols,rows=math.ceil(width/16),math.ceil(height/16)
        tile=[[] for _ in range(cols*rows)]
        for batch in native["primitives"]:
            v=batch["vertices"]
            if not v:continue
            flags=int(batch['depthTest'])
            z=min(x[2] for x in v)
            if z<0 and native_shadow:
                draw=batch.get('drawState',{})
                if (max(x[2] for x in v)>=0 or not batch['depthTest'] or not draw.get('depthMask')
                    or draw.get('depthFunc')!=515 or draw.get('blendSrcRGB')!=770 or draw.get('blendDstRGB')!=771
                    or draw.get('blendSrcAlpha')!=1 or draw.get('blendDstAlpha')!=771):
                    raise ValueError('unhandled background primitive depth/blend state')
                v=projected_shadow(v,batch['drawTransform'],width,height)
                flags|=2;shadow_batches+=1
            elif z<300:continue
            else:pos_batches+=1
            if batch["mode"]!="QUADS" or len(v)%4 or not batch["blend"] or batch["shaderColor"]!=[1.0]*4:
                raise ValueError("unhandled native GUI primitive material")
            vertex_obs+=len(v)
            for i in range(0,len(v),4):
                quad=v[i:i+4]
                for idx in [(0,1,2),(2,3,0)]:
                    corners=[quad[j] for j in idx]
                    observations+=1
                    payload=[dataword(flags)]
                    for vertex in corners:
                        x,y,z,*rgba=vertex
                        if not all(math.isfinite(t) for t in (x,y,z)) or any(not 0<=c<=255 or int(c)!=c for c in rgba):
                            raise ValueError("invalid native vertex")
                        payload += [fword(x),fword(y),fword(z),bytes(int(c) for c in rgba)]
                    key=b"".join(payload)
                    if key not in triangles:triangles[key]=append(payload)
                    offset=triangles[key]
                    # Original geometry determines tile bounds, not rendered pixels.
                    x1=max(0,math.floor(min(x[0] for x in corners)/16))
                    x2=min(cols-1,math.floor(max(x[0] for x in corners)/16))
                    y1=max(0,math.floor(min(x[1] for x in corners)/16))
                    y2=min(rows-1,math.floor(max(x[1] for x in corners)/16))
                    for y in range(y1,y2+1):
                        for x in range(x1,x2+1):tile[y*cols+x].append(offset)
        table=[]
        for hits in tile:
            max_tile=max(max_tile,len(hits))
            if len(hits)>128:raise ValueError("native tile exceeds fragment loop bound")
            key=tuple(hits)
            if key not in bins:bins[key]=append([dataword(len(hits)),*(dataword(i) for i in hits)])
            table.append(bins[key])
        k=tuple(table)
        if k not in tables:tables[k]=append([dataword(i) for i in table])
        frame["nativePrimitiveEffect"]="c-imagine:ponder_ui/frame_%04d"%frame["sample"]
        frame["nativePrimitiveTable"]=tables[k]
    if source_frames or not triangles or dims is None:raise ValueError("unmatched or empty source")
    if len(words)>=2**24:raise ValueError("frame index precision bound")
    width=1024;height=math.ceil(len(words)/width)
    data=b"".join(words)+b"\x00"*(width*height*4-len(words)*4)
    png=io.BytesIO();Image.frombytes("RGBA",(width,height),data).save(png,format="PNG")
    if Image.open(io.BytesIO(png.getvalue())).tobytes()!=data:raise ValueError("geometry data texture changed bytes")
    with zipfile.ZipFile(basepack) as z:entries={i.filename:z.read(i) for i in z.infolist() if not i.is_dir()}
    old=dict(entries)
    native_chain=json.loads(entries["assets/c-imagine/post_effect/ponder_menu.json"])
    entries["assets/c-imagine/textures/effect/ponder_primitives.png"]=png.getvalue()
    entries["assets/c-imagine/shaders/post/menu_primitives.fsh"]=Path(__file__).with_name("ponder-postfx").joinpath("menu_primitives.fsh").read_bytes()
    def uniform(name,kind,value):return {"name":name,"type":kind,"value":value}
    for frame in primary:
        if frame["type"]!="frame":continue
        chain=copy.deepcopy(native_chain)
        out=chain["passes"][2];out["fragment_shader"]="c-imagine:post/menu_primitives"
        # Native PostChain resolves TextureInput identifiers under
        # textures/effect/<path>.png (not a raw filesystem location).
        out["inputs"].append({"sampler_name":"Geometry","location":"c-imagine:ponder_primitives","width":width,"height":height})
        out["uniforms"]={"PonderPrimitiveConfig":[uniform("GuiSize","vec2",[float(dims[0]),float(dims[1])]),
            uniform("FrameTable","float",float(frame["nativePrimitiveTable"])),
            uniform("TileCols","float",float(math.ceil(dims[0]/16))),
            uniform("TileRows","float",float(math.ceil(dims[1]/16))),
            uniform("DepthLow","float",.05/.35*.96),uniform("DepthHigh","float",.05/.35*1.04),
            uniform("BackgroundGain","float",.52),uniform("Distance","float",.35),
            uniform("DepthCompression","float",.00006*.35/4),uniform("FarPlane","float",far)]}
        path="assets/c-imagine/post_effect/"+frame["nativePrimitiveEffect"].split(":",1)[1]+".json"
        if path in entries:raise ValueError("native frame chain collision")
        entries[path]=json.dumps(chain,separators=(",",":")).encode()
    assert all(entries[k]==v for k,v in old.items())
    with zipfile.ZipFile(output_pack,"w",compression=zipfile.ZIP_DEFLATED) as z:
        for path,v in sorted(entries.items()):z.writestr(path,v)
    output_receipt.write_text("".join(json.dumps(r,separators=(",",":"))+"\n" for r in primary))
    result={"actual_primitive_batches":pos_batches,"actual_shadow_batches":shadow_batches,"actual_vertices":vertex_obs,
            "actual_triangle_observations":observations,"unique_triangles":len(triangles),
            "unique_tile_lists":len(bins),"unique_frame_tables":len(tables),"max_tile_triangles":max_tile,
            "geometry_texture_dimensions":[width,height],"geometry_texture_bytes":len(png.getvalue()),
            "base_entries_preserved":len(old),"target_render_measured":False}
    report.write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    for n in ["source","basepack","merged_receipt","output_pack","output_receipt","report"]:p.add_argument(n,type=Path)
    p.add_argument("--far",type=float,default=2048.)
    p.add_argument("--native-shadow",action="store_true")
    a=p.parse_args();build(a.source,a.basepack,a.merged_receipt,a.output_pack,a.output_receipt,a.report,a.far,a.native_shadow)
