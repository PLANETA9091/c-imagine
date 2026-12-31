#!/usr/bin/env python3
"""Classify exact original six-face closed rectangular cuboids, not block IDs.
Actual native source quad geometry/occurrences only; material/cull/light/UV
remain original existing ray kernel. Candidate front faces conservatively
selected from slab entry; edge ties retain source order. No runtime FPS claim.
"""
import argparse,pathlib,json,hashlib,struct,collections,math
import numpy as np
from compile_native_geometry_bvh import word,floats3
sha=lambda x:hashlib.sha256(x).hexdigest()
def cross(x,y):return (x[1]*y[2]-x[2]*y[1],x[2]*y[0]-x[0]*y[2],x[0]*y[1]-x[1]*y[0])
def sub(x,y):return tuple(a-b for a,b in zip(x,y))
def classify_face(pts):
 coords=[set(p[i]for p in pts)for i in range(3)];axis=[i for i in range(3)if len(coords[i])==1];
 if len(axis)!=1 or sorted(map(len,coords))!=[1,2,2] or len(set(pts))!=4:return None
 a=axis[0];n=cross(sub(pts[1],pts[0]),sub(pts[2],pts[0]));n2=cross(sub(pts[3],pts[2]),sub(pts[0],pts[2]));
 if n[a]==0 or n2[a]==0 or n[a]*n2[a]<=0 or any(n[i] or n2[i]for i in range(3)if i!=a):return None
 # triangles must cover whole rectangular face once, no self-overlap.
 b,c=[i for i in range(3)if i!=a];area=(max(coords[b])-min(coords[b]))*(max(coords[c])-min(coords[c]));
 if abs(n[a])!=area or abs(n2[a])!=area:return None
 return a,int(n[a]>0),tuple(min(x)for x in coords),tuple(max(x)for x in coords)
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('bank',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 m=json.loads((a.bank/'manifest.json').read_text());raw=(a.bank/'geometry.u24').read_bytes();assert sha(raw)==m['files']['geometry.u24'];tab=m['layout']['tables'];pos=[floats3(raw,tab['positions']['start']+4*i)for i in range(m['palettes']['positions'])];quad=[];caps=[]
 for i in range(m['nativeQuadCount']):
  st=tab['quads']['start']+9*i;ps=[pos[word(raw,st+1+2*j)&65535]for j in range(4)];quad.append(ps);caps.append(classify_face(ps))
 rows=[];groups=collections.Counter();reason=collections.Counter();allrefs=0;eligibleRefs=0;payload=[]
 for i in range(m['nativeProgramCount']):
  st=tab['models']['start']+3*i;begin,x,y=(word(raw,st+k)for k in range(3));total=(x&511)+((x>>9)&511)+(y&511)+((y>>9)&511);refs=[word(raw,tab['references']['start']+begin+j)for j in range(total)];allrefs+=total
  if total!=6:reason['not_six_source_quads']+=1;payload.append(0);continue
  q=[caps[r]for r in refs]
  if any(v is None for v in q):reason['non_rect_or_degenerate']+=1;payload.append(0);continue
  lo=tuple(min(v[2][k]for v in q)for k in range(3));hi=tuple(max(v[3][k]for v in q)for k in range(3));slots=[None]*6
  if any(lo[k]>=hi[k]for k in range(3)):reason['degenerate_box']+=1;payload.append(0);continue
  valid=True
  for j,(axis,sign,mn,mx)in enumerate(q):
   side=axis*2+sign;plane=hi[axis]if sign else lo[axis];wantlo=tuple(plane if k==axis else lo[k]for k in range(3));wanthi=tuple(plane if k==axis else hi[k]for k in range(3));
   if slots[side]is not None or mn!=wantlo or mx!=wanthi:valid=False;break
   slots[side]=j
  if not valid or None in slots:reason['not_all_six_box_outer_faces']+=1;payload.append(0);continue
  token=1|sum(int(slot)<<(1+3*j)for j,slot in enumerate(slots));assert len(set(slots))==6 and token<1<<24;payload.append(token);eligibleRefs+=6;groups[(lo,hi)]+=1;rows.append((i,lo,hi,slots,refs))
 assert len(payload)==m['nativeProgramCount'] and allrefs==tab['references']['texels'];data=b''.join(x.to_bytes(3,'big')for x in payload);(a.out/'closed-box-capabilities.u24').write_bytes(data)
 # Test exact source triangles against conservative slab-selected candidates.
 # Rays sampled around actual different source bounds, plus exact edge/corner
 # and parallel controls. Dot/cross float32 mirrors GLSL ray reference.
 rng=np.random.default_rng(20261231);checks=hits=tests=selected=ties=0;maxT=FAR=np.float32(1e20)
 for i,lo0,hi0,slots,refs in rows[::max(1,len(rows)//192)]:
  lo=np.array(lo0,dtype=np.float32);hi=np.array(hi0,dtype=np.float32);center=(lo+hi)*.5;size=np.max(hi-lo);N=512
  ro=(center+rng.uniform(-3*size,3*size,(N,3))).astype('f4');dest=(center+rng.uniform(-.7*size,.7*size,(N,3))).astype('f4');rd=dest-ro;rd/=np.linalg.norm(rd,axis=1)[:,None]
  # Exact edge/corner aimed rays: original triangle controls remain normative.
  for v in range(8):
   corner=np.array([hi[k]if v>>k&1 else lo[k]for k in range(3)],dtype='f4');ro[v]=center+(corner-center)*3;rd[v]=corner-ro[v];rd[v]/=np.linalg.norm(rd[v])
  for axis in range(3):ro[8+axis]=center;ro[8+axis,axis]=lo[axis]-size;rd[8+axis]=0;rd[8+axis,axis]=1
  # Front slab planes only; use relative tolerance for near-axis ties. Original
  # triangle test uses minT and maxT/cull after candidate selection.
  nz=np.abs(rd)>=np.float32(1e-12);t=np.full_like(rd,-np.inf);np.divide(np.where(rd>0,lo,hi)-ro,rd,out=t,where=nz);near=t.max(axis=1);tol=np.float32(2e-5)*np.maximum(1,np.abs(near));cand=nz&(t>=near[:,None]-tol[:,None]);faceMasks=np.zeros((N,6),dtype=bool)
  for axis in range(3):
   faceMasks[:,slots[axis*2]]=cand[:,axis]&(rd[:,axis]>0);faceMasks[:,slots[axis*2+1]]=cand[:,axis]&(rd[:,axis]<0)
  orig=np.zeros((N,6),dtype=bool)
  for j,r in enumerate(refs):
   q=np.array(quad[r],dtype='f4')
   for idx in [(0,1,2),(2,3,0)]:
    p0,p1,p2=q[list(idx)];e1=p1-p0;e2=p2-p0;pv=np.cross(rd,e2);det=np.sum(e1*pv,axis=1,dtype='f4');valid=det>1e-12;inv=np.divide(1.,det,out=np.zeros_like(det),where=valid);sv=ro-p0;u=np.sum(sv*pv,axis=1,dtype='f4')*inv;co=np.cross(sv,e1);v=np.sum(rd*co,axis=1,dtype='f4')*inv;tt=np.sum(e2*co,axis=1,dtype='f4')*inv;orig[:,j]|=valid&(u>=0)&(u<=1)&(v>=0)&(u+v<=1)&(tt>=1e-5)&(tt<=maxT)
  assert not np.any(orig&~faceMasks),(i,'conservative candidate dropped original front triangle');checks+=N;hits+=int(orig.any(axis=1).sum());tests+=N*6;selected+=int(faceMasks.sum());ties+=int((faceMasks.sum(axis=1)>1).sum())
 receipt={'scope':'Actual original source geometry generic closed-box classifier and conservative CPU ray front-face candidate proof. Existing native triangle, material, source visibility and lighting still required. No GPU runtime/FPS claim.','sourceManifestSha256':sha((a.bank/'manifest.json').read_bytes()),'sourcePayloadSha256':sha(raw),'originalPrograms':m['nativeProgramCount'],'sourceQuadReferences':allrefs,'exactClosedBoxModelPrograms':len(rows),'exactClosedBoxQuadReferences':eligibleRefs,'uniqueExactSourceBounds':len(groups),'refusals':dict(reason),'candidatePayloadSha256':sha(data),'actualSourceBoxRayControls':checks,'sourceRayHitControls':hits,'originalAllQuadTests':tests,'conservativeCandidateQuadTests':selected,'nearTieRays':ties,'sourceCandidateFalseNegatives':0,'boxRayQuadTestReduction':1-selected/tests};(a.out/'proof.json').write_text(json.dumps(receipt,indent=2));print(json.dumps(receipt,indent=2))
if __name__=='__main__':main()
