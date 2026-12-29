#!/usr/bin/env python3
"""Independent numerical check using original GLSL executed by a real CPU GL
worker and decoding the produced target texture's data records. This is not a
pixel proof of the target shader; it certifies the transported source data and
normal/position math at matched original clock samples.
"""
import argparse,hashlib,io,json,os,pathlib,struct,subprocess,zipfile
import numpy as np
from PIL import Image

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('pack',type=pathlib.Path);p.add_argument('worker',type=pathlib.Path);p.add_argument('source_shader',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
 report=json.loads(a.pack.with_suffix('.json').read_text());mesh=report['sourceMesh'];payload=report['sourceBytes'];assert hashlib.sha1(a.pack.read_bytes()).hexdigest()==report['targetPackSha1']
 def blob(h):
  p=a.source/'instance-blobs'/(h+'.bin');assert hashlib.sha256(p.read_bytes()).hexdigest()==h;return p
 raw=blob(payload).read_bytes();pos=np.array(struct.unpack_from('<3f',raw,28));speed,phase=struct.unpack_from('<2f',raw,40);axis=np.array(struct.unpack_from('<3b',raw,48))/127.
 rows=[]
 for l in (a.source/'instances.jsonl').open():
  r=json.loads(l)
  if any(i['instanceBytes']==payload and any(m['vertices']==mesh for m in i['meshes']) for i in r.get('nativeOwnedInstances',[])):
   rows.append(r['nativeFrameContext'])
 assert len(rows)>=5
 sample=[rows[int(i)] for i in np.linspace(0,len(rows)-1,7)];spec=[]
 for j,row in enumerate(sample):spec.append(f'{blob(mesh)}\t{blob(payload)}\t{blob(row["rawNativeFrameUniforms"])}\t{a.out/f"source-{j}.bin"}\n')
 (a.out/'cases.tsv').write_text(''.join(spec));env=dict(os.environ,CIM_REQUIRE_CPU='1',__EGL_VENDOR_LIBRARY_FILENAMES='/usr/share/glvnd/egl_vendor.d/50_mesa.json',LIBGL_ALWAYS_SOFTWARE='1',GALLIUM_DRIVER='llvmpipe',LP_NUM_THREADS='1');env.pop('DISPLAY',None);env.pop('WAYLAND_DISPLAY',None);run=subprocess.run([str(a.worker),str(a.source_shader),str(a.out/'cases.tsv')],env=env,capture_output=True,text=True,check=True);print(run.stdout);assert 'llvmpipe' in run.stdout or 'softpipe' in run.stdout
 z=zipfile.ZipFile(a.pack);img=np.array(Image.open(io.BytesIO(z.read('assets/c-imagine/textures/block/cim_client_exact/geometry.png'))).convert('RGBA'));model=json.loads(z.read('assets/c-imagine/models/cim_client_exact/geometry.json'));assert len(model['elements'])==report['sourceFaces'];decoded=[];data=[]
 for e in model['elements']:
  u0,v0,u1,v1=e['faces']['south']['uv'];h,w=img.shape[:2];corners=[(u0,v0),(u0,v1),(u1,v1),(u1,v0)]
  for j,(u,v) in enumerate(corners):
   x,y=int(u*w/16),int(v*h/16);assert tuple(img[y,x,:3])==(249,57,196) and tuple(img[y,x+12,:3])==(62,184,10);values=struct.unpack('<8f',img[y,x+1:x+12,:3].tobytes()[:32]);r=img[y,x+14,:3];assert r[0]==j;decoded.append(values);data.append(r[1:])
 decoded=np.array(decoded);data=np.array(data);results=[]
 for j,row in enumerate(sample):
  actual=np.fromfile(a.out/f'source-{j}.bin',dtype='<f4').reshape(-1,4,4);seconds=row['sourceRenderSeconds'];angle=np.deg2rad((phase+seconds*speed)%360);c=np.cos(angle);s=np.sin(angle)
  def rotate(v):return v*c+np.cross(axis,v)*s+axis*np.sum(v*axis,axis=1)[:,None]*(1-c)
  animated=rotate(decoded[:,:3])+pos+.5;normal=rotate(decoded[:,5:8]);pe=float(np.linalg.norm(animated-actual[:,0,:3],axis=1).max());ne=float(np.linalg.norm(normal-actual[:,1,:3],axis=1).max());le=float(np.abs(data/256.-actual[:,3,2:4]).max());assert pe<5e-5 and ne<5e-5 and le<1e-6
  results.append({'actualOriginalSourceFrameTime':seconds,'vertices':len(decoded),'maxPositionErrorBlockUnits':pe,'maxNormalError':ne,'maxOriginalLightCoordError':le})
 out={'actualSourceGLSLExecutedOnCPU':True,'targetMetadataRecordsDecoded':len(decoded),'independentOriginalClockSamples':len(results),'vertexComparisons':sum(r['vertices'] for r in results),'maxPositionErrorBlockUnits':max(r['maxPositionErrorBlockUnits'] for r in results),'maxNormalError':max(r['maxNormalError'] for r in results),'maxOriginalLightCoordError':max(r['maxOriginalLightCoordError'] for r in results),'actualVanillaShaderPixelProof':False,'samples':results};(a.out/'verification.json').write_text(json.dumps(out,indent=2));print(out)
if __name__=='__main__':main()
