#!/usr/bin/env python3
"""Convert one authenticated multi-root raw source revision into CFC operands.
A stable union palette and material location table are built once over a bounded
source fixture. Active world material is raw native state, never appearance.
Unknown material slots are encoded as 191; the existing CFC shader rejects that
index if a source operation requests it. No visual result is selected here.
"""
import argparse,hashlib,json
from pathlib import Path
from compile_gik_ct_source_banks import enc,dec

def key(root,p):
    v=[b-a+34 for a,b in zip(root,p)]
    if any(not 0<=i<=63 for i in v):raise ValueError('source relative key out of CFC bounds')
    return (v[0]<<12)|(v[1]<<6)|v[2]
def halo_order(root):
    return [(root[0]+x,root[1]+y,root[2]+z) for y in range(-2,3) for z in range(-2,3) for x in range(-2,3)]
def sha(x):return hashlib.sha256(x).hexdigest()

def compile_operands(plan,registry):
    if not plan or any(not p['cohortComplete'] for p in plan):raise ValueError('incomplete original source raw cohort')
    roots={tuple(p) for p in plan[0]['stableRootPositions']};all_phases=[]
    for p in plan:
        if set(map(tuple,p['stableRootPositions']))!=roots:raise ValueError('source root membership changed')
        c={tuple(f['position']):(f['nativeStateId']+1,None if f['materialState'] is None else registry[f['materialState']]+1) for f in p['rawFacts']}
        if len(c)!=len(p['rawFacts']):raise ValueError('duplicate raw fact')
        all_phases.append(c)
    results=[]
    for root in sorted(roots):
        positions=halo_order(root)
        if any(not set(positions)<=c.keys()for c in all_phases):raise ValueError('missing source halo cell')
        inputs={p for c in all_phases for pos0 in positions for p in c[pos0] if p is not None};palette=sorted(inputs)
        if not 0<len(palette)<191:raise ValueError('source CFC palette exceeds capacity')
        indices={s:i for i,s in enumerate(palette)};slots=[p for p in positions if any(c[p][1] is not None for c in all_phases)];slots.sort(key=lambda p:key(root,p));rows=[]
        for phase,c in zip(plan,all_phases):
            h=bytes(indices[c[p][0]]for p in positions);m=b''.join(enc(key(root,p)*192+(191 if c[p][1] is None else indices[c[p][1]]),4)for p in slots)
            if [palette[i] for i in h]!=[c[p][0]for p in positions]:raise AssertionError('raw state round trip')
            for i,p in enumerate(slots):
                k,j=divmod(dec(m[4*i:4*i+4]),192)
                if k!=key(root,p) or (None if j==191 else palette[j])!=c[p][1]:raise AssertionError('raw material round trip')
            rows.append({'phase':phase['phase'],'revision':phase['revision'],'sourceRawFactDigest':phase['rawFactDigest'],'rootNativeStatePlusOne':c[root][0],'rawHaloSymbols':list(h),'rawMaterialSymbols':list(m),'rawMaterialSourceStatePlusOne':[c[p][1] for p in slots],'rawOperandSHA256':sha(h+m)})
        results.append({'root':root,'sourceStatePalettePlusOne':palette,'materialSlotPositions':slots,'materialSlotKeys':[key(root,p)for p in slots],'phaseOperands':rows})
    return {'schema':'cim.raw-cohort-cfc-operands.v1','sourceRawOnly':True,'clientAppearanceSelectionRequired':True,'rootCount':len(results),'roots':results,'targetExecuted':False}

def main():
    a=argparse.ArgumentParser();a.add_argument('source',type=Path);a.add_argument('registry',type=Path);a.add_argument('out',type=Path);v=a.parse_args();d=json.loads(v.source.read_bytes());reg={name:int(i)for i,name in json.loads(v.registry.read_bytes())['byNativeId'].items()};r=compile_operands(d.get('rawCohortPlan',d.get('phases')),reg);r['sourceInputSha256']=sha(v.source.read_bytes());r['sourceRegistrySha256']=sha(v.registry.read_bytes());v.out.write_text(json.dumps(r,indent=2));print('root count',r['rootCount'])
if __name__=='__main__':main()
