#!/usr/bin/env python3
"""Lossless CIJ1 ABI2 endpoint BVH node records. Source geometry, native
triangle/attribute/material/ordinal arrays, all runtime sidecar offsets and
native packet length are byte-identical. An authorized source bank must pin
its input digest; output bank is a new immutable bank identity (not a raw
runtime patch). Arbitrary coordinate BVHs retain CIJ1 ABI1 unchanged.
"""
import argparse,hashlib,json,math,struct
from pathlib import Path
BASE=192;PAGE=16384;MAGIC=0x43494A31;MASK32=0xffffffff
sha=lambda b:hashlib.sha256(b).hexdigest()
def need(ok,msg):
    if not ok: raise ValueError(msg)
def read(s,i,n=5):
    need(0<=i<=len(s)-n,'native symbol read span');v=0
    for a in s[i:i+n]:
        need(a<BASE,'native symbol');v=v*BASE+a
    need(v<=MASK32,'native uint32');return v
def encode(v,n=5):
    need(0<=v<=MASK32,'native uint32');r=bytearray(n)
    for i in range(n-1,-1,-1):r[i]=v%BASE;v//=BASE
    need(v==0,'native symbol field width');return bytes(r)
def fnv(ws):
    h=0x811c9dc5
    for w in ws:h=((h^w)*0x1000193)&MASK32
    return h
def f32(w):return struct.unpack('<f',struct.pack('<I',w))[0]
def header(s,abi):
    need(len(s)==PAGE,'native packet size');h=[read(s,5*j)for j in range(34)]
    need(h[:2]==[MAGIC,abi]and h[33]==fnv(h[:33]),'native source CIJ1 ABI/FNV')
    need(3<=h[2]<=384 and 1<=h[3]<=128 and 1<=h[4]<=192 and 1<=h[5]<=3456 and h[6]in(1,2) and h[7]in(1,2) and h[8]==1 and 1<=h[9]<=3 and 1<=h[10]<=65536 and 1<=h[11]<=2*h[3]-1 and h[12]==h[3] and h[13]==192 and h[22]<=15600,'source native header bounds')
    need(all(h[i]<h[i+1]for i in range(13,22)),'source native offsets')
    need(h[14]-h[13]==5*h[5] and h[15]-h[14]==9*h[2]*h[6] and h[16]-h[15]==3*h[3]*h[7] and h[17]-h[16]==h[3]*h[8] and h[18]-h[17]==40*h[4] and h[19]-h[18]==5*h[10] and (h[20]-h[19])%h[9]==0 and h[21]-h[20]==35*h[11] and h[22]-h[21]==h[12],'source native field spans')
    need(all(math.isfinite(f32(h[27+j]))and math.isfinite(f32(h[30+j]))and f32(h[27+j])<=f32(h[30+j])for j in range(3)),'source native root AABB')
    return h
def node_original(s,h,i):return [read(s,h[20]+35*i+5*j)for j in range(7)]
def node_compact(s,h,i):
    v=read(s,h[20]+3*i,3);need(v<65536,'compact node encoding width')
    w=[h[30+j%3] if v&(1<<j)else h[27+j%3]for j in range(6)]
    if v&64:w.append(0x80000000|(((v>>7)&3)<<24)|((v>>9)&127))
    else:
        need(v<32768,'compact internal reserved bit');w.append((v>>7)&255)
    return w
def pack_node(w,h):
    mask=0
    for i,x in enumerate(w[:6]):
        lo,hi=h[27+i%3],h[30+i%3]
        if x==lo:continue
        if x==hi:mask|=1<<i
        else:return None
    meta=w[6]
    if meta&0x80000000:
        count=(meta>>24)&3;first=meta&0xffffff
        need(meta==0x80000000|(count<<24)|first,'noncanonical leaf metadata')
        if first>=128:return None
        return mask|64|(count<<7)|(first<<9)
    if meta>=256:return None
    return mask|(meta<<7)
def source_tree(s,h,nodes):
    """Check every original native leaf/branch, triangle order and finite box.
    No inferred geometry bounding or selected/cull/material rewriting."""
    seen=set();tri=[];stack=[0]
    while stack:
        i=stack.pop();need(i not in seen and 0<=i<h[11],'source tree unique forward node');seen.add(i);w=nodes[i]
        need(all(math.isfinite(f32(w[j]))and math.isfinite(f32(w[j+3]))and f32(w[j])<=f32(w[j+3])for j in range(3)),'original node finite ordered AABB')
        meta=w[6]
        if meta&0x80000000:
            count=((meta>>24)&3)+1;first=meta&0xffffff
            need(meta==0x80000000|((count-1)<<24)|first and first<h[12]and count<=h[12]-first,'source leaf canonical metadata')
            tri += [read(s,h[21]+first+k,1)for k in range(count)]
        else:
            need(i+1<meta<h[11]and len(stack)+2<=16,'source forward subtree/stack limit');stack.extend([meta,i+1])
    need(len(seen)==h[11]and sorted(tri)==list(range(h[3])),'exact source node/triangle coverage')
    return tri
def compact(raw):
    h=header(raw,1);nodes=[node_original(raw,h,i)for i in range(h[11])];tri=source_tree(raw,h,nodes)
    coded=[pack_node(w,h)for w in nodes]
    if any(w is None for w in coded):return None,{'reason':'original BVH has non-endpoint native bound','originalNodeCount':h[11],'originalTriangleCount':h[3]}
    new=bytearray(raw);h[1]=2;h[33]=fnv(h[:33]);new[:170]=b''.join(encode(w)for w in h)
    # Keep every original sidecar offset. Old records are replaced by exact
    # compact codes; unused old storage zero to avoid hidden alternative data.
    new[h[20]:h[21]]=b''.join(encode(w,3)for w in coded)+bytes(32*h[11])
    new=bytes(new);h2=header(new,2)
    need(h2==h,'exact source unchanged header fields');dec=[node_compact(new,h2,i)for i in range(h[11])]
    need(dec==nodes and source_tree(new,h2,dec)==tri,'exact original node 7-word and visit order reconstruction')
    need(new[170:h[20]]==raw[170:h[20]]and new[h[21]:]==raw[h[21]:],'non-BVH source geometry/material/ordinal/context/pose immutable bytes changed')
    return new,{'originalNodeCount':h[11],'originalTriangleCount':h[3],'exactNativeNodeWords':7*h[11],'oldNodeRecordSymbols':35*h[11],'newNodeReadSymbols':3*h[11],'originalImmutableGeometryEnd':h[22],'sameAbsoluteAllSidecars':True,'exactSourceTriangleOrdinalOrder':True}
def main():
    ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('map',type=Path);ap.add_argument('palette',type=Path);ap.add_argument('out',type=Path);ap.add_argument('--expected-input-sha256',required=True);a=ap.parse_args()
    p=json.load(open(a.palette))['packetBytes'];need(len(p)==BASE and len(set(p))==BASE,'actual native palette');inv={v:i for i,v in enumerate(p)}
    packet=a.map.read_bytes();need(sha(packet)==a.expected_input_sha256,'input authenticated source bank SHA256 mismatch')
    raw=bytes(inv[v]for v in packet);new,r=compact(raw);a.out.mkdir(parents=True,exist_ok=False)
    if new is not None:
        wire=bytes(p[v]for v in new);(a.out/a.map.name).write_bytes(wire);h=header(new,2);r.update({'nativeMapSHA256':sha(wire),'nativeImmutableBankSHA256':sha(wire[:h[22]])})
    else:wire=packet;(a.out/a.map.name).write_bytes(wire)
    r.update({'schema':'cim.native-axis-endpoint-bvh-bank.v1','priorNativeMapSHA256':sha(packet),'nativeMapSHA256':sha(wire),'compactABI2':new is not None,'sourceGeometryMaterialContextUnchanged':True,'requiresExactCandidatePack':new is not None,'sourceSelectedOutput':False,'actualGraphics':False})
    (a.out/'receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(r)
if __name__=='__main__':main()
