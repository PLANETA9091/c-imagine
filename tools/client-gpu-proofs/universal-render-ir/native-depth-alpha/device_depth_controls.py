#!/usr/bin/env python3
"""Independent source raw vertex raster-depth oracle vs compact marker client ray equation."""
import argparse,pathlib,json,math,struct,hashlib
import numpy as np
F=lambda x:struct.unpack('<f',struct.pack('<i',x))[0]
def mat(x):return np.asarray([F(v)for v in x],dtype=np.float32).reshape((4,4)).T
def vertices(v):return np.asarray([[F(a)for a in x]for x in v],dtype=np.float32)
def project(v,P):
 q=np.column_stack((v,np.ones(len(v),np.float32)))@P.T
 return q[:,:3]/q[:,3,None]
def compare(source,target,P,zero):
 # Actual source old original posed depth quad oracle; target generic vertex prepass
 # reconstructed from immutable source local asset + raw original actor yaw.
 # Independent reference triangle raster: NDC signed triangle face and linear
 # screen-space interpolation of post-projective device depth.
 src=project(source,P);tgt=project(target,P);w,h=720,405
 px=(src[:,:2]+1)*np.asarray([w/2,h/2])
 lx=max(0,int(np.floor(px[:,0].min()))-2);hx=min(w,int(np.ceil(px[:,0].max()))+2)
 ly=max(0,int(np.floor(px[:,1].min()))-2);hy=min(h,int(np.ceil(px[:,1].max()))+2)
 xx,yy=np.meshgrid(np.arange(lx,hx)+.5,np.arange(ly,hy)+.5)
 nd=np.column_stack((xx.ravel()*2/w-1,yy.ravel()*2/h-1)).astype(np.float32)
 depth=np.full(len(nd),-np.inf);inside=np.zeros(len(nd),bool)
 ids=[(i,i+1,i+2) if j==0 else(i+2,i+3,i)for i in range(0,len(source),4)for j in range(2)]
 for ids0 in ids:
    a,b,c=src[list(ids0)].astype(float);e=b[:2]-a[:2];f=c[:2]-a[:2];det=e[0]*f[1]-e[1]*f[0]
    if det<=1e-12:continue
    q=nd.astype(float)-a[:2];u=(q[:,0]*f[1]-q[:,1]*f[0])/det;v=(e[0]*q[:,1]-e[1]*q[:,0])/det
    z=a[2]+u*(b[2]-a[2])+v*(c[2]-a[2]);z=z if zero else .5*z+.5
    ok=(u>=0)&(v>=0)&(u+v<=1)
    better=ok&(z>depth)
    depth[better]=z[better];inside[better]=(np.minimum(np.minimum(u,v),1-u-v)>1e-4)[better]
 # Exact typed shader equation, float32. No source display pixels.
 v=(np.column_stack((nd,np.zeros(len(nd),np.float32),np.ones(len(nd),np.float32)))@np.linalg.inv(P).astype(np.float32).T)[:,:3]
 rd=(v/np.sqrt(np.sum(v*v,axis=1,dtype=np.float32))[:,None]).astype(np.float32)
 nearest=np.full(len(nd),np.float32(1e30))
 for ids0 in ids:
    a,b,c=target[list(ids0)];e1=b-a;e2=c-a
    p=np.cross(rd,e2);det=np.sum(p*e1,axis=1,dtype=np.float32)
    ok=det>1e-9;inv=np.divide(1.,det,out=np.zeros_like(det),where=ok)
    s=-a;u=np.sum(p*s,axis=1,dtype=np.float32)*inv
    q=np.cross(s,e1);v=np.sum(rd*q,axis=1,dtype=np.float32)*inv
    t=np.sum(e2*q,dtype=np.float32)*inv
    ok &= (u>=0)&(v>=0)&(u+v<=1)&(t>0)&(t<nearest)
    nearest[ok]=t[ok]
 hit=nearest<1e29
 points=rd*np.minimum(nearest,1e15)[:,None]
 out=project(points,P)[:,2];out=out if zero else np.float32(.5)*out+np.float32(.5)
 valid=np.isfinite(depth);both=hit&valid
 assert np.sum(inside&~hit)==0,('missing interior source raster rays',np.sum(inside&~hit))
 err=np.abs(out[both].astype(float)-depth[both]);assert not len(err) or err.max()<2e-7
 # Exact device depth compared numerically: not a GPU rasterization proof.
 return {'candidateRays':len(nd),'nativeReferencePixels':int(valid.sum()),'markerRayPixels':int(hit.sum()),'coverageMismatch':int(np.sum(valid!=hit)),'nativeStrictInteriorPixels':int(inside.sum()),'maxDeviceDepthAbsError':float(err.max()) if len(err)else 0.,'sourceTriangleRasterVsGenericRaySharedPixels':int(both.sum()),'markerWithin1e7':int(np.sum(err<=1e-7))}
def main():
 p=argparse.ArgumentParser();p.add_argument('source_dir',type=pathlib.Path);p.add_argument('source_asset',type=pathlib.Path);p.add_argument('target_projection',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 source=json.load(open(a.source_dir/'actual-source-entity-frames.json'));local=json.load(open(a.source_asset));pr=json.load(open(a.target_projection));asset=vertices(local['originalSourceLocalPositionsF32Bits'])
 rows=[]
 for j in source:
    ms=[b for b in j['actualNativeSourceRendererOracles'] if b['sourceRawVertexStride']==12]
    if not ms:continue
    b=ms[0];raw=(a.source_dir/b['sourceActualRendererOracleMeshFile']).read_bytes();assert hashlib.sha256(raw).hexdigest()==b['sourceActualRendererOracleMeshSha256']
    gt=np.asarray(list(struct.iter_unpack('<fff',raw)),dtype=np.float32)
    mv=mat(j['actualNativeSourceModelViewBits']);dp=mat(j['actualNativeDispatcherInputPoseBits'])
    yaw=np.float32(-F(j['actualNativeRendererYawBits']))*np.float32(np.pi/180);c=np.cos(yaw,dtype=np.float32);s=np.sin(yaw,dtype=np.float32)
    rot=np.asarray([[c,0,s],[0,1,0],[-s,0,c]],np.float32)
    src=(np.column_stack((gt,np.ones(24,np.float32)))@mv.T)[:,:3]
    target=(np.column_stack((asset@rot.T+dp[:3,3],np.ones(24,np.float32)))@mv.T)[:,:3]
    for mode,P0 in pr.items():
      r=compare(src,target,mat(P0),mode=='zeroToOne')
      rows.append({'sourceUUID':j['sourceUUID'],'sourceFrame':j['sourceFrame'],'targetProjectionMode':mode,**r})
 result={'actualSourceCameraControls':len(rows)//2,'stockNativeProjectionMathModes':list(pr),'totalReferencePixels':sum(x['nativeReferencePixels']for x in rows),'totalMarkerPixels':sum(x['markerRayPixels']for x in rows),'totalCoverageMismatch':sum(x['coverageMismatch']for x in rows),'totalStrictInteriorPixels':sum(x['nativeStrictInteriorPixels']for x in rows),'maxDeviceDepthAbsError':max(x['maxDeviceDepthAbsError']for x in rows),'rows':rows,'actualGpuRasterization':False}
 a.out.write_text(json.dumps(result,indent=2));print({k:v for k,v in result.items()if k!='rows'})
if __name__=='__main__':main()
