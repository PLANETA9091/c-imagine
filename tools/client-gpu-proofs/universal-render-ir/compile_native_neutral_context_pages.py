#!/usr/bin/env python3
"""Build original static neutral base program with actual raw source edit
contexts and source-compiled dynamic face selector + lossless full material.
No source preselected contextual output or geometry replay is in the page.
Source original model/binding is actual native captured neutral geometry; the
native caller output remains an independent oracle. Generic descriptor ABI.
"""
import argparse,json,pathlib,hashlib,struct
from PIL import Image
from compile_native_context_quad_programs import Q,local_uv,f,bits
from compile_scene_optical_field import BASE,word,checksum
from compile_native_visible_map_page import HDR,QOFFSET,QWORDS,align128

def sha(b):return hashlib.sha256(b).hexdigest()
def main():
 ap=argparse.ArgumentParser(description=__doc__)
 for name in ('source_pages','source_capture','base_raw','base_bank','atlas','palette','binding','selector','compressed','out'):ap.add_argument(name,type=pathlib.Path)
 ap.add_argument('--sample',type=int,required=True);a=ap.parse_args()
 src=json.loads((a.source_pages/'visible-map-page-receipt.json').read_text());binding=json.loads(a.binding.read_text());bm=json.loads((a.base_bank/'manifest.json').read_text());base=(a.base_raw/'quad-raw.bin').read_bytes();assert sha(base)==bm['sourceReceipt']['quad-raw.bin']
 sprites={r['nativeSpriteId']:r for r in json.loads((a.base_bank/'sprites.json').read_text())}
 pal=json.loads(a.palette.read_text());packet=pal['packetBytes'];inv={v:i for i,v in enumerate(packet)}
 assert sha(a.palette.read_bytes())==src['palette_sha']
 def read(b,off,n=5):
  x=0
  for v in b[off:off+n]:x=x*BASE+inv[v]
  return x
 def put(page,off,words):page[off:off+5*len(words)]=bytes(packet[v]for w in words for v in word(w))
 rawquads=[Q.unpack_from(base,i*Q.size)for i in binding['sourceBaseQuadProgramIds']]
 assert all(r[0]in binding['sourceOriginalSpriteIds']for r in rawquads)
 # Source binding currently full neutral original model with one original
 # texture/material. Future multiple source material programs should provide
 # an explicit per-quad immutable source material assignment.
 assert len({r[0]for r in rawquads})==1
 sprite=sprites[rawquads[0][0]];path=a.atlas/'sprites'/(sprite['nativeSheetSha256']+'.png');assert sha(path.read_bytes())==sprite['nativeSheetSha256']
 with Image.open(path)as im:
  im=im.convert('RGBA');w,h=im.size;rgba=im.tobytes()
 assert sha(rgba)==sprite['nativeDecodedRGBAHash']
 a.out.mkdir(parents=True,exist_ok=False);receipts=[];static=None
 for p in src['page_receipts']:
  if p['sample']!=a.sample:continue
  phase=p['capture'];old=(a.source_pages/f'{phase}-sample{a.sample}.map').read_bytes();assert sha(old)==p['page_sha256']
  cap=json.loads((a.source_capture/(phase+'-native-context.json')).read_text());s=cap['samples'][a.sample];assert s['sourceNativeId']==binding['sourceCenterNativeId']
  assert tuple(s['sourcePosition'])==tuple(p['source_position']) and len(s['sourceLayers'])==1
  l=s['sourceLayers'][0];center=next(x['facts']for x in s['sourceOpticalContext']if x['offset']==[0,0,0])
  observed={q['face']:q for q in l['sourceBakedQuads']}
  # For original source branch, actual contextual source q observations
  # independently confirm identical raw original non-UV geometry. Original
  # hidden q is kept neutral and cannot contribute unless source rule admits.
  from compile_native_context_quad_programs import FACES
  modelAO=l['sourceGlobalAO'] and (l['modelAmbientTriState']=='TRUE' or l['modelAmbientTriState']=='DEFAULT' and center['lightEmission']==0)
  assert all(q['quadHasAO'] for q in l['sourceBakedQuads']) and modelAO
  rows=[]
  for i,q in enumerate(rawquads):
   native,bucket,face,layer,shade,tint=q[:6];b=q[6:10];verts=q[10:];assert bucket==face+1 and layer==0 and tint==-1
   original=observed.get(FACES[face])
   if original:
    actual=[v&0xffffffff for v in original['rawPackedVertices']]
    assert all(verts[k]==actual[k]for k in range(32)if k%8 not in (4,5))
   flags=int(modelAO)|2|4|(bucket<<8)
   srcshade=s['sourceDimensionShade']['shadedF32Bits'if shade else'unshadedF32Bits'][face]&0xffffffff
   header=[a.sample,face,srcshade,flags]
   for j in range(4):header.extend(verts[8*j:8*j+4])
   header.extend(verts[8*j+6]for j in range(4));header.extend((255,255,255,layer))
   assert center['lightEmission']==0 and not(center['flags']&8)
   header.extend((0,0,0,0))
   for j in range(4):header.extend(local_uv(verts[8*j+4],verts[8*j+5],b))
   header.extend(verts[8*j+7]for j in range(4));header.extend((0,i,tint&0xffffffff));assert len(header)==47
   rows.extend(header+[checksum(header)])
  qn=len(rawquads);mt=align128(QOFFSET+qn*QWORDS*5);pix=align128(mt+30);end=pix+len(rgba)//4*5
  mat=[sprite['denseSlot'],w,h,pix,int(all(x==255 for x in rgba[3::4])),int(sha(rgba)[:8],16)]
  h0=[read(old,HDR+5*i)for i in range(24)]
  assert h0[1]==2 and h0[23]==checksum(h0[:23])
  h0[1]=1;h0[3]=qn;h0[6]=1;h0[7]=mt;h0[9]=pix;h0[16]=int(binding['sourceBaseGeometrySha256'][:8],16);h0[17]=int(binding['sourceBaseGeometrySha256'][8:16],16);h0[21]=end;h0[22]=1;h0[23]=checksum(h0[:23])
  page=bytearray(old[:HDR]+bytes([packet[0]])*(16384-HDR))
  put(page,HDR,h0);put(page,QOFFSET,rows);put(page,mt,mat);put(page,pix,[int.from_bytes(rgba[k:k+4],'little')for k in range(0,len(rgba),4)])
  phy=bytes(page);sd=sha(phy[QOFFSET:end]);assert static is None or sd==static;static=sd
  (a.out/f'{phase}-sample{a.sample}.map').write_bytes(phy)
  receipts.append(dict(p,quad_count=qn,material_count=1,material_names=[sprite['name']],material_table_offset=mt,material_pixel_offset=pix,used_end=end,source_program_hash=binding['sourceBaseGeometrySha256'],page_sha256=sha(phy),immutable_geometry_material_sha256=sd))
  for k in ('bvh_offset','node_count','leaf_ordinal_count','model_bounds','immutable_geometry_material_bvh_sha256'):receipts[-1].pop(k,None)
 result=dict(src,scope='Actual original native neutral base model geometry and actual raw source context per edit; source contextual visible outputs deliberately absent; client runtime rule selects native faces+tile.',abi=1,pages=len(receipts),actual_source_quad_occurrences=len(receipts)*len(rawquads),allow_context_variants=False,stable_geometry_across_light_phases=1,max_used_symbols=max(p['used_end']for p in receipts),page_receipts=receipts,source_native_neutral_binding_sha=sha(a.binding.read_bytes()),source_selector_sha=sha(a.selector.read_bytes()),compressed_material_sha=sha(a.compressed.read_bytes()))
 (a.out/'visible-map-page-receipt.json').write_text(json.dumps(result,indent=2));print({k:v for k,v in result.items()if k!='page_receipts'})
if __name__=='__main__':main()
