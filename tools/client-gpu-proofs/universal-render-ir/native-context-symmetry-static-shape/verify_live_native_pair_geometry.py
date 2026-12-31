#!/usr/bin/env python3
"""Actual source generation-bound pair rule, live shape resource map and
native rendered geometry audit. Source final native callback/quad outputs
are independent oracles; typed client inputs source raw state scalars/types,
original resource shape facts, and immutable neutral source geometry."""
import argparse,collections,hashlib,json,struct
from pathlib import Path
from verify_native_state_pair_runtime import *
from compile_native_state_pair_kernel import compile_rule,select
def norm(b):return sorted(tuple(int(v)&((1<<64)-1)for v in x)for x in b)
def main():
 p=argparse.ArgumentParser()
 for k in ('rules','primitives','run','shapeProfile','constructionOracle','nativeBaseStates','nativeRaw','out'):p.add_argument(k,type=Path)
 a=p.parse_args();ps=l(a.rules);progs={pkey(x):x for x in ps};prim=l(a.primitives);kernels={pkey(x):compile_rule(x,prim)for x in ps}
 snaps=[l(a.run/(s+'-resource-snapshot.json'))for s in PHASES];data=complete_live(progs,prim,snaps)
 oldShape={x['nativeStateId']:x for x in l(a.shapeProfile)['orderedProfile']};oldRes=l(a.constructionOracle)[0]
 res=[];factProfiles=[];count=0
 for s in snaps:
  gs=(s['sourceFixtureLifetime'],s['sourceCaptureRevision']);pf=live_profiles(s,gs);factProfiles.append(pf)
  for q in s['actualSourcePairOracleOnly']:
   x,y,d=q['centerNativeStateId'],q['neighborNativeStateId'],q['sourceDirection']
   v=select(kernels[key(pf[x]['skipRenderingDispatch'])],pf,x,y,d)
   require(v is not None and v==q['actualOriginalSkip'],'actual source finite native pair kernel mismatch');count+=1
  rs=s['actualSourceNativeShapeResourceFacts'];require(len(rs)==1,'source fixture expected one discovered native static shape resource')
  z=rs[0]['actualLiveResource'];require(z['mode']=='live-source-resource-read-only'and z['selectedIdentityExact'],'source actual native resource snapshot absent')
  for k in ('resourceClass','mapClass','selectedEnumKey','mapEntries','selected'):
   require(z[k]==oldRes[k],'actual original source native resource differs from separate construction expression')
  res.append(z)
 require(all(z==res[0]for z in res),'source live resource identity/value changed in actual stages')
 # Confirm actual old logical source base profile matches new world source
 # facts before using static profile. Never infer shape from scalar flags.
 for s in snaps:
  for q in s['actualSourceRawStateMethodBindings']:
   i=q['nativeStateId'];r=oldShape[i];reference=norm(r['sourceOcclusionBoxes'])
   require(norm(q['actualSourceOcclusion']['boxesBinary64Raw'])==reference and norm(q['emptyContextOcclusion']['boxesBinary64Raw'])==reference,'actual original new source occlusion profile mismatch')
   if not r['sourceStaticOcclusionQualified']:
    require(reference==norm(res[0]['selected']['boxesBinary64Raw']),'unknown custom source occlusion resource')
    for f,d in enumerate(('down','up','north','south','west','east')):
     require(norm(r['sourceFaceBoxes'][f])==norm(res[0]['selected']['nativeFaceBoxes'][d]),'live custom source face projection mismatch')
 ids=set(oldShape);states={}
 for line in a.nativeBaseStates.open():
  x=json.loads(line)
  if x.get('nativeId')in ids:states[x['nativeId']]=x
  if len(states)==len(ids):break
 models={m['geometrySha']:m for m in l(a.nativeRaw/'models.json')};refs=(a.nativeRaw/'model-quad-ids.symbols').read_bytes();raw=(a.nativeRaw/'quad-raw.bin').read_bytes()
 dn=[next(x for x in prim['direction']if x['ordinal']==i)for i in range(6)];names=[x['name'].lower()for x in dn]
 def counts(sha):
  m=models[sha];c=collections.Counter()
  for i in range(m['quadCount']):
   a,b,d=refs[m['quadIndexOffset']+i*3:m['quadIndexOffset']+(i+1)*3];q=QS.unpack_from(raw,(a*192**2+b*192+d)*QS.size);c['unculled' if q[1]==0 else names[q[1]-1]]+=1
  return c
 rows=[];refused=[];tot=collections.Counter()
 for phase,snap,pf in zip(PHASES,snaps,factProfiles):
  gs=(snap['sourceFixtureLifetime'],snap['sourceCaptureRevision']);native=l(a.run/(phase+'-native-context.json'))
  for s in native['samples']+native['vanillaNeighborSamples']:
   i=s['sourceNativeId'];pos=s['sourcePosition']
   try:
    k=key(pf[i]['skipRenderingDispatch']);require(k in kernels,'not admitted original native center skip')
    center=oldShape[i];original=counts(states[i]['baseGeometry0']);require(original==counts(states[i]['baseGeometry1']),'original source neutral seed bucket mismatch')
    source=collections.Counter(q['bucket']for layer in s['sourceLayers']for q in layer['sourceBakedQuads'])
    # Contextual material changes don't affect source neutral bucket count
    # in this fixture; other contextual geometry variants must refuse.
    rawmap={tuple(c['offset']):c['facts']for c in s['sourceOpticalContext']};got=collections.Counter();details=[]
    for f,di in enumerate(dn):
     nf=rawmap[tuple(di['offset'])];neighbor=nf['nativeStatePlusOne']-1;adj=oldShape[neighbor]
     skip=select(kernels[k],pf,i,neighbor,f);require(skip is not None,'source scalar predicate unavailable')
     require(adj['externalHideExactFalse'],'source external hide unresolved')
     if skip:v=False
     elif not nf['flags']&16:v=True
     else:v=inside_onlyfirst(center['sourceFaceBoxes'][f],adj['sourceFaceBoxes'][f^1],f)
     q=original[names[f]];actual=q if v else 0
     require(actual==source[names[f]],'original native visible source bucket count differs')
     if actual:got[names[f]]=actual
     details.append({'sourceDirection':f,'neighborNativeState':neighbor,'nativePureRuleSkip':skip,'visible':v,'sourceNeutralQuadCount':q,'sourceOriginalVisibleQuadCount':source[names[f]]})
    if original['unculled']:got['unculled']=original['unculled']
    require(got==source,'original native unculled/bucket total mismatch')
    custom=not center['sourceStaticOcclusionQualified'];tot['cases']+=1;tot['quads']+=sum(source.values());tot['faces']+=6
    if custom:tot['customCases']+=1;tot['customQuads']+=sum(source.values());tot['customFaces']+=6
    rows.append({'phase':phase,'pos':pos,'nativeStateId':i,'customNativeResource':custom,'actualNativeBucketCounts':dict(source),'computedBucketCounts':dict(got),'faces':details})
   except (Unknown,KeyError,ValueError) as e:refused.append({'phase':phase,'pos':pos,'nativeStateId':i,'reason':str(e)})
 rec={'schema':'cim.actual-live-source-native-pair-geometry.v1',**data,'actualNativeFinitePairKernelExact':count,'actualSourceShapeMapIdentityAndValuesAllFiveCapturesExact':True,'actualLiveShapeMapEqualsSeparateOriginalConstructionExpression':True,'actualSourceWorldVisibleGeometryControls':dict(tot),'refused':refused,'cases':rows,'futureResourceMutationRequiresInvalidation':True,'sourceOutputReplay':False}
 a.out.write_text(json.dumps(rec,indent=2)+'\n');print({k:v for k,v in rec.items()if k not in ('cases','refused')});print('refused',len(refused),refused[:5])
if __name__=='__main__':main()
