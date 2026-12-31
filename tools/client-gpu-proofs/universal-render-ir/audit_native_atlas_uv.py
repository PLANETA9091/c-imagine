#!/usr/bin/env python3
"""Audit every immutable original source quad against the actual complete
native atlas. Preserve declared source provenance separately from effective
texture binding. Unsupported multi-rect/out-of-range UVs fail closed.
"""
import argparse,json,pathlib,collections,hashlib
from compile_native_context_quad_programs import Q,f
from compile_resource_ir import file_sha
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('base_bank',type=pathlib.Path);ap.add_argument('base_raw',type=pathlib.Path);ap.add_argument('native_atlas',type=pathlib.Path);ap.add_argument('out',type=pathlib.Path);ap.add_argument('--resolve-crops',action='store_true');a=ap.parse_args()
 m=json.loads((a.base_bank/'manifest.json').read_text());qfile=a.base_raw/'quad-raw.bin';assert file_sha(qfile)==m['sourceReceipt']['quad-raw.bin']
 rows=json.loads((a.base_bank/'sprites.json').read_text());names={r['nativeSpriteId']:r['name']for r in rows}
 native=[r for line in (a.native_atlas/'atlas.jsonl').open()if (r:=json.loads(line)).get('type')=='sprite' and r.get('atlas')=='minecraft:textures/atlas/blocks.png']
 assert json.loads((a.native_atlas/'complete.json').read_text())['gaps']==0
 atlas={r['id']:r for r in native};assert len(atlas)==len(native)
 good=0;relocated=[];refused=[];crops=[];fail=[]
 resolver=None
 if a.resolve_crops:
  from resolve_native_atlas_uv import AtlasResolver
  resolver=AtlasResolver(a.native_atlas,{r['name']:r for r in rows})
 for i,r in enumerate(Q.iter_unpack(qfile.read_bytes())):
  name=names[r[0]];assert name in atlas
  x,y,X,Y=map(f,r[6:10]);assert [x,y,X,Y]==atlas[name]['bounds']
  uv=[(f(r[10+8*j+4]),f(r[10+8*j+5]))for j in range(4)]
  if all(x<=a<=X and y<=b<=Y for a,b in uv):good+=1;continue
  lo,hi=min(a for a,b in uv),max(a for a,b in uv);lv,hv=min(b for a,b in uv),max(b for a,b in uv)
  found=[s['id']for s in atlas.values()if s['bounds'][0]<=lo<=hi<=s['bounds'][2]and s['bounds'][1]<=lv<=hv<=s['bounds'][3]]
  out={'nativeQuadPayloadId':i,'declaredSourceSprite':name,'actualUVExtent':[lo,lv,hi,hv],'actualAtlasCandidates':found}
  if len(found)==1:relocated.append(dict(out,effectiveSourceSprite=found[0],sourceSheetSha=atlas[found[0]]['sheetSha256']))
  else:refused.append(out)
  if resolver is not None:
   try:
    k,uv,meta=resolver.resolve({'sprite':name,'atlasBoundsBits':r[6:10],'rawPackedVertices':r[10:]})
    slot,w,h,data=resolver.material(k)
    crops.append(dict(meta,quad=i,materialSlot=slot,dimensions=[w,h],uv=uv,rgbaSha=hashlib.sha256(data).hexdigest()))
   except AssertionError as e:fail.append([i,str(e)])
 result={'scope':'Actual complete source immutable quad atlas audit; normal binding, unique effective relocated binding, ambiguous/multi-sprite UV refusal. Not a rendered-world claim.','source_raw_sha':file_sha(qfile),'base_atlas_match':good,'relocated_unique':len(relocated),'refused':len(refused),'total':good+len(relocated)+len(refused),'relocated_bindings':relocated,'refused_bindings':refused}
 if resolver is not None:result.update({'lod0_crop_resolved':len(crops),'composite_crops':resolver.composite,'texel_sample_controls':resolver.sample_controls,'crop_refusals':fail,'crop_bindings':crops})
 a.out.write_text(json.dumps(result,indent=2)+'\n');print({k:v for k,v in result.items()if k not in ('relocated_bindings','refused_bindings','crop_bindings')})
if __name__=='__main__':main()
