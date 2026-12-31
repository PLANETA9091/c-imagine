#!/usr/bin/env python3
"""Actual native registry -> observed base-geometry program candidate table.

No model JSON ID inference or per-mod hand mapping. Based on original native
runtime census with ModelData.EMPTY and two sampled seeds; all world/runtime
gates remain explicitly unbound. Registry and bank hashes are mandatory.
"""
import argparse,pathlib,json,math,hashlib,collections
from PIL import Image
from compile_resource_ir import digest,load,write,file_sha
from emit_compact_ir import encode,decode,UNBOUND
MAGIC=0xc14953;ABI=1;W=256
BASE=1;BLOCK_ENTITY=2;FLUID=4;SEED_VARIANT=8;MODEL_SHAPE=16;GAP=32;WORLD_CONTEXT_UNPROVEN=64
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 statefile=a.source/'states.jsonl';bankfile=a.source/'general-geometry/models.json';bank=load(bankfile)
 geometry={m['geometrySha']:i for i,m in enumerate(bank)};assert len(geometry)==len(bank)
 records=[];header=None;end=None;seen=set()
 with statefile.open() as f:
  for line in f:
   r=json.loads(line)
   if r['type']=='open':assert header is None;header=r
   elif r['type']=='end':assert end is None;end=r
   elif r['type']=='state':
    assert header and end is None and r['nativeId']==len(records) and r['canonical'] not in seen
    seen.add(r['canonical']);records.append(r)
   else:raise AssertionError(r['type'])
 assert header and end and len(records)==header['count']==77600
 assert header['context']=='native_baked_model_data_empty_two_position_seeds_not_world_parity'
 classes=sorted({r.get('modelClass','') for r in records});class_slot={c:i for i,c in enumerate(classes)}
 shapes=sorted({r['shape']for r in records});shape_slot={c:i for i,c in enumerate(shapes)}
 descriptors=[];dmap={};state_map=[];counts=collections.Counter();mapping=[]
 for r in records:
  flags=WORLD_CONTEXT_UNPROVEN
  if r['shape']=='MODEL':flags|=MODEL_SHAPE
  if r.get('blockEntity'):flags|=BLOCK_ENTITY
  if r.get('fluid'):flags|=FLUID
  if r.get('differsBetweenSeeds'):flags|=SEED_VARIANT
  if r.get('gap'):flags|=GAP
  if r.get('baseModel'):
   flags|=BASE;g0=geometry[r['baseGeometry0']];g1=geometry[r['baseGeometry1']]
   assert bool(g0!=g1)==bool(flags&SEED_VARIANT)
  else:g0=g1=UNBOUND
  # Each descriptor is candidate only, not a proof of contextual rendering.
  row=(g0,g1,flags,class_slot[r.get('modelClass','')],shape_slot[r['shape']],UNBOUND)
  if row not in dmap:dmap[row]=len(descriptors);descriptors.append(row)
  idx=dmap[row];state_map.append(idx)
  mapping.append({'nativeId':r['nativeId'],'canonical':r['canonical'],'descriptor':idx})
  for flag,name in [(BASE,'observed_base'),(BLOCK_ENTITY,'block_entity'),(FLUID,'fluid'),(SEED_VARIANT,'two_sample_seed_variant'),(MODEL_SHAPE,'model_shape'),(GAP,'gap'),(WORLD_CONTEXT_UNPROVEN,'world_context_unproven')]:
   counts[name]+=bool(flags&flag)
  if flags&BASE and not flags&(BLOCK_ENTITY|FLUID|SEED_VARIANT):counts['base_candidate_without_observed_dynamic_flags']+=1
 header_size=10;state_offset=header_size;desc_offset=state_offset+len(state_map);end_offset=desc_offset+6*len(descriptors)
 hwords=[MAGIC,ABI,len(state_map),len(descriptors),len(bank),len(classes),len(shapes),state_offset,desc_offset,end_offset]
 words=hwords+state_map+[v for r in descriptors for v in r];assert len(words)==end_offset
 assert all(r[5]==UNBOUND for r in descriptors)
 # Every actual native state index decodes its exact observed sample refs and flags.
 for r,idx in zip(records,state_map):
  got=descriptors[idx]
  if r.get('baseModel'):assert (bank[got[0]]['geometrySha'],bank[got[1]]['geometrySha'])==(r['baseGeometry0'],r['baseGeometry1'])
  else:assert got[0]==got[1]==UNBOUND
  assert classes[got[3]]==r.get('modelClass','') and shapes[got[4]]==r['shape'] and got[5]==UNBOUND
  assert bool(got[2]&BLOCK_ENTITY)==r['blockEntity'] and bool(got[2]&FLUID)==r['fluid']
 raw=encode(words);assert decode(raw)==words
 height=math.ceil(len(words)/W);padding=W*height-len(words)
 a.out.mkdir(parents=True,exist_ok=False);(a.out/'state-binding.u24').write_bytes(raw)
 Image.frombytes('RGB',(W,height),raw+b'\0'*(padding*3)).save(a.out/'state-binding.png')
 assert Image.open(a.out/'state-binding.png').tobytes()[:len(raw)]==raw
 write(a.out/'state-registry.json',{'registrySha256':header['registrySha256'],'sourceStateSha256':file_sha(statefile),'geometryBankSha256':file_sha(bankfile),'states':mapping,'modelClasses':classes,'shapes':shapes})
 result={'scope':'Actual original native registry state index to two OBSERVED base geometry samples, not verified contextual/world draw dispatch. All world programs unbound. No arbitrary mod-specific inspection or inferred model JSON names.','registry_sha256':header['registrySha256'],'state_source_sha256':file_sha(statefile),'geometry_bank_sha256':file_sha(bankfile),'geometry_candidates':len(bank),'native_states':len(state_map),'unique_dispatch_rows':len(descriptors),'native_model_classes':len(classes),'counts':dict(counts),'u24_words':len(words),'binary_bytes':len(raw),'png_dimensions':[W,height],'rgba8_gpu_upper_bound_bytes':W*height*4,'table_sha256':hashlib.sha256(raw).hexdigest(),'actual_state_rows_verified':len(records),'world_programs_bound':0}
 write(a.out/'binding-receipt.json',result);print(json.dumps(result,indent=2))
if __name__=='__main__':main()
