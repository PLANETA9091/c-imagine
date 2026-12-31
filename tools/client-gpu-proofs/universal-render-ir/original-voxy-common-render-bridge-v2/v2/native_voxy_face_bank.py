#!/usr/bin/env python3
"""Lossless compact ORIGINAL Voxy native source face/mip material crop.
All texels are copied from captured original GPU model atlas mip bytes.
Nearest sampling can cross the left/top face boundary due to the actual
source tangent margin. Original exact neighbor atlas texels are included
when captured; an explicit unknown index is retained otherwise.
"""
import sys,struct,math
from pathlib import Path
sys.path.insert(0,str(Path(__file__).parent.parent))
from voxy_native_mesh_wire import need,number,read,CAP
from voxy_native_material_wire import radix_encode,radix_decode
MAGIC=bytes([137,42,183,63,14,109,91,157]);HEADER=32
MIP_N=[16,8,4,2];NP=sum((n+1)**2 for n in MIP_N)
def crop(models,mid,face):
 need(mid in models and 0<=face<6,'source face model missing');meta=models[mid][0];px=[]
 for mip,n in enumerate(MIP_N):
  tileW,tileH=3*n,2*n;atlasW,atlasH=tileW*256,tileH*256
  faceX=(mid&255)*tileW+(face>>1)*n;faceY=(mid>>8)*tileH+(face&1)*n
  for y in range(-1,n):
   for x in range(-1,n):
    ax=(faceX+x)%atlasW;ay=(faceY+y)%atlasH;ni=ax//tileW+(ay//tileH)*256
    if ni not in models:
     need(x==-1 or y==-1,'source core original atlas texel unexpectedly absent');px.append(None);continue
    tile=models[ni][1][mip];need(len(tile)==4*tileW*tileH,'source original mip tile shape');at=4*((ay%tileH)*tileW+ax%tileW);px.append(struct.unpack_from('<I',tile,at)[0])
 return meta,px
def encode(models,mid,face):
 meta,pixels=crop(models,mid,face);palette=sorted({x for x in pixels if x is not None});k=len(palette)+1;indices={x:i+1 for i,x in enumerate(palette)};g,d,s=radix_encode([0 if x is None else indices[x]for x in pixels],k)
 h=MAGIC+bytes([1])+number(mid,3)+bytes([face])+number(k,3)+bytes([g,d])+number(NP,3)+bytes(11);need(len(h)==HEADER,'source native face bank header')
 p=h+b''.join(number(w,5)for w in struct.unpack('<16I',meta))+b''.join(number(w,5)for w in palette)+s;need(len(p)<=CAP,'face map source bank capacity')
 i2,f2,m2,p2=decode(p);need((i2,f2,m2,p2)==(mid,face,meta,pixels),'source original native face crop lossless')
 return p,pixels.count(None)
def decode(p):
 need(p[:8]==MAGIC and p[8]==1 and p[21:32]==bytes(11),'native face bank header');i=read(p[9:12]);face=p[12];k=read(p[13:16]);g,d=p[16:18];n=read(p[18:21]);need(i<65536 and face<6 and 2<=k<=NP+1 and n==NP,'source face bank shape')
 meta=struct.pack('<16I',*[read(p[j:j+5])for j in range(32,112,5)]);end=112+5*(k-1);v=[None]+[read(p[j:j+5])for j in range(112,end,5)];need(v[1:]==sorted(set(v[1:]))and all(x<2**32 for x in v[1:]),'native face bank palette')
 return i,face,meta,[v[x]for x in radix_decode(p[end:],k,g,d,n)]
if __name__=='__main__':print('Native exact face crop pixels per model face:',NP)
