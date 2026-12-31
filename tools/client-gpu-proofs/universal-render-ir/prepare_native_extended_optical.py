#!/usr/bin/env python3
"""Actual installed-source context fixture -> exact scene raw optical pages.
Preserve all source facts and separate source directional shade bits.
Source tesselated output is independent oracle, not transmitted final color.
"""
import argparse,pathlib,json,array,hashlib,collections
from compile_resource_ir import load,write,file_sha
from scene_optical_context_wire import source_cell,encode_cells,decode_pages
from compile_scene_optical_field import unpack
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 comp=load(a.source/'complete.json');assert comp['actualNativeSource']and comp['sourceRegistryVerified']and not comp['ownerWorldModified']and comp['captures']==4
 pal=load(a.palette);packet=pal['packetBytes'];rgb={i:v.to_bytes(3,'big')for i,v in zip(packet,pal['rgb'])};assert len(rgb)==192
 phases=['day','night','interior-dark','interior-torch'];dicts={};pages=bytearray();queries=array.array('f');expected=array.array('f');stats=[];n=0;registry=None;capture_files={}
 for phase in phases:
  f=a.source/(phase+'-native-context.json');x=load(f);capture_files[phase]=file_sha(f)
  if registry is None:registry=x['sourceRegistrySha256']
  assert registry==x['sourceRegistrySha256'] and x['capture']==phase and len(x['samples'])==6
  for i,s in enumerate(x['samples']):
   assert s['sourceEpoch']==x['sourceEpoch']and len(s['sourceOpticalContext'])==125
   offsets={}
   for row in s['sourceOpticalContext']:
    xyz=tuple(row['offset']);assert xyz not in offsets and all(-2<=v<=2 for v in xyz)
    q=row['facts'];offsets[xyz]=source_cell(q['nativeStatePlusOne'],q['sky'],q['block'],q['shadeBrightnessBits']&0xffffffff,q['lightBlock'],q['lightEmission'],q['flags'])
   cells=[offsets[x,y,z]for y in range(-2,3)for z in range(-2,3)for x in range(-2,3)]
   assert len(cells)==125
   # Two wire modes on SAME actual source context. Dictionary retention
   # scoped by source block position, not a per-mod or per-block renderer.
   for direct in (False,True):
    ps,d=encode_cells(cells,(5,5,5),i,packet,dicts.get(i),force_direct=direct)
    if not direct:dicts[i]=d
    assert decode_pages(ps,(5,5,5),i,packet)==cells and len(ps)==1
    page=ps[0];page_index=len(pages)//(128*128*3);pages.extend(b''.join(rgb[b]for b in page))
    for j,(a0,b,c) in enumerate(cells):
     # output exact word groups plus state/packed source light derived in GPU.
     # A,c <=32bit represented via RGBA32UI, no float rounding.
     queries.extend((page_index,i,j,0))
     expected.extend((a0,b,0,0)) # float exact for a0<=2^25 can lose one bit; use raw uint below instead
    stats.append({'phase':phase,'native_state':s['sourceState'],'source_position':s['sourcePosition'],'source_epoch':s['sourceEpoch'],
       'direct':direct,'stored_palette':len(d) if d is not None else None,'nonzero_block_cells':sum(unpack(c[0])[2]>0 for c in cells),
       'directional_shade':s['sourceDimensionShade'],'page_sha':hashlib.sha256(page).hexdigest()})
    n+=len(cells)
 # Rebuild exact RGBA32UI expectation (state+light packed can exceed float precision).
 out=array.array('I')
 for phase in phases:
  x=load(a.source/(phase+'-native-context.json'))
  for i,s in enumerate(x['samples']):
   mapping={tuple(row['offset']):row['facts']for row in s['sourceOpticalContext']}
   for direct in (False,True):
    for y in range(-2,3):
     for z in range(-2,3):
      for x0 in range(-2,3):
       q=mapping[x0,y,z];a0,b,c=source_cell(q['nativeStatePlusOne'],q['sky'],q['block'],q['shadeBrightnessBits']&0xffffffff,q['lightBlock'],q['lightEmission'],q['flags'])
       eff=0xffffffff if not(a0&0x1ffff)else (0xf000f0 if q['flags']&8 else (q['sky']<<20)|(max(q['block'],q['lightEmission'])<<4))
       out.extend((a0,b,c,eff))
 assert len(out)==n*4 and len(queries)==n*4
 a.out.mkdir(parents=True,exist_ok=False);(a.out/'pages.rgb').write_bytes(pages);(a.out/'queries.f32').write_bytes(queries.tobytes());(a.out/'expected.u32').write_bytes(out.tobytes());(a.out/'count.txt').write_text(str(n));(a.out/'pages.txt').write_text(str(len(stats)))
 rec={'scope':'Actual installed original source day/night/dark/torch fixture raw context, exact source-native state/sky/block/shade/emission/view/solid predicates in dictionary and direct map encoding, no final AO or raster proof.',
 'source_registry_sha':registry,'source_capture_sha':capture_files,'source_context_unique_cells':n//2,'cell_decodes':n,
 'nonzero_block_light_cells':sum(r['nonzero_block_cells']for r in stats if not r['direct']),'pages':len(stats),
 'max_retained_dictionary':max(r['stored_palette']or 0 for r in stats),'page_stats':stats,'palette_sha':file_sha(a.palette),'raw_pages_sha':hashlib.sha256(pages).hexdigest()}
 write(a.out/'extended-native-optical-receipt.json',rec);print(json.dumps({k:v for k,v in rec.items()if k!='page_stats'},indent=2))
if __name__=='__main__':main()
