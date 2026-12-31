#!/usr/bin/env python3
"""Generic original native mip-region extraction for actual source quad UVs.
Uses actual installed original native mip bytes, exact original source atlas
placements, and integer texel ownership; no guessed texture or per-mod rules.
Animated source sprite phases explicitly refuse in this static fixture.
"""
import argparse,json,pathlib,math,hashlib,collections
from PIL import Image
from compile_native_context_quad_programs import f,f32,bits
from compile_native_visible_map_page import QOFFSET,QWORDS,HDR
from compile_scene_optical_field import BASE
def sha(x):return hashlib.sha256(x).hexdigest()
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('pages',type=pathlib.Path);ap.add_argument('palette',type=pathlib.Path);ap.add_argument('native_atlas',type=pathlib.Path);ap.add_argument('native_mips',type=pathlib.Path);ap.add_argument('out',type=pathlib.Path);a=ap.parse_args()
 r=json.loads((a.pages/'visible-map-page-receipt.json').read_text());pal=json.loads(a.palette.read_text());packet=pal['packetBytes'];inv={v:i for i,v in enumerate(packet)}
 assert sha(a.palette.read_bytes())==r['palette_sha'];mproof=json.loads((a.native_mips/'proof.json').read_text());rawm=(a.native_mips/'native-mips.rgba').read_bytes();assert sha(rawm)==mproof['native_mip_data_sha256']
 mips={}
 for l in (a.native_mips/'native-mip-rows.tsv').open():
  h,lev,w,hg,off,n,hs=l.split();mips[h,int(lev)]=(int(w),int(hg),int(off),int(n),hs)
 atlas={x['id']:x for line in (a.native_atlas/'atlas.jsonl').open()if(x:=json.loads(line)).get('type')=='sprite' and x.get('atlas')=='minecraft:textures/atlas/blocks.png'}
 sizes={(round(v['frameWidth']/(v['bounds'][2]-v['bounds'][0])),round(v['frameHeight']/(v['bounds'][3]-v['bounds'][1])))for v in atlas.values()};assert len(sizes)==1
 aw,ah=next(iter(sizes));physical=[]
 for name,s in atlas.items():
  b=tuple(round(x*(aw if j%2==0 else ah))for j,x in enumerate(s['bounds']));assert all(x%16==0 for x in b)
  physical.append((name,b,s))
 decoded={}
 def sheet(s,lev):
  h=s['sheetSha256'];key=(h,lev)
  if key not in decoded:
   w,hg,off,n,hs=mips[key]
   if lev==0:
    path=a.native_atlas/'sprites'/(h+'.png');assert sha(path.read_bytes())==h
    with Image.open(path)as im:b=im.convert('RGBA').tobytes()
   else:b=rawm[off:off+n]
   assert len(b)==n and sha(b)==hs
   decoded[key]=(w,hg,b)
  return decoded[key]
 def region(ext,lev):
  dims=(aw>>lev,ah>>lev);lo=[max(0,min(dims[j]-1,math.floor(ext[j]*dims[j])))for j in range(2)]
  hi=[max(0,min(dims[j]-1,math.floor(ext[j+2]*dims[j])))+1 for j in range(2)]
  x0,y0=lo;X,Y=hi;w,h=X-x0,Y-y0;assert 0<w and 0<h
  b=bytearray(w*h*4);filled=[0]*(w*h);provenance=[]
  for name,box,s in physical:
   x,y,U,V=[v>>lev for v in box];rx,ry,rX,rY=max(x,x0),max(y,y0),min(U,X),min(V,Y)
   if rx>=rX or ry>=rY:continue
   assert s['frameWidth']==s['sheetWidth'] and s['frameHeight']==s['sheetHeight'],'source animated sprite needs explicit raw phase'
   sw,sh,data=sheet(s,lev);assert sw==U-x and sh==V-y
   for py in range(ry,rY):
    for px in range(rx,rX):
     src=((py-y)*sw+px-x)*4;dst=(py-y0)*w+px-x0;filled[dst]+=1;b[4*dst:4*dst+4]=data[src:src+4]
   provenance.append({'sourceSprite':name,'sourceSheetSha':s['sheetSha256'],'atlasMipRect':[rx,ry,rX,rY]})
  assert all(t==1 for t in filled),'original mip region includes unowned/overlapping source atlas texel'
  return (x0,y0,w,h),bytes(b),provenance
 outdata=bytearray();regions={};quads=[]
 for p in r['page_receipts']:
  page=(a.pages/f"{p['capture']}-sample{p['sample']}.map").read_bytes();assert sha(page)==p['page_sha256']
  def rd(off):
   x=0
   for v in page[off:off+5]:x=x*BASE+inv[v]
   return x
  for i,m in enumerate(p['source_material_bindings']):
   # Exact original raw original atlas UV recovered from the verified crop inverse.
   b=list(map(f,m['cropAtlasBoundsBits']));uv=[]
   for j in range(4):
    u,v=(f(rd(QOFFSET+5*(i*QWORDS+32+2*j+k)))for k in range(2));uv.append((f32(b[0]+f32(u*f32(b[2]-b[0]))),f32(b[1]+f32(v*f32(b[3]-b[1])))))
   ext=(min(x for x,y in uv),min(y for x,y in uv),max(x for x,y in uv),max(y for x,y in uv));levels=[]
   for lev in range(5):
    rect,data,prov=region(ext,lev);key=(lev,rect,sha(data))
    if key not in regions:
     regions[key]={'id':len(regions),'level':lev,'rect':rect,'offset':len(outdata),'bytes':len(data),'sha256':sha(data),'sourceContributors':prov};outdata.extend(data)
    levels.append(regions[key]['id'])
   quads.append({'capture':p['capture'],'sample':p['sample'],'quad':i,'originalUVBits':[[bits(x),bits(y)]for x,y in uv],'levels':levels})
 a.out.mkdir(parents=True,exist_ok=False);(a.out/'native-mip-regions.rgba').write_bytes(outdata)
 results={'scope':'Actual original native mip1–4 source atlas texture regions for every original source visible quad in actual context scene. Native source mip generation and exact region bytes verified; target GPU sampling/LOD selection not measured.','quads':len(quads),'levels_per_quad':5,'unique_regions':len(regions),'unique_bytes':len(outdata),'native_source_mip_sha':mproof['native_mip_data_sha256'],'region_data_sha256':sha(outdata),'regions':list(regions.values()),'quad_regions':quads}
 (a.out/'receipt.json').write_text(json.dumps(results,indent=2));print({k:v for k,v in results.items()if k not in ('regions','quad_regions')})
if __name__=='__main__':main()
