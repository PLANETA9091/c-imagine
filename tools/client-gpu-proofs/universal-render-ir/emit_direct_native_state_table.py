#!/usr/bin/env python3
"""Compact DIRECT native registry lookup, no hot-path descriptor indirection.

CPU retains exact model/shape metadata; GPU rows are only observed native
geometry samples, flags, optional second-sample slot and unbound program ID.
Each state retains its own world program binding: no inferred sharing of
different native model classes. Context and arbitrary behavior remain unbound.
"""
import argparse,pathlib,json,math,hashlib
from PIL import Image
from compile_resource_ir import load,write,file_sha
from emit_compact_ir import encode,decode,UNBOUND
from compile_native_state_binding import BASE,SEED_VARIANT,WORLD_CONTEXT_UNPROVEN
MAGIC=0xc14954;ABI=2;W=256;NO_VARIANT=65535
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('binding',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 reg=load(a.binding/'state-registry.json');receipt=load(a.binding/'binding-receipt.json')
 raw=(a.binding/'state-binding.u24').read_bytes();assert hashlib.sha256(raw).hexdigest()==receipt['table_sha256']
 words=decode(raw);magic,abi,n,nd,nb,nc,ns,so,do,eo=words[:10];assert magic==0xc14953 and abi==1 and len(words)==eo
 classes=reg['modelClasses'];shapes=reg['shapes'];assert len(classes)==nc and len(shapes)==ns
 direct=[];variants=[];cpu=[]
 for state,idx in enumerate(words[so:so+n]):
  g0,g1,flags,cl,sh,prog=words[do+idx*6:do+idx*6+6]
  assert prog==UNBOUND and flags&WORLD_CONTEXT_UNPROVEN and flags<256
  if flags&SEED_VARIANT:
   assert g0!=g1 and flags&BASE
   vi=len(variants);assert vi<NO_VARIANT;variants.append(g1)
  else:assert g0==g1;vi=NO_VARIANT
  direct.extend((g0,(vi<<8)|flags,UNBOUND))
  # Source model/shape/identity remains per-state CPU evidence.
  row=reg['states'][state];assert row['nativeId']==state and row['descriptor']==idx
  cpu.append({'nativeId':state,'canonical':row['canonical'],'modelClass':classes[cl],'shape':shapes[sh]})
 hlen=10;rowoffset=hlen;varoffset=rowoffset+len(direct);end=varoffset+len(variants)
 h=[MAGIC,ABI,n,len(variants),nb,rowoffset,varoffset,end,3,UNBOUND]
 v=h+direct+variants;assert len(v)==end
 # Prove direct table re-expands every old candidate hash reference and flags.
 for state,idx in enumerate(words[so:so+n]):
  prior=words[do+idx*6:do+idx*6+6];g0,b,prog=v[rowoffset+state*3:rowoffset+state*3+3]
  vi=b>>8;flags=b&255;g1=g0 if vi==NO_VARIANT else v[varoffset+vi]
  assert (g0,g1,flags,prog)==(prior[0],prior[1],prior[2],prior[5])
 raw2=encode(v);assert decode(raw2)==v
 height=math.ceil(len(v)/W);padding=W*height-len(v)
 a.out.mkdir(parents=True,exist_ok=False);(a.out/'state-direct.u24').write_bytes(raw2)
 Image.frombytes('RGB',(W,height),raw2+b'\0'*(padding*3)).save(a.out/'state-direct.png')
 assert Image.open(a.out/'state-direct.png').tobytes()[:len(raw2)]==raw2
 write(a.out/'state-metadata.json',{'registrySha256':reg['registrySha256'],'geometryBankSha256':reg['geometryBankSha256'],'states':cpu})
 report={'scope':'Direct dense native state candidate dispatch; each state keeps independent UNBOUND world program. Alternate seed sample sparse; no claims for unsampled seeds or contextual/native world rendering. CPU exact re-expansion and PNG roundtrip only.','registry_sha256':reg['registrySha256'],'geometry_bank_sha256':reg['geometryBankSha256'],'previous_table_sha256':receipt['table_sha256'],'native_states':n,'exact_state_candidate_rows':n,'variant_sample_rows':len(variants),'gpu_words_per_direct_state':3,'previous_u24_words':len(words),'direct_u24_words':len(v),'binary_bytes':len(raw2),'png_dimensions':[W,height],'rgba8_gpu_upper_bound_bytes':W*height*4,'reduction_vs_prior_u24_words':1-len(v)/len(words),'table_sha256':hashlib.sha256(raw2).hexdigest(),'world_programs_bound':0}
 write(a.out/'state-direct-receipt.json',report);print(json.dumps(report,indent=2))
if __name__=='__main__':main()
