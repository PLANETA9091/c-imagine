#!/usr/bin/env python3
"""Independent raw GIK source page verification; source visible q and source
native tile oracle are validation only, not encoded into the candidate page.
"""
import argparse,json,pathlib,struct
from compile_gik_ct_source_banks import sha,need,dec,decode_texel
from compile_gik_ct_candidate_pages import fnv
P=pathlib.Path
F=lambda v:struct.unpack('<f',struct.pack('<I',v&0xffffffff))[0]
def load(p):return json.loads(p.read_bytes())
def at(b,o,w=5):return dec(b[o:o+w])
def words(b,o,n,w=5):return [at(b,o+i*w,w)for i in range(n)]
DIRS=[(0,-1,0),(0,1,0),(0,0,-1),(0,0,1),(-1,0,0),(1,0,0)]
def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('pages','source-run','prior-oracle','ct-kernels','palette','out'):p.add_argument('--'+x,type=P,required=True)
 a=p.parse_args();pal=load(a.palette)['packetBytes'];inv={b:i for i,b in enumerate(pal)}
 ct=load(a.ct_kernels)['sourceOriginalTypes'];result=[]
 for row in load(a.pages/'receipt.json')['sourceCandidateRows']:
  name=row['nativeMapFile'];native=(a.pages/name).read_bytes();need(sha(native)==row['sha256'],'source exact GIK page hash');b=bytes(inv[x]for x in native)
  h=words(b,0,34);f=words(b,15600,40)
  need(f[1]==4 and f[33]==4 and fnv(f[:39])==f[-1] and h[22]<row['sourceStaticBankEnd'],'exact GIK source mode binding')
  s=words(b,h[22],16);r=words(b,f[38],20)
  need(s[15]==fnv(s[:15]) and r[19]==fnv(r[:19]) and s[9]==r[3]==f[38] and r[16]==f[37],'source exact static/runtime header identity')
  need(r[4]==row['sourceState'] and r[15]==row['sourceRawContextEnd'],'source original raw context identity')
  stem=name[:8];ctx=load(a.source_run/(stem+'-native-context.json'));sample=ctx['samples'][0]
  prior=load(a.prior_oracle/stem/'independent-source-oracle-proof.json')
  need(s[12]==0 and r[6]==1 and h[3]==2*s[5],'source admitted solid material')
  c=words(b,r[10],12,4);facts=words(b,r[11],r[12],4);haloIDs=words(b,r[13],125,3)
  known={tuple(x['offset']):x['facts']['nativeStatePlusOne']for x in sample['sourceOpticalContext']}
  need(haloIDs==[known[x,y,z]for y in range(-2,3)for z in range(-2,3)for x in range(-2,3)],'all125 actual source raw context states')
  rr=words(b,r[14],1)[0];relations=dict(zip(words(b,r[14]+5,2*rr)[::2],words(b,r[14]+5,2*rr)[1::2]))
  vis=[]
  for face,d in enumerate(DIRS):
   x=relations[known[d]];need(x&(1<<(face+6)),'source native raw face relation unknown');vis.append(bool(x&(1<<face)))
  nativeVis={x['sourceDirection']:x['visible']for x in sample['sourceActualFaceVisibility']};need(vis==[nativeVis[i]for i in range(6)],'independent original native visible face oracle')
  tiles=[]
  if c[3]==4:
   z=c[4]&3;shape=c[4]>>2
   if shape in (1,3):z=(z+3)&3
   sc=0 if shape==0 else 1 if shape<=2 else 2
   bits=int(sc>=2)|((z&1)<<1)|((z>>1)<<2)|((sc&1)<<3)
   tiles=[ct[5]['sourceExactTextureIndexLUT256'][bits]]*6
  else:
   need(c[3]==8 and facts[1]==4,'actual original roof raw source context')
   fd={facts[j]:facts[j:j+11]for j in range(10,facts[6],11)};halo={k:fd[v]for k,v in known.items()};center=halo[(0,0,0)]
   add=lambda a,b:tuple(x+y for x,y in zip(a,b))
   mul=lambda a,n:tuple(v*n for v in a)
   def high(b,above):
    if center[9]&3==1:
     if b[9]&3 in (2,3):return True
     need(center[8] and b[8],'source roof cached original height');return b[8]>center[8]
    return above[8]>0x100000
   def pair(pos,sideH,sideV):
    nb=halo[pos];need(nb[9]>>2 in (1,2),'source roof SoundType authority')
    bh=nb[8]if nb[9]>>2==2 else 0x100000
    if center[8]!=1 and bh!=1 and center[8]==bh:return True
    if high(nb,halo[add(pos,(0,1,0))]):return True
    if sideH is not None and sideV is not None:return False
    d=sideH if sideH is not None else sideV
    if d is None or d[1]:return False
    cw=(-d[2],0,d[0])
    return any(high(halo[x],halo[add(x,(0,1,0))])for x in (cw,mul(cw,-1)))
   offsets=[(0,1),(0,-1),(-1,0),(1,0),(-1,1),(1,1),(-1,-1),(1,-1)];gates=[5,9,6,10]
   for face,word in enumerate(c[6:]):
    req=(word>>4)&255;right=DIRS[(word>>15)&7];up=DIRS[(word>>12)&7]
    if face&1:right=mul(right,-1)
    if face==0:right=mul(right,-1);up=mul(up,-1)
    if word&(1<<18):right=mul(right,-1)
    if word&(1<<19):up=mul(up,-1)
    bits=0
    for j,(x,y)in enumerate(offsets):
     if not req&(1<<j) or (j>=4 and bits&gates[j-4]!=gates[j-4]):continue
     dh=mul(right,x)if x else None;dv=mul(up,y)if y else None
     if pair(add(dh or (0,0,0),dv or (0,0,0)),dh,dv):bits|=1<<j
    tiles.append(ct[(word&15)-1]['sourceExactTextureIndexLUT256'][bits])
  need(tiles==prior['sourceOriginalComputedAllSixTiles'],'independent original source CT tile controls')
  actual=sample['sourceLayers'][0]['sourceBakedQuads'];selected=[];shifted=0
  for i in range(s[5]):
   face,kind,mat,*_=b[s[6]+6*i:s[6]+6*i+6];bucket=face>>3;nominal=face&7
   if bucket!=6 and not vis[bucket]:continue
   selected.append((bucket,nominal))
   if kind==1:
    q=words(b,s[7]+15*(mat-1),3);sheet=b[q[1]:q[1]+q[2]]
    # Decode current source computed tile all original texels; source atlas
    # identity independently qualified during immutable source bank compile.
    sh=words(sheet,0,16,4);need(tiles[nominal]<sh[2]**2,'source exact original material tile range')
    for y in range(sh[4]):
     for x in range(sh[3]):decode_texel(sheet,tiles[nominal],x,y,sh);shifted+=1
  need(selected==[(6 if q['bucket']=='unculled'else ['down','up','north','south','west','east'].index(q['bucket']),['down','up','north','south','west','east'].index(q['face']))for q in actual],'source original native visible q order')
  result.append({'sourceRawState':r[4],'rawHaloControls':125,'actualNativeVisibilityControls':6,'actualSourceTileControls':6,'sourceOriginalVisibleQOrder':len(selected),'sourceCurrentShiftedNativeTexelsDecoded':shifted})
 report={'sourcePageChecks':result,'nativeGraphicsExecuted':False,'sourceSelectedOutputTransported':False};a.out.write_text(json.dumps(report,indent=2));print(report)
if __name__=='__main__':main()
