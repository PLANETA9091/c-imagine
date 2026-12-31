#!/usr/bin/env python3
"""Merge witnessed raw scene observations, never treating absent cells as air.
One immutable snapshot revision per connected root cohort. Geometry and texture
selection are not accepted as world inputs. A packet bundle is a plan, not proof
that a stock client renders the entire bundle atomically.
"""
import argparse, hashlib, json
from pathlib import Path
from itertools import product

def digest(x):
    return hashlib.sha256(json.dumps(x,sort_keys=True,separators=(',',':')).encode()).hexdigest()

def pos(x):
    if len(x)!=3 or any(int(v)!=v for v in x): raise ValueError(f'nonintegral position: {x}')
    return tuple(map(int,x))

def raw(cell, state_ids):
    n=cell['wireNativeId']; material=cell.get('material')
    if n not in state_ids or state_ids[n]!=cell['id']: raise ValueError(f'unknown/mismatched state {n}')
    if material is not None and material not in state_ids.values(): raise ValueError(f'unknown material {material}')
    return (n,material)

def merge(rows,state_ids):
    result={}
    for cell in rows:
        p=pos(cell['pos']); v=raw(cell,state_ids)
        if p in result and result[p]!=v: raise ValueError(f'conflicting same-revision source cells {p}')
        result[p]=v
    return result

def halo(p,radius=2):
    return {tuple(a+b for a,b in zip(p,d)) for d in product(range(-radius,radius+1),repeat=3)}

def compile_revisions(revisions,roots,radius=2):
    roots=sorted(set(map(pos,roots))); root_halos={p:halo(p,radius) for p in roots}; result=[]; prev=None
    for name,cells in revisions:
        union=set().union(*root_halos.values()); missing=union-cells.keys()
        changed=(set(cells)&union) if prev is None else {p for p in cells.keys()&prev.keys()&union if cells[p]!=prev[p]}
        lost=set() if prev is None else ((prev.keys()-cells.keys())| (cells.keys()-prev.keys()))&union
        affected=[p for p in roots if root_halos[p]&(changed|lost)]
        complete=not missing and not lost
        facts=[{'position':p,'nativeStateId':cells[p][0],'materialState':cells[p][1]} for p in sorted(union&cells.keys())]
        result.append({'phase':name,'revision':len(result),'rawFactDigest':digest(facts),'rawFacts':facts,
          'changedKnownCells':sorted(changed),'coverageChangedCells':sorted(lost),'affectedRoots':affected,
          'rootCoverage':[{'position':p,'known':len(h&cells.keys()),'required':len(h),'missing':sorted(h-cells.keys())} for p,h in root_halos.items()],
          'unionRequired':len(union),'unionKnown':len(union&cells.keys()),'cohortComplete':complete,
          'bundleEligible':complete,'stableRootPositions':roots})
        prev=cells
    return result

def main():
    p=argparse.ArgumentParser();p.add_argument('registry',type=Path);p.add_argument('output',type=Path);p.add_argument('receipts',nargs='+',type=Path);a=p.parse_args()
    reg=json.loads(a.registry.read_text())['byNativeId']; ids={int(k):v for k,v in reg.items()}; rev=[]; roots=set(); sources=[]
    for f in a.receipts:
        b=f.read_bytes(); j=json.loads(b);cells=merge(j['cells'],ids);rev.append((f.stem,cells));roots.update(pos(r['sourcePosition']) for r in j['samples']) if 'samples' in j else roots.update(q for q,(n,m) in cells.items() if n!=0);sources.append({'file':f.name,'sha256':hashlib.sha256(b).hexdigest(),'sourceTick':j.get('tick')})
    phases=compile_revisions(rev,roots); by_name={v:k for k,v in ids.items()}
    for phase in phases:
        for fact in phase['rawFacts']:
            fact['materialNativeId']=None if fact['materialState'] is None else by_name[fact['materialState']]
    a.output.write_text(json.dumps({'schema':'cim.raw-scene-cohort-plan.v1','registrySha256':hashlib.sha256(a.registry.read_bytes()).hexdigest(),'sources':sources,'rootCount':len(roots),'phases':phases,'allPhasesEligible':all(r['bundleEligible'] for r in phases),'atomicDisplayProven':False},indent=2))
if __name__=='__main__':main()
