#!/usr/bin/env python3
"""Online native scene page raw state/optics mutation. No model selection, AO,
material recolor, geometry rebuild, render, pack update, or source asset IO.
Updates validate source epoch + original dictionary capacity, then commit
one immutable-page-safe transaction. Rectangle patches are raw map payload
only; native packet codec/atomic native world delivery are separate.
"""
import argparse,json,pathlib,hashlib
from compile_scene_optical_field import BASE,word,checksum
from scene_optical_context_wire import tuple_symbols,untuple
def sha(x):return hashlib.sha256(x).hexdigest()
class ClusterRaw:
 def __init__(self,raw,packet):
  assert len(raw)==16384 and len(set(packet))==BASE
  self.packet=packet;self.inv={v:i for i,v in enumerate(packet)};self.raw=bytes(raw)
  self.s=[self.inv[x]for x in raw]
  self.h=[self.number(i*5,5)for i in range(25)]
  h=self.h;assert h[0]==0x43494d43 and h[1] in (1,3,4) and h[-1]==checksum(h[:-1]);assert 128<=h[14]<h[15]<h[23]<=16384
  self.origin=tuple(x if x<0x80000000 else x-0x100000000 for x in h[3:6]);self.shape=tuple(h[6:9]);self.width=h[10];self.capacity=(h[15]-h[14])//12
  self.count=self.shape[0]*self.shape[1]*self.shape[2];assert 0<self.count*self.width<=h[14]-128 and 0<h[11]<=self.capacity<=BASE**self.width
  self.opt=[untuple(self.s[h[14]+12*i:h[14]+12*(i+1)])for i in range(h[11])];assert self.opt[0]==(0,0,0) and len(set(self.opt))==len(self.opt)
  self.ids={v:i for i,v in enumerate(self.opt)}
  self.cells=[self.opt[self.number(128+i*self.width,self.width)]for i in range(self.count)]
 def number(self,off,n):
  v=0
  for x in self.s[off:off+n]:v=v*BASE+x
  assert v<=0xffffffff;return v
 def coords(self,i):
  x=i%self.shape[0];z=i//self.shape[0]%self.shape[2];y=i//(self.shape[0]*self.shape[2]);return tuple(v+o for v,o in zip((x,y,z),self.origin))
 def index(self,p):
  r=tuple(v-o for v,o in zip(p,self.origin));assert all(0<=v<s for v,s in zip(r,self.shape));return (r[1]*self.shape[2]+r[2])*self.shape[0]+r[0]
 def with_delta(self,epoch,updates):
  # Sequence strictly newer, epoch wrap requires explicit generation rebind.
  assert self.h[2]<epoch<=0xffffffff
  n=self.s.copy();h=self.h.copy();ids=dict(self.ids);opt=list(self.opt);cells=list(self.cells)
  seen=set()
  for p,facts in updates:
   i=self.index(p);assert i not in seen;seen.add(i)
   cell=tuple(facts);assert untuple(tuple_symbols(cell))==cell
   cells[i]=cell
   if cell not in ids:
    assert len(opt)<self.capacity,'tile raw dictionary full, split/rebind without corrupting existing page'
    ids[cell]=len(opt);opt.append(cell)
   v=ids[cell];off=128+i*self.width
   if self.width==1:n[off]=v
   else:n[off:off+2]=[v//BASE,v%BASE]
  # Dictionary IDs stable and only appended; no precomputed output allowed.
  for i,t in enumerate(opt[len(self.opt):],start=len(self.opt)):
   off=h[14]+12*i;n[off:off+12]=tuple_symbols(t)
  h[2]=epoch;h[11]=len(opt);h[-1]=checksum(h[:-1])
  n[:125]=[s for w in h for s in word(w)]
  data=bytes(self.packet[v]for v in n);assert data[h[15]:]==self.raw[h[15]:] and data[125:128]==self.raw[125:128]
  got=ClusterRaw(data,self.packet);assert got.cells==cells and got.opt[:len(self.opt)]==self.opt
  return got
def rectangles(old,new):
 assert len(old)==len(new)==16384
 # Per-row dirty intervals, coalesce vertically same span. A single atomic
 # native packet bundle may contain many rectangles; never publish partial.
 rows=[]
 for y in range(128):
  dirty=[x for x in range(128)if old[y*128+x]!=new[y*128+x]]
  if not dirty:continue
  rows.append((dirty[0],y,dirty[-1]+1-dirty[0],1))
 merged=[]
 for x,y,w,h in rows:
  if merged and merged[-1][0]==x and merged[-1][2]==w and merged[-1][1]+merged[-1][3]==y:
   a,b,c,d=merged[-1];merged[-1]=(a,b,c,d+1)
  else:merged.append((x,y,w,h))
 out=[]
 for x,y,w,h in merged:
  payload=b''.join(new[(y+j)*128+x:(y+j)*128+x+w]for j in range(h));out.append((x,y,w,h,payload))
 restored=bytearray(old)
 for x,y,w,h,p in out:
  for j in range(h):restored[(y+j)*128+x:(y+j)*128+x+w]=p[j*w:(j+1)*w]
 assert bytes(restored)==new
 return out
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('source',type=pathlib.Path);ap.add_argument('palette',type=pathlib.Path);ap.add_argument('out',type=pathlib.Path);a=ap.parse_args()
 r=json.loads((a.source/'cluster-page-receipt.json').read_text());packet=json.loads(a.palette.read_text())['packetBytes'];assert r['online_optical_append_only']
 pages=[ClusterRaw((a.source/(p['phase']+'.map')).read_bytes(),packet)for p in r['receipts']]
 old=pages[0];reports=[]
 for target in pages[1:]:
  assert old.origin==target.origin and old.shape==target.shape
  updates=[(target.coords(i),v)for i,v in enumerate(target.cells)if old.cells[i]!=v]
  # Deterministic canonical order matches first appearance in native snapshot.
  new=old.with_delta(target.h[2],updates);assert new.raw==target.raw
  patch=rectangles(old.raw,new.raw)
  reports.append({'source_epoch':target.h[2],'updated_raw_cells':len(updates),'added_optical_facts':len(new.opt)-len(old.opt),'rectangles':len(patch),'raw_bytes':sum(len(v[-1])for v in patch),'page_sha256':sha(new.raw)})
  try:old.with_delta(old.h[2],updates)
  except AssertionError:pass
  else:raise AssertionError('stale epoch accepted')
  old=new
 try:old.with_delta(old.h[2]+1,[(tuple(o-1 for o in old.origin),(0,0,0))])
 except AssertionError:pass
 else:raise AssertionError('outside tile accepted')
 result={'scope':'Online raw optical update transaction CPU exact reconstruction of actual native source scenes; native bundle delivery/render separate.','transitions':reports,'stale_epoch_refused':len(reports),'outside_tile_refused':True,'immutable_region_unchanged':True,'whole_page_bytes':16384*len(reports),'patch_payload_bytes':sum(x['raw_bytes']for x in reports)}
 a.out.write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(result,indent=2))
if __name__=='__main__':main()
