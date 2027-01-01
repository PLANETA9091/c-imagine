#!/usr/bin/env python3
"""Every actual original native registry state receives an explicit rendering
resource route, no mod-name switch. Two native base-model seed observations
are not proof of global seed invariance or runtime dynamic wrapper selection."""
import argparse,pathlib,json,hashlib,collections
P=pathlib.Path
def sha(x):return hashlib.sha256(x).hexdigest()
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('source_states',type=P);a.add_argument('source_state_file_sha256');a.add_argument('leaf_routes',type=P);a.add_argument('out',type=P);v=a.parse_args();v.out.mkdir(parents=True,exist_ok=False)
 raw=v.source_states.read_bytes();assert sha(raw)==v.source_state_file_sha256
 receipt=json.load(open(v.leaf_routes/'receipt.json'));leafraw=(v.leaf_routes/'source-leaf-route-index.jsonl').read_bytes();assert sha(leafraw)==receipt['sourceLeafRouteIndexSHA256']
 leaves={r['sourceGeometrySHA256']:r for l in leafraw.splitlines()if(r:=json.loads(l))};assert len(leaves)==receipt['allSourceProgramsAccounted']
 rows=[];names=set();counts=collections.Counter();shapes=collections.Counter();header=None
 for l in raw.splitlines():
  r=json.loads(l)
  if r['type']=='open':header=r;continue
  if r['type']=='end':continue
  assert r['type']=='state' and r['nativeId']==len(rows) and r['canonical'] not in names;names.add(r['canonical'])
  key0=r.get('baseGeometry0');key1=r.get('baseGeometry1');has=r.get('baseModel') is True
  first=leaves.get(key0);second=leaves.get(key1);assert not has or first is not None and second is not None,(r.get('nativeId'),key0,key1)
  shape=r.get('shape','UNKNOWN');shapes[shape]+=1
  native0=first is not None and first['route']=='stock_rectangular_leaf_data_only'
  native1=second is not None and second['route']=='stock_rectangular_leaf_data_only'
  if r.get('blockEntity') is True or r.get('fluid') is True:mode='generic_dynamic_BE_or_fluid_source_context'
  elif not has:mode='source_nonmodel_or_unbound_geometry'
  elif native0 and native1:mode='native_leaf_candidates_require_exact_original_root_selection'
  else:mode='generic_advanced_source_geometry'
  counts[mode]+=1
  rows.append({'nativeSourceStateId':r['nativeId'],'canonicalSourceState':r['canonical'],'sourceShape':shape,'sourceModelClass':r.get('modelClass'),'sourceHasBlockEntity':r.get('blockEntity',False),'sourceHasFluid':r.get('fluid',False),'sourceBaseGeometrySeed0':key0,'sourceBaseGeometrySeed1':key1,'observedSeedVariantsDiffer':r.get('differsBetweenSeeds'),'sourceSeedGlobalInvariantProven':False,'candidateNativeLeaf0':first.get('stockModel') if native0 else None,'candidateNativeLeaf1':second.get('stockModel') if native1 else None,'genericRoute':mode,'nativeTargetAdmission':False})
 assert header and len(rows)==header['count'] and len(rows)==len(names)
 out=v.out/'original-native-state-route-index.jsonl';out.write_text(''.join(json.dumps(r,separators=(',',':'))+'\n'for r in rows))
 proof={'schema':'cim.native-source-state-resource-route-v1','sourceRegistrySHA256':header['registrySha256'],'actualOriginalSourceStateRows':len(rows),'sourceStateReceiptSHA256':v.source_state_file_sha256,'sourceLeafReceiptSHA256':sha((v.leaf_routes/'receipt.json').read_bytes()),'allSourceStatesAccounted':True,'candidateRouteCounts':dict(counts),'nativeShapeCounts':dict(shapes),'sourceNativeTargetWorldAdmissionCount':0,'worldContextSelectionRequired':True,'globalSeedInvariantClaimed':False,'sourceRouteIndexSHA256':sha(out.read_bytes())}
 (v.out/'receipt.json').write_text(json.dumps(proof,indent=2));print(json.dumps(proof))
if __name__=='__main__':main()
