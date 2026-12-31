#!/usr/bin/env python3
"""Exact endpoint vertex mirror proof against actual original source geometry.
All actual source bank SHA pins checked; all endpoint raw float position words
reconstructed, all original triangle/UV/material/lighting/context unchanged.
Paired synthetic rays use original positions vs independently reconstructed
positions. Native GPU and actual whole-source visible parity not claimed.
"""
import argparse,collections,json,random,sys
from pathlib import Path
import numpy as np
from compact_native_axis_vertex import *
from verify_native_axis_bvh_fast import sources,trace,closed_box

def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('qaRoot',type=Path);ap.add_argument('out',type=Path);a=ap.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 q=a.qaRoot;g=q/'astra-cim-omega-shader/generic-native-indexed-kernel-v1';sys.path.insert(0,str(g/'src'));import verify_common_native_indexed_kernel as oracle
 palette=json.load(open(q/'client-map-state-proof/stock-map-state-proof.json'))['packetBytes'];need(len(palette)==BASE and len(set(palette))==BASE,'actual native palette');inv={v:i for i,v in enumerate(palette)}
 rng=random.Random(310220);total=collections.Counter();families={};records=[];first=None
 for family,d,rows in sources(q):
    stats=collections.Counter()
    for name,digest in rows:
        packet=(d/name).read_bytes();need(sha(packet)==digest,'actual original authenticated source page mismatch');raw=bytes(inv[v]for v in packet);h=header(raw,1)
        n,abi,r=vertex_mirror(raw);stats['sourcePages']+=1;stats['ABI'+str(abi)+'Pages']+=1
        if abi==1:need(n==raw,'arbitrary ABI1 exact fallback bytes');continue
        if abi==2:need(n==compact(raw)[0],'ABI2 arbitrary interior vertex exact fallback');continue
        h3=header(n,3);hh,v,ix,mat,sprites=oracle.decode_bank(raw);need(hh==h,'original independent CIJ1 decoder header');v3=v.copy()
        for i in range(len(v3)):v3[i,:3]=compact_position(n,h3,i)
        need(np.array_equal(v3,v),'all actual original position and other vertex words exact')
        stats['exactSourceVertices']+=h[2];stats['exactOriginalPositionWords']+=3*h[2];stats['sourceTriangles']+=h[3];stats['certifiedOutwardClosedBoxPages']+=closed_box(h,v,ix);stats['sourceNodeWordsExact']+=7*h[11]
        if first is None:first=(raw,h,n,h3)
        records.append({**r,'family':family,'sourceMapFile':name,'priorNativeMapSHA256':digest,'nativeMapSHA256':sha(bytes(palette[x]for x in n))})
        lo=np.array([f32(w)for w in h[27:30]]);hi=np.array([f32(w)for w in h[30:33]]);mid=(lo+hi)*.5;span=np.maximum(hi-lo,.02);scale=max(float(np.linalg.norm(span)),.05)*2+.1
        for ri in range(40):
            if ri<12:
                axis=ri%3;sgn=1 if ri<6 else -1;direction=[0.,0.,0.];direction[axis]=float(sgn);target=mid.copy()
                if ri%2:target[(axis+1)%3]=lo[(axis+1)%3]
            elif ri<18:
                direction=oracle.norm([rng.uniform(-1,1) if j==ri%3 else (1e-21 if j==(ri+1)%3 else -1e-21)for j in range(3)]);target=mid.copy()
            else:direction=oracle.norm([rng.uniform(-1,1)for _ in range(3)]);target=mid+span*np.array([rng.uniform(-.6,.6)for _ in range(3)])
            o=list(target+np.asarray(direction)*scale)if ri<34 else list(mid+span*np.array([rng.uniform(-.5,.5)for _ in range(3)]));rd=[-x for x in direction];cull=bool(ri&1);later=bool(ri&2);alpha=.1 if ri&4 else 0.;hidden={t for t in range(h[3])if ri&8 and rng.random()<.25}
            old=trace(raw,h,v,ix,mat,sprites,o,rd,0.,32768.,cull,alpha,later,hidden,1,oracle);new=trace(n,h3,v3,ix,mat,sprites,o,rd,0.,32768.,cull,alpha,later,hidden,3,oracle)
            need(old==new,'original versus compressed node and source vertex ray exact order/depth/UV/material')
            visits=len(old[1]);tris=len(old[2]);pos=3*tris
            stats['syntheticRaysExact']+=1;stats['hitsExact']+=bool(old[0]);stats['missesExact']+=old[0]is None;stats['nodeVisitsExact']+=visits;stats['triangleVisitsExact']+=tris;stats['positionReadsExact']+=pos
            stats['oldNodeSymbolReads']+=35*visits;stats['newNodeSymbolReads']+=3*visits;stats['oldPositionSymbolReads']+=3*(h[6]+5)*pos;stats['newPositionSymbolReads']+=pos
            stats['syntheticCullingControls']+=cull;stats['syntheticVisibilityMaskControls']+=bool(hidden)
    families[family]=dict(stats);total.update(stats);print(family,dict(stats),flush=True)
 need(first and total['sourcePages']==954 and total['ABI3Pages']==476 and total['ABI1Pages']==478,'complete actual endpoint source corpus')
 raw,h,n,h3=first;at=h3[20]+3*h3[11];neg=0
 for c in (8,9,15,127,191):
    bad=bytearray(n);bad[at]=c
    try:compact_position(bad,h3,0)
    except ValueError:neg+=1
    else:raise ValueError('invalid endpoint position selector accepted')
 for vertex in (-1,h3[2],h3[2]+1):
    try:compact_position(n,h3,vertex)
    except ValueError:neg+=1
    else:raise ValueError('invalid original position index accepted')
 # Bounds signed-zero word identity, independent of Python numeric -0 == 0.
 testHeader=h3.copy();testHeader[27:30]=[0x80000000,0x00000000,0x80000000];testHeader[30:33]=[0x00000000,0x80000000,0x00000000];control=bytearray(n)
 for mask in range(8):
    control[at]=mask;need(compact_position(control,testHeader,0)==[testHeader[30+k]if mask&(1<<k)else testHeader[27+k]for k in range(3)],'explicit IEEE754 signed zero source endpoint bits')
 report={'schema':'cim.native-axis-endpoint-vertex-corpus-proof.v1','scope':__doc__,**total,'families':families,'malformedEndpointPositionRefusals':neg,'explicitSignedZeroControls':8,'actualSourcePositionBitsExact':True,'allOriginalSourceOtherAttributesAndSidecarsUnchanged':True,'actualDriverOrStockVisual':False,'immutableDigestRepinRequired':True,'totalOldNodeAndPositionSymbolReads':total['oldNodeSymbolReads']+total['oldPositionSymbolReads'],'totalNewNodeAndPositionSymbolReads':total['newNodeSymbolReads']+total['newPositionSymbolReads']}
 (a.out/'proof.json').write_text(json.dumps(report,indent=2)+'\n');(a.out/'actual-source-map-records.json').write_text(json.dumps(records,indent=2)+'\n');print(json.dumps(report,indent=2))
if __name__=='__main__':main()
