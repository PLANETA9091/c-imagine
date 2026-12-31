#!/usr/bin/env python3
"""Independent compact raw source relation and original native CT tile oracle.
The three actual original source contexts exercise static stair and world roof
callbacks. Source visible q and source selected tile are oracle only.
"""
import argparse,json,pathlib
from compile_gik_ct_source_banks import sha,need,dec,decode_texel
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
 for x in ('pages','source-run','prior-oracle','prior-raw-context','type-proof','palette','out'):p.add_argument('--'+x,type=P,required=True)
 a=p.parse_args();inv={v:i for i,v in enumerate(load(a.palette)['packetBytes'])};result=[]
 types=load(a.type_proof)['sourceOriginalTypes']
 for row in load(a.pages/'receipt.json')['sourceCandidateRows']:
  name=row['nativeMapFile'];src=(a.pages/name).read_bytes();need(sha(src)==row['sha256'],'source exact compact page');b=bytes(inv[x]for x in src)
  f=words(b,15600,40);r=words(b,f[38],20);need(r[:2]==[0x43475434,3]and fnv(r[:19])==r[19],'compact runtime source ABI')
  root=words(b,r[10],12,4);cf=words(b,r[11],8,5);need(cf[:2]==[0x434643,1] and cf[7]==r[12],'source scheduled packed fact ABI')
  oldrow=next(x for x in load(a.prior_raw_context/'receipt.json')['sourceCandidateRows']if x['nativeMapFile']==name)
  oldraw=(a.prior_raw_context/name).read_bytes();need(sha(oldraw)==oldrow['sha256'],'original raw compact source fact reference')
  oldraw=bytes(inv[x]for x in oldraw);oldfooter=words(oldraw,15600,40);oldctx=words(oldraw,oldfooter[38],20)
  facts=words(oldraw,oldctx[11],oldctx[12],4);pal=[facts[10+j*11:21+j*11]for j in range(facts[2])]
  need(cf[2]==len(pal),'original exact source raw fact palette count')
  packedControls=0
  for i,q in enumerate(pal):
   at0=r[11]+40+12*i;x=at(b,at0,5);y=at(b,at0+5,5);z=at(b,at0+10,2)
   need((x&131071,x>>17&3,x>>19&63,x>>25&63,y&65535,y>>16,z>>8)==(q[0],q[2],q[3],q[6],q[1],q[7],q[9]),'exact original packed raw source fact operands');packedControls+=7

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
  geom=words(b,0,34);ct=words(b,geom[22],16);need(ct[:2]==[0x43495443,2],'source immutable per-tile opacity authority')
  relN=at(b,r[14]);cfm=dict(zip(words(b,r[14]+5,2*relN)[::2],words(b,r[14]+5,2*relN)[1::2]))
  vis=[bool(cfm[known[d]]&(1<<i))for i,d in enumerate(DIRS)]
  opacity=0;opaqueQ=0;seen=[]
  for j in range(ct[5]):
   face,kind,mat,_,_,opaque=b[ct[6]+6*j:ct[6]+6*j+6];bucket=face>>3;nominal=face&7
   if bucket!=6 and not vis[bucket]:continue
   opaqueQ+=1
   if kind==1:
    d0=ct[7]+25*(mat-1);sheet=words(b,d0,5);tex=b[sheet[1]:sheet[1]+sheet[2]];shead=words(tex,0,16,4);tile=tiles[nominal]
    bits=(sheet[4]<<32)|sheet[3];need(bits&(1<<tile),'source selected immutable sheet tile opacity authority')
    for y0 in range(shead[4]):
     for x0 in range(shead[3]):need(decode_texel(tex,tile,x0,y0,shead)[3]==255,'actual original selected source alpha255');opacity+=1
   else:
    need(kind==0 and opaque==1,'actual original neutral fallback texture opacity authority')
    slot=at(b,geom[16]+2*j*geom[8],geom[8]);m=words(b,geom[17]+40*slot,8)
    for k in range(m[0]*m[1]):
     ci=at(b,geom[19]+(m[2]+k)*geom[9],geom[9]);rgba=at(b,geom[18]+5*ci);need(rgba>>24==255,'actual original neutral source alpha255');opacity+=1
  need(opaqueQ==prior['sourceOriginalNativeVisibleQOrderExact'],'source original visible q opacity coverage')
  result.append({'sourceRawState':r[4],'nativeTypeTableControls':ti,'actualSourceRawHaloControls':125,'actualSourcePackedFactControls':packedControls,'actualSourceCompactPairOperations':pairControls,'sourceNativeTileControls':6,'sourcePairTableRows':h[5],'actualSourceOpaqueVisibleQuads':opaqueQ,'actualSourceOpaqueTexels':opacity,'sourceCurrentVisualTileTransported':False})
 a.out.write_text(json.dumps({'actualSourceContextChecks':result,'graphicsExecuted':False},indent=2));print(result)
if __name__=='__main__':main()
