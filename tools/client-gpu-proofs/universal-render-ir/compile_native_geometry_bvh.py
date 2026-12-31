#!/usr/bin/env python3
"""Generic source-quad broad-phase compiler for bounded client post-traversal.
No mod/block identities. Source position floats only; exact conservative AABBs.
Small models stay direct, larger models get BVH with original per-model ordinal
preserved. Scene ray/culling/material/light/occlusion integration separate.
"""
import argparse,pathlib,json,math,struct,hashlib,random,collections,array,time
from PIL import Image
from compile_resource_ir import load,write,file_sha
UNBOUND=0xffffff; LEAF=0x800000; W=1024
def sha(x):return hashlib.sha256(x).hexdigest()
def word(raw,i):p=3*i;return raw[p]<<16|raw[p+1]<<8|raw[p+2]
def bounds_union(a,b):return tuple(min(a[i],b[i]) if i<3 else max(a[i],b[i]) for i in range(6))
def floats3(raw,p):
 a,b,c,d=(word(raw,p+k) for k in range(4))
 vals=(a|((b&255)<<24),((b>>8)&65535)|((c&65535)<<16),(c>>16)|(d<<8))
 return struct.unpack('<3f',struct.pack('<3I',*vals))
def rgb24(values):
 out=bytearray(len(values)*3)
 for i,x in enumerate(values):
  assert 0<=x<=UNBOUND
  p=3*i;out[p]=x&255;out[p+1]=(x>>8)&255;out[p+2]=x>>16
 return out
def slab(b,o,d,coords):
 lo=0.;hi=1e30
 for i in range(3):
  mn=coords[b[i]];mx=coords[b[i+3]]
  if d[i]==0:
   if not mn<=o[i]<=mx:return False
  else:
   x=(mn-o[i])/d[i];y=(mx-o[i])/d[i]
   lo=max(lo,min(x,y));hi=min(hi,max(x,y))
   if hi<lo:return False
 return True
def main():
 t=time.monotonic();p=argparse.ArgumentParser(description=__doc__);p.add_argument('bank',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 manifest=load(a.bank/'manifest.json');raw=(a.bank/'geometry.u24').read_bytes();assert sha(raw)==manifest['files']['geometry.u24']
 layout=manifest['layout'];tab=layout['tables'];nmodel=manifest['nativeProgramCount'];nquad=manifest['nativeQuadCount']
 np=manifest['palettes']['positions'];coords0=[floats3(raw,tab['positions']['start']+4*i) for i in range(np)]
 assert all(math.isfinite(x) for v in coords0 for x in v)
 coords=sorted({x for v in coords0 for x in v});assert len(coords)<65536
 rank={x:i for i,x in enumerate(coords)};pos=[tuple(rank[x] for x in v) for v in coords0];del coords0,rank
 # Packed conservative quad bounds from the exact source position palette.
 qb=array.array('H')
 for q in range(nquad):
  start=tab['quads']['start']+9*q;ps=[pos[word(raw,start+1+2*c)&65535] for c in range(4)]
  qb.extend([min(p[k] for p in ps) for k in range(3)]+[max(p[k] for p in ps) for k in range(3)])
 def getq(q):return tuple(qb[q*6:q*6+6])
 bnd=array.array('H');links=array.array('I');leaves=array.array('H');roots=array.array('I');modelspans=[];verified=0;direct=0;maxdepth=0
 # Leaves preserve original submission order as local ordinal (not raw hash).
 # Bounds exact source float positions; hierarchy refs are purely derived.
 def build(entries,depth):
  nonlocal maxdepth
  maxdepth=max(maxdepth,depth);b=entries[0][1]
  for _,x in entries[1:]:b=bounds_union(b,x)
  idx=len(links)//2;assert idx<LEAF
  bnd.extend(b);links.extend((0,0))
  if len(entries)<=4:
   base=len(leaves);assert base<LEAF
   leaves.extend(i for i,_ in entries)
   links[idx*2]=base;links[idx*2+1]=LEAF|len(entries)
  else:
   axis=max(range(3),key=lambda j:coords[b[j+3]]-coords[b[j]])
   entries.sort(key=lambda i:(coords[i[1][axis]]+coords[i[1][axis+3]],i[0]))
   mid=len(entries)//2
   l=build(entries[:mid],depth+1);r=build(entries[mid:],depth+1)
   links[idx*2]=l;links[idx*2+1]=r
  return idx
 def nodeb(i):return tuple(bnd[i*6:i*6+6])
 def verify(i,refs,seen):
  a0,a1=links[i*2:i*2+2];bb=nodeb(i)
  if a1&LEAF:
   ordinals=leaves[a0:a0+(a1&~LEAF)];assert ordinals
   real=getq(refs[ordinals[0]])
   for o in ordinals:
    assert o<len(refs) and o not in seen;seen.add(o);real=bounds_union(real,getq(refs[o]))
   assert real==bb
  else:
   assert i<a0<len(links)//2 and i<a1<len(links)//2
   assert bb==bounds_union(nodeb(a0),nodeb(a1));verify(a0,refs,seen);verify(a1,refs,seen)
 for model in range(nmodel):
  p0=tab['models']['start']+3*model;begin,x,y=(word(raw,p0+k) for k in range(3))
  total=(x&511)+((x>>9)&511)+(y&511)+((y>>9)&511);assert total<=511
  refs=[word(raw,tab['references']['start']+begin+j) for j in range(total)]
  assert all(q<nquad for q in refs);modelspans.append((begin,total))
  if total<=8:roots.append(UNBOUND);direct+=1;verified+=total;continue
  root=build([(i,getq(q)) for i,q in enumerate(refs)],1);roots.append(root)
  seen=set();verify(root,refs,seen);assert seen==set(range(total));verified+=len(seen)
 assert verified==tab['references']['texels']
 # Test deterministic rays against exact brute original quad AABB hit sets.
 rng=random.Random(67);raycount=0;brute_tests=0;node_tests=0;leaf_tests=0;nonempty=0
 candidates=[i for i,r in enumerate(roots) if r!=UNBOUND]
 selected=sorted(set(rng.sample(candidates,min(512,len(candidates)))+sorted(candidates,key=lambda i:-modelspans[i][1])[:32]))
 for i in selected:
  root=roots[i];begin,total=modelspans[i];refs=[word(raw,tab['references']['start']+begin+j) for j in range(total)];bb=nodeb(root)
  for n in range(16):
   center=[(coords[bb[j]]+coords[bb[j+3]])/2 for j in range(3)];extent=max(.1,max(coords[bb[j+3]]-coords[bb[j]] for j in range(3)))
   origin=tuple(center[j]+rng.uniform(-1,1)*extent*3 for j in range(3));target=tuple(center[j]+rng.uniform(-.6,.6)*extent for j in range(3));direction=tuple(y-x for x,y in zip(origin,target))
   expect={o for o,q in enumerate(refs) if slab(getq(q),origin,direction,coords)};brute_tests+=len(refs);actual=set();stack=[root]
   while stack:
    k=stack.pop();node_tests+=1
    if not slab(nodeb(k),origin,direction,coords):continue
    a0,a1=links[k*2:k*2+2]
    if a1&LEAF:
     for o in leaves[a0:a0+(a1&~LEAF)]:
      leaf_tests+=1
      if slab(getq(refs[o]),origin,direction,coords):actual.add(o)
    else:stack.extend((a0,a1))
   assert actual==expect;raycount+=1;nonempty+=bool(expect)
 # Encode float palette as 2 u24 words (exact f32 bits); 6 16-bit bounds
 # indices packed into 4 u24 words, 2 child/leaf pointers; odd leaf pair pad0.
 words=array.array('I');hlen=12;co=hlen;ro=co+len(coords)*2;no=ro+len(roots);lo=no+(len(links)//2)*6;end=lo+(len(leaves)+1)//2
 words.extend((0xc14957,1,nmodel,nquad,len(coords),co,ro,no,lo,len(links)//2,len(leaves),end))
 for v in coords:
  bits=struct.unpack('<I',struct.pack('<f',v))[0];words.extend((bits&UNBOUND,bits>>24))
 words.extend(roots)
 for i in range(len(links)//2):
  b=bnd[i*6:i*6+6];# 96 bits across 4 RGB24 words
  z=sum(int(v)<<(16*j) for j,v in enumerate(b));words.extend((z&UNBOUND,(z>>24)&UNBOUND,(z>>48)&UNBOUND,(z>>72)&UNBOUND,*links[i*2:i*2+2]))
 for j in range(0,len(leaves),2):words.append(leaves[j]|((leaves[j+1] if j+1<len(leaves) else 0)<<9))
 assert len(words)==end
 payload=rgb24(words);height=math.ceil(len(words)/W)
 a.out.mkdir(parents=True,exist_ok=False);(a.out/'geometry-bvh.u24').write_bytes(payload)
 Image.frombytes('RGB',(W,height),bytes(payload)+b'\0'*((W*height-len(words))*3)).save(a.out/'geometry-bvh.png')
 assert Image.open(a.out/'geometry-bvh.png').tobytes()[:len(payload)]==payload
 receipt={'scope':'Conservative exact source quad AABB BVH and source ordinal coverage; synthetic ray broad-phase only, no triangle/material/render/FPS claim.',
 'source_geometry_manifest_sha':file_sha(a.bank/'manifest.json'),'unique_source_quad_bounds':nquad,'source_quad_reference_ordinals_verified':verified,
 'programs':nmodel,'small_direct_programs':direct,'hierarchy_programs':nmodel-direct,'nodes':len(links)//2,'leaf_ordinals':len(leaves),'max_depth':maxdepth,
 'coordinate_palette':len(coords),'test_rays':raycount,'nonempty_ray_tests':nonempty,'brute_quad_aabb_tests':brute_tests,'hierarchy_node_aabb_tests':node_tests,'leaf_quad_aabb_tests':leaf_tests,
 'leaf_test_reduction':1-leaf_tests/brute_tests,'total_aabb_test_reduction':1-(leaf_tests+node_tests)/brute_tests,
 'words':len(words),'binary_bytes':len(payload),'rgba8_gpu_bytes':W*height*4,'texture_dimensions':[W,height],
 'payload_sha256':sha(payload),'wall_seconds':time.monotonic()-t}
 write(a.out/'geometry-bvh-receipt.json',receipt);print(json.dumps(receipt,indent=2))
if __name__=='__main__':main()
