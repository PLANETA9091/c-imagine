#!/usr/bin/env python3
"""Multi-instance raw source rule resident tile, no per-position model copies.
One original immutable neutral BakedQuad program/material/CID2 bytecode shared
by a fixed tile of raw source positions. Source original current model activity
is determined only by raw current native states. All raw optics are actual
source context receipts; unobserved holes explicitly unknown.
"""
import argparse,json,pathlib,hashlib,collections
from compile_scene_optical_field import BASE,word,checksum
from scene_optical_context_wire import decode_pages,tuple_symbols
from compile_native_visible_map_page import align128
def sha(x):return hashlib.sha256(x).hexdigest()
def main():
 ap=argparse.ArgumentParser(description=__doc__)
 for name in ('base','source_pages','palette','out'):ap.add_argument(name,type=pathlib.Path)
 ap.add_argument('--tile-extra',nargs='*',type=int,default=[])
 a=ap.parse_args();base=json.loads((a.base/'cluster-page-receipt.json').read_text());source=json.loads((a.source_pages/'visible-map-page-receipt.json').read_text());packet=json.loads(a.palette.read_text())['packetBytes'];inv={v:i for i,v in enumerate(packet)}
 def read(page,off,n=5):
  x=0
  for v in page[off:off+n]:x=x*BASE+inv[v]
  return x
 def put(page,off,words):page[off:off+5*len(words)]=bytes(packet[v]for w in words for v in word(w))
 def putsy(page,off,sy):page[off:off+len(sy)]=bytes(packet[v]for v in sy)
 worlds={};sourceId=base['source_center_native_id']+1
 for p in source['page_receipts']:
  b=(a.source_pages/f"{p['capture']}-sample{p['sample']}.map").read_bytes();assert sha(b)==p['page_sha256']
  raw=decode_pages([b],(5,5,5),p['sample'],packet);pos=p['source_position'];world=worlds.setdefault(p['capture'],{})
  for i,t in enumerate(raw):
   y,z,x=i//25,i//5%5,i%5;p0=(pos[0]+x-2,pos[1]+y-2,pos[2]+z-2)
   assert world.setdefault(p0,t)==t,'actual overlapping source context conflict'
 # Discover candidate occupied raw source positions across actual native
 # source edits. Fixed private test tile; production partitioner provisions
 # generic cell positions before edits.
 occupied=sorted({p for w in worlds.values()for p,t in w.items()if t[0]&0x1ffff==sourceId})
 assert occupied and len(occupied)<=6
 extras=a.tile_extra;assert len(extras)%3==0
 positions=sorted(set(occupied+[tuple(extras[i:i+3])for i in range(0,len(extras),3)]));assert len(positions)<=6
 # Bounded tile world context covers all possible two-block source query
 # offsets. Missing original source snapshots become explicit unknown.
 origin=tuple(min(p[j]for p in positions)-2 for j in range(3));dims=tuple(max(p[j]for p in positions)+3-origin[j]for j in range(3))
 points=[(x+origin[0],y+origin[1],z+origin[2])for y in range(dims[1])for z in range(dims[2])for x in range(dims[0])]
 optic=[(0,0,0)];ids={optic[0]:0};capacity=192;doff=align128(128+len(points));directory=doff+12*capacity
 a.out.mkdir(parents=True,exist_ok=False);receipts=[];static=None;schema=None
 for p in base['receipts']:
  phase=p['phase'];old=(a.base/(phase+'.map')).read_bytes();assert sha(old)==p['sha256'];h=[read(old,5*j)for j in range(25)]
  assert h[:2]==[0x43494d43,4] and h[9]==1 and h[23]==base['schema']['used_end'];assert h[24]==checksum(h[:24])
  world=worlds[phase];raw=[world.get(p,(0,0,0))for p in points]
  for t in raw:
   if t not in ids:assert len(optic)<capacity;ids[t]=len(optic);optic.append(t)
  oldtail=read(old,125,3);oldschema=base['schema']
  # Copy static original geometry/material data sections exact, move as one
  # block; rewrite only compressed texture descriptor's absolute offset.
  shift=directory-h[15];tail=oldtail+shift;instOff=tail+65;varOff=instOff+25*len(positions);dictOff=varOff+25*len(positions);witOff=dictOff+12
  cidOff=witOff;cidLen=oldschema['cid2_symbols'];matOff=cidOff+cidLen;matLen=oldschema['compressed_material_symbols'];end=matOff+matLen;assert end<=16384
  page=bytearray([packet[0]])*16384;page[directory:tail]=old[h[15]:oldtail]
  materialDescriptor=h[19]+shift;mat=[read(old,h[19]+5*i)for i in range(6)];mat[3]=matOff;put(page,materialDescriptor,mat)
  h[3:6]=[x&0xffffffff for x in origin];h[6:9]=dims;h[10]=1;h[11]=len(optic);h[14]=doff
  for j in range(15,23):h[j]+=shift
  h[23]=end;h[24]=checksum(h[:24]);put(page,0,h)
  putsy(page,125,[tail//(BASE*BASE),tail//BASE%BASE,tail%BASE]);putsy(page,128,[ids[x]for x in raw]);putsy(page,doff,[v for t in optic for v in tuple_symbols(t)])
  dh=[0x43495253,2,len(positions),len(positions),1,1,instOff,varOff,dictOff,witOff,end,int('a88039c8',16)];dh.append(checksum(dh));put(page,tail,dh)
  for i,pos in enumerate(positions):
   put(page,instOff+25*i,[*[x&0xffffffff for x in pos],i,1]);put(page,varOff+25*i,[0,sourceId,2,cidOff,oldschema['cid2_u24_words']])
  page[cidOff:cidOff+cidLen]=old[oldschema['cid2_payload_off']:oldschema['cid2_payload_off']+cidLen];page[matOff:end]=old[oldschema['compressed_material_off']:oldschema['compressed_material_off']+matLen]
  sd=sha(bytes(page[directory:]));assert static is None or sd==static;static=sd
  (a.out/(phase+'.map')).write_bytes(page);receipts.append({'phase':phase,'sha256':sha(page),'immutable_sha256':sd,'source_epoch':h[2],'raw_active_positions':[pos for pos in positions if world.get(pos,(0,0,0))[0]&0x1ffff==sourceId],'optical_dictionary_count':len(optic)})
  sc={'dispatch_offset':tail,'instance_off':instOff,'variant_off':varOff,'witness_dict_off':dictOff,'witness_index_off':witOff,'witness_count':1,'witness_width':1,'cid2_payload_off':cidOff,'cid2_u24_words':oldschema['cid2_u24_words'],'cid2_symbols':cidLen,'compressed_material_off':matOff,'compressed_material_symbols':matLen,'material_descriptor_off':materialDescriptor,'used_end':end,'native_grid':oldschema['native_grid'],'header':dh}
  assert schema is None or sc==schema;schema=sc
 result={'scope':'Actual source raw edit scene, shared single original neutral source model/rule/full compressed texture, fixed candidate instance positions from authoritative raw source coverage. No source-selected geometry/face/tile outcome transported. Native target actual kind2 render pending.','instances':len(positions),'positions':positions,'resident_programs':1,'neutral_original_quads':6,'source_center_native_id':sourceId-1,'raw_grid':{'origin':origin,'dimensions':dims,'cells':len(points)},'online_optical_append_only':True,'immutable_start':directory,'schema':schema,'receipts':receipts}
 (a.out/'cluster-page-receipt.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
if __name__=='__main__':main()
