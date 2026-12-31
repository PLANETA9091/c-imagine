#!/usr/bin/env python3
"""Independent exact DFS traversal/order/updated depth cap controls.
Authentic original source model quad geometry from prior static and moving
source captures, original native compiler BVH node/ordinal format, generated
test rays and synthetic alpha dispositions. No native device visual claim.
"""
import argparse,json,pathlib,collections,struct,sys,numpy as np
from verify_native_ray_convergence import v,slab,tri_old,tri_new,F
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parent.parent))
from append_visible_map_bvh import make_tree,decoded_box,union

def models_static(d):
 for phase in ('baseline','state-edit','neighbor-edit','diagonal-edit','restore'):
  a=json.loads((d/(phase+'-native-context.json')).read_text())
  for r in a['samples']:
   q=[]
   for l in r['sourceLayers']:
    for k in l['sourceBakedQuads']:
     w=k['rawPackedVertices'];assert len(w)==32;q.append(np.array([v(w[i*8:i*8+3])for i in range(4)],dtype='f4'))
   if q:yield q
def models_moving(d):
 groups=collections.defaultdict(list)
 for l in (d/'native-visual-source.jsonl').open():
  x=json.loads(l)
  if x.get('visualEvent')=='native-source-vertex-bulk-submission':
   key=(x['contextId'],x['state']);q=x['actualBakedQuad'];w=q['rawVertexWords'];n=q['rawVertexStride'];groups[key].append(np.array([v(w[i*n:i*n+3])for i in range(4)],dtype='f4'))
 return groups.values()
def bounds(q):return tuple(float(x)for x in (*q.min(axis=0),*q.max(axis=0)))
def hit(q,idx,ro,rd,cap,best,cut):
 # Simulate original source quads + deterministic synthetic alpha decisions.
 # Original terrain first triangle wins exact diagonal, later source ordinal
 # wins equal depth. Test both hit and skip dispositions to exercise cap updates.
 for t,k in enumerate(((0,1,2),(2,3,0))):
  b=tri_old(ro,rd,q[list(k)],F(.00001),cap,False)
  if b is None:continue
  dist,u,v=struct.unpack('<3f',b)
  if best and (dist>best[0] or dist==best[0] and idx<best[1]):continue
  if cut and (idx+t)%3==0:continue
  if best and dist==best[0] and idx==best[1] and t>best[2]:continue
  best=(dist,idx,t,b)
 return best
def depth(b):return F(b[0]) if b else F(1e20)
def traverse(qs,nodes,ords,ro,rd,mask,cut,new=False):
 visits=0;best=None;trace=[]
 root=union([bounds(q)for q in qs],list(range(len(qs))))
 if not slab(F(root[:3]),F(root[3:]),ro,rd,depth(best),False):return True,trace,best
 def test(i):
  nonlocal best
  if not 0<=i<len(qs):return False
  trace.append(i);best=hit(qs[i],i,ro,rd,depth(best),best,cut);return True
 if not nodes:
  if len(qs)>8:return False,trace,best
  if not new:
   for i in range(len(qs)):
    if mask&(1<<i) and not test(i):return False,trace,best
  else:
   i=0
   while True:
    while i<len(qs)and not mask&(1<<i):i+=1
    if i>=len(qs):break
    if not test(i):return False,trace,best
    i+=1
  return True,trace,best
 stack=[0]
 if not new:
  while stack:
   visits+=1;n=stack.pop()
   if visits>128 or n>=len(nodes):return False,trace,best
   bb=decoded_box(nodes[n]);m=nodes[n][3]
   if not slab(F(bb[:3]),F(bb[3:]),ro,rd,depth(best),False):continue
   if m&0x800000:
    i=m&0x7ffff;num=((m>>19)&3)+1
    if i>=len(ords)or num>len(ords)-i:return False,trace,best
    for j in range(num):
     if not test(ords[i+j]):return False,trace,best
   else:
    right=m
    if right<=n+1 or right>=len(nodes)or n+1>=len(nodes)or len(stack)+2>16:return False,trace,best
    stack.extend((right,n+1))
 else:
  pending=0;count=0
  while True:
   while count==0 and stack:
    visits+=1;n=stack.pop()
    if visits>128 or n>=len(nodes):return False,trace,best
    bb=decoded_box(nodes[n]);m=nodes[n][3]
    if not slab(F(bb[:3]),F(bb[3:]),ro,rd,depth(best),False):continue
    if m&0x800000:
     i=m&0x7ffff;num=((m>>19)&3)+1
     if i>=len(ords)or num>len(ords)-i:return False,trace,best
     pending=i;count=num
    else:
     right=m
     if right<=n+1 or right>=len(nodes)or n+1>=len(nodes)or len(stack)+2>16:return False,trace,best
     stack.extend((right,n+1))
   if count==0:break
   i=ords[pending];pending+=1;count-=1
   if not test(i):return False,trace,best
 return True,trace,best
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('static',type=pathlib.Path);p.add_argument('moving',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 rng=np.random.default_rng(42);report={}
 for label,models in [('originalTerrain',models_static(a.static)),('originalMoving',models_moving(a.moving))]:
  c=collections.Counter()
  for qs in models:
   bs=[bounds(q)for q in qs];nodes,ords=make_tree(bs);c['actualSourceModelContexts']+=1;c['actualSourceQuadOccurrences']+=len(qs);c['actualNativeHierarchyModels']+=bool(nodes)
   root=union(bs,range(len(bs)));center=F((np.array(root[:3])+np.array(root[3:]))*.5)
   for i in range(48):
    ro=F(center+rng.uniform(-2,2,3));rd=F(center-ro+rng.uniform(-.25,.25,3));rd=F(rd/np.linalg.norm(rd))
    for cut in (False,True):
     mask=255 if i%2 else int(rng.integers(0,256))
     x=traverse(qs,nodes,ords,ro,rd,mask,cut,False);y=traverse(qs,nodes,ords,ro,rd,mask,cut,True)
     assert x==y,(label,i,x,y)
     c['sourceBVHOrDirectTraversalControls']+=1;c['originalVisitOrdinalOccurrences']+=len(x[1])
   if nodes:
    # Negative corrupt original native root child / leaf references; ensure
    # both traverse variants reject same source corruption or same missed node.
    ro=F(center+np.array((0,0,2)));rd=F((0,0,-1))
    for mode in (0,1):
     nn=[list(n)for n in nodes];oo=list(ords)
     if mode==0:nn[0][3]=len(nn)+1
     else:oo[0]=len(qs)+1
     x=traverse(qs,nn,oo,ro,rd,255,False,False);y=traverse(qs,nn,oo,ro,rd,255,False,True);assert x==y
     c['corruptBVHControls']+=1
  report[label]=dict(c)
 result={'scope':'Authentic original source model quads and exact native compiler BVH layout; deterministic synthetic rays/alpha disposition source control; old/new source DFS ordinal order/cap/tie outcomes exactly equal. No GPU.',**report,'mismatches':0}
 a.out.write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(result))
if __name__=='__main__':main()
