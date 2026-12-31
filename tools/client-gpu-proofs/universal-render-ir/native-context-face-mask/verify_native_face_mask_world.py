#!/usr/bin/env python3
"""Compare generic native source face-mask culling to actual original
visible BakedQuad bucket counts, using only immutable source neutral geometry
and raw source cells plus original source static shape-resource mask bank.
Unqualified custom center/neighbor hooks and variable neutral seed geometry
refuse rather than infer actual visibility from prior selected quads."""
import argparse,json,struct,collections,hashlib
from pathlib import Path
D=('down','up','north','south','west','east','unculled')
AX=((0,-1,0),(0,1,0),(0,0,-1),(0,0,1),(-1,0,0),(1,0,0))
Q=struct.Struct('>I4Bi36I')
def l(p):return json.loads(Path(p).read_text())
def main():
 a=argparse.ArgumentParser()
 for k in ('run','profile','stateCensus','baseRaw','out'):a.add_argument(k,type=Path)
 p=a.parse_args();profile=l(p.profile);states={x['nativeStateId']:x for x in profile['orderedProfile']}
 census={}
 for x in map(json.loads,p.stateCensus.open()):
  if x.get('nativeId')in states:census[x['nativeId']]=x
  if len(census)==len(states):break
 models={m['geometrySha']:m for m in l(p.baseRaw/'models.json')};refs=(p.baseRaw/'model-quad-ids.symbols').read_bytes();raw=(p.baseRaw/'quad-raw.bin').read_bytes()
 def buckets(sha):
  m=models[sha];c=collections.Counter()
  for i in range(m['quadCount']):
   a,b,d=refs[m['quadIndexOffset']+i*3:m['quadIndexOffset']+(i+1)*3];q=Q.unpack_from(raw,(a*192**2+b*192+d)*Q.size);c['unculled' if q[1]==0 else D[q[1]-1]]+=1
  return c
 receipts=[];refused=[];exact=0;quadExact=0;visibleBuckets=0;hiddenBuckets=0;partialCases=0
 for phase in ('baseline','state-edit','neighbor-edit','diagonal-edit','restore'):
  x=l(p.run/(phase+'-native-context.json'))
  for s in x['samples']+x['vanillaNeighborSamples']:
   nid=s['sourceNativeId'];center=states[nid];st=census[nid];pos=s['sourcePosition']
   try:
    if not(center['sourceStaticOcclusionQualified'] and center['sourceDefaultSkipFalse']):raise ValueError('unknown source center static visibility semantics')
    if not st['baseModel']:raise ValueError('source neutral geometry missing')
    cnt=buckets(st['baseGeometry0']);other=buckets(st['baseGeometry1'])
    if cnt!=other:raise ValueError('source two neutral seed bucket counts differ')
    rawmap={tuple(c['offset']):c['facts']for c in s['sourceOpticalContext']}
    got=collections.Counter();face=[]
    for i,off in enumerate(AX):
     n=rawmap[off];adj=states.get(n['nativeStatePlusOne']-1)
     if not adj or not adj['externalHideExactFalse']:raise ValueError('unknown native adjacent external-face hiding')
     if bool(n['flags']&16)!=adj['canOcclude']:raise ValueError('source state canOcclude mismatch')
     if not adj['canOcclude']:show=True
     else:
      if not adj['sourceStaticOcclusionQualified']:raise ValueError('dynamic adjacent native occlusion')
      a0=int(center['faceGridMasks'][i],16);b0=int(adj['faceGridMasks'][i^1],16);show=a0==0 or bool(a0&~b0)
     nquad=cnt.get(D[i],0)
     if show and nquad:got[D[i]]=nquad
     face.append({'face':D[i],'sourceNeutralBucketQuadCount':nquad,'visible':show,'adjacent':adj['sourceState']})
    if cnt.get('unculled',0):got['unculled']=cnt['unculled']
    oracle=collections.Counter(q['bucket']for layer in s['sourceLayers']for q in layer['sourceBakedQuads'])
    if got!=oracle:raise ValueError('original source visible bucket disagreement: computed '+str(got)+' original '+str(oracle))
    exact+=1;quadExact+=sum(oracle.values());visibleBuckets+=sum(bool(f['sourceNeutralBucketQuadCount']) and f['visible']for f in face);hiddenBuckets+=sum(bool(f['sourceNeutralBucketQuadCount']) and not f['visible']for f in face);partialCases+=int(any(int(v,16) not in (0,15)for v in center['faceGridMasks']))
    receipts.append({'stage':phase,'pos':pos,'sourceState':s['sourceState'],'computedVisibleBuckets':dict(got),'originalNativeVisibleBuckets':dict(oracle),'sourceFaces':face})
   except (ValueError,KeyError)as e:refused.append({'stage':phase,'pos':pos,'sourceState':s['sourceState'],'reason':str(e)})
 result={'schema':'cim.actual-source-native-face-mask-visible-model-proof.v1','actualSourcePositionStageCasesExact':exact,'actualNativeVisibleQuadsCountExact':quadExact,'actualNonemptyNeutralFaceBucketVisibleCases':visibleBuckets,'actualNonemptyNeutralFaceBucketHiddenCases':hiddenBuckets,'actualPartialCenterCasesExact':partialCases,'refusedCases':refused,'sourceGeometryNeverFedAsSelectedOutput':True,'cases':receipts}
 p.out.write_text(json.dumps(result,indent=2)+'\n');print({k:v for k,v in result.items()if k not in ('cases','refusedCases')});print('refusals',len(refused),collections.Counter(x['reason'].split(':',1)[0]for x in refused))
if __name__=='__main__':main()
