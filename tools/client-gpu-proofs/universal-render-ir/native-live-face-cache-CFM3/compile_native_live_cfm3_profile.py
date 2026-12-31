#!/usr/bin/env python3
"""CFM3 exact stock-independent original native state-cache/default callback
profile. Build a local raw-state dictionary and original source JVM pair
relation solely from authenticated actual live source resource bank; no
source-selected model/BakedQuad/output geometry in payload.
"""
import argparse,json,struct,hashlib,itertools,collections
from pathlib import Path
from compile_native_face_relation_v3 import AX,ORDER,OPP,EMPTY,MAGIC,HEADER,eval3,readnative
L=lambda p:json.loads(p.read_text());sha=lambda b:hashlib.sha256(b).hexdigest()
DIRECTIONS=((0,-1,0),(0,1,0),(0,0,-1),(0,0,1),(-1,0,0),(1,0,0))
def need(ok,m):
 if not ok:raise ValueError(m)
def compile_profile(keys,bank,globalShape):
 proof=L(bank/'proof.json');globalProof,axes,sourceState,rel=globalShape;need(proof['sourceNativeGlobalOriginalJVMRelationSHA256']==globalProof['nativeRelationSha256'],'actual source generation original native JVM global relation mismatch');flags=(bank/'native-live-source-face-qualification.u8').read_bytes();face=(bank/'native-live-qualified-state-face-ids.u16').read_bytes();need(sha(flags)==proof['sourceFlagsSHA256']and sha(face)==proof['qualifiedFaceIDsSHA256'],'actual source cache qualified raw tables changed');need(len(flags)==globalProof['sourceStates'] and len(face)==len(flags)*12,'source actual qualified raw state table shape');keys=sorted(set(keys));need(0<len(keys)<=4096 and all(0<i<=len(flags) for i in keys),'source raw state local profile out of range');rows={};localSets=[{axis.index(EMPTY)}for axis in axes];unknown=[]
 for i in keys:
  f=flags[i-1];need(f&64,'unbound actual source raw state registry');src=struct.unpack_from('<6H',face,(i-1)*12);known=bool(f&1);can=bool(f&2);skip=bool(f&4);hide=bool(f&8);rowFlags=int(known)|(int(skip)<<1)|(int(hide)<<2)|(int(can)<<3)
  if known:
   for d,id in enumerate(src):need(0<=id<len(axes[AX[d]]),'source native shape ID absent');localSets[AX[d]].add(id)
  else:need(all(v==65535 for v in src),'uncached source raw shape must be explicit unknown')
  if not (skip and hide)or can and not known:unknown.append(i)
  rows[i]=(rowFlags,src)
 local=[sorted(v)for v in localSets];index=[{v:i for i,v in enumerate(q)}for q in local];empty=[index[a][axes[a].index(EMPTY)]for a in range(3)];n=[len(q)for q in local];need(all(0<x<=4096 for x in n),'source local shape ID bound');starts=[0,n[0]**2,n[0]**2+n[1]**2];out=[0]*HEADER;dirOff=len(out)
 for d,(x,y,z)in enumerate(DIRECTIONS):out.extend([(x+1)|((y+1)<<2)|((z+1)<<4)|(OPP[d]<<6),AX[d],empty[AX[d]]])
 keysOff=len(out);out.extend(keys);rowOff=len(out)
 for i in keys:
  fl,src=rows[i];out.append(fl);v=[index[AX[d]][src[d]] if fl&1 else 0 for d in range(6)];out.extend(v[j]|(v[j+1]<<12)for j in range(0,6,2));out.append(0) # default false skip program uses no source scalar/property
 ruleOff=len(out);out.extend([0]*7);di=len(out);out.extend([0]*6);trut=len(out);out.append(0);out[ruleOff:ruleOff+7]=[0,di,1,1,di,trut,1]
 axisOff=len(out)
 for a in range(3):out.extend([n[a],starts[a]])
 relOff=len(out);bits=[rel(a,x,y)for a in range(3)for x in local[a]for y in local[a]];words=(len(bits)+23)//24
 for j in range(words):out.append(sum(v<<b for b,v in enumerate(bits[j*24:j*24+24])))
 out[:HEADER]=[MAGIC,3,len(out),len(keys),5,dirOff,keysOff,rowOff,3,ruleOff,1,1,axisOff,relOff,words];need(len(out)<=4096 and all(0<=x<1<<24 for x in out),'source CFM3 physical map profile bound')
 # Independent real original raw source candidate pair rule using global
 # native shape IDs, exact constant default callbacks, not local payload.
 def expected(i,j,d):
  a,x=rows[i];b,y=rows[j]
  if not a&2 or not b&4:return None
  if not b&8:return True
  if not a&1 or not b&1:return None
  xx=x[d];yy=y[OPP[d]];axis=AX[d];return axes[axis][xx]==EMPTY or bool(rel(axis,xx,yy))
 checked=0;refused=0
 for i,j,d in itertools.product(keys,keys,range(6)):
  v=eval3(out,i,j,d);need(v==expected(i,j,d),'generic local CFM3 differs from original global native relation/default facts');checked+=1;refused+=v is None
 return out,{'rawStateKeys':keys,'localShapeCounts':n,'localOriginalNativePairs':len(bits),'sourceLocalGlobalNativeRelationPairControls':checked,'sourceLocalPairUnqualifiedRefusals':refused,'sourceStateUnknownCallbacksOrRequiredShapes':unknown,'sourceLiveCacheQualificationSHA256':proof['sourceFlagsSHA256'],'sourceLiveFaceIDsSHA256':proof['qualifiedFaceIDsSHA256'],'sourceOriginalNativeJvmRelationSHA256':proof['sourceNativeGlobalOriginalJVMRelationSHA256'],'sourceLifetimeNeedsRequalification':True}

def main():
 p=argparse.ArgumentParser(description=__doc__)
 for k in ('run','qualifiedBank','nativeFullRelation','out'):p.add_argument(k,type=Path)
 p.add_argument('--raw-state-ids',type=Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True);g=readnative(a.nativeFullRelation);src=[];raw=set();actual=0;visible=0
 if a.raw_state_ids:raw=set(L(a.raw_state_ids))
 else:
  for phase in ('baseline','neighbor-edit','restore'):
   sc=L(a.run/(phase+'-native-context.json'));src.append(sc)
   for s in sc['samples']:
    raw.update(q['facts']['nativeStatePlusOne']for q in s['sourceOpticalContext'])
 w,m=compile_profile(raw,a.qualifiedBank,g)
 for sc in src:
  for s in sc['samples']:
   for q in s['sourceActualFaceVisibility']:
    got=eval3(w,s['sourceNativeId']+1,q['neighborNativeState']+1,q['sourceDirection']);need(got==q['visible'],'actual original native world face visibility mismatch');actual+=1;visible+=bool(got)
 def be(x):return x.to_bytes(3,'big')
 def symbol(x):
  out=[0]*4
  for j in range(3,-1,-1):out[j]=x%192;x//=192
  need(x==0,'native symbol width');return bytes(out)
 wire=b''.join(map(be,w));sym=b''.join(map(symbol,w));(a.out/'native-live-face-relation-CFM3.u24').write_bytes(wire);(a.out/'native-live-face-relation-CFM3-symbols.json').write_text(json.dumps(w,separators=(',',':'))+'\n');(a.out/'native-live-face-relation-CFM3-optical-symbols.u8').write_bytes(sym);proof={'schema':'cim.native-live-face-relation-profile-CFM3','scope':__doc__,**m,'sourceActualNativeWorldFaceControlsExact':actual,'sourceActualNativeWorldVisibleFaces':visible,'u24Words':len(w),'actualBase192MapSymbols':len(sym),'wireByteOrder':'big','sourceNativeRelationProfileSHA256':sha(wire),'sourceNativeRelationProfileSymbolsSHA256':sha(sym),'sourceSelectedWorldOutputsTransported':False};(a.out/'receipt.json').write_text(json.dumps(proof,indent=2)+'\n');print(json.dumps(proof,indent=2))
if __name__=='__main__':main()
