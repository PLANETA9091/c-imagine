#!/usr/bin/env python3
"""Actual GPU result verification. Distinguish equivalent depth geometry and
unresolved overlapping-surface order; never count other UV/material as exact."""
import argparse,pathlib,array,struct,hashlib,math,json
from compile_resource_ir import load,write
from compile_native_geometry_bvh import word,floats3
from verify_native_quad_ray import ray_triangle
def arr(p):
 a=array.array('f');a.frombytes(p.read_bytes());return a
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('fixture',type=pathlib.Path);p.add_argument('bank',type=pathlib.Path);p.add_argument('--reference-rays',type=pathlib.Path);a=p.parse_args()
 x=arr(a.fixture/'expected.f32');y=arr(a.fixture/'gpu.f32');rays=arr(a.reference_rays or a.fixture/'rays.f32')
 assert len(x)==len(y) and len(x)%4==0 and len(rays)==len(x)*2
 m=load(a.bank/'manifest.json');g=(a.bank/'geometry.u24').read_bytes();assert hashlib.sha256(g).hexdigest()==m['files']['geometry.u24'];tab=m['layout']['tables']
 def pos(pi):return floats3(g,tab['positions']['start']+4*pi)
 def uv(i):
  p0=tab['uv']['start']+i*3;a,b,c=(word(g,p0+j) for j in range(3));return struct.unpack('<2f',struct.pack('<2I',a|((b&255)<<24),(b>>8)|(c<<16)))
 def selected(model,encoded,origin,direction):
  ordinal=int(encoded);tri=int(round((encoded-ordinal)*4))
  assert tri in (0,1)
  p0=tab['models']['start']+model*3;begin,u,v=(word(g,p0+j) for j in range(3));count=(u&511)+((u>>9)&511)+(v&511)+((v>>9)&511);assert 0<=ordinal<count
  q=word(g,tab['references']['start']+begin+ordinal);p0=tab['quads']['start']+q*9
  points=[pos(word(g,p0+1+2*j)&65535) for j in range(4)];uvs=[uv(word(g,p0+2+2*j)&65535) for j in range(4)]
  i,j,k=((0,1,2),(2,3,0))[tri];hit=ray_triangle(origin,direction,points[i],points[j],points[k])
  if hit is None:return None
  t,u,v=hit;tex=tuple(uvs[i][cc]*(1-u-v)+uvs[j][cc]*u+uvs[k][cc]*v for cc in range(2));return (t,*tex)
 n=len(x)//4;nh=0;miss=0;orddiff=0;maxdt=0.;maxuv=0.;ties=[];bad=[]
 for i in range(n):
  a0=tuple(x[i*4:i*4+4]);b0=tuple(y[i*4:i*4+4]);model=int(rays[i*8+3]);o=tuple(rays[i*8:i*8+3]);d=tuple(rays[i*8+4:i*8+7])
  if (a0[0]<0)!=(b0[0]<0):miss+=1;bad.append({'ray':i,'kind':'hit_miss','model':model});continue
  if a0[0]<0:continue
  nh+=1
  if a0[1]!=b0[1]:
   orddiff+=1;got=selected(model,b0[1],o,d);exp=selected(model,a0[1],o,d)
   if got is None or exp is None:bad.append({'ray':i,'model':model,'kind':'not_native_triangle'});continue
   separation=abs(got[0]-exp[0]);uv_error=max(abs(got[1]-b0[2]),abs(got[2]-b0[3]))
   if separation>1e-6 or uv_error>1e-4 or abs(got[0]-b0[0])>(2e-5 if a.reference_rays else 1e-6):
    bad.append({'ray':i,'model':model,'kind':'not_close_original_surface','separation':separation,'uv_error':uv_error})
   else:ties.append({'ray':i,'model':model,'reference':a0[1],'gpu':b0[1],'distance_separation':separation,'gpu_uv_error':uv_error})
   continue
  maxdt=max(maxdt,abs(a0[0]-b0[0]));maxuv=max(maxuv,abs(a0[2]-b0[2]),abs(a0[3]-b0[3]))
  if max(abs(a0[j]-b0[j]) for j in (0,2,3))>1e-4:bad.append({'ray':i,'model':model,'kind':'numeric'})
 report={'scope':'Actual RTX OpenGL diagnostic: F32 original quad BVH ray hits. Hit/miss and same original triangle numeric comparison; overlapping/coplanar source primitive tie order not resolved. Not in-game scene/raster/material/FPS proof.','transformed_source_pose_fixture':bool(a.reference_rays),
 'renderer':(a.fixture/'gl.log').read_text().splitlines()[0],'rays':n,'matched_hit_presence':n-miss,'actual_nonempty':nh,'same_original_triangle':nh-orddiff,
 'different_original_triangle':orddiff,'verified_close_original_surface_ties':len(ties),'unresolved_not_close_or_hit_errors':len(bad),
 'same_triangle_max_distance_error':maxdt,'same_triangle_max_local_uv_error':maxuv,'max_tie_distance_separation':max((q['distance_separation'] for q in ties),default=0),
 'max_tie_gpu_local_uv_error':max((q['gpu_uv_error'] for q in ties),default=0),'gpu_raw_sha256':hashlib.sha256((a.fixture/'gpu.f32').read_bytes()).hexdigest()}
 write(a.fixture/'actual-gpu-ray-receipt.json',report);write(a.fixture/'actual-gpu-ray-ties.json',ties);write(a.fixture/'actual-gpu-ray-errors.json',bad)
 print(json.dumps(report,indent=2));assert miss==0 and not bad and len(ties)==orddiff
if __name__=='__main__':main()
