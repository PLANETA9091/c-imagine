#!/usr/bin/env python3
"""Actual captured original quad geometry vs conservative BVH ray/triangle.
Synthetic camera rays; exact source vertices/UV, no raster/lighting/FPS claim.
"""
import argparse,pathlib,math,random,hashlib,struct,json,collections,array
from compile_resource_ir import load,write
from compile_native_geometry_bvh import word as gw,floats3
from pack_native_bvh_nodes import word as bw,LEAF,MASK
def sub(a,b):return tuple(x-y for x,y in zip(a,b))
def dot(a,b):return sum(x*y for x,y in zip(a,b))
def cross(a,b):return (a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0])
def ray_triangle(o,d,a,b,c):
 e1=sub(b,a);e2=sub(c,a);p=cross(d,e2);det=dot(e1,p)
 if abs(det)<1e-12:return None
 inv=1/det;s=sub(o,a);u=dot(s,p)*inv
 if u<0 or u>1:return None
 q=cross(s,e1);v=dot(d,q)*inv
 if v<0 or u+v>1:return None
 t=dot(e2,q)*inv
 if t<0:return None
 return t,u,v
def ray_aabb(o,d,b):
 lo=0.;hi=1e30
 for i in range(3):
  mn=b[i]-1e-9;mx=b[i+3]+1e-9
  if d[i]==0:
   if not mn<=o[i]<=mx:return False
  else:
   x=(mn-o[i])/d[i];y=(mx-o[i])/d[i];lo=max(lo,min(x,y));hi=min(hi,max(x,y))
   if hi<lo:return False
 return True
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('bank',type=pathlib.Path);p.add_argument('bvh',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--gpu-fixture',action='store_true');a=p.parse_args()
 m=load(a.bank/'manifest.json');r=load(a.bvh/'geometry-bvh-fixed-receipt.json')
 g=(a.bank/'geometry.u24').read_bytes();b=(a.bvh/'geometry-bvh-fixed.u24').read_bytes()
 assert hashlib.sha256(g).hexdigest()==m['files']['geometry.u24'] and hashlib.sha256(b).hexdigest()==r['payload_sha256']
 assert r['source_geometry_manifest_sha']==hashlib.sha256((a.bank/'manifest.json').read_bytes()).hexdigest()
 tab=m['layout']['tables'];pos=[floats3(g,tab['positions']['start']+4*i) for i in range(m['palettes']['positions'])]
 def uv(idx):
  p0=tab['uv']['start']+idx*3;x,y,z=(gw(g,p0+k) for k in range(3));return struct.unpack('<2f',struct.pack('<2I',x|((y&255)<<24),(y>>8)|(z<<16)))
 uvp=[uv(i) for i in range(m['palettes']['localUV'])]
 # decode lazily for actually tested original references
 cache={}
 def quad(q):
  if q not in cache:
   p0=tab['quads']['start']+q*9;pts=tuple(pos[gw(g,p0+1+2*j)&65535] for j in range(4));uvs=tuple(uvp[gw(g,p0+2+2*j)&65535] for j in range(4));cache[q]=(pts,uvs)
  return cache[q]
 nmodel=m['nativeProgramCount'];ro,no,lo=(bw(b,j) for j in (4,5,6))
 def root(i):return bw(b,ro+i)
 def node(i):
  x,y,z,meta=(bw(b,no+4*i+j) for j in range(4));bits=x|(y<<24)|(z<<48);return tuple(((bits>>(12*j))&4095)/1024-1 for j in range(6)),meta
 def ordn(i):v=bw(b,lo+i//2);return (v>>((i&1)*9))&511
 def traversal(root,o,d,total):
  if root==0xffffff:return list(range(total))
  s=[root];out=[]
  while s:
   i=s.pop();box,meta=node(i)
   if not ray_aabb(o,d,box):continue
   if meta&LEAF:
    base=meta&MASK;ct=((meta>>19)&3)+1
    out.extend(ordn(base+j) for j in range(ct))
   else:s.extend((i+1,meta))
  assert len(out)==len(set(out)) and all(o<total for o in out)
  return out
 def hits(ordinals,refs,o,d):
  result=[]
  for ordinal in ordinals:
   pts,uvs=quad(refs[ordinal])
   for tri,(i,j,k) in enumerate(((0,1,2),(2,3,0))):
    hit=ray_triangle(o,d,pts[i],pts[j],pts[k])
    if hit is None:continue
    t,u,v=hit;tex=tuple(uvs[i][x]*(1-u-v)+uvs[j][x]*u+uvs[k][x]*v for x in range(2))
    result.append((t,ordinal,tri,tex))
  return sorted(result)
 rng=random.Random(938);allmodels=[i for i in range(nmodel) if root(i)!=0xffffff];pick=rng.sample(allmodels,min(512,len(allmodels)))
 # Also real source static/complex selected fixture and some direct small models.
 pick=sorted(set(pick+[9698,17331,17441]+rng.sample([i for i in range(nmodel) if root(i)==0xffffff],32)))
 n=nonempty=totaltri=acceltri=0;hits_total=0;gpu_inputs=array.array('f');gpu_expected=array.array('f')
 for i in pick:
  p0=tab['models']['start']+3*i;begin,x,y=(gw(g,p0+j) for j in range(3));count=(x&511)+((x>>9)&511)+(y&511)+((y>>9)&511)
  if not count:continue
  refs=[gw(g,tab['references']['start']+begin+j) for j in range(count)]
  if root(i)!=0xffffff:box,_=node(root(i))
  else:
   points=[p for q in refs for p in quad(q)[0]];box=tuple(min(p[j] for p in points) for j in range(3))+tuple(max(p[j] for p in points) for j in range(3))
  center=[(box[j]+box[j+3])/2 for j in range(3)];extent=max(.1,max(box[j+3]-box[j] for j in range(3)))
  for k in range(12):
   o=tuple(center[j]+rng.uniform(-1,1)*extent*3 for j in range(3));target=tuple(center[j]+rng.uniform(-.45,.45)*extent for j in range(3));d=sub(target,o)
   if a.gpu_fixture:
    o=struct.unpack('<3f',struct.pack('<3f',*o));d=struct.unpack('<3f',struct.pack('<3f',*d))
   direct=hits(range(count),refs,o,d);ordinals=traversal(root(i),o,d,count);fast=hits(ordinals,refs,o,d)
   if a.gpu_fixture:
    gpu_inputs.extend((*o,float(i),*d,0.0))
    if direct:
     t0,ord0,tr0,uv0=direct[0];gpu_expected.extend((t0,ord0+tr0*.25,*uv0))
    else:gpu_expected.extend((-1.,-1.,0.,0.))
   assert direct==fast,('source model',i,k,len(direct),len(fast));n+=1;nonempty+=bool(direct);hits_total+=len(direct)
   totaltri+=2*count;acceltri+=2*len(ordinals)
 rec={'scope':'Conservative BVH versus brute-force actual captured original geometry triangle ray intersections and source local UV on synthetic rays; no raster/cull/AO/material/lighting/FPS claim.',
 'source_geometry_manifest_sha':r['source_geometry_manifest_sha'],'bvh_payload_sha':r['payload_sha256'],'source_programs_tested':len(pick),'source_unique_quads_tested':len(cache),
 'rays':n,'nonempty_rays':nonempty,'intersection_records_exact':hits_total,'brute_triangle_tests':totaltri,'accelerated_triangle_tests':acceltri,'triangle_test_reduction':1-acceltri/totaltri}
 a.out.mkdir(parents=True,exist_ok=False);write(a.out/'native-quad-ray-proof.json',rec)
 if a.gpu_fixture:
  assert len(gpu_inputs)==n*8 and len(gpu_expected)==n*4
  (a.out/'rays.f32').write_bytes(gpu_inputs.tobytes());(a.out/'expected.f32').write_bytes(gpu_expected.tobytes())
  (a.out/'ray-count.txt').write_text(str(n)+'\n')
 print(json.dumps(rec,indent=2))
if __name__=='__main__':main()
