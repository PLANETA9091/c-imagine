#!/usr/bin/env python3
"""Independent actual bank hash/record/geometry and synthetic ray control.
Input roots are already authenticated original source fixtures. The compact
compiler never changes source geometry/UV/material/ordinals or contextual
payload. CT sheet substitution not executed here, only identical traversal
and arbitrary per-triangle visibility gate. Work counts are NOT GPU/FPS.
"""
import argparse,collections,hashlib,json,math,random,sys
from pathlib import Path
import numpy as np
from compact_native_axis_bvh import *
def sources(q):
 g=q/'astra-cim-omega-shader/generic-native-indexed-kernel-v1';r=g/'private-generic-banks-strict';v=json.load(open(r/'receipt.json'))
 yield 'mixed',r,[(a['nativeMapFile'],a['nativeMapSHA256'])for a in v['pageReceipts']]
 r=g/'source-light-extension-v1/actual-source-context-wire';v=json.load(open(r/'receipt.json'));yield 'GKL-wrapper',r,[(a['file'],a['sha256'])for a in v['pages']]
 r=q/'client-random-render-audit-20261231/gik-ct-candidate-pages-v2';v=json.load(open(r/'page-directory.json'));yield 'CT-neutral',r,[(a['nativeMapFile'],a['sourceStaticPageSHA256'])for a in v]
 r=q/'client-render-ir-compiler/native-gik-original-terrain-adapter-v2';v=json.load(open(r/'receipt.json'));yield 'native-terrain',r,[(a['file'],a['sha256'])for k in('sourceNativeRawStaticGeometryBanks','sourceNativeRawMovingGeometryBanks')for a in v[k]]
 r=q/'client-animation-state-proof/native-gik-actor-binding-v1';v=json.load(open(r/'receipt.json'));yield 'actor-parts',r,[(a['nativeMapFile'],a['nativeMapSHA256'])for a in v['receipts']]
def closed_box(h,v,ix):
    if len(ix)!=12:return False
    lo=[f32(w)for w in h[27:30]];hi=[f32(w)for w in h[30:33]]
    if not all(a<b for a,b in zip(lo,hi)):return False
    sides=set()
    for i in range(0,12,2):
        a,b=[tuple(tuple(f32(x)for x in v[j][:3])for j in t)for t in ix[i:i+2]]
        aset,bset=set(a),set(b);points=aset|bset
        if len(aset)!=3 or len(bset)!=3 or len(points)!=4 or len(aset&bset)!=2:return False
        possible=[(k,d)for k in range(3)for d in range(2)if all(p[k]==(hi[k]if d else lo[k])for p in points)]
        if len(possible)!=1:return False
        k,d=possible[0]
        if (k,d)in sides:return False
        sides.add((k,d));u,w=[j for j in range(3)if j!=k]
        if {(p[u],p[w])for p in points}!={(lo[u],lo[w]),(lo[u],hi[w]),(hi[u],lo[w]),(hi[u],hi[w])}:return False
        x,y=aset&bset
        if x[u]==y[u]or x[w]==y[w]:return False # shared original diagonal, not outer edge
        for tri in(a,b):
            c=np.cross(np.asarray(tri[1])-tri[0],np.asarray(tri[2])-tri[0]);
            if c[k]==0 or(c[k]>0)!=bool(d):return False
    return len(sides)==6

def trace(s,h,v,ix,mats,sprites,ro,rd,near,far,cull,alpha,later,hidden,abi,oracle):
    # The original shader's root AABB early test is unchanged.
    if not oracle.slab(list(map(f32,h[27:30])),list(map(f32,h[30:33])),ro,rd,near,far):return None,(),()
    stack=[0];nodes=[];tri=[];best=None
    while stack and len(nodes)<h[11]:
        i=stack.pop();nodes.append(i)
        w=node_original(s,h,i)if abi==1 else node_compact(s,h,i)
        if not oracle.slab(list(map(f32,w[:3])),list(map(f32,w[3:6])),ro,rd,near,best[0]if best else far):continue
        meta=w[6]
        if meta&0x80000000:
            count=((meta>>24)&3)+1;first=meta&0xffffff
            for j in range(count):
                t=read(s,h[21]+first+j,1)
                if t in hidden:continue
                tri.append(t);best=oracle.choose(best,oracle.hit(t,s,v,ix,mats,sprites,ro,rd,near,best[0]if best else far,cull,alpha),later)
        else:stack.extend([meta,i+1])
    need(not stack,'bounded source traversal completion');return best,tuple(nodes),tuple(tri)
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('qaRoot',type=Path);ap.add_argument('out',type=Path);a=ap.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 q=a.qaRoot;g=q/'astra-cim-omega-shader/generic-native-indexed-kernel-v1'
 sys.path.insert(0,str(g/'src'));import verify_common_native_indexed_kernel as oracle
 palette=json.load(open(q/'client-map-state-proof/stock-map-state-proof.json'))['packetBytes'];need(len(palette)==BASE and len(set(palette))==BASE,'actual source native palette');inv={v:i for i,v in enumerate(palette)}
 rng=random.Random(310220);total=collections.Counter();families={};records=[];first=None
 for family,d,rows in sources(q):
    stats=collections.Counter()
    for name,digest in rows:
        raw_packet=(d/name).read_bytes();need(sha(raw_packet)==digest,'actual source prior immutable receipt mismatch: '+name);raw=bytes(inv[v]for v in raw_packet);h=header(raw,1)
        stats['sourcePages']+=1;stats['sourceNodes']+=h[11];stats['sourceTriangles']+=h[3]
        new,r=compact(raw)
        if new is None:stats['arbitraryFallbackPages']+=1;continue
        h2=header(new,2);v0=oracle.decode_bank(raw);hh,v,ix,mat,sprites=v0;need(hh==h,'independent native decoder exact')
        stats['compactPages']+=1;stats['compactNodes']+=h[11];stats['compactTriangles']+=h[3];stats['sourceNodeWordsExact']+=r['exactNativeNodeWords']
        cb=closed_box(h,v,ix);stats['certifiedOutwardClosedBoxPages']+=int(cb)
        rep={**r,'family':family,'sourceMapFile':name,'priorNativeMapSHA256':digest,'nativeMapSHA256':sha(bytes(palette[x]for x in new)),'originalSourceClosedBox':cb};records.append(rep)
        if first is None:first=(raw,h,new)
        lo=np.array([f32(w)for w in h[27:30]]);hi=np.array([f32(w)for w in h[30:33]]);mid=(lo+hi)*.5;span=np.maximum(hi-lo,.02);scale=max(float(np.linalg.norm(span)),.05)*2+.1
        for ri in range(40):
            if ri<12:
                axis=ri%3;sgn=1 if ri<6 else -1;direction=[0.,0.,0.];direction[axis]=float(sgn);target=mid.copy()
                if ri%2:target[(axis+1)%3]=lo[(axis+1)%3]
            elif ri<18:
                direction=oracle.norm([rng.uniform(-1,1) if j==ri%3 else (1e-21 if j==(ri+1)%3 else -1e-21)for j in range(3)]);target=mid.copy()
            else:direction=oracle.norm([rng.uniform(-1,1)for _ in range(3)]);target=mid+span*np.array([rng.uniform(-.6,.6)for _ in range(3)])
            o=list(target+np.asarray(direction)*scale) if ri<34 else list(mid+span*np.array([rng.uniform(-.5,.5)for _ in range(3)]));rd=[-x for x in direction]
            cull=bool(ri&1);later=bool(ri&2);alpha=.1 if ri&4 else 0.;hidden={t for t in range(h[3])if ri&8 and rng.random()<.25}
            original=trace(raw,h,v,ix,mat,sprites,o,rd,0.,32768.,cull,alpha,later,hidden,1,oracle);coded=trace(new,h2,v,ix,mat,sprites,o,rd,0.,32768.,cull,alpha,later,hidden,2,oracle)
            need(original==coded,'original versus compact exact ray depth/source triangle/UV/material/order mismatch '+family+'/'+name)
            stats['syntheticRaysExact']+=1;stats['hitsExact']+=int(original[0]is not None);stats['missesExact']+=int(original[0]is None);stats['nodeVisitsExact']+=len(original[1]);stats['triangleVisitsExact']+=len(original[2]);stats['oldNodeSymbolReads']+=35*len(original[1]);stats['newNodeSymbolReads']+=3*len(original[1]);stats['syntheticCullingControls']+=int(cull);stats['syntheticVisibilityMaskControls']+=bool(hidden)
    families[family]=dict(stats);total.update(stats);print(family,dict(stats),flush=True)
 need(first is not None,'actual source proof missing');raw,h,new=first
 neg=0
 for i in range(34):
    bad=bytearray(raw);off=5*i;bad[off+4]=(bad[off+4]+1)%192
    try:compact(bytes(bad))
    except ValueError:neg+=1
    else:raise ValueError('malformed native header accepted')
 # Invalid compressed code range and reserved internal bit, neither maps to
 # a valid original node. External immutable SHA remains mandatory for ANY
 # otherwise-valid changed source symbol; no general tamper claim.
 for code in (65536,65537,BASE**3-1,32768,32769):
    bad=bytearray(new);bad[h[20]:h[20]+3]=encode(code,3)
    try:node_compact(bad,header(bad,2),0)
    except ValueError:neg+=1
    else:raise ValueError('malformed compact native node accepted')
 need(total['sourcePages']==954 and total['compactPages']>0 and total['arbitraryFallbackPages']>0,'complete expected actual source fixture census')
 report={'schema':'cim.native-axis-endpoint-bvh-corpus-proof.v1','scope':__doc__,**total,'families':families,'malformedHeaderOrCompactNodeRefusals':neg,'nativeSourceGeometryMaterialContextAndOrdinalsUnchanged':True,'exactNodeReconstructionAndSourceVisitSequence':True,'actualDriverOrStockVisual':False,'actualSourceMapRecordCount':len(records),'allOldBVHRecordSlotSpansPreserved':True,'immutableDigestRepinRequired':True}
 (a.out/'proof.json').write_text(json.dumps(report,indent=2)+'\n');(a.out/'actual-source-map-records.json').write_text(json.dumps(records,indent=2)+'\n');print(json.dumps(report,indent=2))
if __name__=='__main__':main()
