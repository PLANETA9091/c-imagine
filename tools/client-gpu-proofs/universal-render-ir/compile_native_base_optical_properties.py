#!/usr/bin/env python3
"""Compact native base-state optical property candidates from original source.
Source context is EmptyBlockGetter.ZERO only. No guessed viewBlocking,
solidRender or emissive predicate; actual world-dependent facts must be
captured/admitted separately before use by client AO.
"""
import argparse,pathlib,json,math,hashlib,collections,struct,array
from PIL import Image
from compile_resource_ir import load,write,file_sha
from emit_compact_ir import encode,decode
W=256
BOOL=('fullCollision','canOcclude','useShapeForLightOcclusion','propagatesSkylight','hasFluid','blockEntity','hasOffsetFunction','air')
FIELDS=('lightBlock','lightEmission','shadeBrightnessBits')+BOOL
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('state_metadata',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 meta=load(a.state_metadata/'state-metadata.json');n=len(meta['states']);rows=[];shade=set();counts=collections.Counter();header=None;end=None
 with (a.source/'state-shapes.jsonl').open() as f:
  for line in f:
   r=json.loads(line)
   if r['type']=='open':header=r;assert r['registrySha256']==meta['registrySha256'] and r['context'].startswith('EmptyBlockGetter')
   elif r['type']=='end':end=r
   else:
    assert r['nativeId']==len(rows) and r['canonical']==meta['states'][len(rows)]['canonical']
    present=[k for k in FIELDS if k in r and k not in r.get('gaps',{})]
    for k in present:counts[k]+=1
    if 'shadeBrightnessBits'in present:shade.add(r['shadeBrightnessBits']&0xffffffff)
    rows.append((r,present))
 assert len(rows)==n==header['count'] and end
 shade=sorted(shade);assert len(shade)<255;slots={v:i for i,v in enumerate(shade)}
 words=[];all_fields=0
 for r,present in rows:
  flags=sum(int(r[k])<<i for i,k in enumerate(BOOL) if k in present)
  assert all(type(r[k]) is bool for k in BOOL if k in present)
  light=r['lightBlock'] if 'lightBlock'in present else 0
  emission=r['lightEmission'] if 'lightEmission'in present else 0
  sh=slots[r['shadeBrightnessBits']&0xffffffff] if 'shadeBrightnessBits'in present else 255
  # Exact source values observed; unsupported light blocking out of nibble refuses.
  assert 0<=light<=15 and 0<=emission<=15
  mask=sum(1<<i for i,k in enumerate(FIELDS) if k in present);all_fields+=mask==(1<<len(FIELDS))-1
  # bit11 marks base-only, context certification false. isSolidRender,
  # isViewBlocking, emissiveRendering all absent, never inferred.
  words.extend((light|(emission<<4)|(sh<<8)|(flags<<16),mask|(1<<11)))
 hlen=10;rowo=hlen;so=rowo+2*n;finish=so+len(shade)*2;data=[0xc14958,1,n,len(shade),rowo,so,finish,2,1,0]+words
 for v in shade:data.extend((v&0xffffff,v>>24))
 assert len(data)==finish
 for i,(r,present) in enumerate(rows):
  a0,a1=data[rowo+2*i:rowo+2*i+2];mask=a1&2047
  assert bool(a1&(1<<11)) and not (a1>>12)
  for j,k in enumerate(FIELDS):
   assert bool(mask&(1<<j))==(k in present)
   if k not in present:continue
   if k=='lightBlock':got=a0&15
   elif k=='lightEmission':got=(a0>>4)&15
   elif k=='shadeBrightnessBits':s=(a0>>8)&255;got=data[so+2*s]|data[so+2*s+1]<<24;assert got==r[k]&0xffffffff;continue
   else:got=bool(a0&(1<<(16+BOOL.index(k))))
   assert got==r[k]
 raw=encode(data);assert decode(raw)==data
 h=math.ceil(len(data)/W);a.out.mkdir(parents=True,exist_ok=False);(a.out/'native-base-optical.u24').write_bytes(raw)
 Image.frombytes('RGB',(W,h),raw+b'\0'*((W*h-len(data))*3)).save(a.out/'native-base-optical.png')
 assert Image.open(a.out/'native-base-optical.png').tobytes()[:len(raw)]==raw
 rec={'scope':'Actual original native EmptyBlockGetter.ZERO base optical candidates; ALL context unbound; solidRender/viewBlocking/emissiveRendering unknown, no world AO/render claim.',
 'source_shape_sha':file_sha(a.source/'state-shapes.jsonl'),'registry_sha256':header['registrySha256'],'actual_native_states':n,'all_available_base_fields':all_fields,'exact_fields':dict(counts),
 'shade_float_bits':shade,'shade_values':[struct.unpack('<f',struct.pack('<I',v))[0]for v in shade],
 'world_context_bound':0,'unbound_fields':['isSolidRender','isViewBlocking','emissiveRendering'],'gpu_words_per_state':2,'gpu_bytes':W*h*4,'texture_dimensions':[W,h],
 'table_sha256':hashlib.sha256(raw).hexdigest()}
 write(a.out/'native-base-optical-receipt.json',rec);print(json.dumps(rec,indent=2))
if __name__=='__main__':main()
