#!/usr/bin/env python3
"""Independent source-data numeric/branch equivalence for shared ray kernels.
Real original source geometry points from original static context, moving scene,
and native actor cubes; deterministic synthetic rays per original quad. Not
actual target GPU or original source framebuffer parity.
"""
import argparse,json,pathlib,struct,itertools,collections,numpy as np
F=np.float32
def v(bits):return np.array([struct.unpack('<f',struct.pack('<I',x&0xffffffff))[0]for x in bits],dtype='f4')
def tri_old(ro,rd,p,lower,cap,no_cull):
 a,b,c=p;e1=F(b-a);e2=F(c-a);cross=F(np.cross(rd,e2));det=F(np.dot(e1,cross))
 if (abs(det) if no_cull else det)<=1e-12:return None
 inv=F(1/det);s=F(ro-a);u=F(np.dot(s,cross)*inv)
 if u<0 or u>1:return None
 q=F(np.cross(s,e1));vv=F(np.dot(rd,q)*inv)
 if vv<0 or F(u+vv)>1:return None
 t=F(np.dot(e2,q)*inv)
 if t<lower or t>cap:return None
 return np.array((t,u,vv),dtype='f4').tobytes()
def tri_new(ro,rd,p,lower,cap,no_cull):
 a,b,c=p;e1=F(b-a);e2=F(c-a);q=F(np.cross(rd,e2));d=F(np.dot(e1,q));cd=abs(d) if no_cull else d
 if cd<=1e-12:return None
 inv=F(1/d);s=F(ro-a);u=F(np.dot(s,q)*inv)
 if u<0 or u>1:return None
 c1=F(np.cross(s,e1));vv=F(np.dot(rd,c1)*inv)
 if vv<0 or F(u+vv)>1:return None
 t=F(np.dot(e2,c1)*inv)
 if t<lower or t>cap:return None
 return np.array((t,u,vv),dtype='f4').tobytes()
def slab(lo,hi,ro,rd,cap,reverse):
 lo=F(lo-F(.000001));hi=F(hi+F(.000001));a0=F(.00001);a1=cap
 for k in range(3):
  if abs(rd[k])<1e-12:
   if ro[k]<lo[k] or ro[k]>hi[k]:return False
  else:
   x=F((lo[k]-ro[k])/rd[k]);y=F((hi[k]-ro[k])/rd[k]);a0=max(a0,min(x,y));a1=min(a1,max(x,y))
   if (a0>a1 if reverse else a1<a0):return False
 return True
def static_quads(d):
 for phase in ('baseline','state-edit','neighbor-edit','diagonal-edit','restore'):
  a=json.loads((d/(phase+'-native-context.json')).read_text())
  for r in a['samples']:
   for l in r['sourceLayers']:
    for q in l['sourceBakedQuads']:
     w=q['rawPackedVertices'];assert len(w)==32;yield np.array([v(w[8*i:8*i+3])for i in range(4)],dtype='f4')
def moving_quads(d):
 for l in (d/'native-visual-source.jsonl').open():
  x=json.loads(l)
  if x.get('visualEvent')=='native-source-vertex-bulk-submission':
   q=x['actualBakedQuad'];w=q['rawVertexWords'];assert len(w)==4*q['rawVertexStride'];n=q['rawVertexStride'];yield np.array([v(w[i*n:i*n+3])for i in range(4)],dtype='f4')
def entity_quads(d):
 for p in (d/'cube-programs').glob('*.json'):
  q=json.loads(p.read_text())
  for poly in q['nativePolygons']:
   yield np.array([F(v(x['sourcePositionF32Bits'])/16)for x in poly['sourceVertices']],dtype='f4')
def material_old(moving,ct,active,cull,words,flag,texture_alpha,layer,baked_alpha):
 if ct:
  if not active or (not moving and cull):return 'refuse'
  opaque=texture_alpha==1
 else:
  if active and (moving or (not cull and not words)):return 'refuse'
  opaque=flag==1 if moving else texture_alpha==1
  if flag==1 and texture_alpha!=1:return 'refuse'
 if layer==0 and ((texture_alpha!=1 if moving else not opaque) or baked_alpha!=1):return 'refuse'
 if (layer==1 and texture_alpha*baked_alpha<.1) or (layer==2 and texture_alpha*baked_alpha<.5):return 'skip'
 return 'hit'
def material_shared(moving,ct,active,cull,words,flag,texture_alpha,layer,baked_alpha):
 if ct:
  if (not active) or ((not moving) and cull):return 'refuse'
  opaque=texture_alpha==1
 else:
  if active and (moving or ((not cull) and not words)):return 'refuse'
  opaque=flag==1 if moving else texture_alpha==1
  valid=(not opaque or texture_alpha==1) if moving else (flag!=1 or opaque)
  if not valid:return 'refuse'
 if layer==0:
  if ((texture_alpha!=1) if moving else (not opaque)) or baked_alpha!=1:return 'refuse'
 elif (layer==1 and texture_alpha*baked_alpha<.1) or (layer==2 and texture_alpha*baked_alpha<.5):return 'skip'
 return 'hit'
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('static',type=pathlib.Path);p.add_argument('moving',type=pathlib.Path);p.add_argument('entity',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 rng=np.random.default_rng(42);report={}
 for label,qs in [('originalStatic',static_quads(a.static)),('originalMoving',moving_quads(a.moving)),('originalEntity',entity_quads(a.entity))]:
  counter=collections.Counter()
  for p0 in qs:
   if len(p0)!=4:continue
   counter['actualSourceQuads']+=1
   lo=p0.min(axis=0);hi=p0.max(axis=0)
   for corners in ((0,1,2),(2,3,0)):
    pp=p0[list(corners)];normal=F(np.cross(pp[1]-pp[0],pp[2]-pp[0]));norm=np.linalg.norm(normal)
    if norm==0:counter['originalDegenerateTriangles']+=1;continue
    normal=F(normal/norm);center=F(pp.mean(axis=0))
    for sign in (-1,1):
     for i in range(5):
      jit=F(rng.normal(0,.15,3));ro=F(center+normal*F(sign*2)+jit);rd=F(center-ro);rd=F(rd/np.linalg.norm(rd));cap=F(1e20)
      for two in (False,True):
       old=tri_old(ro,rd,pp,F(.00001),cap,two);new=tri_new(ro,rd,pp,F(.00001),cap,two);assert old==new
       counter['sourceRayControls']+=1;counter['sourceAcceptedHits']+=old is not None
      assert slab(lo,hi,ro,rd,cap,False)==slab(lo,hi,ro,rd,cap,True);counter['sourceSlabControls']+=1
  report[label]=dict(counter)
 n=0
 for args in itertools.product((False,True),(False,True),(False,True),(False,True),(False,True),(0,1),(0.,.09,.1,.49,.5,1.),(0,1,2),(.5,1.)):
  assert material_old(*args)==material_shared(*args),args;n+=1
 out={'scope':'Actual source original quads and synthetic rays, exact CPU old/new kernel bitwise outputs; exhaustive original material branch distinctions. Source-only result, no native device performance or visual parity.',**report,'materialBranchControls':n,'materialBranchMismatches':0}
 a.out.write_text(json.dumps(out,indent=2)+'\n');print(json.dumps(out))
if __name__=='__main__':main()
