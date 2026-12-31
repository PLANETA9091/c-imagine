#!/usr/bin/env python3
"""Actual captured original source primitive and texture CPU ray/depth-order audit.
No generated source screenshots; no runtime owner changes."""
import argparse,hashlib,io,json,math,pathlib,struct,zipfile
import numpy as np
from PIL import Image
F=lambda x:struct.unpack('<f',struct.pack('<i',x))[0]
def h(b):return hashlib.sha256(b).hexdigest()
def vertices(raw,stride,uv=False):
    p=np.asarray([struct.unpack_from('<fff',raw,i)for i in range(0,len(raw),stride)],dtype=np.float64)
    t=np.asarray([struct.unpack_from('<ff',raw,i+16)for i in range(0,len(raw),stride)],dtype=np.float64) if uv else None
    ids=np.asarray([[i,i+1,i+2] if j==0 else [i+2,i+3,i] for i in range(0,len(p),4)for j in range(2)])
    return p[ids],None if t is None else t[ids]
def hits(ro,rd,tris,uv=None,alpha=None,cull=False):
    best=np.full(len(rd),np.inf)
    for k,t in enumerate(tris):
        a,b,c=t;e1=b-a;e2=c-a
        p=np.cross(rd,e2);det=p@e1
        ok=(det>1e-10) if cull else (abs(det)>1e-10)
        inv=np.divide(1,det,out=np.zeros_like(det),where=ok)
        s=ro-a; u=np.einsum('ij,ij->i',s,p)*inv
        q=np.cross(s,e1);v=np.einsum('ij,ij->i',rd,q)*inv
        d=(q@e2)*inv
        ok &= (u>=0)&(v>=0)&(u+v<=1)&(d>1e-6)&(d<best)
        if uv is not None:
            ix=np.flatnonzero(ok)
            if len(ix):
                tex=uv[k][0]+u[ix,None]*(uv[k][1]-uv[k][0])+v[ix,None]*(uv[k][2]-uv[k][0])
                # Actual source state native blur=false/mipmap=false, exact source bytes. Nearest.
                y=np.clip(np.floor(tex[:,1]*alpha.shape[0]).astype(int),0,alpha.shape[0]-1)
                x=np.clip(np.floor(tex[:,0]*alpha.shape[1]).astype(int),0,alpha.shape[1]-1)
                ok[ix[alpha[y,x]<26]]=False
        best[ok]=d[ok]
    return best
def main():
 p=argparse.ArgumentParser();p.add_argument('source_dir',type=pathlib.Path);p.add_argument('source_mod_jar',type=pathlib.Path);p.add_argument('source_local_asset',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 frames=json.load(open(a.source_dir/'actual-source-entity-frames.json'))
 locals=json.load(open(a.source_local_asset));cpu={(x['sourceUUID'],x['sourceFrame']):x for x in locals['actualSourceCpuControls']}
 reports=[];drawn=0;bad=0;exact=0;maxerr=0
 seen=set(); source_asset=np.asarray([[F(v)for v in x]for x in locals['originalSourceLocalPositionsF32Bits']],dtype=np.float32)
 for j in frames:
    key=(j['sourceUUID'],j['sourceFrame'])
    if key not in cpu:continue
    oracles=j['actualNativeSourceRendererOracles'];mask=next(b for b in oracles if b['sourceRawVertexStride']==12);body=next(b for b in oracles if b['sourceRawVertexStride']==36)
    mr=(a.source_dir/mask['sourceActualRendererOracleMeshFile']).read_bytes();br=(a.source_dir/body['sourceActualRendererOracleMeshFile']).read_bytes()
    assert h(mr)==mask['sourceActualRendererOracleMeshSha256'] and h(br)==body['sourceActualRendererOracleMeshSha256']
    actual=np.asarray(list(struct.iter_unpack('<fff',mr)),dtype=np.float32)
    orig=np.asarray([[F(v)for v in x]for x in cpu[key]['actualNativeSourceDryBranchPositions']],dtype=np.float32)
    assert np.array_equal(actual,orig),('actual native old source reconstruction mismatch',key,np.max(abs(actual-orig)))
    yaw=np.float32(math.radians(-F(j['actualNativeRendererYawBits'])));c=np.cos(yaw,dtype=np.float32);s=np.sin(yaw,dtype=np.float32)
    rot=np.asarray([[c,0,s],[0,1,0],[-s,0,c]],dtype=np.float32)
    dp=np.asarray([F(v)for v in j['actualNativeDispatcherInputPoseBits']],dtype=np.float32).reshape((4,4)).T
    # Current fixture input only translation; camera-space native target probe uses source camera controls.
    assert np.array_equal(dp[:3,:3],np.eye(3,dtype=np.float32))
    posed=(source_asset@rot.T+dp[:3,3]).astype(np.float32)
    err=float(np.max(abs(posed-actual)));maxerr=max(maxerr,err)
    assert err<=1e-6,('generic raw yaw local transform error',err)
    exact+=int(np.sum(posed.view(np.uint32)==actual.view(np.uint32)))
    if j['sourceUUID'] in seen:continue
    seen.add(j['sourceUUID'])
    mt,_=vertices(mr,12);bt,bu=vertices(br,36,True)
    with zipfile.ZipFile(a.source_mod_jar) as z:
      t=body['sourceNativeTextureResource'];ns,path=t['sourceTextureId'].split(':',1);raw=z.read('assets/'+ns+'/'+path);assert h(raw)==t['sourceTextureSha256']
    alpha=np.asarray(Image.open(io.BytesIO(raw)).convert('RGBA'))[:,:,3]
    center=mt.reshape(-1,3).mean(axis=0)
    rays=[]; n=36;grid=np.linspace(-1.3,1.3,n)
    for d in [(1,0,0),(-1,0,0),(0,1,0),(0,-1,0),(0,0,1),(0,0,-1),(1,1,1),(-1,1,1),(1,1,-1),(-1,1,-1),(1,-1,1),(-1,-1,-1)]:
      dv=np.asarray(d,dtype=float);dv/=np.linalg.norm(dv)
      u=np.cross(dv,[0,1,0] if abs(dv[1])<.9 else [1,0,0]);u/=np.linalg.norm(u);v=np.cross(dv,u)
      yy,xx=np.meshgrid(grid,grid,indexing='ij')
      ro=np.broadcast_to(center+dv*5,(n*n,3)).copy()
      dest=center+xx.reshape(-1,1)*u+yy.reshape(-1,1)*v
      rd=dest-ro;rd/=np.linalg.norm(rd,axis=1)[:,None]
      m=hits(ro,rd,mt,cull=True);b=hits(ro,rd,bt,bu,alpha,False)
      false_hide=np.isfinite(m)&np.isfinite(b)&(m+1e-6<b)
      body_first_mask_later=np.isfinite(b)&false_hide
      rays.append({'viewDirection':list(d),'rays':len(rd),'sourceVisibleBody':int(np.sum(np.isfinite(b))),'sourceDepthMaskHits':int(np.sum(np.isfinite(m))),'wouldWronglyClipEarlierSourceBody':int(np.sum(body_first_mask_later))})
    report={'sourceUUID':key[0],'sourceTypeProvenanceOnly':j['sourceTypeId'],'actualSourceTextureSHA256':h(raw),'views':rays}
    reports.append(report);drawn+=sum(x['rays']for x in rays);bad+=sum(x['wouldWronglyClipEarlierSourceBody']for x in rays)
 assert bad>0,'Expected source original body earlier than mask on some views'
 result={'schema':'cim.native-source-depth-order-controls.v1','originalSourceCpuCameraControls':len(cpu),'originalCpuSourceAllPosedRawVerticesBitExact':len(cpu)*24,'genericRawYawCoordinateExactCount':exact,'genericRawYawCoordinateCount':len(cpu)*24*3,'genericRawYawMaxPositionError':maxerr,'actualSourceTextureAlphaAndTriangleRays':drawn,'sourceBodyWrongClippingIfDepthMaskFirst':bad,'sourceActors':reports,'sourceBodyMustBeDrawnOpaqueBeforeMask':True,'graphicsLaunched':False}
 a.out.write_text(json.dumps(result,indent=2));print('PASS original native source raw masks, generic immutable geometry/yaw error',maxerr,'rays',drawn,'actual earlier source body would be clipped',bad)
if __name__=='__main__':main()
