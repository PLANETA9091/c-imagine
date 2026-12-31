#!/usr/bin/env python3
"""GPU-friendly scene pose row inside stock native map 128x2 patch.

Exact source binary64 receipt retained upstream. Only bounded integer/f32
presentation inputs are lowered for GPU, not rendered images, mesh or pose
interpolation results. Native target clock/scene lifecycle must be admitted
separately. Fixture uses source-generated synthetic controls, target epoch
explicitly UNBOUND. 48 u32 words * 5 actual palette symbols + 16 guards.
"""
import argparse,pathlib,json,math,struct,hashlib
from scene_pose_ir import *
from compile_resource_ir import load,write,file_sha
BASE=192;WORDS=48;MAGIC=0x43494d53;ABI=1;UNBOUND=0xffffffff
GUARD=(191,42,157,83,3,179,62,7)
def u32f(x):return struct.unpack('<I',struct.pack('<f',x))[0]
def split_position(v):
 anchor=math.floor(v);assert -(1<<31)<=anchor<(1<<31)
 fraction=F32(v-anchor);assert 0<=fraction<=1
 return anchor&0xffffffff,u32f(fraction)
def pose_words(p,origin):
 p.encoded()
 pos=tuple(split_position(x) for x in p.position)
 pivot=tuple(x-z for x,z in zip(p.pivot,origin));assert all(abs(x)<=32768 for x in pivot)
 return [*(x[0] for x in pos),*(x[1] for x in pos),*(u32f(x) for x in p.rotation),*(u32f(x) for x in p.scale),*(u32f(x) for x in pivot)]
def checksum(words):
 h=0x811c9dc5
 for v in words:h=((h^v)*0x01000193)&0xffffffff
 return h
def row_words(n,gen_hash,source_hash,bind_hash,target_epoch=UNBOUND):
 n.encode();assert len(gen_hash)==len(source_hash)==len(bind_hash)==32
 assert 0<=target_epoch<=UNBOUND
 prefix=lambda a,i:int.from_bytes(a[i*4:i*4+4],'little')
 w=[MAGIC,ABI,n.scene_id,n.parent_id,n.revision,n.source_tick0&0xffffffff,n.source_tick0>>32,n.source_tick1&0xffffffff,n.source_tick1>>32,
    n.rule|(n.previous.encoding<<8)|(n.current.encoding<<10),target_epoch,prefix(gen_hash,0)]
 w+=pose_words(n.previous,n.local_origin)+pose_words(n.current,n.local_origin)
 w += [prefix(source_hash,0),prefix(source_hash,1),prefix(bind_hash,0)]
 assert len(w)==47
 return w+[checksum(w)]
def encode(w,packet):
 assert len(w)==WORDS;digits=[]
 for v in w:
  assert 0<=v<=0xffffffff
  d=[0]*5
  for i in range(4,-1,-1):d[i]=v%BASE;v//=BASE
  assert v==0;digits.extend(d)
 allsyms=list(GUARD)+digits+list(reversed(GUARD));assert len(allsyms)==256
 return bytes(packet[x] for x in allsyms)
def decode(raw,packet):
 assert len(raw)==256
 inv={c:i for i,c in enumerate(packet)};d=[inv[x] for x in raw]
 assert tuple(d[:8])==GUARD and tuple(d[-8:])==tuple(reversed(GUARD))
 w=[]
 for i in range(8,248,5):
  v=0
  for x in d[i:i+5]:v=v*BASE+x
  assert v<=0xffffffff;w.append(v)
 assert w[:2]==[MAGIC,ABI] and w[-1]==checksum(w[:-1]);return w
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('palette',type=pathlib.Path);p.add_argument('source_controls',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 pal=load(a.palette);packet=pal['packetBytes'];assert pal['actualStockMapPatchCodec'] and len(set(packet))==192
 source=bytes.fromhex(file_sha(a.source_controls));gen=hashlib.sha256(b'isolated-source-control-generation').digest()
 rows=[];payload=bytearray();wire=bytearray();count=0;bad=0;f32_max=0.
 for line in a.source_controls.open():
  row=json.loads(line)
  if row['kind']!='wire':continue
  q=row['decoded'];pose=Pose(tuple(q['position']),tuple(q['rotation']),tuple(q['scale']),tuple(q['pivot']),SOURCE_F32_WIDENED)
  origin=tuple(math.floor(x) for x in pose.pivot) # synthetic fixture basis, not actual scene membership
  n=Node(count,ROOT,1,0,1,HELD,origin,pose,pose)
  binding=hashlib.sha256(n.encode()).digest();w=row_words(n,gen,source,binding)
  data=encode(w,packet);assert decode(data,packet)==w
  # Exact source f32 quaternion bits and separately transported raw pose.
  assert all(w[18+i]==u32f(pose.rotation[i]) for i in range(4))
  for j in range(3):
   frac=struct.unpack('<f',struct.pack('<I',w[15+j]))[0]
   anchor=struct.unpack('<i',struct.pack('<I',w[12+j]))[0];f32_max=max(f32_max,abs(anchor+frac-pose.position[j]))
  # A single-symbol corruption within guard/payload/checksum must refuse.
  corrupted=bytearray(data);ix=(count*13+11)%256;corrupted[ix]=packet[(packet.index(corrupted[ix])+1)%BASE]
  try:decode(corrupted,packet)
  except (AssertionError,KeyError):bad+=1
  else:raise AssertionError('mutated row accepted')
  payload.extend(data);wire.extend(struct.pack('<48I',*w));count+=1
 assert count==256 and bad==count
 a.out.mkdir(parents=True,exist_ok=False);(a.out/'scene-map-colors.bin').write_bytes(payload);(a.out/'scene-map-words.bin').write_bytes(wire)
 rec={'scope':'Actual source-native wire control rows, exact native palette encoding of bounded GPU pose inputs; not live scene membership/target clock/stock GPU draw.',
 'source_control_sha256':source.hex(),'palette_sha256':file_sha(a.palette),'scene_pose_rows':count,'words_per_row':WORDS,
 'native_map_patch_width':128,'native_map_patch_height':2,'map_color_bytes_per_row':256,'exact_source_f32_quaternion_rows':count,
 'mutated_rows_refused':bad,'max_camera_position_fraction_quantization':f32_max,'target_epoch':'UNBOUND',
 'color_payload_sha256':hashlib.sha256(payload).hexdigest(),'word_payload_sha256':hashlib.sha256(wire).hexdigest()}
 write(a.out/'scene-map-wire-receipt.json',rec);print(json.dumps(rec,indent=2))
if __name__=='__main__':main()
