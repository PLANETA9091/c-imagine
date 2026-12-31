#!/usr/bin/env python3
"""Actual original source image ROI from independent original raw BakedQuad
source geometry/material alpha and all sampled original source occluders.
No rendered colors generated, no source/target screenshots modified. Conservative
exclude any nearer non-air unsampled source raw cell AABB (not a full world
visibility proof). Report direct native source-vs-stock pixel measurements only.
"""
import argparse,collections,hashlib,json,math,struct
from pathlib import Path
import numpy as np
from PIL import Image
from resolve_native_atlas_uv import AtlasResolver
from compile_native_context_quad_programs import LAYERS
PHASES=('baseline','state-edit','neighbor-edit','diagonal-edit','restore')
def L(p):return json.loads(Path(p).read_text())
def sha(b):return hashlib.sha256(b).hexdigest()
def f(u):return struct.unpack('<f',struct.pack('<I',u&0xffffffff))[0]
def need(c,m):
 if not c:raise ValueError(m)
def inner(m,n=2):
 z=m.copy()
 for dy in range(-n,n+1):
  for dx in range(-n,n+1):
   if dy or dx:z &= np.roll(np.roll(m,dy,axis=0),dx,axis=1)
 z[:n,:]=False;z[-n:,:]=False;z[:,:n]=False;z[:,-n:]=False
 return z
def main():
 a=argparse.ArgumentParser()
 for k in ('sourceRun','pageReceipt','baseBank','nativeAtlas','shapeCensus','out'):a.add_argument(k,type=Path)
 a.add_argument('--target',type=Path);a.add_argument('--camera',type=float,nargs=3,default=[7.,103.82,-7.2]);a.add_argument('--pitch',type=float,default=13.);a.add_argument('--fov',type=float,default=70.);p=a.parse_args();d=L(p.pageReceipt);wanted={tuple(x)for x in d['positions']}
 sprites={s['name']:s for s in L(p.baseBank/'sprites.json')};resolver=AtlasResolver(p.nativeAtlas,sprites)
 cache={};qcache={};src={};stateIds=set()
 for phase in PHASES:
  r=L(p.sourceRun/(phase+'-native-context.json'));rows=r['samples']+r['vanillaNeighborSamples'];w={}
  for s in rows:
   pos=tuple(s['sourcePosition'])
   for q in s['sourceOpticalContext']:
    t=tuple(pos[i]+q['offset'][i]for i in range(3));nf=q['facts'];need(w.setdefault(t,nf)==nf,'actual original optical overlap disagreement');stateIds.add(nf['nativeStatePlusOne']-1)
  src[phase]=(rows,w)
 nativeAir={}
 for line in p.shapeCensus.open():
  r=json.loads(line)
  if r.get('nativeId')in stateIds:nativeAir[r['nativeId']]=r['air']
  if len(nativeAir)==len(stateIds):break
 need(len(nativeAir)==len(stateIds),'original native source state air property missing')
 cam=np.array(p.camera,dtype=np.float64);theta=math.radians(p.pitch);c,s=math.cos(theta),math.sin(theta);F=1./math.tan(math.radians(p.fov)/2)
 p.out.mkdir(parents=True,exist_ok=True);reports=[];before=None
 def material(q):
  key=(q['sprite'],tuple(q['atlasBoundsBits']),tuple(q['rawPackedVertices'][8*j+k]for j in range(4)for k in (4,5)))
  if key not in qcache:
   mat,uv,proof=resolver.resolve(q)
   if mat not in cache:
    slot,w,h,rgba=resolver.material(mat);cache[mat]=np.frombuffer(rgba,np.uint8).reshape(h,w,4)[:,:,3].astype(np.float64)/255.
   qcache[key]=(cache[mat],np.array([[f(u),f(v)]for u,v in uv]),proof)
  return qcache[key]
 for phase,(rows,rawWorld)in src.items():
  sourceP=p.sourceRun/(phase+'.png');source=np.array(Image.open(sourceP).convert('RGB')).astype(np.int16);H,W=source.shape[:2]
  yy,xx=np.mgrid[0:H,0:W];vx=((xx+.5)*2/W-1)/(F/(W/H));vy=(1-(yy+.5)*2/H)/F;vz=np.full_like(vx,-1.);rays=np.stack((vx,c*vy+s*vz,-s*vy+c*vz),axis=-1)
  depth=np.full((H,W),np.inf);owner=np.full((H,W),-1,dtype=np.int16);face=np.full((H,W),-1,dtype=np.int16)
  sourcePos={}
  for si,x in enumerate(rows):
   pos=tuple(x['sourcePosition']);sourcePos[pos]=si
   for l in x['sourceLayers']:
    layer=LAYERS.index(l['layer'].split('[',1)[1].split(':',1)[0]);need(layer in (0,1,2),'source translucent model geometry cannot assign opaque depth')
    offset=np.array(l['sourceOffset'],np.float64)+np.array(pos,np.float64)
    mesh=(p.sourceRun/l['meshFile']).read_bytes();need(sha(mesh)==l['meshSha256'],'actual original source native buffer checksum')
    sourceNative=list(struct.iter_unpack('<8I',mesh));need(len(sourceNative)==len(l['sourceBakedQuads'])*4,'actual source native layer final geometry count')
    for qi,q in enumerate(l['sourceBakedQuads']):
     raw=q['rawPackedVertices'];pts=np.array([[f(raw[j*8+k])for k in range(3)]for j in range(4)],dtype=np.float64)+offset
     final=sourceNative[qi*4:qi*4+4];alpha=np.array([((v[3]>>24)&255)/255. for v in final])
     # Actual original native vertex positions include original layout; source
     # offset handling is exact native source, use original descriptor positions
     # and verify current source zero offset in this fixture.
     need(all(v==0 for v in l['sourceOffset']),'nonzero original native model offset unsupported ROI')
     need(np.array_equal(pts,np.array([[f(v[k])for k in range(3)]for v in final])+np.array(pos)),'actual original native final vertex positions differ')
     ap,uv,_=material(q)
     for tri in ((0,1,2),(2,3,0)):
      tet=pts[list(tri)];rel=tet-cam;view=np.array([rel[:,0],c*rel[:,1]-s*rel[:,2],s*rel[:,1]+c*rel[:,2]]).T
      if np.any(view[:,2]>=0):raise ValueError('actual native geometry crosses camera, ROI not admitted')
      px=(view[:,0]/(-view[:,2])*(F/(W/H))*.5+.5)*W;py=(.5-view[:,1]/(-view[:,2])*F*.5)*H
      x0=max(0,int(np.floor(px.min()))-1);x1=min(W,int(np.ceil(px.max()))+1);y0=max(0,int(np.floor(py.min()))-1);y1=min(H,int(np.ceil(py.max()))+1)
      if x0>=x1 or y0>=y1:continue
      rr=rays[y0:y1,x0:x1,:];v1,v2=tet[1]-tet[0],tet[2]-tet[0];pv=np.cross(rr,v2);det=np.dot(pv,v1);ok=det>1.e-12
      safe=np.where(ok,det,1.);sv=cam-tet[0];u0=np.dot(pv,sv)/safe;qv=np.cross(sv,v1);v0=np.dot(rr,qv)/safe;t0=np.dot(v2,qv)/safe
      old=depth[y0:y1,x0:x1];ok&=(u0>=0)&(v0>=0)&(u0+v0<=1)&(t0>0)&(t0<=old)
      if layer!=0 and ok.any():
       bar=np.stack((1-u0-v0,u0,v0),axis=-1);tex=np.dot(bar,uv[list(tri)]);tx=np.clip(np.floor(tex[:,:,0]*ap.shape[1]).astype(int),0,ap.shape[1]-1);ty=np.clip(np.floor(tex[:,:,1]*ap.shape[0]).astype(int),0,ap.shape[0]-1)
       a0=ap[ty,tx]*np.dot(bar,alpha[list(tri)]);ok&=a0>=(.1 if layer==1 else .5)
      old[ok]=t0[ok];owner[y0:y1,x0:x1][ok]=si;face[y0:y1,x0:x1][ok]=('down','up','north','south','west','east').index(q['face'])
  # Candidate nearest among actual original source geometry observed. Exclude
  # unknown unsampled raw non-air cell conservative AABB in front (source
  # ordinary original fixture model extents can overlap neighboring cells).
  selected=np.isin(owner,[sourcePos[x]for x in wanted]);eligible=selected.copy()
  iy,ix=np.where(selected);rr=rays[iy,ix];tt=depth[iy,ix]
  unknownNear=np.zeros(len(ix),bool)
  for pos,z in rawWorld.items():
   state=z['nativeStatePlusOne']-1
   if pos in sourcePos or nativeAir[state]:continue
   lo=np.array(pos,dtype=np.float64);hi=lo+1.
   with np.errstate(divide='ignore',invalid='ignore'):
    a0=(lo-cam)/rr;b0=(hi-cam)/rr
   near=np.maximum(np.minimum(a0,b0).max(axis=1),0.);far=np.maximum(a0,b0).min(axis=1)
   unknownNear |= (far>=near)&(near>0)&(near<tt-1e-6)
  eligible[iy[unknownNear],ix[unknownNear]]=False
  np.save(p.out/(phase+'-all-observed-owner.npy'),owner);np.save(p.out/(phase+'-source-candidate-mask.npy'),eligible);np.save(p.out/(phase+'-source-actual-visible-face.npy'),face)
  per=[];report={'phase':phase,'sourceImageSHA256':sha(sourceP.read_bytes()),'sourceScreenshotSize':[W,H],'sourceActualObservedModelPositions':len(sourcePos),'sourceRawUnsampledNearerOpaqueOrUnknownExcluded':int((selected&~eligible).sum()),'sourceCandidatePixels':int(eligible.sum()),'sourceObservedNearestCandidatePixels':int(selected.sum()),'sourceModelMasks':per}
  target=None
  if p.target:
   matches=sorted(p.target.glob('*-'+phase+'-settled.png'))
   if not matches:matches=sorted(p.target.glob('*-'+phase+'-timeout-last.png'))
   if not matches:matches=sorted(p.target.glob(phase+'.png'))
   if matches:
    need(len(matches)==1,'ambiguous actual target screenshot');target=np.array(Image.open(matches[0]).convert('RGB')).astype(np.int16);need(target.shape==source.shape,'actual original vs target screenshot dimensions differ')
    delta=np.abs(source-target);diff=np.any(delta!=0,axis=-1)
    def metric(m):return {'pixels':int(m.sum()),'exactPixels':int((m&~diff).sum()),'MAE':float(delta[m].mean())if m.any()else None,'maxChannel':int(delta[m].max())if m.any()else None}
    report['actualStockTargetSHA256']=sha(matches[0].read_bytes());report['actualSourceVsStockCandidateMask']=metric(eligible);report['actualSourceVsStockFullFrame']=metric(np.ones_like(eligible))
  for pos in sorted(wanted):
   mask=eligible&(owner==sourcePos[pos]);er=inner(mask)
   row={'position':pos,'sourceNativeModelID':rows[sourcePos[pos]]['sourceNativeId'],'sourceCandidatePixels':int(mask.sum()),'source2pxStableInteriorPixels':int(er.sum()),'sourceNativeNominalFacePixels':{str(int(v)):int(((face==v)&mask).sum())for v in np.unique(face[mask])}}
   np.save(p.out/(phase+'-instance-'+str(sourcePos[pos])+'-mask.npy'),mask)
   if target is not None:row['actualSourceVsStock']=metric(mask);row['actualSourceVsStockInterior2px']=metric(er)
   per.append(row)
  reports.append(report)
 out={'scope':'Actual source original source native screenshots and optional actual stock screenshot comparison; original raw source geometry/texture alpha only diagnostic mask, not a reconstruction of source color, edges/unsampled native occlusion conservative. No full-scene visual parity claim.','camera':cam.tolist(),'yaw':180,'pitch':p.pitch,'fov':p.fov,'reports':reports}
 (p.out/'source-mask-comparison.json').write_text(json.dumps(out,indent=2)+'\n');print(json.dumps(out,indent=2))
if __name__=='__main__':main()
