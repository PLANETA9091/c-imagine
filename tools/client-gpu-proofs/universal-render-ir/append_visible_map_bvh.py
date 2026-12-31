#!/usr/bin/env python3
"""Append exact model bounds and conservative compact BVH to native map pages.
No source lighting colors, frame pixels, or additional resource pack changes.
Small models use direct traversal; larger models use max-four-quad leaves.
"""
import argparse,collections,hashlib,json,math,pathlib,random,struct
from compile_scene_optical_field import word,checksum,BASE
from compile_native_visible_map_page import HDR,QOFFSET,QWORDS,POSE_OFFSET,align128

def sha(b):return hashlib.sha256(b).hexdigest()
def f32(u):return struct.unpack('<f',struct.pack('<I',u))[0]
def bits(x):return struct.unpack('<I',struct.pack('<f',x))[0]
def union(bounds,ids):
 return tuple(min(bounds[i][k]for i in ids) if k<3 else max(bounds[i][k]for i in ids) for k in range(6))
def conservative(b):
 q=[math.floor((x+1)*1024) if j<3 else math.ceil((x+1)*1024) for j,x in enumerate(b)]
 assert all(0<=x<4096 for x in q)
 return q
def make_tree(bounds):
 nodes=[];ordinals=[]
 def rec(ids):
  n=len(nodes);b=union(bounds,ids);nodes.append(None)
  if len(ids)<=4:
   meta=0x800000|((len(ids)-1)<<19)|len(ordinals);ordinals.extend(ids)
  else:
   axis=max(range(3),key=lambda j:b[j+3]-b[j]);ids=sorted(ids,key=lambda i:((bounds[i][axis]+bounds[i][axis+3]),i))
   mid=len(ids)//2;assert rec(ids[:mid])==n+1;meta=rec(ids[mid:])
  q=conservative(b);p=sum(v<<(12*j)for j,v in enumerate(q))
  nodes[n]=[(p>>(32*j))&0xffffffff for j in range(3)]+[meta]
  return n
 if len(bounds)>8:assert rec(list(range(len(bounds))))==0
 assert not nodes or sorted(ordinals)==list(range(len(bounds)))
 return nodes,ordinals
def decoded_box(n):
 p=sum(n[j]<<(j*32)for j in range(3))
 return tuple(((p>>(12*j))&4095)/1024-1 for j in range(6))
def box_hit(b,o,d):
 lo=0.;hi=1e6
 for j in range(3):
  if abs(d[j])<1e-14:
   if not b[j]<=o[j]<=b[j+3]:return False
  else:
   x,y=sorted(((b[j]-o[j])/d[j],(b[j+3]-o[j])/d[j]))
   lo=max(lo,x);hi=min(hi,y)
   if lo>hi:return False
 return True
def certify(bounds,nodes,ids):
 if not nodes:return 0
 def check(n):
  b=decoded_box(nodes[n]);m=nodes[n][3]
  if m&0x800000:
   seq=ids[m&0x7ffff:(m&0x7ffff)+((m>>19)&3)+1]
  else:seq=check(n+1)+check(m)
  exp=union(bounds,seq)
  assert all(b[j]<=exp[j] if j<3 else b[j]>=exp[j] for j in range(6))
  return seq
 assert sorted(check(0))==list(range(len(bounds)))
 rng=random.Random(384731)
 root=union(bounds,range(len(bounds)))
 for _ in range(1024):
  o=[rng.uniform(-3,4)for _ in range(3)]
  target=[rng.uniform(root[j],root[j+3])for j in range(3)]
  d=[target[j]-o[j]for j in range(3)];candidates=[];stack=[0]
  while stack:
   n=stack.pop();node=nodes[n]
   if not box_hit(decoded_box(node),o,d):continue
   m=node[3]
   if m&0x800000:candidates.extend(ids[m&0x7ffff:(m&0x7ffff)+((m>>19)&3)+1])
   else:stack.extend((n+1,m))
  assert all(i in candidates for i,b in enumerate(bounds)if box_hit(b,o,d))
 return 1024
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('source',type=pathlib.Path);ap.add_argument('palette',type=pathlib.Path);ap.add_argument('out',type=pathlib.Path);a=ap.parse_args()
 src=json.loads((a.source/'visible-map-page-receipt.json').read_text());pal=json.loads(a.palette.read_text())
 assert sha(a.palette.read_bytes())==src['palette_sha'];packet=pal['packetBytes'];inverse={v:i for i,v in enumerate(packet)};assert len(inverse)==BASE
 a.out.mkdir(parents=True,exist_ok=False);receipts=[];stable={};rays=0
 for r in src['page_receipts']:
  name=f"{r['capture']}-sample{r['sample']}.map";old=(a.source/name).read_bytes();assert sha(old)==r['page_sha256']
  page=bytearray(old)
  def decode(off):
   n=0
   for v in page[off:off+5]:n=n*BASE+inverse[v]
   assert n<=0xffffffff;return n
  def put(off,words):
   payload=bytes(packet[v]for w in words for v in word(w));page[off:off+len(payload)]=payload
  h=[decode(HDR+5*j)for j in range(24)];assert h[1]==1 and h[23]==checksum(h[:23])
  bounds=[]
  for i in range(h[3]):
   vs=[[f32(decode(QOFFSET+5*(i*QWORDS+4+4*j+k)))for k in range(3)]for j in range(4)]
   assert all(math.isfinite(x)for v in vs for x in v)
   bounds.append(tuple(min(v[k]for v in vs)for k in range(3))+tuple(max(v[k]for v in vs)for k in range(3)))
  root=union(bounds,range(len(bounds)));nodes,ids=make_tree(bounds)
  rays+=certify(bounds,nodes,ids)
  off=align128(h[21]);bh=[0x43494256,1,len(nodes),len(ids),0 if nodes else 0xffffffff,*map(bits,root)];bh.append(checksum(bh));assert len(bh)==12
  packed=[ids[i]|((ids[i+1]if i+1<len(ids)else 0)<<9)for i in range(0,len(ids),2)];assert all(x<512 for x in ids)
  bw=bh+[x for n in nodes for x in n]+packed;end=off+5*len(bw);assert end<=POSE_OFFSET
  h[1]=2;h[21]=end;h[22]=off;h[23]=checksum(h[:23]);put(HDR,h);put(off,bw)
  assert [decode(HDR+5*j)for j in range(24)]==h
  assert [decode(off+5*j)for j in range(len(bw))]==bw
  assert page[:HDR]==old[:HDR] and page[QOFFSET:off]==old[QOFFSET:off] and page[end:]==old[end:]
  geo=sha(page[QOFFSET:end]);assert src.get('allow_context_variants') or stable.setdefault(r['sample'],geo)==geo
  (a.out/name).write_bytes(page);receipts.append(dict(r,used_end=end,bvh_offset=off,node_count=len(nodes),leaf_ordinal_count=len(ids),model_bounds=root,page_sha256=sha(page),immutable_geometry_material_bvh_sha256=geo))
 rec=dict(src,scope='Actual native source page ABI2 with exact bounds and conservative compact BVH; CPU roundtrip and broadphase certification, not a rendered-world claim.',abi=2,page_receipts=receipts,max_used_symbols=max(r['used_end']for r in receipts),broadphase_rays=rays)
 (a.out/'visible-map-page-receipt.json').write_text(json.dumps(rec,indent=2)+'\n')
 print(json.dumps({k:v for k,v in rec.items()if k!='page_receipts'},indent=2))
if __name__=='__main__':main()
