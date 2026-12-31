#!/usr/bin/env python3
"""Verify actual native source wrapper graph output referenced by private fixture.
No native game launch, source per-event draw, or target visual claim.
"""
import argparse,pathlib,json,hashlib,collections
sha=lambda x: hashlib.sha256(x).hexdigest()
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('capture',type=pathlib.Path);p.add_argument('plan',type=pathlib.Path);p.add_argument('metadata',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();done=json.loads((a.capture/'complete.json').read_text());opened=json.loads((a.capture/'open.json').read_text());raw=(a.capture/'actual-native-wrapper-resources.json').read_bytes();assert sha(raw)==done['sourceResourceSHA256'];s=json.loads(raw);pl=json.loads(a.plan.read_text());meta=json.loads(a.metadata.read_text());generation=meta['registrySha256'];assert done['sourceRegistryVerified'] and done['sourceWorldModified']==False and done['sourceActualRenderInvocations']==0 and opened['sourceRegistry']==generation==s['sourceGeneration']==done['sourceRegistryGeneration']==pl['originalRegistryGeneration'];assert s['actualSourceSnapshotComplete'] and s['originalGenerationLifetimeNeedsRequalification'] and not s['refusals'];assert sha(a.plan.read_bytes())==opened['sourceWrapperPlanFileSha256'] and sha(a.metadata.read_bytes())==opened['sourceMetadataFileSha256']
 plans={x['actualRootClass'].replace('/','.'):x for x in pl['candidatePlans']};wanted={r['nativeId']+1:r for r in meta['states'] if r['modelClass'] in plans};rows={int(k):v for k,v in s['sourceNativeStateRoots'].items()};nodes={int(k):v for k,v in s['sourceObjectNodes'].items()};assert set(wanted)==set(rows) and len(rows)==done['actualSourceRootStates']==pl['candidateRootStates'];assert len(nodes)==done['actualSourceModelObjectIdentities'] and set(nodes)==set(range(1,1+len(nodes)));counts=collections.Counter();leafClasses=collections.Counter();maskcontrols=0;childrefs=0;maxdepth=0
 for id,n in nodes.items():
  kind=n['operator'];counts[kind]+=1
  if kind=='childUnbound':leafClasses[n['sourceClass']]+=1;continue
  q=plans[n['sourceClass']];assert kind==q['operation'] and q['actualSourceClassSHA256']==n['sourceClassSha256'];children=n['orderedChildren'];assert 0<len(children)<=256 and all(x['sourceChildId']in nodes for x in children);childrefs+=len(children)
  if kind=='ordered_weighted_child':assert all(0<=x['weight']<=0x7fffffff for x in children)and 0<n['totalWeight']==sum(x['weight']for x in children)<=0x7fffffff
  elif kind=='ordered_selector_children_reseed':assert all(isinstance(x['predicateClass'],str)for x in children)
  else:raise AssertionError(kind)
 def reachable(id,ancestry,found):
  nonlocal maxdepth
  assert id not in ancestry;maxdepth=max(maxdepth,len(ancestry)+1);assert len(ancestry)<=128
  if id in found:return
  found.add(id)
  for v in nodes[id].get('orderedChildren',[]):reachable(v['sourceChildId'],ancestry|{id},found)
 for state,row in rows.items():
  assert state==row['nativeStatePlusOne'];root=nodes[row['sourceRootResourceId']];assert root['sourceClass']==wanted[state]['modelClass'] and row['mutableResourceGenerationNeedsInvalidation'];found=set();reachable(row['sourceRootResourceId'],set(),found);masks={int(k):v for k,v in row['sourceStaticNativeSelectorCacheMasks'].items()};assert set(masks)=={id for id in found if nodes[id]['operator']=='ordered_selector_children_reseed'}
  for id,words in masks.items():
   assert len(words)<=4;bits=sum((v&((1<<64)-1))<<(64*j)for j,v in enumerate(words));assert bits>>len(nodes[id]['orderedChildren'])==0;maskcontrols+=1
 proof={'scope':'Actual source original wrapper resource graph/static state predicate masks; exact source native registry/state class and shared parent-to-child resource identities. Runtime leaf/native geometry, dynamic render layer and ModelData callbacks, generation lifetime and actual target output remain unverified.','sourceGeneration':generation,'actualSourceRootStates':len(rows),'actualSourceRootStateClasses':done['actualSourceRootCounts'],'actualSourceUniqueModelObjectNodes':len(nodes),'actualSourceModelObjectKinds':dict(counts),'actualSourceOrderedChildReferences':childrefs,'actualSourceStaticSelectorMaskRows':maskcontrols,'maximumNativeResourceGraphDepth':maxdepth,'unboundLeafClassCounts':dict(leafClasses),'sourceSourceResourceSHA256':sha(raw),'originalCaptureElapsedMs':done['sourceCaptureElapsedMs']};a.out.write_text(json.dumps(proof,indent=2));print(json.dumps(proof,indent=2))
if __name__=='__main__':main()
