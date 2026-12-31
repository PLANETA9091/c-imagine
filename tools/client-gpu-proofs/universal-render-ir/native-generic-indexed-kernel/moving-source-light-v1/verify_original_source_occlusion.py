#!/usr/bin/env python3
"""Conservative independent source original neighboring geometry occlusion
bound for comparison of GKL burner-only numeric lit oracle and genuine native
original source mixed-renderer framebuffer. Other native q alpha NOT assumed;
any nearer original geometry is excluded as potentially occluding.
"""
import argparse,json,pathlib,struct,hashlib
import numpy as np
from PIL import Image
P=pathlib.Path
F=lambda x:struct.unpack('<f',struct.pack('<I',int(x)&0xffffffff))[0]
I=lambda x:struct.unpack('<i',struct.pack('<I',int(x)&0xffffffff))[0]
def need(x,m):
 if not x:raise ValueError(m)
def cross(a,b):return a[...,0]*b[...,1]-a[...,1]*b[...,0]
def main():
 a=argparse.ArgumentParser(description=__doc__)
 for name in ('source','gkl','map','palette','projection','out'):a.add_argument(name,type=P)
 a=a.parse_args();p=json.loads(a.palette.read_bytes())['packetBytes'];inv={b:i for i,b in enumerate(p)};raw=bytes(inv[x]for x in a.map.read_bytes())
 def rd(off):
  x=0
  for b in raw[off:off+5]:x=x*192+b
  return x
 w=[rd(15600+5*i)for i in range(40)]
 events=[json.loads(l)for l in (a.source/'native-visual-source.jsonl').open()]
 fr=next(x for x in events if x.get('visualEvent')=='actual-source-rendered-frame'and x['frameIndex']==104)
 q0=next(x for x in events if x.get('visualEvent')=='native-source-vertex-bulk-submission'and x['contextId']==3)
 pos0=np.array(list(map(F,q0['actualPoseMatrixF32Bits']))).reshape(4,4).T
 M=np.array(list(map(F,w[17:26]))).reshape(3,3).T
 b=np.array([I(x)for x in w[11:14]])+list(map(F,w[14:17]))+list(map(F,w[26:29]))-np.array(fr['actualCameraXYZ'])
 Pj=np.array(list(map(F,fr['actualProjectionF32Bits']))).reshape(4,4).T
 h,d=fr['actualHeight'],fr['actualWidth'];mask=np.load(a.projection/'native-original-source-projected-mask.npy')
 rgb=np.load(a.projection/'native-original-source-projected-reference-rgb.npy');depth=np.load(a.projection/'native-original-source-projected-device-distance.npy')
 actual=np.array(Image.open(a.source/fr['actualFramebufferFile']).convert('RGB')).astype('int16');err=np.abs(actual-rgb.astype('int16'))
 need(mask.shape==depth.shape==(h,d),'source projection size')
 neighbor=np.full((h,d),np.inf);owner=np.full((h,d),-1,dtype=np.int16);count=0
 for q in events:
  if q.get('visualEvent')!='native-source-vertex-bulk-submission'or q['contextId']==3:continue
  mat=np.array(list(map(F,q['actualPoseMatrixF32Bits']))).reshape(4,4).T
  need(np.array_equal(mat[:3,:3],pos0[:3,:3])and np.array_equal(mat[:3,:3],np.eye(3)),'source native chunk pose must be same linear frame')
  v=np.array(list(map(F,q['actualBakedQuad']['rawVertexWords']))).reshape(4,8)[:,:3]
  # Here the source actual original raw source chunk command proves identity
  # linear and source local translation; no per-block geometry reconstruction.
  v=(v+mat[:3,3]-pos0[:3,3])@M.T+b
  clip=np.c_[v,np.ones(4)]@Pj.T
  need((clip[:,3]>0).all(),'other source geometry behind camera unsupported')
  screen=clip[:,:2]/clip[:,3:4]*[d/2,-h/2]+[d/2,h/2]
  for tri in ((0,1,2),(2,3,0)):
   xyz=screen[list(tri)];p0,p1,p2=xyz;det=cross(p1-p0,p2-p0)
   if abs(det)<1.e-12:continue
   x0,y0=np.maximum(np.floor(np.min(xyz,axis=0)).astype(int),[0,0]);x1,y1=np.minimum(np.ceil(np.max(xyz,axis=0)).astype(int)+1,[d,h])
   if x1<=x0 or y1<=y0:continue
   yy,xx=np.mgrid[y0:y1,x0:x1];xy=np.stack([xx+.5,yy+.5],-1)
   t1=cross(xy-p0,p2-p0)/det;t2=cross(p1-p0,xy-p0)/det;t0=1-t1-t2;weights=np.stack([t0,t1,t2],axis=-1)
   inside=(weights>=0).all(-1);z=1/(weights/clip[list(tri),3]).sum(-1)
   n=neighbor[y0:y1,x0:x1];inside&=z<n;n[inside]=z[inside];owner[y0:y1,x0:x1][inside]=q['contextId']
  count+=1
 allmask=mask>=0
 possible=allmask&(neighbor<=depth+1.e-6);remaining=allmask&~possible
 def stats(m):return {'n':int(m.sum()),'exact':int((m&(err.max(axis=2)==0)).sum()),'MAE':float(err[m].mean())if m.any()else None,'maxChannelError':int(err[m].max())if m.any()else None}
 report={'scope':__doc__,'actualOriginalOtherSubmittedQuads':count,'fullBurnerOnlyNumericProjection':stats(allmask),'conservativelyPossiblyOccludedByOtherOriginalNativeGeometry':stats(possible),'remainingUnknownBERAndOtherPasses':stats(remaining),
  'sourceActualNativeFramebufferSha256':fr['actualFramebufferSha256'],'actualSourceOtherGeometryPossibleOwners':{str(k):int((possible&(owner==k)).sum())for k in sorted(set(owner[possible]))},
  'actualSourceMipmapLevelsZero':True,'exactOriginalSourceFramebufferParityClaim':False}
 a.out.write_text(json.dumps(report,indent=2)+'\n');print(report)
if __name__=='__main__':main()
