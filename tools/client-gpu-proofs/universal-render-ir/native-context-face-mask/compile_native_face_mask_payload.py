#!/usr/bin/env python3
"""Compact native source face-occlusion mask resource, generic raw visibility
for source-static partial/full states with proven native default skip/external
hide semantics. No actual source visible geometry outputs in payload."""
import argparse,json,hashlib
from pathlib import Path
AX=(1,1,2,2,0,0);MAGIC=0x43464d;HEADER=12
def need(c,m):
 if not c:raise ValueError(m)
def L(p):return json.loads(Path(p).read_text())
def compile_p(profile,primitive):
 rows=profile['orderedProfile'];rows=sorted(rows,key=lambda x:x['nativeStateId'])
 g=profile['axisGrids'];counts=[(len(g[a]['x'])-1)*(len(g[a]['y'])-1)for a in AX];off=[];at=0
 for n in counts:off.append(at);at+=n
 words=(at+23)//24;stride=1+words
 need(0<words<=1024 and all(0<n<=4096 for n in counts),'face mask grid bound')
 w=[0]*HEADER;dirStart=len(w)
 for face in primitive['direction']:
  opp=next(x['ordinal']for x in primitive['direction']if x['name']==face['opposite']);x,y,z=face['offset'];packed=(x+1)|((y+1)<<2)|((z+1)<<4)|(opp<<6);i=face['ordinal'];w.extend([packed,off[i],counts[i]])
 keysStart=len(w);w.extend(s['nativeStateId']+1 for s in rows);rowStart=len(w)
 for r in rows:
  flags=(1 if r['sourceStaticOcclusionQualified']else 0)|(2 if r['sourceDefaultSkipFalse']else 0)|(4 if r['externalHideExactFalse']else 0)|(8 if r['canOcclude']else 0)
  code=0
  if r['sourceStaticOcclusionQualified']:
   for i,x in enumerate(r['faceGridMasks']):
    v=int(x,16);need(0<=v<(1<<counts[i]),'source face mask overflow');code|=v<<off[i]
  w.append(flags);w.extend((code>>(24*k))&0xffffff for k in range(words))
 w[:HEADER]=[MAGIC,1,len(w),len(rows),stride,dirStart,keysStart,rowStart,words,0,0,0]
 need(len(w)<=16384,'raw face mask resource payload too large')
 return w,{'rowCount':len(rows),'maskWordsPerRow':words,'faceBitCounts':counts,'faceBitOffsets':off}
def evaluate(w,a,b,face):
 if a<=0 or b<=0 or face not in range(6):return None
 keys=w[w[6]:w[6]+w[3]]
 if a not in keys or b not in keys:return None
 ia=w[7]+keys.index(a)*w[4];ib=w[7]+keys.index(b)*w[4]
 A=w[ia];B=w[ib]
 if A&3!=3 or B&4==0:return None
 if B&8==0:return True
 if B&1==0:return None
 packed,off,count=w[w[5]+face*3:w[5]+face*3+3];opp=(packed>>6)&7
 _,offB,countB=w[w[5]+opp*3:w[5]+opp*3+3]
 if count!=countB:return None
 a0=sum(w[ia+1+k]<<(24*k)for k in range(w[8]));b0=sum(w[ib+1+k]<<(24*k)for k in range(w[8]))
 mask=(1<<count)-1;a0=(a0>>off)&mask;b0=(b0>>offB)&mask
 return a0==0 or bool(a0&~b0)
def main():
 a=argparse.ArgumentParser()
 for k in ('profile','actualVisibilityProof','run','primitives','out'):a.add_argument(k,type=Path)
 p=a.parse_args();profile=L(p.profile);proof=L(p.actualVisibilityProof);primitive=L(p.primitives);payload,meta=compile_p(profile,primitive)
 cases={};actual=0;faces=0
 for s in ('baseline','state-edit','neighbor-edit','diagonal-edit','restore'):
  x=L(p.run/(s+'-native-context.json'));cases[s]={tuple(q['sourcePosition']):q for q in x['samples']+x['vanillaNeighborSamples']}
 for c in proof['cases']:
  sample=cases[c['stage']][tuple(c['pos'])];raw={tuple(x['offset']):x['facts']['nativeStatePlusOne']for x in sample['sourceOpticalContext']};state=sample['sourceNativeId']+1
  for i,q in enumerate(c['sourceFaces']):
   adj=raw[tuple(primitive['direction'][i]['offset'])];v=evaluate(payload,state,adj,i);need(v is not None and v==q['visible'],'packed native face mask actual source visibility mismatch');faces+=1
  actual+=1
 p.out.mkdir(parents=True,exist_ok=True);(p.out/'native-face-mask.u24').write_bytes(b''.join(x.to_bytes(3,'big')for x in payload));(p.out/'native-face-mask-symbols.json').write_text(json.dumps(payload,separators=(',',':'))+'\n')
 receipt={'schema':'cim.native-source-face-mask-u24-v1','format':'CFM1','sourceStaticShapeStateResourceOnly':True,'symbolCount':len(payload),'wireBytes':len(payload)*3,**meta,'actualOriginalNativeModelCasesExact':actual,'actualFaceGateCallsExact':faces,'actualSourceVisibleQuadsExact':proof['actualNativeVisibleQuadsCountExact'],'actualNativeJvmOnlyFirstControlsExact':profile['nativeOriginalOnlyFirstControlsExact'],'sourceUnknownStatesRefused':len(proof['refusedCases']),'payloadSha256':hashlib.sha256((p.out/'native-face-mask.u24').read_bytes()).hexdigest()}
 (p.out/'receipt.json').write_text(json.dumps(receipt,indent=2)+'\n');print(receipt)
if __name__=='__main__':main()
