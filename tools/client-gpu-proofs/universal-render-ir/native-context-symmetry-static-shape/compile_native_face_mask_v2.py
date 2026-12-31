#!/usr/bin/env python3
"""CFM2: source-generation native shape + generic typed source pair rules.
Actual native scalar/type facts and shape resource data only; no source
selected face result. Source runtime revision/binding checked outside shader.
"""
import argparse,collections,hashlib,json,math,struct
from pathlib import Path
from compile_native_state_pair_kernel import compile_rule
from verify_native_state_pair_runtime import pkey,key,live_profiles,PHASES
from compile_native_face_mask_payload import AX,MAGIC,HEADER,L
def need(c,m):
 if not c:raise ValueError(m)
def F(x):return struct.unpack('>d',struct.pack('>Q',int(x)&((1<<64)-1)))[0]
def norm(b):return sorted(tuple(int(v)&((1<<64)-1)for v in x)for x in b)
def compile_payload(oldshape,snaps,sourcePrograms,primitive):
 shape={r['nativeStateId']:r for r in oldshape['orderedProfile']}
 program={pkey(x):compile_rule(x,primitive)for x in sourcePrograms}
 source=collections.defaultdict(list);resources=[]
 for s in snaps:
  g=(s['sourceFixtureLifetime'],s['sourceCaptureRevision'])
  for id,r in live_profiles(s,g).items():source[id].append(r)
  resources.append(s['actualSourceNativeShapeResourceFacts'])
 need(resources[0] and all(x==resources[0]for x in resources),'source runtime resource identity/values unstable')
 need(set(shape)==set(source),'source shape/state fact profile mismatch')
 res=resources[0][0]['actualLiveResource'];need(res['selectedIdentityExact']and res['mode']=='live-source-resource-read-only','source custom shape live map identity missing')
 profiles={}
 for i,rs in source.items():
  first={k:v for k,v in rs[0].items()if k!='generation'}
  need(all({k:v for k,v in r.items()if k!='generation'}==first for r in rs),'source scalar/type/dispatch changed')
  profiles[i]=first
 # Exact source logical shape callback world/base equality from the new live
 # original capture; custom resource source map validated against actual raw.
 for s in snaps:
  for r in s['actualSourceRawStateMethodBindings']:
   i=r['nativeStateId'];a=shape[i];b=norm(a['sourceOcclusionBoxes'])
   need(b==norm(r['actualSourceOcclusion']['boxesBinary64Raw'])==norm(r['emptyContextOcclusion']['boxesBinary64Raw']),'source capture actual shape mismatch')
   if not a['sourceStaticOcclusionQualified']:
    need(b==norm(res['selected']['boxesBinary64Raw']),'unqualified custom source resource')
    need(all(norm(a['sourceFaceBoxes'][f])==norm(res['selected']['nativeFaceBoxes'][n])for f,n in enumerate(('down','up','north','south','west','east'))),'custom source native face projection differs')
 # Original native face projections: union of all exact tangent boundaries.
 # No approximation or full-cube assumption.
 grids=[]
 for axis in range(3):
  tg=[j for j in range(3)if j!=axis];coords=[{0.0,1.0},{0.0,1.0}]
  for r in shape.values():
   for f,boxes in enumerate(r['sourceFaceBoxes']):
    if AX[f]!=axis:continue
    for b in boxes:
     for o,t in enumerate(tg):coords[o].update((F(b[t]),F(b[t+3])))
  x,y=map(sorted,coords)
  need(all(0<=a<=1 for a in x+y)and all(b-a>1e-7 for vs in (x,y)for a,b in zip(vs,vs[1:])),'native source epsilon/extent-sensitive face mask resource')
  need((len(x)-1)*(len(y)-1)<=4096,'native source grid bound')
  grids.append((tg,x,y))
 counts=[(len(grids[a][1])-1)*(len(grids[a][2])-1)for a in AX];offsets=[];offset=0
 for n in counts:offsets.append(offset);offset+=n
 words=(offset+23)//24;need(0<words<=1024,'source shape mask words')
 masks={}
 for i,r in shape.items():
  out=[]
  for f,boxes in enumerate(r['sourceFaceBoxes']):
   tg,x,y=grids[AX[f]];v=0;u,t=tg
   for j in range(len(y)-1):
    for k in range(len(x)-1):
     px,py=(x[k]+x[k+1])/2,(y[j]+y[j+1])/2
     if any(F(b[u])<=px<F(b[u+3])and F(b[t])<=py<F(b[t+3])for b in boxes):v|=1<<(j*(len(x)-1)+k)
   out.append(v)
  masks[i]=out
 # All distinct scalar/type facts requested by the admitted original pair
 # programs. Only actual runtime primitive properties in rows, no outcomes.
 programKeys=sorted({key(x['skipRenderingDispatch'])for x in profiles.values()})
 need(all(k in program for k in programKeys),'original native center pair program absent')
 rules=[program[k]for k in programKeys]
 factKeys=sorted({(kind,name)for r in rules for kind,role,name in r['sourceDerivedPrimitiveFacts']});factSlot={x:i for i,x in enumerate(factKeys)}
 factWords=max(1,(len(factKeys)+11)//12);need(factWords<=32,'source raw fact column cap');stride=1+words+factWords
 keys=sorted(shape);w=[0]*HEADER;dirStart=len(w)
 for face in sorted(primitive['direction'],key=lambda x:x['ordinal']):
  opp=next(x['ordinal']for x in primitive['direction']if x['name']==face['opposite']);off=face['offset'];packed=(off[0]+1)|((off[1]+1)<<2)|((off[2]+1)<<4)|(opp<<6);i=face['ordinal'];w.extend([packed,offsets[i],counts[i]])
 keysStart=len(w);w.extend(i+1 for i in keys);rowStart=len(w)
 for i in keys:
  r=shape[i];f=profiles[i];rs=programKeys.index(key(f['skipRenderingDispatch']))
  # flags low bits: known shape resource, admitted pair program, native
  # external hide false, native canOcclude. high bits: exact rule slot.
  fl=1|2|(4 if r['externalHideExactFalse']else 0)|(8 if r['canOcclude']else 0)|(rs<<4)
  m=sum(v<<offsets[f0]for f0,v in enumerate(masks[i]));w.append(fl);w.extend((m>>(24*k))&0xffffff for k in range(words))
  facts=0
  for k,(kind,name)in enumerate(factKeys):
   if kind=='scalar':o=f['sourceRawStatePredicates'].get(name);v=2 if o is None else int(o['actualValue'])
   else:v=int(name in {x.replace('.','/')for x in f['runtimeBlockHierarchy']})
   facts|=v<<(2*k)
  w.extend((facts>>(24*k))&0xffffff for k in range(factWords))
 ruleOff=len(w);w.extend([0]*(7*len(rules)))
 for i,r in enumerate(rules):
  remap=len(w)
  for kind,role,name in r['sourceDerivedPrimitiveFacts']:w.append((factSlot[kind,name]<<1)|int(role=='neighbor'))
  dirs=len(w);w.extend(r['directionTable']);trut=len(w);w.extend(r['u24TruthSymbols'])
  w[ruleOff+i*7:ruleOff+i*7+7]=[r['relevantBooleanInputs'],remap,r['ternaryValueCount'],r['wordsPerTable'],dirs,trut,r['tableCount']]
 w[:HEADER]=[MAGIC,2,len(w),len(keys),stride,dirStart,keysStart,rowStart,words,ruleOff,len(rules),factWords]
 need(len(w)<=16384 and all(type(x)is int and 0<=x<1<<24 for x in w),'source raw visibility payload cap')
 return w,{'sourceStateKeys':[i+1 for i in keys],'rawFactColumns':factKeys,'nativeFaceMaskWords':words,'stateFactWords':factWords,'faceGridCounts':counts,'faceGridOffsets':offsets,'ruleCount':len(rules),'ruleCodeSymbols':sum(len(r['u24TruthSymbols'])for r in rules),'sourceNativeWritableResourceRequiresGenerationInvalidation':True},masks,shape
def evaluate(w,center,neighbor,face):
 if w[:2]!=[MAGIC,2]or w[2]!=len(w)or not 0<=face<6:return None
 n=w[3];keys=w[w[6]:w[6]+n]
 if center not in keys or neighbor not in keys:return None
 A=w[7]+keys.index(center)*w[4];B=w[7]+keys.index(neighbor)*w[4];af,bf=w[A],w[B]
 if not af&2:return None
 r=af>>4
 if r>=w[10]:return None
 cnt,rm,ternary,per,di,truth,nt=w[w[9]+7*r:w[9]+7*r+7]
 idx=0
 for k in range(cnt):
  m=w[rm+k];row=B if m&1 else A;col=m>>1
  if col>=w[11]*12:return None
  trit=(w[row+1+w[8]+col//12]>>(2*(col%12)))&3
  if trit>2:return None
  idx+=trit*3**k
 table=w[di+face]
 if idx>=ternary or table>=nt:return None
 skip=(w[truth+table*per+idx//12]>>(2*(idx%12)))&3
 if skip==1:return False
 if skip!=0 or not bf&4:return None
 if not bf&8:return True
 if not af&1 or not bf&1:return None
 _,off,count=w[w[5]+face*3:w[5]+face*3+3]
 opp=(w[w[5]+face*3]>>6)&7;_,ofb,nb=w[w[5]+opp*3:w[5]+opp*3+3]
 if count!=nb:return None
 a0=sum(w[A+1+j]<<(24*j)for j in range(w[8]));b0=sum(w[B+1+j]<<(24*j)for j in range(w[8]));mask=(1<<count)-1
 aa=(a0>>off)&mask;bb=(b0>>ofb)&mask
 return aa==0 or bool(aa&~bb)
def main():
 a=argparse.ArgumentParser()
 for k in ('oldShapeProfile','rules','primitives','sourceRun','actualProof','out'):a.add_argument(k,type=Path)
 p=a.parse_args();primitive=L(p.primitives);snap=[L(p.sourceRun/(s+'-resource-snapshot.json'))for s in ('baseline','state-edit','neighbor-edit','diagonal-edit','restore')]
 w,meta,masks,shape=compile_payload(L(p.oldShapeProfile),snap,L(p.rules),primitive)
 proof=L(p.actualProof);actual=0;custom=0
 for q in proof['cases']:
  for f in q['faces']:
   v=evaluate(w,q['nativeStateId']+1,f['neighborNativeState']+1,f['sourceDirection']);need(v==f['visible'],'actual original native visibility output mismatch')
   actual+=1;custom+=int(q['customNativeResource'])
 # Unknown state profile, missing source pair Boolean fact and missing source
 # geometry mask controls. Test exact same original payload data, never
 # substitute a visible result when required fact is genuinely unavailable.
 keys=w[w[6]:w[6]+w[3]];unknown=0
 for i in keys:
  for f in range(6):
   need(evaluate(w,i,max(keys)+1,f)is None and evaluate(w,max(keys)+1,i,f)is None,'unknown source state not refused');unknown+=2
 # Explicit unknown raw source-property controls. Refusing is valid even
 # when downstream shape would later agree, but a known result MUST equal
 # every completion. These are synthetic missing-fact controls, never source
 # world captures and never infer a raw scalar from visibility.
 knownUnderMissing=0;refusedUnderMissing=0;completionChecks=0
 for key in keys:
  row=w[7]+keys.index(key)*w[4]
  for col in range(len(meta['rawFactColumns'])):
   wi=row+1+w[8]+col//12;shift=2*(col%12);mask=3<<shift
   W=[w.copy(),w.copy(),w.copy()]
   for val in range(3):W[val][wi]=(W[val][wi]&~mask)|(val<<shift)
   for a0,b0 in [(key,x)for x in keys]+[(x,key)for x in keys if x!=key]:
    for face in range(6):
     got=evaluate(W[2],a0,b0,face)
     if got is None:refusedUnderMissing+=1
     else:
      need(got==evaluate(W[0],a0,b0,face)==evaluate(W[1],a0,b0,face),'unknown raw source property false known')
      knownUnderMissing+=1;completionChecks+=2
 # source native geometric operation oracle inputs (not expected results).
 p.out.mkdir(parents=True,exist_ok=True)
 lines=[]
 def words(boxes):return ''.join(' '+str(x)for b in boxes for x in b)
 ids=sorted(shape)
 for j,i in enumerate(ids):
  r=shape[i];lines.append('B '+str(j)+' '+str(len(r['sourceOcclusionBoxes']))+words(r['sourceOcclusionBoxes']))
  for f,b in enumerate(r['sourceFaceBoxes']):lines.append('F '+str(j)+' '+str(f)+' '+str(len(b))+words(b))
 (p.out/'native-shapes.txt').write_text('\n'.join(lines)+'\n')
 pairs=[]
 for i,a0 in enumerate(ids):
  for j,b0 in enumerate(ids):
   for f in range(6):pairs.append([i,j,f,int(bool(masks[a0][f]&~masks[b0][f^1]))])
 (p.out/'native-mask-pair-results.json').write_text(json.dumps(pairs,separators=(',',':'))+'\n')
 (p.out/'native-face-mask-v2.u24').write_bytes(b''.join(x.to_bytes(3,'big')for x in w));(p.out/'native-face-mask-v2-symbols.json').write_text(json.dumps(w,separators=(',',':'))+'\n')
 rec={'schema':'cim.native-source-face-mask-u24-v2-source-rules','format':'CFM2','symbolCount':len(w),'wireBytes':len(w)*3,**meta,'actualOriginalFaceVisibilityExact':actual,'actualCustomNativeResourceFaceVisibilityExact':custom,'actualSourceVisibleQuadsExact':proof['actualSourceWorldVisibleGeometryControls']['quads'],'unsupportedStateControlsRefused':unknown,'missingRawSourcePropertyKnownExact':knownUnderMissing,'missingRawSourcePropertyRefused':refusedUnderMissing,'certifiedMissingPropertyCompletionChecks':completionChecks,'nativeFacePairGeometryControlsPrepared':len(pairs),'sourceRuntimeGenerationBoundInFixtureOnly':True,'sourceOutputReplay':False,'payloadSha256':hashlib.sha256((p.out/'native-face-mask-v2.u24').read_bytes()).hexdigest()}
 (p.out/'receipt.json').write_text(json.dumps(rec,indent=2)+'\n');print(rec)
if __name__=='__main__':main()
