#!/usr/bin/env python3
"""CIJ1 ABI3 adds exact root-endpoint XYZ selector per original vertex.
ABI2 compact node records preserved, all source attributes, source ordinals,
material, UV and context/pose bytes unchanged. No source-selected geometry.
"""
import argparse,json,hashlib
from pathlib import Path
from compact_native_axis_bvh import *
def original_position(raw,h,vertex):
    need(0<=vertex<h[2],'source native vertex')
    w=[]
    for k in range(3):
        d=read(raw,h[14]+h[6]*(9*vertex+k),h[6]);need(d<h[5],'source original vertex position dictionary')
        w.append(read(raw,h[13]+5*d))
    return w
def compact_position(raw,h,vertex):
    need(0<=vertex<h[2] and h[2]<=32*h[11],'endpoint vertex table span')
    code=read(raw,h[20]+3*h[11]+vertex,1);need(code<8,'endpoint vertex selector')
    return [h[30+k]if code&(1<<k)else h[27+k]for k in range(3)]
def vertex_mirror(source):
    """From original ABI1 only; pure input-bank compiler, never live patch."""
    h=header(source,1);node_bank,r=compact(source)
    if node_bank is None:return source,1,r
    if h[2]>32*h[11]:return node_bank,2,{**r,'vertexRefusal':'original vertex table exceeds exact existing node region'}
    masks=[]
    for i in range(h[2]):
        mask=0
        for k,w in enumerate(original_position(source,h,i)):
            if w==h[27+k]:continue
            if w==h[30+k]:mask|=1<<k
            else:return node_bank,2,{**r,'vertexRefusal':'original native position word outside root endpoints'}
        masks.append(mask)
    new=bytearray(node_bank);h2=header(new,2);h2[1]=3;h2[33]=fnv(h2[:33]);new[:170]=b''.join(encode(w)for w in h2)
    at=h[20]+3*h[11];new[at:at+h[2]]=bytes(masks);new=bytes(new);h3=header(new,3)
    need(h3==h2,'exact endpoint vertex ABI header');need(all(compact_position(new,h3,i)==original_position(source,h,i)for i in range(h[2])),'original source position exact word reconstruction')
    need(all(node_compact(new,h3,i)==node_original(source,h,i)for i in range(h[11])),'original native node preserved')
    need(new[170:h[20]]==source[170:h[20]] and new[h[21]:]==source[h[21]:],'original native attributes/materials/ordinals/context changed')
    return new,3,{**r,'exactNativePositionWords':3*h[2],'exactNativeVertices':h[2],'positionReadSymbolsPrior':3*(h[6]+5),'positionReadSymbolsEndpoint':1,'endpointVertexTableAbsoluteAt':at,'endpointVertexTableSymbolCount':h[2]}
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('map',type=Path);ap.add_argument('palette',type=Path);ap.add_argument('out',type=Path);ap.add_argument('--expected-input-sha256',required=True);a=ap.parse_args()
 p=json.load(open(a.palette))['packetBytes'];need(len(p)==BASE and len(set(p))==BASE,'actual native palette');inv={v:i for i,v in enumerate(p)}
 packet=a.map.read_bytes();need(sha(packet)==a.expected_input_sha256,'original authenticated source bank SHA256 mismatch')
 new,abi,r=vertex_mirror(bytes(inv[v]for v in packet));wire=bytes(p[v]for v in new);h=header(new,abi);a.out.mkdir(parents=True,exist_ok=False)
 (a.out/a.map.name).write_bytes(wire);r.update({'schema':'cim.native-axis-endpoint-vertex-bank.v1','priorNativeMapSHA256':sha(packet),'nativeMapSHA256':sha(wire),'nativeImmutableBankSHA256':sha(wire[:h[22]]),'sourceCIJ1ABI':abi,'sourceSelectedOutput':False,'requiresExactCandidatePack':abi!=1,'actualGraphics':False});(a.out/'receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(r)
if __name__=='__main__':main()
