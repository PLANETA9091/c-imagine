#!/usr/bin/env python3
"""Generic engine submission field-layout capture, no mod-specific names.
Preserve complete actual instance bytes, including every padding byte.
Offline proof only: no per-frame production replay; shader operation lowering separate.
"""
import argparse,pathlib,json,hashlib,collections
from compile_resource_ir import write
def sha(x):return hashlib.sha256(x).hexdigest()
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 layouts={};rows=[];bank={};counts=collections.Counter();fields=0;pad=0;rawbytes=0;meshes=0
 f=a.source/'instances.jsonl'
 with f.open() as stream:
  for line in stream:
   rec=json.loads(line)
   for i in rec['nativeOwnedInstances']:
    if not i['submitted']:continue
    raw=(a.source/'instance-blobs'/(i['instanceBytes']+'.bin')).read_bytes()
    assert len(raw)==i['byteSize'] and sha(raw)==i['instanceBytes']
    typ={'shader':i['vertexShader'],'instanceClass':i['instanceClass'],'byteSize':i['byteSize'],'fields':i['layout']}
    key=sha(json.dumps(typ,sort_keys=True,separators=(',',':')).encode())
    if key not in layouts:layouts[key]=typ
    else:assert layouts[key]==typ
    occupied=bytearray(len(raw));parts=[]
    for field in sorted(i['layout'],key=lambda x:x['offset']):
     ofs=field['offset'];size=field['typeSize'];extent=field['paddedSize'];al=field['typeAlignment']
     assert al>0 and ofs%al==0 and extent>=size>0 and 0<=ofs<=len(raw)-extent
     assert not any(occupied[ofs:ofs+extent]);occupied[ofs:ofs+extent]=b'\1'*extent
     parts.append((ofs,raw[ofs:ofs+size],raw[ofs+size:ofs+extent]));fields+=1;pad+=extent-size
    # Retain unspecified bytes too, never zero or drop actual source bytes.
    remaining=[(j,raw[j]) for j,v in enumerate(occupied) if not v]
    rebuilt=bytearray(len(raw))
    for ofs,v,extra in parts:rebuilt[ofs:ofs+len(v)+len(extra)]=v+extra
    for ofs,v in remaining:rebuilt[ofs]=v
    assert bytes(rebuilt)==raw;pad+=len(remaining)
    if i['instanceBytes'] not in bank:bank[i['instanceBytes']]=raw
    else:assert bank[i['instanceBytes']]==raw
    rows.append({'sourceFrame':rec['frame'],'sourceRendererTicks':rec['nativeFrameContext']['sourceRendererTicks'],'originalInstanceId':i['sourceInstanceId'],
      'sourceRenderOrigin':rec['renderOriginXYZ'],'layout':key,'bytes':i['instanceBytes'],'meshRefs':[(m['vertices'],m['indices']) for m in i['meshes']]})
    counts[i['vertexShader']]+=1;rawbytes+=len(raw);meshes+=len(i['meshes'])
 assert all(x['layout'] in layouts and x['bytes'] in bank for x in rows)
 a.out.mkdir(parents=True,exist_ok=False)
 # Distinct native raw instance records are QA witnesses only, not the live protocol.
 write(a.out/'instance-layouts.json',layouts)
 receipt={'scope':'Generic native engine submission layout and field bytes, real source proof; no shader semantics/lowering or frame-stream production claim.',
 'source_frames_sha':sha(f.read_bytes()),'source_submissions':len(rows),'unique_native_layouts':len(layouts),
 'typed_field_occurrences':fields,'native_padding_or_gap_bytes_preserved':pad,'native_raw_instance_bytes':rawbytes,
 'unique_instance_records':len(bank),'unique_bytes':sum(len(v) for v in bank.values()),'native_mesh_references':meshes,'source_shaders':dict(counts),
 'layout_manifest_sha':sha((a.out/'instance-layouts.json').read_bytes())}
 write(a.out/'instance-layout-receipt.json',receipt);print(json.dumps(receipt,indent=2))
if __name__=='__main__':main()
