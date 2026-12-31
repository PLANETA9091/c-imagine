#!/usr/bin/env python3
"""Single RGB24 lookup for all-known actual native base optical candidates.
Future incomplete/different contexts must use v1 or explicit world facts.
"""
import argparse,pathlib,math,hashlib,json
from PIL import Image
from emit_compact_ir import encode,decode
from compile_resource_ir import load,write
W=256
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('base',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 prior=load(a.base/'native-base-optical-receipt.json');raw=(a.base/'native-base-optical.u24').read_bytes();assert hashlib.sha256(raw).hexdigest()==prior['table_sha256']
 v=decode(raw);magic,abi,n,ns,ro,so,end,stride,baseonly,world=v[:10]
 assert (magic,abi,stride,baseonly,world)==(0xc14958,1,2,1,0) and n==prior['all_available_base_fields'] and ns<=2
 packed=[]
 for i in range(n):
  a0,a1=v[ro+i*2:ro+i*2+2];assert a1==4095 # eleven known base fields plus context-only marker
  light=a0&15;em=(a0>>4)&15;sh=(a0>>8)&255;flags=a0>>16;assert sh<ns and flags<256
  q=light|(em<<4)|(sh<<8)|(flags<<9)|(1<<17)
  assert (q&15,(q>>4)&15,(q>>8)&1,(q>>9)&255)==(light,em,sh,flags) and (q>>17)==1
  packed.append(q)
 hlen=10;row=hlen;shade=row+n;end2=shade+2*ns
 words=[magic,2,n,ns,row,shade,end2,1,1,0]+packed+v[so:end]
 assert len(words)==end2
 # Full actual prior re-expansion, all source values preserved.
 for i in range(n):
  q=words[row+i];orig=(q&15)|(((q>>4)&15)<<4)|(((q>>8)&1)<<8)|(((q>>9)&255)<<16);assert orig==v[ro+2*i]
 out=encode(words);height=math.ceil(len(words)/W)
 a.out.mkdir(parents=True,exist_ok=False);(a.out/'native-base-optical-packed.u24').write_bytes(out)
 Image.frombytes('RGB',(W,height),out+b'\0'*((W*height-len(words))*3)).save(a.out/'native-base-optical-packed.png')
 assert Image.open(a.out/'native-base-optical-packed.png').tobytes()[:len(out)]==out
 rec={'scope':'Bit exact base-state property candidates packed in one RGB24 lookup; ALL world contexts unbound, never infer isViewBlocking/solidRender/emissiveRendering.',
 'source_shape_sha':prior['source_shape_sha'],'registry_sha256':prior['registry_sha256'],'prior_sha256':prior['table_sha256'],
 'exact_state_rows':n,'native_base_shade_bits':prior['shade_float_bits'],'gpu_words_per_state':1,'previous_gpu_bytes':prior['gpu_bytes'],
 'gpu_bytes':W*height*4,'texture_dimensions':[W,height],'table_sha256':hashlib.sha256(out).hexdigest(),'world_context_bound':0}
 write(a.out/'native-base-optical-packed-receipt.json',rec);print(json.dumps(rec,indent=2))
if __name__=='__main__':main()
