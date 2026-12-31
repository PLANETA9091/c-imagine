#!/usr/bin/env python3
"""Generic native affine matrix ABI witness from previously captured engine instances.

Fixture captures are read-only proof data, NOT a production animation stream.
Retain arbitrary non-affine matrices explicitly rather than pretending compatibility.
Source scene hierarchy and authoritative live transform rules remain separate.
"""
import argparse,pathlib,json,hashlib,struct,collections
ONE=0x3f800000; SIGN=0x80000000
def sha(x):return hashlib.sha256(x).hexdigest()
def pack(m):
 assert len(m)==16
 # Source native Float32 column-major. Keep signed-zero bottom-row bits.
 tail=[m[3],m[7],m[11],m[15]]
 if any(x not in (0,SIGN) for x in tail[:3]) or tail[3]!=ONE:return (False,tuple(m),0)
 signs=sum((v==SIGN)<<i for i,v in enumerate(tail[:3]))
 return True,tuple(m[i] for i in range(16) if i%4!=3),signs
def unpack(a):
 affine,v,signs=a
 if not affine:return tuple(v)
 out=[]
 for c in range(4):
  out.extend(v[c*3:c*3+3]);out.append((SIGN if signs&(1<<c) else 0) if c!=3 else ONE)
 return tuple(out)
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 records=collections.Counter();unique={};origins=set();count=0;points=0;affine_count=0;full=0
 f=a.source/'instances.jsonl'
 with f.open() as stream:
  for line in stream:
   row=json.loads(line);origins.add(tuple(row['renderOriginXYZ']))
   for item in row['nativeOwnedInstances']:
    if not item['submitted']:continue
    records[item['vertexShader']]+=1
    # Verified generic transformed-instance ABI; other shader/instance formats
    # need their actual source layout, never silently assume a matrix offset.
    layout=[(v['name'],v['offset']) for v in item['layout']]
    if layout!=[('color',0),('overlay',4),('light',8),('pose',12)] or item['byteSize']!=76:continue
    b=(a.source/'instance-blobs'/(item['instanceBytes']+'.bin')).read_bytes()
    assert len(b)==76 and sha(b)==item['instanceBytes']
    m=struct.unpack_from('<16I',b,12);pck=pack(m)
    assert unpack(pck)==m and struct.pack('<16I',*unpack(pck))==b[12:]
    count+=1;affine_count+=pck[0];full+=not pck[0];points+=sum(ms['vertexCount'] for ms in item['meshes'])
    unique[pck]=unique.get(pck,0)+1
 a.out.mkdir(parents=True,exist_ok=False)
 report={'scope':'Bit exact generic affine pose byte ABI on real submitted native source engine instance capture; no actual parent hierarchy, live transport, world parity or arbitrary shader support.',
 'source_frames_sha':sha(f.read_bytes()),'source_shader_counts':dict(records),'source_pose_layout_rows':count,'source_affine_rows':affine_count,
 'explicit_full_matrix_fallback_rows':full,'native_transformed_vertex_occurrences':points,'unique_pose_records':len(unique),
 'native_render_origins':len(origins),'affine_payload_bytes':48,'full_matrix_bytes':64,
 'source_bottom_row_signed_zero_preserved':True,'live_activation':'NONE'}
 (a.out/'affine-witness.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report,indent=2))
if __name__=='__main__':main()
