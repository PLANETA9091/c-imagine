#!/usr/bin/env python3
"""Independent compact raw source relation and original native CT tile oracle.
The three actual original source contexts exercise static stair and world roof
callbacks. Source visible q and source selected tile are oracle only.
"""
import argparse,json,pathlib
from compile_gik_ct_source_banks import sha,need,dec
from compile_gik_ct_candidate_pages import fnv
P=pathlib.Path
DIRS=((0,-1,0),(0,1,0),(0,0,-1),(0,0,1),(-1,0,0),(1,0,0))
OFFSET=((0,1),(0,-1),(-1,0),(1,0),(-1,1),(1,1),(-1,-1),(1,-1))
def load(p):return json.loads(p.read_bytes())
def at(b,o,w=5):return dec(b[o:o+w])
def words(b,o,n,w=5):return [at(b,o+i*w,w)for i in range(n)]
def tile_lookup(lut,h,type,req,mask):
 off=h[8]+5*type;r=at(lut,off,2);g=lut[off+2];q=at(lut,off+3,2);need(r==req,'source exact type required mask')
 k=0;i=0
 for j in range(8):
  if req&(1<<j):k|=((mask>>j)&1)<<i;i+=1
 v=lut[h[8]+40+q+k];need(v<g*g,'source exact material type index');return v
def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('pages','source-run','prior-oracle','type-proof','palette','out'):p.add_argument('--'+x,type=P,required=True)
 a=p.parse_args();inv={v:i for i,v in enumerate(load(a.palette)['packetBytes'])};result=[]
 types=load(a.type_proof)['sourceOriginalTypes']
 for row in load(a.pages/'receipt.json')['sourceCandidateRows']:
  name=row['nativeMapFile'];src=(a.pages/name).read_bytes();need(sha(src)==row['sha256'],'source exact compact page');b=bytes(inv[x]for x in src)
  f=words(b,15600,40);r=words(b,f[38],20);need(r[:2]==[0x43475434,2]and fnv(r[:19])==r[19],'compact runtime source ABI')
  root=words(b,r[10],12,4);facts=words(b,r[11],r[12],4);pal=[facts[10+j*11:21+j*11]for j in range(facts[2])]
  halo=b[r[13]:r[14]];need(len(halo)==125 and max(halo)<len(pal),'original raw registry palette map')
  lut=b[r[18]:r[15]];h=words(lut,0,12,4);need(h[:4]==[0x434c54,1,r[4],root[3]]and h[9]==len(lut),'source compact relation exact root')
  ti=0
  for i,t in enumerate(types):
   req=at(lut,h[8]+5*i,2)
   for mask in range(256):
    need(tile_lookup(lut,h,i,req,mask)==t['sourceExactTextureIndexLUT256'][mask],'original finite source tile LUT');ti+=1
  stem=name[:8];ctx=load(a.source_run/(stem+'-native-context.json'));sample=ctx['samples'][0];prior=load(a.prior_oracle/stem/'independent-source-oracle-proof.json')
  known={tuple(x['offset']):x['facts']['nativeStatePlusOne']for x in sample['sourceOpticalContext']};coord={(x,y,z):halo[(x+2)+5*(z+2)+25*(y+2)]for y in range(-2,3)for z in range(-2,3)for x in range(-2,3)}
  need(all(pal[i][0]==known[k]for k,i in coord.items()),'actual source original all raw halo cells')
  sourceRow=lambda i:h[7]+73*lut[h[6]+i]
  aa=pal[coord[0,0,0]];tiles=[];pairControls=0
  add=lambda a,b:tuple(x+y for x,y in zip(a,b))
  mul=lambda a,n:tuple(v*n for v in a)
  def tri(i,field):
   v=lut[sourceRow(i)+field];need(v in (1,2),'qualified source compact ternary');return v==2
  def high(i,above):
   return tri(i,70)if aa[9]&3==1 else tri(coord[above],71)
  def pair(face,j,pos,sh,sv):
   nonlocal pairControls
   i=coord[pos];idx=(face*8+j)*2+int(bool(pal[i][6]&3));packed=at(lut,sourceRow(i)+2*(idx//3),2);op=(packed>>((2-idx%3)*4))&15;pairControls+=1
   if op in (1,2):return op==2
   need(op==12,'source actual roof relation original direct or dynamic high')
   if high(i,add(pos,(0,1,0))):return True
   if sh is not None and sv is not None:return False
   d=sh if sh is not None else sv
   if d is None or d[1]:return False
   cw=(-d[2],0,d[0])
   return any(high(coord[k],add(k,(0,1,0)))for k in (cw,mul(cw,-1)))
  for face,word in enumerate(root[6:]):
   req=(word>>4)&255;ty=(word&15)-1
   if root[3]==4:
    f0=root[4]&3;s=root[4]>>2
    if s in (1,3):f0=(f0+3)&3
    sc=0 if s==0 else 1 if s<=2 else 2;mask=int(sc>=2)|((f0&1)<<1)|((f0>>1)<<2)|((sc&1)<<3)
   else:
    need(root[3]==8,'actual source context mode')
    up=DIRS[(word>>12)&7];right=DIRS[(word>>15)&7]
    if face&1:right=mul(right,-1)
    if face==0:right=mul(right,-1);up=mul(up,-1)
    if word&(1<<18):right=mul(right,-1)
    if word&(1<<19):up=mul(up,-1)
    mask=0;gates=[5,9,6,10]
    for j,(x,y)in enumerate(OFFSET):
     if not req&(1<<j)or(j>=4 and mask&gates[j-4]!=gates[j-4]):continue
     sh=mul(right,x)if x else None;sv=mul(up,y)if y else None
     if pair(face,j,add(sh or (0,0,0),sv or (0,0,0)),sh,sv):mask|=1<<j
   tiles.append(tile_lookup(lut,h,ty,req,mask))
  need(tiles==prior['sourceOriginalComputedAllSixTiles'],'independent original native CT tile oracle')
  result.append({'sourceRawState':r[4],'nativeTypeTableControls':ti,'actualSourceRawHaloControls':125,'actualSourceCompactPairOperations':pairControls,'sourceNativeTileControls':6,'sourcePairTableRows':h[5],'sourceCurrentVisualTileTransported':False})
 a.out.write_text(json.dumps({'actualSourceContextChecks':result,'graphicsExecuted':False},indent=2));print(result)
if __name__=='__main__':main()
