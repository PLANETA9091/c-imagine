#!/usr/bin/env python3
"""Resolve effective native sampled sprite from original UV coordinates.
The BakedQuad declares source sprite provenance, but contextual renderers can
relocate atlas UVs without changing that declared sprite. Native atlas census
is authoritative; exact nearest-LOD0 crop, no per-mod paths or inferred tile.
"""
import json,math,hashlib,random
from PIL import Image
from compile_native_context_quad_programs import f,bits,f32,local_uv
from compile_resource_ir import file_sha

class AtlasResolver:
 def __init__(self,native_atlas,base_sprites):
  self.path=native_atlas;self.base=base_sprites
  census=[v for line in (native_atlas/'atlas.jsonl').open() if (v:=json.loads(line)).get('type')=='sprite' and v.get('atlas')=='minecraft:textures/atlas/blocks.png']
  self.rows={r['id']:r for r in census};assert len(self.rows)==len(census)
  assert json.loads((native_atlas/'complete.json').read_text())['gaps']==0
  self.extra={n:0x80000000+i for i,n in enumerate(sorted(set(self.rows)-set(base_sprites)))}
  self.bounds={n:tuple(bits(x)for x in r['bounds'])for n,r in self.rows.items()}
  sizes={(round(r['frameWidth']/(r['bounds'][2]-r['bounds'][0])),round(r['frameHeight']/(r['bounds'][3]-r['bounds'][1])))for r in census}
  assert len(sizes)==1;self.atlas_size=next(iter(sizes))
  self.atlas_rects={n:tuple(round(v*self.atlas_size[j%2])for j,v in enumerate(r['bounds']))for n,r in self.rows.items()}
  self.resolved=0;self.relocated=0;self.sample_controls=0;self.composite=0;self.composite_ids={}
  for n,s in base_sprites.items():
   if n in self.rows:assert tuple(s['originalAtlasBoundsBits'])==self.bounds[n],('cross-session atlas mismatch',n)
 def composite_material(self,key):
  _,x0,y0,x1,y1=key;w,h=x1-x0,y1-y0;assert 0<w<=128 and 0<h<=128
  intersects=[(n,b)for n,b in self.atlas_rects.items()if x0<b[2] and x1>b[0] and y0<b[3] and y1>b[1]]
  out=Image.new('RGBA',(w,h));coverage=[0]*(w*h);provenance=[]
  for n,b in sorted(intersects):
   r=self.rows[n];assert r['frameWidth']==r['sheetWidth'] and r['frameHeight']==r['sheetHeight'] and len(r['uniqueNativeFrames'])==1,'composite animated source texel needs explicit phase'
   ax,ay,AX,AY=max(x0,b[0]),max(y0,b[1]),min(x1,b[2]),min(y1,b[3])
   path=self.path/'sprites'/(r['sheetSha256']+'.png');assert file_sha(path)==r['sheetSha256']
   with Image.open(path)as im:
    im=im.convert('RGBA');assert im.size==(b[2]-b[0],b[3]-b[1])
    out.paste(im.crop((ax-b[0],ay-b[1],AX-b[0],AY-b[1])),(ax-x0,ay-y0))
   for y in range(ay,AY):
    for x in range(ax,AX):coverage[(y-y0)*w+x-x0]+=1
   provenance.append({'sprite':n,'sheetSha':r['sheetSha256'],'atlasRect':[ax,ay,AX,AY]})
  assert all(v==1 for v in coverage),'native crop has unknown/overlapping pixel'
  return out.tobytes(),provenance
 def resolve(self,q):
  declared=q['sprite'];raw=q['rawPackedVertices'];uv=[(raw[j*8+4]&0xffffffff,raw[j*8+5]&0xffffffff)for j in range(4)]
  assert declared in self.rows and tuple(q['atlasBoundsBits'])==self.bounds[declared]
  vals=[(f(u),f(v))for u,v in uv];lo_u=min(x for x,y in vals);hi_u=max(x for x,y in vals);lo_v=min(y for x,y in vals);hi_v=max(y for x,y in vals)
  containing=[n for n,r in self.rows.items() if r['bounds'][0]<=lo_u<=hi_u<=r['bounds'][2] and r['bounds'][1]<=lo_v<=hi_v<=r['bounds'][3]]
  # A nondegenerate UV quad must have one effective native atlas rectangle.
  if declared in containing and len(containing)>1:
   assert lo_u==hi_u or lo_v==hi_v,('ambiguous atlas coverage',declared,containing)
   sampled=declared
  elif len(containing)==1:sampled=containing[0]
  else:
   assert not containing and 0<=lo_u<=hi_u<=1 and 0<=lo_v<=hi_v<=1,('ambiguous/outside native atlas UV rectangle',declared,containing)
   sampled='@native-atlas'
  if sampled=='@native-atlas':
   w,h=self.atlas_size;ob=tuple(bits(v)for v in (0.,0.,1.,1.));r=None
  else:
   r=self.rows[sampled];w,h=r['frameWidth'],r['frameHeight']
   assert r['sheetWidth']==w and r['sheetHeight']==h and len(r['uniqueNativeFrames'])==1,'animated sheet needs phase-aware crop'
   ob=self.bounds[sampled]
  src_uv=[local_uv(u,v,ob)for u,v in uv]
  coords=[(f(u),f(v))for u,v in src_uv]
  def texel(t,n):return max(0,min(n-1,math.floor(t*n)))
  if sampled==declared and sampled in self.base and w<=16 and h<=16:
   x0,y0,x1,y1=0,0,w,h
  else:
   x0=min(texel(u,w)for u,v in coords);x1=max(texel(u,w)for u,v in coords)+1
   y0=min(texel(v,h)for u,v in coords);y1=max(texel(v,h)for u,v in coords)+1
  x,y,X,Y=map(f,ob)
  at=lambda a,b,k,n:bits(f32(a+f32(f32(b-a)*f32(k/n))))
  cb=(at(x,X,x0,w),at(y,Y,y0,h),at(x,X,x1,w),at(y,Y,y1,h))
  crop_uv=[local_uv(u,v,cb)for u,v in uv];cvals=[(f(u),f(v))for u,v in crop_uv]
  cw,ch=x1-x0,y1-y0
  # Exact reachable integer texel mapping under affine UV interpolation.
  # Native sample at an exact original/crop maximum is clamped only at real
  # source outer edge. Crop contains any texel floor at each endpoint.
  for (a,b),(c,d) in zip(coords,cvals):
   assert texel(a,w)==x0+texel(c,cw) and texel(b,h)==y0+texel(d,ch)
   assert abs(a*w-(c*cw+x0))<1e-5 and abs(b*h-(d*ch+y0))<1e-5
  rng=random.Random(507)
  for tri in [(0,1,2),(2,3,0)]:
   for _ in range(64):
    a,b=rng.random(),rng.random()
    if a+b>1:a,b=1-a,1-b
    t=[1-a-b,a,b]
    su,sv=[sum(t[i]*coords[tri[i]][j]for i in range(3))for j in range(2)]
    cu,cv=[sum(t[i]*cvals[tri[i]][j]for i in range(3))for j in range(2)]
    assert texel(su,w)==x0+texel(cu,cw) and texel(sv,h)==y0+texel(cv,ch)
    self.sample_controls+=1
  key=(sampled,x0,y0,x1,y1);self.resolved+=1;self.relocated+=int(sampled!=declared)
  if sampled=='@native-atlas':
   data,provenance=self.composite_material(key);self.composite+=1
   source={'sourceSheetSha':None,'sourceAtlasRegionSha':hashlib.sha256(data).hexdigest(),'sourceAtlasRegionContributors':provenance}
  else:source={'sourceSheetSha':r['sheetSha256']}
  return key,crop_uv,dict({'declaredSprite':declared,'sampledSprite':sampled,'crop':[x0,y0,x1,y1],'sourceAtlasBoundsBits':list(ob),'cropAtlasBoundsBits':list(cb)},**source)
 def material(self,key):
  sprite,x0,y0,x1,y1=key
  if sprite=='@native-atlas':
   data,_=self.composite_material(key);slot=0xc0000000 | (int(hashlib.sha256(str(key).encode()).hexdigest()[:8],16)&0x3fffffff)
   assert self.composite_ids.setdefault(slot,key)==key
   return slot,x1-x0,y1-y0,data
  r=self.rows[sprite];path=self.path/'sprites'/(r['sheetSha256']+'.png');assert file_sha(path)==r['sheetSha256']
  with Image.open(path)as im:
   im=im.convert('RGBA');assert im.size==(r['sheetWidth'],r['sheetHeight'])
   if sprite in self.base:
    assert hashlib.sha256(im.tobytes()).hexdigest()==self.base[sprite]['nativeDecodedRGBAHash']
   data=im.crop((x0,y0,x1,y1)).tobytes()
  sid=self.base[sprite]['denseSlot'] if sprite in self.base else self.extra[sprite]
  return sid,x1-x0,y1-y0,data
