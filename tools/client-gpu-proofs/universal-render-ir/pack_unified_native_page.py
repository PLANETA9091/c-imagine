#!/usr/bin/env python3
"""One immutable RGBA native page for exact geometry, state, materials and animation.
Preserve all original geometry bytes; append metadata in unused aligned top rows;
source RGBA sheet bank occupies bottom half. Not activated in owner pack.
"""
import argparse,pathlib,math,hashlib,re
from PIL import Image
from compile_resource_ir import load,write,file_sha
W=2048;HALF=1024
def sha(data):return hashlib.sha256(data).hexdigest()
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('geometry',type=pathlib.Path);p.add_argument('state',type=pathlib.Path);p.add_argument('material',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 g=load(a.geometry/'manifest.json');s=load(a.state/'state-packed-receipt.json');m=load(a.material/'material-bank-receipt.json')
 assert g['sourceReceipt']['models.json']==s['geometry_bank_sha256'] and g['nativeRegistry']==s['registry_sha256']
 assert m['source_geometry_manifest_sha']==file_sha(a.geometry/'manifest.json')
 assert g['layout']['width']==W and g['layout']['height']==HALF and m['atlas_dimensions']==[W,HALF]
 gr=(a.geometry/'geometry.u24').read_bytes();sr=(a.state/'state-packed.u24').read_bytes();mr=(a.material/'material-table.u24').read_bytes()
 assert sha(gr)==g['files']['geometry.u24'] and sha(sr)==s['table_sha256'] and sha(mr)==m['metadata_sha256']
 assert len(gr)//3==g['layout']['texelsUsed'] and len(gr)%3==len(sr)%3==len(mr)%3==0
 grow=math.ceil(len(gr)/3/W);srow=grow;sheight=math.ceil(len(sr)/3/W);mrow=srow+sheight;mheight=math.ceil(len(mr)/3/W)
 assert mrow+mheight<=HALF
 page=Image.new('RGBA',(W,HALF*2),(0,0,0,255))
 geom=Image.open(a.geometry/'geometry.png').convert('RGB');assert geom.size==(W,HALF) and geom.tobytes()[:len(gr)]==gr
 assert not any(geom.crop((0,grow,W,HALF)).tobytes()),'geometry padding not empty'
 page.paste(geom,(0,0));del geom
 def paste_data(raw,row,h):
  data=Image.frombytes('RGB',(W,h),raw+b'\0'*(W*h*3-len(raw)));page.paste(data,(0,row))
 paste_data(sr,srow,sheight);paste_data(mr,mrow,mheight)
 assert file_sha(a.material/'source-sheet-bank.png')==m['atlas_png_sha256']
 with Image.open(a.material/'source-sheet-bank.png') as sheets:
  assert sheets.mode=='RGBA' and sheets.size==(W,HALF)
  source_rgba_sha=sha(sheets.tobytes());page.paste(sheets,(0,HALF))
 a.out.mkdir(parents=True,exist_ok=False);page.save(a.out/'unified-native-page.png');del page
 with Image.open(a.out/'unified-native-page.png') as v:
  assert v.mode=='RGBA' and v.size==(W,2*HALF)
  for raw,row,height in [(gr,0,grow),(sr,srow,sheight),(mr,mrow,mheight)]:
   segment=v.crop((0,row,W,row+height));assert segment.getextrema()[3]==(255,255)
   decoded=segment.convert('RGB').tobytes();assert decoded[:len(raw)]==raw
   assert not any(decoded[len(raw):]),'unexpected data padding'
  assert sha(v.crop((0,HALF,W,2*HALF)).tobytes())==source_rgba_sha
 # Same bank ABI and shader logic, with coordinate mapping specialized to
 # row-aligned native atlas subrectangles. No per-state or per-mod shader.
 ss=(a.state/'state-packed.glsl').read_text()
 ss=re.sub(r"CIM_STATE_HEIGHT=\d+u",f"CIM_STATE_HEIGHT={sheight}u",ss).replace("int(p&255u),int(p>>8u)","int(p&2047u),int(p>>11u)").replace("ivec2(256,int(CIM_STATE_HEIGHT))","ivec2(2048,int(CIM_STATE_HEIGHT))")
 assert "p&255u" not in ss and f"CIM_STATE_HEIGHT={sheight}u" in ss
 ms=(a.material/'material-frame.glsl').read_text()
 ms=re.sub(r"CIM_MDATA_SIZE=ivec2\(256,\d+\)",f"CIM_MDATA_SIZE=ivec2(2048,{mheight})",ms).replace("int(p&255u),int(p>>8u)","int(p&2047u),int(p>>11u)")
 assert "p&255u" not in ms and f"CIM_MDATA_SIZE=ivec2(2048,{mheight})" in ms
 # Explicit subpage origin accessors don't themselves authorize draw.
 head=f"""const ivec2 CIM_UNIFIED_SIZE=ivec2({W},{HALF*2});
ivec2 cimUnifiedStateOrigin(ivec2 o){{return o+ivec2(0,{srow});}}
ivec2 cimUnifiedMaterialOrigin(ivec2 o){{return o+ivec2(0,{mrow});}}
ivec2 cimUnifiedSheetOrigin(ivec2 o){{return o+ivec2(0,{HALF});}}
bool cimUnifiedExtent(sampler2D t,ivec2 o){{return all(greaterThanEqual(o,ivec2(0)))&&all(lessThanEqual(o+CIM_UNIFIED_SIZE,textureSize(t,0)));}}
"""
 (a.out/'unified-metadata.glsl').write_text(head+ss+ms)
 receipt={'scope':'Bit-exact immutable combined native geometry/state/material data bank; no actual stock atlas stitch/upload or world binding claim.',
 'geometry_manifest_sha':file_sha(a.geometry/'manifest.json'),'geometry_bytes':len(gr),'state_bytes':len(sr),'metadata_bytes':len(mr),
 'state_table_sha':sha(sr),'material_table_sha':sha(mr),'source_rgba_sha':source_rgba_sha,'page_sha256':file_sha(a.out/'unified-native-page.png'),
 'geometry_origin':[0,0],'state_origin':[0,srow],'state_extent':[W,sheight],'material_origin':[0,mrow],'material_extent':[W,mheight],
 'sheet_origin':[0,HALF],'sheet_extent':[W,HALF],'remaining_top_rows':HALF-mrow-mheight,'rgba8_bytes':W*HALF*2*4,'page_extent':[W,2*HALF]}
 write(a.out/'unified-page-receipt.json',receipt);print(receipt)
if __name__=='__main__':main()
