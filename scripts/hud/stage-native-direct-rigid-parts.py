#!/usr/bin/env python3
"""Derive content-addressed exact source part meshes from witnessed raw source
geometry, and certify allowed native transform channels over all actual frames.
Never invent missing faces. An isolated pack input, not a playback stream.
"""
import argparse,collections,copy,hashlib,json,pathlib,shutil
import numpy as np

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('analysis',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--source-type',required=True);p.add_argument('--vertices',type=int,required=True);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
 groups=[g for g in json.loads(a.analysis.read_text())['groups'] if g['identity'][0]==a.source_type and g['identity'][2]==a.vertices];assert len(groups)==1;g=groups[0];assert not g['unrepresentedFaces'] and g['sourceUvBytesUnchanged'] and g['sourceLightBytesUnchanged'];rows=[r for r in map(json.loads,(a.source/'direct.jsonl').open()) if r['sourceEntityType']==a.source_type and r.get('sourceBlockState')==g['identity'][1]];samples=[]
 for r in rows:
  for l in r['layers']:
   if l['vertexCount']==a.vertices:samples.append((r,l))
 assert samples;canonicalRow,canonical=samples[0];n=a.vertices
 def blob(folder,h):
  b=(a.source/folder/(h+'.bin')).read_bytes();assert hashlib.sha256(b).hexdigest()==h;return b
 def write(folder,b):
  h=hashlib.sha256(b).hexdigest();d=a.out/folder;d.mkdir(exist_ok=True);p=d/(h+'.bin');p.write_bytes(b);return h
 raw=blob('instance-blobs',canonical['vertices']);binding=json.loads(blob('instance-atlas-bindings',canonical['atlasBinding']['bindingSha256']));assert binding['quads']==n//4
 sourcePos=np.ndarray((n,3),'<f4',buffer=raw,strides=(32,4)).astype('f8');refs=[];derived=[];modes={}
 for j,faces in enumerate(g['rigidParts']):
  ii=np.array([i for k in faces for i in range(k*4,k*4+4)]);src=sourcePos[ii];center=src.mean(0);x=src-center;maxYaw=0.;maxXz=0.;maxTranslation=0.;maxResidual=0.
  for row,l in samples:
   b=blob('instance-blobs',l['vertices']);pos=np.ndarray((n,3),'<f4',buffer=b,strides=(32,4)).astype('f8')[ii];dc=pos.mean(0);u,_,vt=np.linalg.svd(x.T@(pos-dc));R=u@vt
   if np.linalg.det(R)<0:u[:,-1]*=-1;R=u@vt
   t=dc-center@R;d=t+np.array([.5,.5,.5])@R-np.array([.5,.5,.5]);maxYaw=max(maxYaw,float(np.max(np.abs(R[1,:]-[0,1,0]))),float(np.max(np.abs(R[:,1]-[0,1,0]))));maxXz=max(maxXz,float(np.linalg.norm(d[[0,2]])));maxTranslation=max(maxTranslation,float(np.linalg.norm(src+dc-center-pos,axis=1).max()));maxResidual=max(maxResidual,float(np.linalg.norm(src@R+t-pos,axis=1).max()));colors=np.frombuffer(b,'u1').reshape(-1,4,32)[faces,:,12:16];assert np.all(colors[:,:,0]==colors[:,:,1]) and np.all(colors[:,:,0]==colors[:,:,2]) and np.all(colors[:,:,3]==255) and np.all(colors==colors[:,0:1,:])
  assert maxResidual<5e-5;mode='translation' if maxTranslation<5e-5 else 'yaw-grid' if maxYaw<5e-5 and maxXz<5e-5 else None
  assert mode,'source part needs unsupported general transform fallback'
  subset=b''.join(raw[i*32:(i+1)*32] for i in ii);mesh=write('instance-blobs',subset);indices=(np.arange(len(faces))[:,None]*4+np.array([0,1,2,0,2,3])).astype('<u4').tobytes();index=write('instance-blobs',indices);fbs=[]
  for k,face in enumerate(faces):
   f=copy.deepcopy(binding['faces'][face]);f['face']=k;s=f.get('pointSample') or f['originalSprite'];write('instance-textures',blob('instance-textures',s['sourceImageSha256']));fbs.append(f)
  bind=copy.deepcopy(binding);bind['mesh']=mesh;bind['faces']=fbs;bind['quads']=len(faces);bh=write('instance-atlas-bindings',json.dumps(bind,separators=(',',':')).encode());l=copy.deepcopy(canonical);l.update(vertices=mesh,vertexCount=len(ii),indexCount=len(faces)*6,canonicalEquivalentQuadIndices=index);l['atlasBinding'].update(bindingSha256=bh,quads=len(faces));derived.append(l)
  desc={'part':j,'sourceOriginalMesh':canonical['vertices'],'sourceFaces':faces,'derivedMesh':mesh,'mode':mode,'maxRigidPositionError':maxResidual,'maxTranslationOnlyError':maxTranslation,'maxYawAxisError':maxYaw,'maxGridAnchorXzError':maxXz};refs.append(desc);modes[mesh]=desc
 r=copy.deepcopy(canonicalRow);r['layers']=derived
 # Include the coherent original base geometry from that exact native row.
 for l in r.get('baseLayers',[]):
  for k in ('vertices','canonicalEquivalentQuadIndices'):
   if k in l:write('instance-blobs',blob('instance-blobs',l[k]))
  if 'atlasBinding'in l:
   bh=l['atlasBinding']['bindingSha256'];write('instance-atlas-bindings',blob('instance-atlas-bindings',bh));b=json.loads(blob('instance-atlas-bindings',bh))
   for f in b['faces']:
    s=f.get('pointSample')or f.get('originalSprite');assert s;write('instance-textures',blob('instance-textures',s['sourceImageSha256']))
 (a.out/'direct.jsonl').write_text(json.dumps(r)+'\n');(a.out/'rigid-modes.json').write_text(json.dumps(modes,indent=2));(a.out/'part-manifest.json').write_text(json.dumps({'sourceIdentity':g['identity'],'canonicalSourceMesh':canonical['vertices'],'coherentGameTime':canonicalRow['gameTime'],'sourceRawSampleCount':len(samples),'parts':refs,'baseMeshes':[l['vertices']for l in r.get('baseLayers',[])]},indent=2));print(refs)
if __name__=='__main__':main()
