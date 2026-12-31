#!/usr/bin/env python3
"""Automatic original contextual visible-quad program capture/compaction.
No block/mod-specific geometry logic. Native source vertex layout, sprite
identity, original atlas-local UV roundtrip, source face bucket/shade/per-quad AO.
Final submitted world RGBA+UV2 are deliberately NOT geometry-program inputs.
Original context activation must be proved; partial visible layer not whole
model parity. Missing/unrelocatable sprite/UV refuses explicitly.
"""
import argparse,pathlib,json,math,struct,hashlib,collections,re
from compile_resource_ir import load,write,file_sha
F=struct.Struct('<f');I=struct.Struct('<I');Q=struct.Struct('>I4Bi36I')
FACES=('down','up','north','south','west','east');BUCKETS=('unculled',*FACES);LAYERS=('solid','cutout','cutout_mipped','translucent')
def f(v):return F.unpack(I.pack(v&0xffffffff))[0]
def bits(x):return I.unpack(F.pack(x))[0]
def f32(x):return F.unpack(F.pack(x))[0]
def local_uv(u,v,bounds):
 x,y,X,Y=map(f,bounds);du,dv=f32(X-x),f32(Y-y)
 assert du>0 and dv>0
 lu=bits(f32(f32(f(u)-x)/du));lv=bits(f32(f32(f(v)-y)/dv))
 assert (bits(f32(f32(f(lu)*du)+x)),bits(f32(f32(f(lv)*dv)+y)))==(u&0xffffffff,v&0xffffffff),'unrelocatable native UV'
 return lu,lv
def geomkey(sprite,bucket,face,layer,shade,tint,bounds,vertices):
 assert len(vertices)==32 and len(bounds)==4
 src=[sprite,bucket,face,layer,shade,tint]
 for i in range(4):
  x,y,z,c,u,v,light,n=[v&0xffffffff for v in vertices[i*8:i*8+8]]
  lu,lv=local_uv(u,v,bounds);src.extend((x,y,z,c,lu,lv,light,n))
 return tuple(src)
def keyhash(q):return hashlib.sha256(struct.pack('<6i32I',*q)).hexdigest()
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('base_bank',type=pathlib.Path);p.add_argument('base_raw',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--phases',nargs='+',default=['day','night','interior-dark','interior-torch']);p.add_argument('--samples',nargs='+',type=int);p.add_argument('--include-neighbors',action='store_true');a=p.parse_args()
 comp=load(a.source/'complete.json');assert comp['actualNativeSource']and comp['sourceRegistryVerified']and not comp['ownerWorldModified']
 manifest=load(a.base_bank/'manifest.json');sprites=load(a.base_bank/'sprites.json');assert file_sha(a.base_bank/'sprites.json')==manifest['files']['sprites.json']
 byname={s['name']:s for s in sprites};source_sprite_ids={s['nativeSpriteId']for s in sprites}
 program_data={};keys={};contexts=[];crosswalk=collections.Counter();n=0;refused=[];statesets=collections.defaultdict(set);tints=collections.Counter()
 for phase in a.phases:
  f0=a.source/(phase+'-native-context.json');x=load(f0);assert x['sourceRegistrySha256']==manifest['nativeRegistry']
  for sample_id,s in enumerate(x['samples']+(x.get('vanillaNeighborSamples',[])if a.include_neighbors else [])):
   if a.samples is not None and sample_id not in a.samples:continue
   for l in s['sourceLayers']:
    mt=re.match(r'RenderType\[([a-z_]+):',l['layer']);assert mt
    layer=LAYERS.index(mt.group(1));quadseq=[];valid=True;tintinputs=[]
    for q in l['sourceBakedQuads']:
     try:
      sprite=byname[q['sprite']];key=geomkey(sprite['nativeSpriteId'],BUCKETS.index(q['bucket']),FACES.index(q['face']),layer,int(q['shade']),q['tintIndex'],q['atlasBoundsBits'],q['rawPackedVertices'])
     except (AssertionError,KeyError,ValueError) as e:
      refused.append({'source':phase,'state':s['sourceState'],'reason':str(e)});valid=False;break
     kh=keyhash(key);keys.setdefault(kh,key);assert keys[kh]==key
     # Per-quad native AO sidecar essential for source-light lowering.
     quadseq.append((kh,bool(q['quadHasAO'])))
     tintinputs.append(q['tintRGB']);tints.update([str(q['tintRGB'])]);n+=1
    if not valid:continue
    material_program={'layer':layer,'source_model':l['sourceNativeModel'],'modelAmbientTriState':l['modelAmbientTriState'],
       'modelAmbientOcclusion':bool(l['modelAmbientOcclusion']),'visibleOnly':True,'orderedQuadPrograms':quadseq}
    ph=hashlib.sha256(json.dumps(material_program,sort_keys=True,separators=(',',':')).encode()).hexdigest()
    program_data.setdefault(ph,material_program);statesets[s['sourceState']].add(ph)
    contexts.append({'capture':phase,'sample':sample_id,'layer':layer,'sourceState':s['sourceState'],'sourceNativeId':s['sourceNativeId'],'sourcePosition':s['sourcePosition'],
      'sourceEpoch':s['sourceEpoch'],'sourceSeed':l['sourceSeed'],'sourceContextSHA':file_sha(f0),'visibleProgram':ph,'sourceTintRGB':tintinputs,
      'world_binding':'UNBOUND actual context variant program not automatically selected yet'})
 # Exact base payload match ignoring source per-quad AO (not in old base schema).
 raw=(a.base_raw/'quad-raw.bin').read_bytes();assert hashlib.sha256(raw).hexdigest()==manifest['sourceReceipt']['quad-raw.bin']
 # Normalize actual source base relative UV using same exact rational float recipe.
 # Filter by source sprite and face/layer/tint before full conversion.
 key_prefix={v[:6] for v in keys.values()};match={}
 for idx,r in enumerate(Q.iter_unpack(raw)):
  prefix=r[:6]
  if prefix not in key_prefix:continue
  key=geomkey(*prefix,r[6:10],r[10:])
  kh=keyhash(key)
  if kh in keys and key==keys[kh]:match.setdefault(kh,idx)
 for c in contexts:
  row=program_data[c['visibleProgram']]
  crosswalk['source_visible_quad_occurrences']+=len(row['orderedQuadPrograms'])
  crosswalk['reusable_existing_geometry_payload_occurrences']+=sum(k in match for k,_ in row['orderedQuadPrograms'])
  crosswalk['new_geometry_payload_occurrences']+=sum(k not in match for k,_ in row['orderedQuadPrograms'])
 # Store own typed original source data only private; final shade/UV2 not included.
 a.out.mkdir(parents=True,exist_ok=False)
 write(a.out/'contextual-programs.json',program_data);write(a.out/'contextual-quad-payloads.json',{k:{'payload':v,'reusedExistingBaseQuad':match.get(k)}for k,v in keys.items()});write(a.out/'contextual-bindings-unbound.json',contexts)
 rec={'scope':'Actual original contextual visible quad programs extracted automatically; no final world lighting stored, no automatic source context rule/scene runtime binding claim.',
 'source_original_registry':manifest['nativeRegistry'],'source_capture_count':len(a.phases),'actual_layer_contexts_admitted':len(contexts),'refused_contexts':refused,
 'unique_contextual_quad_payloads':len(keys),'existing_base_quad_payloads_reused':len(match),'new_unique_quad_payloads':len(keys)-len(match),
 'unique_contextual_visible_programs':len(program_data),'source_state_program_counts':{k:len(v)for k,v in statesets.items()},
 'all_context_tint_inputs':dict(tints),'source_occurrences':dict(crosswalk),'source_geometry_manifest_sha':file_sha(a.base_bank/'manifest.json')}
 write(a.out/'contextual-program-receipt.json',rec);print(json.dumps(rec,indent=2))
if __name__=='__main__':main()
