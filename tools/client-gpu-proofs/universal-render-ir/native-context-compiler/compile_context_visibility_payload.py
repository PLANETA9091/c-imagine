#!/usr/bin/env python3
"""Generic full-center native face visibility profile appended to CID2.
Original source caller bytecode proves actual non-recovery-subtype visibility
branch; actual source block callback dispatch proves default false skip/hide,
logical shape resource independence and exact occlusion source delegation.
This is NOT arbitrary partial-center or source override support.
"""
import argparse,json,hashlib
from pathlib import Path
from bind_resource_snapshot import BoundGraph,canonical_resource,state_methods,load,program_id,signature,internal
from context_program_runtime import *
from compile_context_dag_payload import evaluate
def main():
 a=argparse.ArgumentParser()
 for name in ('run','payload','ssareceipt','visibility','producer','closure','caller','lambdaFacts','methods','registry','primitives','out'):a.add_argument(name,type=Path)
 p=a.parse_args();out=p.out;out.mkdir(parents=True,exist_ok=True)
 payload=load(p.payload);r=load(p.ssareceipt);v=load(p.visibility);gate=v['sourceVisibilityGate'];prim=load(p.primitives);reg=load(p.registry)['byNativeId'];progs={program_id(x):x for x in load(p.producer)+load(p.closure)};caller=load(p.caller)[0]
 stages=('baseline','state-edit','neighbor-edit','diagonal-edit','restore')
 resources=[load(p.run/(s+'-resource-snapshot.json'))for s in stages];native=[load(p.run/(s+'-native-context.json'))for s in stages]
 pos=tuple(r['sourcePosition']);g=next(x['sourceResourceGraph']for x in resources[0]['actualSourceResourceGraphs']if tuple(x['sourcePosition'])==pos);g0=next(x['sourceResourceGraph']for x in resources[-1]['actualSourceResourceGraphs']if tuple(x['sourcePosition'])==pos)
 bound=BoundGraph(g,progs,load(p.lambdaFacts),canonical_resource(g)==canonical_resource(g0));facts,ref=state_methods(resources,load(p.methods),bound.gen)
 owner,rest=caller['resourceReceiverField'].split('#',1);receiver=bound.value(g['roots'][owner.replace('/','.')+'#'+rest.split('L',1)[0]])
 require(gate['sourceCallerClassSha256']==caller['sourceCallerClassSha256'] and gate['nonSubtypeGateControlProven'] and gate['exactNativeVisibilityCall'],'unqualified source original caller visibility control')
 # Actual original source resource behavior visibility override must be false.
 w=RawWorld(bound.gen,'fixture-resource-visibility',0,{},reg);vm=ContextRuntime(prim,w,progs,bound.resources,bound.dispatch);o,n,desc=signature(gate['resourceVisibilityOverrideCall'])
 b=vm.query({'kind':'call:'+str(gate['resourceVisibilityOverrideOpcode']),'owner':o,'name':n,'descriptor':desc},[receiver],0);require(b==0,'source always/other visibility override unknown')
 actual=collections.defaultdict(list)
 flagValues=collections.defaultdict(set)
 for x,y in zip(resources,native):
  for s in x['actualSourceRawStateMethodBindings']:actual[s['nativeStateId']].append(s)
  for s in y['samples']+y['vanillaNeighborSamples']:
   for q in s['sourceOpticalContext']:f=q['facts'];flagValues[f['nativeStatePlusOne']-1].add(bool(f['flags']&16))
 vf={x['nativeStateId']:x for x in v['actualStateCallbackFacts']};method={(x['owner'],x['method'],x['descriptor']):x for x in load(p.methods)}
 center=payload[3]-1;C=actual[center][0]
 require(all(gate['sourceHiddenRecoveryType'] not in {internal(q)for q in s['runtimeBlockHierarchy']}for s in actual[center]),'source hidden recovery subtype requires real additional operation')
 sk=C['skipRenderingDispatch'];sp=method.get((internal(sk['declaringClass']),sk['methodName'],sk['descriptor']))
 require(sp and sp['sourceClassSha256']==sk['sourceClassResourceSha256'] and sp['exactShortcut']=='exactConstantBoolean:0','unknown native center skipRendering')
 require(vf[center]['nativeOcclusionDelegatesShapeExact'] and ('stateShape',center)in facts and all(s['emptyContextOcclusion']==s['actualSourceOcclusion']==C['emptyContextOcclusion']for s in actual[center]),'unqualified source center occlusion resource')
 centerMask=C['emptyContextOcclusion']['facesFullMask'];require(centerMask==63,'first full-center source visibility lane only')
 # Generic native direction metadata derived from actual original JVM.
 dirWords={}
 for x in prim['direction']:
  op=next(y['ordinal']for y in prim['direction']if y['name']==x['opposite']);off=x['offset'];dirWords[x['ordinal']]=(off[0]+1)|((off[1]+1)<<2)|((off[2]+1)<<4)|(op<<6)
 keys=payload[payload[9]:payload[9]+payload[5]];visRows=[];unknown=[]
 for key in keys:
  i=key-1;rows=actual[i];flags=0
  if vf.get(i,{}).get('nativeExternalFaceHideExactFalse'):flags|=1
  if len(flagValues[i])==1:
   flags|=2
   if next(iter(flagValues[i])):flags|=4
  if vf.get(i,{}).get('nativeOcclusionDelegatesShapeExact') and ('stateShape',i)in facts and all(s['emptyContextOcclusion']==s['actualSourceOcclusion']==rows[0]['emptyContextOcclusion']for s in rows):
   flags|=8|(rows[0]['emptyContextOcclusion']['facesFullMask']<<4)
  if not(flags&1 and flags&2 and ((flags&4)==0 or flags&8)):unknown.append(key)
  visRows.append(flags)
 # Header 12/13 were reserved. Version2 adds generic optional full-face lane,
 # immutable raw-state profile and actual source direction metadata.
 visOff=len(payload);vis=[1,centerMask]+[dirWords[i]for i in range(6)]+visRows
 payload.extend(vis);payload[1]=2;payload[2]=len(payload);payload[12]=visOff;payload[13]=len(vis)
 # Exact original independent source conditional-face oracle; raw direction,
 # native center/neighbor state, generic shape truth and computed CID1 index.
 def selection(raw,face):
  c=raw.get((0,0,0));require(c==center+1,'source center state changed')
  dw=dirWords[face];off=((dw&3)-1,((dw>>2)&3)-1,((dw>>4)&3)-1);op=(dw>>6)&7
  nn=raw.get(off);require(nn in keys,'unsupported raw native neighbor profile')
  f=visRows[keys.index(nn)];require(f&1 and f&2,'external hide/canOcclude unknown')
  if (f&4)==0:visible=True
  else:
   require(f&8,'native dynamic neighbor occlusion unknown')
   visible=((f>>4)&(1<<op))==0
  if not visible:return -1
  old=payload[:visOff];old[1]=1;old[2]=len(old);old[12]=old[13]=0
  return evaluate(old,raw,pos,face)[0]
 called=hidden=0;results=[]
 for phase,x,stage in zip(stages,native,r['perStage']):
  sam=next(s for s in x['samples']if tuple(s['sourcePosition'])==pos);raw={tuple(c['offset']):c['facts']['nativeStatePlusOne']for c in sam['sourceOpticalContext']};vals=[]
  for face in range(6):
   value=selection(raw,face);expected=stage['faces'][face]['sourceOracle'];require(value==expected,'generic visibility+context disagrees with actual original source caller')
   if expected==-1:hidden+=1
   else:called+=1
   vals.append(value)
  results.append({'phase':phase,'clientComputedOriginalCallerResult':vals})
 (out/'context-dag-visibility.u24').write_bytes(b''.join(x.to_bytes(3,'big')for x in payload));(out/'context-dag-visibility-symbols.json').write_text(json.dumps(payload,separators=(',',':'))+'\n')
 receipt={'schema':'cim.native-context-dag-u24-v2-full-center','symbolCount':len(payload),'wireBytes':len(payload)*3,'visibilityOffset':visOff,'visibilityWords':len(vis),'sourceActualCalledFaceIndicesExact':called,'sourceActualHiddenFacesExact':hidden,'sourceActualCallerFacesExact':called+hidden,'sourceProfileStateKeys':keys,'unknownVisibilityStates':unknown,'actualSourceVisibilityGateProof':gate,'resourceOverrideExactFalse':True,'nativeCenterSkipRenderExactFalse':True,'sourceCenterFullShapeMask':centerMask,'sourcePartialCenterUnsupported':True,'sourceDerivedOutputsNotTransported':True,'perStage':results,'payloadSha256':hashlib.sha256((out/'context-dag-visibility.u24').read_bytes()).hexdigest()}
 (out/'receipt.json').write_text(json.dumps(receipt,indent=2)+'\n');print({k:v for k,v in receipt.items()if k not in ('actualSourceVisibilityGateProof','perStage')})
if __name__=='__main__':main()
