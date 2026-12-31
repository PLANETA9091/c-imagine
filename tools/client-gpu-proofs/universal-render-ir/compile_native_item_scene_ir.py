#!/usr/bin/env python3
"""Original native dropped-item model/pose IR from genuine source renderer
captures. Immutable original ground mesh geometry, texture/material and model
state separate from actual native raw entity position/age/phase/light/count.
No per-frame vertex mesh in runtime payload, no invented source bob clock.
"""
import argparse,json,pathlib,struct,hashlib,collections
from PIL import Image
from compile_native_context_quad_programs import local_uv,f,bits
def sha(x):return hashlib.sha256(x).hexdigest()
def decode_vertexs(path,mesh):
 data=path.read_bytes();assert sha(data)==mesh['sha256'] and len(data)==mesh['vertexCount']*36 and mesh['stride']==36
 return [struct.unpack('<9I',data[i:i+36])for i in range(0,len(data),36)]
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('source',type=pathlib.Path);ap.add_argument('out',type=pathlib.Path);a=ap.parse_args()
 proof=json.loads((a.source/'actual-native-item-compact-pose-proof.json').read_text());assert proof['actualRendererRecompositionMeaningfulAttributeByteExactRows']==48 and proof['actualNativeMthLutBobSpinRowsExact']==48
 rows=json.loads((a.source/'actual-source-item-frames.json').read_text());assert len(rows)==48
 textures={};programs={};instances=[];copy_offsets={};model_sources={};totalvertices=0;native_passes={}
 for n,r in enumerate(rows):
  if 'actualSourceBakedModelPasses' in r:native_passes[r['nativeEntityUuid']]=r['actualSourceBakedModelPasses']
  passes=native_passes[r['nativeEntityUuid']]
  assert not r['nativeCustomModelRenderer'] and r['nativeModelClass']==r['actualNativeGroundModelClass'] and len(r['actualNativeSingleGroundMesh'])==len(passes)==1
  assert r['nativeRenderedCopies']==len(r['nativeStaticCopyOffsetBits'])
  # Actual source vertex colors and original local ground transform captured
  # at native source renderer; light UV2 is explicitly NOT immutable geometry.
  m=r['actualNativeSingleGroundMesh'][0];v=decode_vertexs(a.source/m['meshFile'],m);assert len(v)%4==0;totalvertices+=len(v)
  p=passes[0];q=p['sourceQuads'];assert len(q)*4==len(v)
  geom=[]
  for j,quad in enumerate(q):
   h=quad['sourceOriginalNativeImageSha256'];name=quad['sourceSprite'];bounds=quad['sourceAtlasBoundsBits']
   candidates=[p for p in (a.source/'sprites').glob('*.png')if sha(p.read_bytes())==h];assert len(candidates)==1,(name,h,candidates)
   assert sha(candidates[0].read_bytes())==h
   with Image.open(candidates[0])as im:decoded=im.convert('RGBA');tex=decoded.tobytes()
   # Actual item source sprite dimensions are independently captured source NativeImage metadata.
   meta=next(s for s in proof['actualOriginalNativeSprites']if s['sourceSprite']==name)
   w,hg=meta['sourceOriginalSheetWidth'],meta['sourceOriginalSheetHeight'];assert len(tex)==w*hg*4
   textures.setdefault(h,{'name':name,'width':w,'height':hg,'nativePNGOriginalSha':h,'nativeDecodedRGBAHash':sha(tex),'nativePNGFile':candidates[0].name})
   for k in range(4):
    row=v[j*4+k];assert row[7]==r['actualClientPackedLight'],'native item light must be independently provided raw'
    # Actual source shader input UV0 must map to exact immutable source sprite.
    uv=local_uv(row[4],row[5],bounds);assert all(0<=f(x)<=1 for x in uv)
    assert row[6]==0x000a0000,'admit default original overlay only'
    # Position and baked/tint color are original native local model attrs, with
    # low24 true normal; unused byte35 padding deliberately excluded.
    geom.append((h,*row[:4],*uv,row[8]&0xffffff))
  key=sha(json.dumps(geom,separators=(',',':')).encode())
  model_binding=(r['sourceItemId'],r['nativeModelClass'],r['nativeModelGui3d'],r['nativeModelUsesBlockLight'],tuple(r['actualNativeGroundMatrixF32Bits']),tuple(r['actualNativeGroundNormalF32Bits']))
  program_key=sha(json.dumps([key,model_binding],separators=(',',':')).encode())
  programs.setdefault(program_key,{'geometryHash':key,'sourceItemId':r['sourceItemId'],'nativeModelClass':r['nativeModelClass'],'nativeRenderLayer':m['renderType'].split(':CompositeState',1)[0].split('[',1)[1] if '['in m['renderType']else m['renderType'],'nativeModelGui3d':r['nativeModelGui3d'],'nativeModelUsesBlockLight':r['nativeModelUsesBlockLight'],'sourceGroundMatrixF32Bits':r['actualNativeGroundMatrixF32Bits'],'sourceGroundNormalF32Bits':r['actualNativeGroundNormalF32Bits'],'sourceGroundScaleF32Bits':r['nativeGroundTransform']['scaleBits'],'sourceOriginalVertexAttributes':geom})
  assert programs[program_key]['sourceOriginalVertexAttributes']==geom
  offkey=sha(json.dumps(r['nativeStaticCopyOffsetBits'],separators=(',',':')).encode());copy_offsets.setdefault(offkey,r['nativeStaticCopyOffsetBits'])
  # Actual entity authority: no final per-frame transformed vertices.
  instances.append({'sourceLifetime':r['sourceLifetime'],'sourceEntityUUID':r['nativeEntityUuid'],'sourceItemKey':r['sourceItemId'],'originalStackNbt':r['sourceStackNbt'],'sourceNativeModelSeed':r['nativeSeed'],'sourceProgram':program_key,'staticCopyOffsetKey':offkey,'sourceNativeCopyCount':r['nativeRenderedCopies'],'sourceStackCount':r['actualClientStackCount'],'sourceClientAge':r['actualClientAge'],'sourceClientGameTime':r['sourceClientGameTime'],'sourcePartialTickBits':r['actualNativePartialBits'],'sourceClientBobOffsBits':r['actualNativeBobOffsBits'],'sourceCurrentPosition':r['actualClientPos'],'sourcePreviousPosition':r['actualClientOldPos'],'sourcePackedLight':r['actualClientPackedLight'],'sourceShouldBob':r['nativeShouldBobAsEntity'],'sourceShouldSpread':r['nativeShouldSpreadAsEntity']})
  model_sources.setdefault(r['sourceItemId'],set()).add(program_key)
 a.out.mkdir(parents=True,exist_ok=False)
 # Data stays private. Copy exact original source native Mth LUT for client
 # bob/rotation recipe, no final source poses or computed source palette.
 lut=(a.source/'native-mth-sine-table.f32le').read_bytes();assert sha(lut)==proof['actualOriginalNativeMthLutSha256'];(a.out/'native-mth-sine-table.f32le').write_bytes(lut)
 (a.out/'item-programs.json').write_text(json.dumps(programs,separators=(',',':')))
 (a.out/'item-raw-entities.json').write_text(json.dumps(instances,separators=(',',':')))
 (a.out/'item-static-copy-offsets.json').write_text(json.dumps(copy_offsets,separators=(',',':')))
 (a.out/'source-textures.json').write_text(json.dumps(textures,separators=(',',':')))
 report={'scope':'Actual source original dropped-item ground model native vertex program, exact source texture coordinate/material, immutable source stack copy offset table, actual source raw client pose inputs. Native item pipeline/target shader not yet rendered.','source_native_rows':len(rows),'source_native_single_model_vertex_occurrences':totalvertices,'unique_native_ground_programs':len(programs),'item_programs':{k:len(v)for k,v in model_sources.items()},'unique_source_textures':len(textures),'unique_static_copy_offset_profiles':len(copy_offsets),'native_sine_lut_entries':len(lut)//4,'source_frame_meshes_in_runtime':0,'raw_entity_rows':len(instances),'source_native_registry_sha':json.loads((a.source/'registry-verified.json').read_text())}
 (a.out/'proof.json').write_text(json.dumps(report,indent=2));print(json.dumps(report,indent=2))
if __name__=='__main__':main()
