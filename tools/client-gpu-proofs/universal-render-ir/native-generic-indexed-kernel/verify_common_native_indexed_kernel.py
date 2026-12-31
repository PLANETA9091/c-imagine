#!/usr/bin/env python3
"""Independent actual source bank handoff/traversal geometry equivalence controls."""
import argparse,hashlib,json,math,pathlib,random
import numpy as np
from compile_common_native_indexed_banks import decode_bank,rd,F,fnv,FOOTER,BASE
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
def need(x,reason):
    if not x:raise ValueError(reason)
def dot(a,b):return sum(x*y for x,y in zip(a,b))
def sub(a,b):return [x-y for x,y in zip(a,b)]
def cross(a,b):return [a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]]
def norm(a):
    s=math.sqrt(dot(a,a));return [x/s for x in a]
def hit(t,raw,vertices,ix,mats,sprites,ro,d,near,far,cull,alpha):
    ids=ix[t];p=[vertices[int(i)]for i in ids];P=[list(map(F,row[:3]))for row in p]
    e1=sub(P[1],P[0]);e2=sub(P[2],P[0]);C=cross(d,e2);det=dot(e1,C)
    if abs(det)<1e-12 or(cull and det<=0):return None
    inv=1/det;s=sub(ro,P[0]);u=dot(s,C)*inv
    if u<0 or u>1:return None
    q=cross(s,e1);v=dot(d,q)*inv
    if v<0 or u+v>1:return None
    dist=dot(e2,q)*inv
    if dist<near or dist>far:return None
    bary=[1-u-v,u,v];uv=[sum(bary[i]*F(p[i][4+j])for i in range(3))for j in range(2)]
    mat=mats[t];row,rgba=sprites[mat];lo=[F(x)for x in row[3:5]];hi=[F(x)for x in row[5:7]]
    if lo==hi:
        if row[:2]!=[1,1]or any(abs(x-y)>1e-7 for x,y in zip(uv,lo)):return None
        local=[0.,0.]
    else:
        if any(b<=a or x<a-1e-7 or x>b+1e-7 for x,a,b in zip(uv,lo,hi)):return None
        local=[max(0.,min(1.,(x-a)/(b-a)))for x,a,b in zip(uv,lo,hi)]
    x,y=[min(n-1,int(math.floor(u*n)))for u,n in zip(local,row[:2])]
    px=rgba[4*(x+y*row[0]):4*(x+y*row[0])+4]
    if px[3]/255<alpha:return None
    return (dist,t,tuple(uv),mat,px)
def choose(best,new,later):
    if new is None:return best
    if best is None:return new
    if new[0]<best[0]or(new[0]==best[0]and(new[1]>best[1]if later else new[1]<best[1])):return new
    return best
def slab(lo,hi,ro,d,near,far):
    for k in range(3):
        if abs(d[k])<1e-20:
            if ro[k]<lo[k]or ro[k]>hi[k]:return False
        else:
            a=(lo[k]-ro[k])/d[k];b=(hi[k]-ro[k])/d[k];near=max(near,min(a,b));far=min(far,max(a,b))
            if near>far:return False
    return True
def traverse(raw,h,vertices,ix,mats,sprites,ro,d,near,far,cull,alpha,later):
    best=None;stack=[0];visits=0
    while stack and visits<h[11]:
        node=stack.pop();visits+=1;need(node<h[11],'source BVH node')
        w=[rd(raw,h[20]+35*node+5*j)for j in range(7)];lo=list(map(F,w[:3]));hi=list(map(F,w[3:6]))
        need(all(math.isfinite(x)and x<=y for x,y in zip(lo,hi)),'source BVH exact bounds')
        if not slab(lo,hi,ro,d,near,best[0]if best else far):continue
        meta=w[6]
        if meta&0x80000000:
            n=((meta>>24)&3)+1;off=meta&0xffffff;need(off<h[12]and n<=h[12]-off,'source BVH leaf')
            for j in range(n):
                t=rd(raw,h[21]+off+j,1);need(t<h[3],'source BVH original ordinal')
                best=choose(best,hit(t,raw,vertices,ix,mats,sprites,ro,d,near,best[0]if best else far,cull,alpha),later)
        else:
            need(node+1<h[11]and node+1<meta<h[11]and len(stack)+2<=16,'source BVH forward-child/stack')
            stack.extend([meta,node+1])
    need(not stack,'actual dynamic tree node count limit');return best,visits
def handoff(h):
    def pair(a,b):need(0<=a<=65535 and 0<=b<=65535,'exact bounded flat pair');return a|(b<<16)
    p=[pair(h[2],h[3]),pair(h[4],h[5]),pair(h[6],h[7]),pair(h[8],h[9]),
       pair(h[10]-1,h[11]),pair(h[12],h[13]),pair(h[14],h[15]),pair(h[16],h[17]),
       pair(h[18],h[19]),pair(h[20],h[21])]
    unpack=[x for v in p for x in(v&65535,v>>16)]
    unpack[8]+=1
    need(unpack==h[2:22]and 0<h[22]<=15600,'exact vertex validated geometry header'
    );return len(unpack)+1+6
def main():
    a=argparse.ArgumentParser(description=__doc__);a.add_argument('banks',type=P);a.add_argument('palette',type=P);a.add_argument('out',type=P);a=a.parse_args()
    receipt=json.loads((a.banks/'receipt.json').read_text());inv={v:i for i,v in enumerate(json.loads(a.palette.read_text())['packetBytes'])}
    rng=random.Random(277192);counts={'actualMaps':0,'exactFlatHeaderWords':0,'syntheticGeometricRays':0,'matchingHits':0,'matchingMisses':0,'exactMaterialSampleWords':0,'exactDynamicNodeVisits':0};families={}
    for src in receipt['pageReceipts']:
        packet=(a.banks/src['nativeMapFile']).read_bytes();need(sha(packet)==src['nativeMapSHA256'],'native source packet receipt')
        raw=bytes(inv[x]for x in packet);h,v,ix,mats,sprites=decode_bank(raw);w=[rd(raw,FOOTER+i*5)for i in range(40)]
        need(w[0]==0x4349474b and w[39]==fnv(w[:39])and w[2:6]==[h[23],h[26],h[24],h[25]] and w[33]==0 and w[6:35]==[0]*29,'original source DATA ONLY binding, no fictional transform/presentation')
        counts['actualMaps']+=1;counts['exactFlatHeaderWords']+=handoff(h)
        lo=np.array([F(x)for x in h[27:30]]);hi=np.array([F(x)for x in h[30:33]]);mid=(lo+hi)*.5
        span=np.maximum(hi-lo,.02);scale=max(float(np.linalg.norm(span)),.05)*2+.1
        for ri in range(128):
            direction=norm([rng.uniform(-1,1)for _ in range(3)])
            target=mid+span*np.array([rng.uniform(-.6,.6)for _ in range(3)])
            ro=list(target+np.asarray(direction)*scale);rd0=[-x for x in direction]
            cull=bool(ri&1);later=bool(ri&2);alpha=.1 if ri&4 else 0.
            ref=None
            for t in range(h[3]):ref=choose(ref,hit(t,raw,v,ix,mats,sprites,ro,rd0,0.,32768.,cull,alpha),later)
            got,visits=traverse(raw,h,v,ix,mats,sprites,ro,rd0,0.,32768.,cull,alpha,later)
            need(got==ref,'generic source BVH versus independent brute original primitives mismatch')
            counts['syntheticGeometricRays']+=1;counts['exactDynamicNodeVisits']+=visits
            hitrow=got is not None;counts['matchingHits'if hitrow else 'matchingMisses']+=1;counts['exactMaterialSampleWords']+=int(hitrow)
        fam=src['sourceDetail']['family'];families[fam]=families.get(fam,0)+1
    need(counts['actualMaps']==33 and counts['matchingHits']>0,'real original source coverage')
    report={'scope':'Independent CPU source raw CIJ1 canonical geometry/material and shared generic ray/BVH and flat metadata. Rays synthetic, original source primitive/material exact; no actual device/visual/source lighting admission.',
       **counts,'sourceFamilies':families,'genericSourceRayNearestExact':True,'oneRawSourceKernelFamily':True,'nativeDeviceExecution':False}
    a.out.mkdir(parents=True,exist_ok=True);(a.out/'independent-generic-kernel-proof.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report,indent=2))
if __name__=='__main__':main()
