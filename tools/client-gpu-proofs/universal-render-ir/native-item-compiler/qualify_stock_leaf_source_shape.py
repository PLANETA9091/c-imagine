#!/usr/bin/env python3
"""Join actual original source geometry candidates to independent native shape
facts. This does not assign a target block carrier, change collision or
remove Shulkers. Source base empty-context shapes are not live world parity."""
import argparse,pathlib,json,hashlib,collections
P=pathlib.Path
def sha(x):return hashlib.sha256(x).hexdigest()
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('routes',type=P);a.add_argument('source_shapes',type=P);a.add_argument('shape_sha256');a.add_argument('static_gate',type=P);a.add_argument('gate_sha256');a.add_argument('out',type=P);v=a.parse_args();v.out.mkdir(parents=True,exist_ok=False)
 r=json.load(open(v.routes/'receipt.json'));raw=(v.routes/'original-native-state-route-index.jsonl').read_bytes();assert sha(raw)==r['sourceRouteIndexSHA256'];routes=[json.loads(l)for l in raw.splitlines()];assert len(routes)==r['actualOriginalSourceStateRows']
 shape=v.source_shapes.read_bytes();gate=v.static_gate.read_bytes();assert sha(shape)==v.shape_sha256 and sha(gate)==v.gate_sha256
 strict={x['nativeId']:x for x in json.loads(gate)};out=[];counts=collections.Counter();joint=set()
 for line in shape.splitlines():
  x=json.loads(line)
  if x['type']=='open':assert x['registrySha256']==r['sourceRegistrySHA256'];continue
  if x['type']=='end':continue
  assert x['type']=='state';i=x['nativeId'];assert i==len(out)
  s=routes[i];assert s['canonicalSourceState']==x['canonical'] and s['nativeSourceStateId']==i
  assert s['sourceHasBlockEntity']==x['blockEntity'] and s['sourceHasFluid']==x['hasFluid']
  g=strict.get(i)
  if g is not None:
   assert g['canonical']==x['canonical'] and g['collision']==x['collision'] and g['occlusion']==x['occlusion'];joint.add(i)
  candidate=s['genericRoute']=='native_leaf_candidates_require_exact_original_root_selection' and g is not None and g['strictEmptyContextOpaqueFullCube'] is True
  role='source_static_full_cube_native_carrier_candidate' if candidate else 'existing_generic_render_and_collision_path_required'
  counts[role]+=1
  out.append({'nativeSourceStateId':i,'canonicalSourceState':x['canonical'],'sourceGeometryRoute':s['genericRoute'],'sourceShapeRole':role,'sourceNativeCollisionShapeSHA256':x['collision'],'sourceNativeOutlineShapeSHA256':x['outline'],'sourceNativeOcclusionShapeSHA256':x['occlusion'],'collisionPolicy':'PRESERVE_EXISTING_NATIVE_SOURCE_COLLISION_SHULKERS','nativeTargetCarrierAssigned':False,'nativeSourceWorldShapeParityClaimed':False})
 assert len(out)==len(routes) and len(joint)==len(strict)
 p=v.out/'original-stock-leaf-source-shape-routes.jsonl';p.write_text(''.join(json.dumps(x,separators=(',',':'))+'\n'for x in out))
 proof={'schema':'cim.native-source-stock-leaf-shape-route-v1','sourceRegistrySHA256':r['sourceRegistrySHA256'],'allNativeSourceStateRows':len(out),'exactStaticBaseShapeRows':len(out),'exactIndependentStrictSourceShapeGateRows':len(joint),'genericSourceRouteCounts':dict(counts),'sourceShapeReceiptSHA256':v.shape_sha256,'sourceShapeGateSHA256':v.gate_sha256,'sourceShapeRouteIndexSHA256':sha(p.read_bytes()),'actualNativeTargetCarrierAssignments':0,'actualWorldCollisionChanges':False,'nativeTargetVisualVerified':False}
 (v.out/'receipt.json').write_text(json.dumps(proof,indent=2));print(json.dumps(proof))
if __name__=='__main__':main()
