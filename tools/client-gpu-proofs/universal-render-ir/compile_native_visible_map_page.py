#!/usr/bin/env python3
"""Generic native raw map visual page for captured source contextual model.
Actual raw extended optical context, original baked quad descriptors and
original native static sprite RGBA; NO final source color/UV2/frame pixels.
Cache immutable geometry/material words across state/light updates. Source
visible context program selection and current authority explicit, no per-mod code.
"""
import argparse,pathlib,json,math,hashlib,struct,collections
from PIL import Image
from compile_resource_ir import load,write,file_sha
from compile_native_context_quad_programs import local_uv,FACES,BUCKETS,LAYERS
from scene_optical_context_wire import source_cell,encode_cells,decode_pages
from compile_scene_optical_field import word,checksum,BASE
from resolve_native_atlas_uv import AtlasResolver
MAGIC=0x43494d56;ABI=1;HDR=2688;QOFFSET=2816;QWORDS=48;MWORDS=6;POSE_OFFSET=16000
def U(x):return x&0xffffffff
def align128(v):return (v+127)&~127
def rgbword(seq):return int.from_bytes(bytes(seq),'little')
def sha(b):return hashlib.sha256(b).hexdigest()
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('context',type=pathlib.Path);p.add_argument('base_bank',type=pathlib.Path);p.add_argument('native_atlas',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--phases',nargs='+',default=['day','night','interior-dark','interior-torch']);p.add_argument('--samples',nargs='+',type=int);p.add_argument('--include-neighbors',action='store_true');p.add_argument('--allow-variants',action='store_true');a=p.parse_args()
 comp=load(a.source/'complete.json');assert comp['actualNativeSource']and comp['sourceRegistryVerified']and not comp['ownerWorldModified']
 manifest=load(a.base_bank/'manifest.json');sprites={r['name']:r for r in load(a.base_bank/'sprites.json')}
 resolver=AtlasResolver(a.native_atlas,sprites)
 ctx=load(a.context/'contextual-bindings-unbound.json');ctxprograms=load(a.context/'contextual-programs.json')
 ctxindex=collections.defaultdict(list)
 for r in ctx:ctxindex[(r['capture'],tuple(r['sourcePosition']),r['sourceState'])].append(r)
 pal=load(a.palette);packet=pal['packetBytes'];assert pal['actualStockMapPatchCodec'] and len(set(packet))==BASE;inverse={x:i for i,x in enumerate(packet)}
 stable_dicts={};receipt=[];stable_geo={};max_used=0;allq=0
 a.out.mkdir(parents=True,exist_ok=False)
 for phase in a.phases:
  f=a.source/(phase+'-native-context.json');cap=load(f);assert cap['sourceRegistrySha256']==manifest['nativeRegistry']
  source_hash=file_sha(f)
  for sample_id,s in enumerate(cap['samples']+(cap.get('vanillaNeighborSamples',[])if a.include_neighbors else [])):
   if a.samples is not None and sample_id not in a.samples:continue
   assert len(s['sourceLayers'])>=1 and len(s['sourceOpticalContext'])==125
   identity=sample_id;fields={tuple(r['offset']):r['facts']for r in s['sourceOpticalContext']}
   cells=[]
   for y in range(-2,3):
    for z in range(-2,3):
     for x in range(-2,3):
      r=fields[x,y,z];cells.append(source_cell(r['nativeStatePlusOne'],r['sky'],r['block'],U(r['shadeBrightnessBits']),r['lightBlock'],r['lightEmission'],r['flags']))
   pages,d=encode_cells(cells,(5,5,5),identity,packet,stable_dicts.get(identity))
   assert len(pages)==1 and decode_pages(pages,(5,5,5),identity,packet)==cells
   stable_dicts[identity]=d
   page=[inverse[x]for x in pages[0]];assert not any(page[HDR:]),'optical page overlaps immutable geometry area'
   # Original layer-specific source AO/flags preserved in each native quad.
   qlayers=[(l,q)for l in s['sourceLayers']for q in l['sourceBakedQuads']]
   qs=[q for _,q in qlayers];assert len(qs)>0
   center=fields[0,0,0]
   resolved=[resolver.resolve(q)for q in qs];names=sorted({r[0]for r in resolved});matid={v:i for i,v in enumerate(names)}
   material_table=[];material_pixels=[];quadwords=[]
   mtable=align128(QOFFSET+len(qs)*QWORDS*5);pixoff=align128(mtable+len(names)*MWORDS*5)
   for key in names:
    slot,w,h,data=resolver.material(key)
    opaque=all(v==255 for v in data[3::4])
    material_table.extend((slot,w,h,pixoff+len(material_pixels),int(opaque),int(sha(data)[:8],16)))
    material_pixels.extend(v for k in range(0,len(data),4)for v in word(rgbword(data[k:k+4])))
   for i,(l,q) in enumerate(qlayers):
    layer=LAYERS.index(l['layer'].split('[',1)[1].split(':',1)[0])
    ao=l['sourceGlobalAO'] and (l['modelAmbientTriState']=='TRUE' or l['modelAmbientTriState']=='DEFAULT' and center['lightEmission']==0)
    face=FACES.index(q['face']);bucket=-1 if q['bucket']=='unculled'else FACES.index(q['bucket'])
    source_shade=U(s['sourceDimensionShade']['shadedF32Bits'if q['shade']else'unshadedF32Bits'][face])
    flags=int(ao)|int(q['quadHasAO'])<<1|int(bucket>=0)<<2|(bucket+1)<<8
    raw=q['rawPackedVertices'];assert len(raw)==32
    rows=[identity,face,source_shade,flags]
    for v in range(4):rows.extend(U(z)for z in raw[v*8:v*8+4])
    rows.extend(U(raw[v*8+6])for v in range(4))
    tint=q['tintRGB'];rows.extend(((tint>>16)&255,(tint>>8)&255,tint&255,layer))
    rows.extend((q['flatCenterStateEmissionAtSample'],int(q['flatCenterStateEmissiveAtSample']),q['flatAdjacentCenterStateEmissionAtSample'],int(q['flatAdjacentCenterStateEmissiveAtSample'])))
    for uv in resolved[i][1]:rows.extend(uv)
    rows.extend(U(raw[v*8+7])for v in range(4))
    rows.extend((matid[resolved[i][0]],i,U(q['tintIndex'])))
    assert len(rows)==47
    quadwords.extend(rows+[checksum(rows)])
   assert len(quadwords)==len(qs)*QWORDS and len(material_table)==len(names)*MWORDS
   end=pixoff+len(material_pixels);assert end<=POSE_OFFSET
   programs=ctxindex[phase,tuple(s['sourcePosition']),s['sourceState']]
   assert len(programs)==len(s['sourceLayers'])
   ordered=[r['visibleProgram']for r in programs]
   program=ordered[0] if len(ordered)==1 else sha(''.join(ordered).encode())
   hex32=lambda text,i:int(text[i*8:(i+1)*8],16)
   hdr=[MAGIC,ABI,identity,len(qs),QOFFSET,QWORDS,len(names),mtable,MWORDS,pixoff,s['sourceEpoch']&0xffffffff,s['sourceNativeId'],
        *map(U,s['sourcePosition']),0,hex32(program,0),hex32(program,1),hex32(manifest['files']['geometry.u24'],0),hex32(source_hash,0),
        hex32(source_hash,1),end,1]
   assert len(hdr)==23
   header=[v for x in hdr+[checksum(hdr)]for v in word(x)];assert len(header)==120
   page[HDR:HDR+len(header)]=header
   qsyms=[v for x in quadwords for v in word(x)]
   msyms=[v for x in material_table for v in word(x)]
   page[QOFFSET:QOFFSET+len(qsyms)]=qsyms
   page[mtable:mtable+len(msyms)]=msyms
   page[pixoff:end]=material_pixels
   assert len(page)==16384
   encoded=bytes(packet[x]for x in page)
   # Independent native palette symbol decoder checks raw page data.
   def read_word(off):
    x=0
    for v in encoded[off:off+5]:x=x*BASE+inverse[v]
    assert x<=0xffffffff;return x
   assert [read_word(HDR+5*j)for j in range(24)]==hdr+[checksum(hdr)]
   assert [read_word(QOFFSET+5*j)for j in range(len(quadwords))]==quadwords
   assert [read_word(mtable+5*j)for j in range(len(material_table))]==material_table
   # Only phase header and raw source context may change on lighting phase.
   geo=encoded[QOFFSET:end]
   if sample_id in stable_geo and not a.allow_variants:assert geo==stable_geo[sample_id], 'source actual geometry/tint data differs across lighting cases; context revision needed'
   else:stable_geo.setdefault(sample_id,geo)
   max_used=max(max_used,end);allq+=len(qs)
   filename=f'{phase}-sample{sample_id}.map';(a.out/filename).write_bytes(encoded)
   receipt.append({'capture':phase,'sample':sample_id,'source_state':s['sourceState'],'source_position':s['sourcePosition'],'source_epoch':s['sourceEpoch'],
    'quad_count':len(qs),'material_count':len(names),'material_names':[key[0]for key in names],'source_material_bindings':[r[2]for r in resolved],'material_table_offset':mtable,'material_pixel_offset':pixoff,'used_end':end,
    'source_program_hash':program,'raw_native_context_SHA':source_hash,'page_sha256':sha(encoded),'immutable_geometry_material_sha256':sha(geo)})
 rec={'scope':'Actual source contextual visible original BakedQuad data, raw source optical context and original static RGBA materials in native map page. Client calculations/render not yet measured. Current source program selection explicit; no arbitrary world parity.',
 'header_offset':HDR,'quad_offset':QOFFSET,'quad_words':QWORDS,'material_words':MWORDS,'pose_offset_reserved':POSE_OFFSET,'pages':len(receipt),'actual_source_quad_occurrences':allq,
 'stable_geometry_across_light_phases':None if a.allow_variants else len(stable_geo),'allow_context_variants':a.allow_variants,'max_used_symbols':max_used,'native_map_capacity':16384,'raw_bytes_per_map':16384,'palette_sha':file_sha(a.palette),'scene_pose':'static source position, dynamic pose row reserved and not admitted',
 'effective_atlas_uv_bindings':resolver.resolved,'relocated_native_uv_bindings':resolver.relocated,'texel_sample_controls':resolver.sample_controls,'page_receipts':receipt}
 write(a.out/'visible-map-page-receipt.json',rec);print(json.dumps({k:v for k,v in rec.items()if k!='page_receipts'},indent=2))
if __name__=='__main__':main()
