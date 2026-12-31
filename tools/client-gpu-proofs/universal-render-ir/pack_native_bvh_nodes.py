#!/usr/bin/env python3
"""Compact native BVH v2 from verified v1, preserve every bound/link exactly.
Implicit preorder left child, right child or leaf start/count in one RGB24.
Bounds use generation-specific 11-bit coordinate ranks (other generations
must fit or fail explicitly). No shader runtime/FPS claim.
"""
import argparse,pathlib,math,hashlib,json
from PIL import Image
from emit_compact_ir import encode
from compile_resource_ir import load,write
W=1024;LEAF=0x800000;MASK=(1<<19)-1
def word(raw,i):p=3*i;return raw[p]|raw[p+1]<<8|raw[p+2]<<16
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('bvh',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 prior=load(a.bvh/'geometry-bvh-receipt.json');raw=(a.bvh/'geometry-bvh.u24').read_bytes();assert hashlib.sha256(raw).hexdigest()==prior['payload_sha256']
 magic,abi,nmodel,nquad,ncoord,co,ro,no,lo,nnode,nleaf,end=[word(raw,i) for i in range(12)]
 assert (magic,abi)==(0xc14957,1) and len(raw)==3*end
 assert ncoord<=2048 and nnode<=MASK and nleaf<=MASK
 header=13;coords=[word(raw,i) for i in range(co,ro)];roots=[word(raw,i) for i in range(ro,no)]
 leaves=[word(raw,i) for i in range(lo,end)]
 nodewords=[];leafcount=0
 for i in range(nnode):
  old=[word(raw,no+i*6+j) for j in range(6)]
  z=sum(old[j]<<(24*j) for j in range(4));b=[(z>>(16*j))&65535 for j in range(6)];assert max(b)<ncoord
  oz=sum(v<<(11*j) for j,v in enumerate(b));a0,a1=old[4:]
  if a1&LEAF:
   count=a1&~LEAF;assert 1<=count<=4 and a0+count<=nleaf
   meta=LEAF|((count-1)<<19)|a0;leafcount+=count
  else:
   assert a0==i+1 and i<a1<nnode;meta=a1
  new=[oz&0xffffff,(oz>>24)&0xffffff,(oz>>48)&0xffffff,meta]
  # independent full re-expansion before activation.
  z2=sum(new[j]<<(24*j) for j in range(3));assert [(z2>>(11*j))&2047 for j in range(6)]==b
  v=new[3]
  assert ((v&MASK,LEAF|(((v>>19)&3)+1)) if v&LEAF else (i+1,v))==(a0,a1)
  nodewords.extend(new)
 assert leafcount==nleaf
 c2=header;r2=c2+len(coords);n2=r2+len(roots);l2=n2+len(nodewords);e2=l2+len(leaves)
 words=[magic,2,nmodel,nquad,ncoord,c2,r2,n2,l2,nnode,nleaf,e2,11]+coords+roots+nodewords+leaves
 out=encode(words);height=math.ceil(len(words)/W)
 a.out.mkdir(parents=True,exist_ok=False);(a.out/'geometry-bvh-packed.u24').write_bytes(out)
 Image.frombytes('RGB',(W,height),out+b'\0'*((W*height-len(words))*3)).save(a.out/'geometry-bvh-packed.png')
 assert Image.open(a.out/'geometry-bvh-packed.png').tobytes()[:len(out)]==out
 receipt={'scope':'Bit exact source AABB metadata re-expansion, no shader runtime/FPS claim.',
 'source_geometry_manifest_sha':prior['source_geometry_manifest_sha'],'prior_sha256':prior['payload_sha256'],'payload_sha256':hashlib.sha256(out).hexdigest(),
 'exact_node_rows':nnode,'original_leaf_ordinals':nleaf,'source_programs':nmodel,'coordinate_palette':ncoord,'bounds_bits_per_rank':11,
 'previous_words':end,'new_words':len(words),'words_per_node_before':6,'words_per_node_after':4,
 'word_reduction':1-len(words)/end,'binary_bytes':len(out),'rgba8_gpu_bytes':W*height*4,'texture_dimensions':[W,height],
 'root_table_offset':r2,'node_table_offset':n2,'leaf_table_offset':l2,'coordinate_table_offset':c2}
 write(a.out/'geometry-bvh-packed-receipt.json',receipt);print(json.dumps(receipt,indent=2))
if __name__=='__main__':main()
