#!/usr/bin/env python3
"""Independent graph oracle against actual compact source selectors.
Weighted original native LegacyRandomSource source call separately qualified.
"""
import argparse,json,pathlib
from compile_gik_ct_source_banks import sha,need,dec
P=pathlib.Path
def load(p):return json.loads(p.read_bytes())
def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('native-run','selectors','out'):p.add_argument('--'+x,type=P,required=True)
 a=p.parse_args();g=load(a.native_run/'source-current-original-ct-nested-graph.json');nodes=g['sourceObjectNodes'];states=g['sourceNativeStateRoots'];leaves={x['sourceChildId']:x for line in (a.native_run/'source-current-original-ct-inner-leaves.jsonl').open()if(x:=json.loads(line))}
 s=load(a.selectors/'source-selector-directory.json');blob=(a.selectors/'source-compact-selector.optical-symbols.u8').read_bytes();need(sha(blob)==load(a.selectors/'proof.json')['sha256'],'source selector auth')
 controls=0;layerChecks=0
 for r in s:
  q=blob[r['offset']:r['offset']+r['length']];raw=r['sourceRawState'];src=states[str(raw)];root=nodes[str(src['sourceRootResourceId'])];op=q[5];n=q[6];default=q[7];mask=dec(q[11:14]);weights=q[14]
  need(dec(q[:4])==0x435247 and q[4]==1 and dec(q[8:11])==raw and q[15]==0 and len(q)==16+3*n and src['sourceRootResourceId']==r['sourceRoot'],'source root exact reference')
  if op==1:
   need(root['operator']=='childUnbound' and n==1 and mask==weights==0,'actual native direct root');actual=[(src['sourceRootResourceId'],1)]
  elif op==2:
   need(root['operator']=='ordered_selector_children_reseed' and weights==0,'actual native ordered multipart root')
   m=src['sourceStaticNativeSelectorCacheMasks'][str(src['sourceRootResourceId'])];native=sum((x&((1<<64)-1))<<(64*j)for j,x in enumerate(m));need(mask==native,'actual original state predicate cache mask')
   actual=[(x['sourceChildId'],1)for x in root['orderedChildren']]
  else:
   need(op==3 and root['operator']=='ordered_weighted_child' and mask==0 and weights==root['totalWeight'],'actual native weighted root')
   actual=[(x['sourceChildId'],x['weight'])for x in root['orderedChildren']]
  got=[]
  for j in range(n):
   leaf,policy,weight=q[16+3*j:19+3*j];k=r['sourceLocalLeafIDs'][leaf-1];got.append((k,weight))
   ll=leaves[k];native=sum(1<<int(x['nativeChunkLayerOrdinal'])for x in ll['sourceRepresentativeNativeLayers'])
   expected=native if ll['sourceRenderLayerPolicy']=='fixedOriginalSourceResource'else 0
   need(policy==expected and (policy or default)==native,'actual native original per-leaf layer policy');layerChecks+=1
  need(got==actual,'actual original ordered resource selector');controls+=len(actual)
 report={'sourceActualOriginalRoots':len(s),'sourceExactOrderedNativeChildControls':controls,'sourceExactNativeLayerControls':layerChecks,'actualOriginalRawRootStatePredicateMasks':sum(x['operator']==2 for x in s),'sourceSelectedRuntimeOutputTransported':False}
 a.out.write_text(json.dumps(report,indent=2));print(report)
if __name__=='__main__':main()
