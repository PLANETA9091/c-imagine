#!/usr/bin/env python3
"""Fast conservative fixed-point BVH nodes: four texel fetches, no coord LUT.

Source position extent is checked from actual source-derived AABB palette.
12-bit bounds use floor/ceil at 1/1024 block step over [-1, 2].
No false-negative bounds due to quantization; exact triangle vertices retained.
"""
import argparse,pathlib,math,struct,hashlib,json,array,random
from PIL import Image
from compile_resource_ir import load,write
from compile_native_geometry_bvh import rgb24,slab
from pack_native_bvh_nodes import word,MASK,LEAF
W=1024
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('bvh',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 prior=load(a.bvh/'geometry-bvh-packed-receipt.json');raw=(a.bvh/'geometry-bvh-packed.u24').read_bytes();assert hashlib.sha256(raw).hexdigest()==prior['payload_sha256']
 magic,abi,nmodel,nquad,ncoord,co,ro,no,lo,nnode,nleaf,end,bits=[word(raw,i) for i in range(13)]
 assert magic==0xc14957 and abi==2 and bits==11 and len(raw)==3*end
 coords=[struct.unpack('<f',struct.pack('<I',word(raw,co+2*i)|(word(raw,co+2*i+1)<<24)))[0] for i in range(ncoord)]
 assert all(math.isfinite(x) and -1<=x<=2 for x in coords)
 roots=[word(raw,i) for i in range(ro,no)]
 leaves=[word(raw,i) for i in range(lo,end)]
 ex=array.array('H');fx=array.array('H');meta=array.array('I');nodewords=array.array('I');max_expand=0.
 qcoords=[x/1024.-1 for x in range(4096)]
 for i in range(nnode):
  a0,a1,a2,m=(word(raw,no+4*i+j) for j in range(4));z=a0|(a1<<24)|(a2<<48);b=[(z>>(11*j))&2047 for j in range(6)]
  assert all(q<ncoord for q in b);qb=[math.floor((coords[q]+1)*1024) if j<3 else math.ceil((coords[q]+1)*1024) for j,q in enumerate(b)]
  assert all(0<=q<4096 for q in qb)
  for j,q in enumerate(qb):
   old=coords[b[j]];new=qcoords[q];assert new<=old if j<3 else new>=old
   max_expand=max(max_expand,abs(old-new))
  oz=sum(q<<(12*j) for j,q in enumerate(qb));packed=[oz&0xffffff,(oz>>24)&0xffffff,(oz>>48)&0xffffff,m]
  assert [(sum(packed[k]<<(24*k) for k in range(3))>>(12*j))&4095 for j in range(6)]==qb
  ex.extend(b);fx.extend(qb);meta.append(m);nodewords.extend(packed)
 # Whole-tree broadphase candidates, verify every exact-v2 leaf candidate is
 # admitted by conservative fixed bounds. Extra leaves allowed; exact GPU
 # triangle/quad test occurs only after broadphase.
 rng=random.Random(67);avail=[i for i,r in enumerate(roots) if r!=0xffffff];sel=rng.sample(avail,min(512,len(avail)))
 exact_nodes=fixed_nodes=exact_leaves=fixed_leaves=extra=0;nrays=0
 def traverse(root,bounds,coordtable,o,d):
  stack=[root];tested=0;hit=set()
  while stack:
   i=stack.pop();tested+=1
   if not slab(bounds[i*6:i*6+6],o,d,coordtable):continue
   m=meta[i]
   if m&LEAF:hit.add(i)
   else:stack.extend((i+1,m))
  return tested,hit
 for model in sel:
  root=roots[model];bb=ex[root*6:root*6+6]
  center=[(coords[bb[j]]+coords[bb[j+3]])/2 for j in range(3)];extent=max(.1,max(coords[bb[j+3]]-coords[bb[j]] for j in range(3)))
  for k in range(16):
   origin=tuple(center[j]+rng.uniform(-1,1)*extent*3 for j in range(3));target=tuple(center[j]+rng.uniform(-.6,.6)*extent for j in range(3));direction=tuple(y-x for x,y in zip(origin,target))
   ne,he=traverse(root,ex,coords,origin,direction);nf,hf=traverse(root,fx,qcoords,origin,direction)
   assert he<=hf;exact_nodes+=ne;fixed_nodes+=nf;exact_leaves+=len(he);fixed_leaves+=len(hf);extra+=len(hf-he);nrays+=1
 header=12;ro2=header;no2=ro2+len(roots);lo2=no2+len(nodewords);e2=lo2+len(leaves)
 words=array.array('I',(magic,3,nmodel,nquad,ro2,no2,lo2,nnode,nleaf,e2,12,1024));words.extend(roots);words.extend(nodewords);words.extend(leaves)
 data=rgb24(words);height=math.ceil(len(words)/W)
 a.out.mkdir(parents=True,exist_ok=False);(a.out/'geometry-bvh-fixed.u24').write_bytes(data)
 Image.frombytes('RGB',(W,height),bytes(data)+b'\0'*((W*height-len(words))*3)).save(a.out/'geometry-bvh-fixed.png')
 assert Image.open(a.out/'geometry-bvh-fixed.png').tobytes()[:len(data)]==data
 rec={'scope':'Conservative fixed bounds only, exact original geometry untouched; synthetic ray broad-phase subset proof, no actual rendering/FPS.',
 'source_geometry_manifest_sha':prior['source_geometry_manifest_sha'],'prior_payload_sha':prior['payload_sha256'],'payload_sha256':hashlib.sha256(data).hexdigest(),
 'nodes':nnode,'conservative_bound_components_verified':nnode*6,'max_bound_expansion_blocks':max_expand,
 'source_coordinate_extent':[min(coords),max(coords)],'subcell_beyond_unit_cube_requires_halo':True,'rays':nrays,
 'exact_leaf_hits':exact_leaves,'conservative_leaf_hits':fixed_leaves,'extra_conservative_leaves':extra,'missing_exact_leaves':0,
 'exact_node_tests':exact_nodes,'conservative_node_tests':fixed_nodes,'node_fetches':4,'coordinate_palette_fetches':0,
 'root_table_offset':ro2,'node_table_offset':no2,'leaf_table_offset':lo2,'rgba8_gpu_bytes':W*height*4,'texture_dimensions':[W,height]}
 write(a.out/'geometry-bvh-fixed-receipt.json',rec);print(json.dumps(rec,indent=2))
if __name__=='__main__':main()
