#!/usr/bin/env python3
"""Factor real native direct-renderer snapshots by source topology/UV and
certify shared rigid/affine movement across all witnessed frames. No block
names, guessed animation paths or stored replay; an analysis of actual raw
rendered geometry, not a live implementation or pixel parity claim.
"""
import argparse,collections,hashlib,json,pathlib
import numpy as np

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--tolerance',type=float,default=5e-5);a=p.parse_args();groups=collections.defaultdict(list)
 for r in map(json.loads,(a.source/'direct.jsonl').open()):
  for l in r['layers']:
   if l.get('mode')=='QUADS' and l.get('vertexStride')==32 and l.get('atlasBinding',{}).get('unresolved')==0:
    groups[(r['sourceEntityType'],r.get('sourceBlockState'),l['vertexCount'],l['material']['originalShaderName'])].append(l['vertices'])
 out=[]
 for identity,ids0 in groups.items():
  ids=list(dict.fromkeys(ids0));n=identity[2];frames=[];normals=[];attributes=[];raws=[]
  for h in ids:
   raw=(a.source/'instance-blobs'/(h+'.bin')).read_bytes();assert hashlib.sha256(raw).hexdigest()==h and len(raw)==n*32;v=np.frombuffer(raw,dtype='u1').reshape(-1,32);raws.append(v);frames.append(np.ndarray((n,3),'<f4',buffer=raw,strides=(32,4)).astype('f8'));normals.append(np.ndarray((n,3),'i1',buffer=raw,offset=28,strides=(32,1)).astype('f8')/127);attributes.append(v[:,12:28])
  ref=frames[0];uv_same=all(np.array_equal(raws[0][:,16:24],v[:,16:24])for v in raws);color_same=all(np.array_equal(raws[0][:,12:16],v[:,12:16])for v in raws);light_same=all(np.array_equal(raws[0][:,24:28],v[:,24:28])for v in raws)
  if not uv_same:out.append({'identity':identity,'capturedMeshes':len(ids),'gap':'source vertex-to-UV correspondences changed; topology pairing requires native tracking'});continue
  # Fit shared rigid transforms using actual source points (Kabsch). Each
  # proposed merge must satisfy every witnessed source mesh, not just one pair.
  def fit(faces,rigid=True):
   idx=np.array([i for q in faces for i in range(4*q,4*q+4)]);src=ref[idx];center=src.mean(axis=0);x=src-center;err=0.;scaleerr=0.;prednorm=0.
   if rigid:
    for pos,norm in zip(frames,normals):
     dst=pos[idx];dcenter=dst.mean(axis=0);u,_,vt=np.linalg.svd(x.T@(dst-dcenter));R=u@vt
     if np.linalg.det(R)<0:u[:,-1]*=-1;R=u@vt
     err=max(err,float(np.linalg.norm(x@R+dcenter-dst,axis=1).max()));prednorm=max(prednorm,float(np.linalg.norm(normals[0][idx]@R-norm[idx],axis=1).max()))
     if err>a.tolerance:return err,prednorm
   else:
    A=np.column_stack((src,np.ones(len(src))));pinv=np.linalg.pinv(A)
    for pos in frames:
     dst=pos[idx];M=pinv@dst;err=max(err,float(np.linalg.norm(A@M-dst,axis=1).max()))
     if err>a.tolerance:return err,None
   return err,prednorm if rigid else None
  remaining=[];clusters=[]
  for face in range(n//4):
   if fit([face])[0]>a.tolerance:remaining.append(face);continue
   for c in clusters:
    if fit(c+[face])[0]<=a.tolerance:c.append(face);break
   else:clusters.append([face])
  # Merge entire compatible groups (greedy partition, not a minimum claim).
  merged=True
  while merged:
   merged=False
   for i in range(len(clusters)):
    for j in range(i+1,len(clusters)):
     if fit(clusters[i]+clusters[j])[0]<=a.tolerance:clusters[i]+=clusters.pop(j);merged=True;break
    if merged:break
  residual=max([fit(c)[0]for c in clusters]or[0.]);normalerr=max([fit(c)[1]for c in clusters]or[0.]);whole=fit(list(range(n//4)))[0]
  out.append({'identity':identity,'capturedUniqueMeshes':len(ids),'actualSourceRows':len(ids0),'sourceFaces':n//4,'rigidParts':clusters,'rigidPartCount':len(clusters),'unrepresentedFaces':remaining,'worstPositionResidual':residual,'sourceQuantizedNormalResidual':normalerr,'wholeMeshRigidResidualOrEarlyRejection':whole,'sourceUvBytesUnchanged':uv_same,'sourceColorBytesUnchanged':color_same,'sourceLightBytesUnchanged':light_same})
 result={'toleranceBlockUnits':a.tolerance,'groups':out,'targetLiveMeasured':False,'targetPixelParityMeasured':False};a.out.write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
if __name__=='__main__':main()
