#!/usr/bin/env python3
"""Independent client typed-vs-SSA and optimizer equivalence controls.
Original native source fixture remains the oracle for actual 22 called faces;
random raw-world tests are algorithm controls, not additional native captures.
"""
from pathlib import Path
import argparse,random,json,hashlib
from symbolic_context_compile import Dag,eval_dag
from compile_context_rule_bank import compile_bank,evaluate as finite_eval
def load(p):return json.loads(Path(p).read_text())
def dag(p):
    x=load(p);d=Dag();d.nodes=[(op,tuple(a),tuple(data)if isinstance(data,list)else data)for op,a,data in x['nodes']];d.tables=[{'name':t['name'],'entries':{int(k):v for k,v in t['entries'].items()},'default':t['default']}for t in x['tables']]
    return d,x['faces']
def run(d,f,raw,origin):
    mem={};vals=[eval_dag(d,n,raw,origin,mem)for n in f['roots']]
    known=sum((1<<i)for i,v in enumerate(vals)if v is not None);mask=sum((1<<i)for i,v in enumerate(vals)if v is not None and v!=0)
    return known,mask
def main():
    a=argparse.ArgumentParser();a.add_argument('before',type=Path);a.add_argument('after',type=Path);a.add_argument('receipt',type=Path);a.add_argument('rules',type=Path);a.add_argument('producer',type=Path);a.add_argument('out',type=Path);v=a.parse_args()
    old,F=dag(v.before);new,G=dag(v.after);r=load(v.receipt);rules=load(v.rules);prods=load(v.producer);_,_,meta,words,_=compile_bank(rules,prods)
    assert len(F)==len(G)==6
    ids=sorted({k for t in old.tables if t['name']=='sourceAppearanceIdentity' for k in t['entries']});assert len(ids)==10
    offsets=[tuple(o)for o in r['sourceRawQueryOffsets']];origin=tuple(r['sourcePosition']);center=r['sourceCenterNativeStatePlusOne'];rng=random.Random(0x697ac53);count=0;miss=0;knownProof=0
    for _ in range(256):
        raw={p:rng.choice(ids)for p in offsets};raw[0,0,0]=center
        for f,g in zip(F,G):
            x=run(old,f,raw,origin);y=run(new,g,raw,origin);assert x==y,(f['name'],x,y)
            count+=1
        # One missing raw source cell. Optimized result may be at least as
        # precise only if every certified completion agrees. No unknown raw
        # source state may be silently substituted for that missing value.
        p=rng.choice([p for p in offsets if p!=(0,0,0)]);partial=dict(raw);partial.pop(p)
        for f,g in zip(F,G):
            known,mask=run(new,g,partial,origin);oldKnown,oldMask=run(old,f,partial,origin)
            assert (known&oldKnown&mask)==(known&oldKnown&oldMask),'optimized known contradiction'
            for state in ids:
                full=dict(partial);full[p]=state;k,m=run(new,g,full,origin)
                assert known&k==known and known&m==known&mask,'false known optimized partial result'
                knownProof+=1
            miss+=1
    out={'schema':'cim.native-context-ssa-optimizer-controls.v1','actualSourceOriginalFaceOracleCount':r['actualOriginalCalledFacesExact'],'randomCompleteRawFaceEquivalences':count,'unknownSingleCellCases':miss,'certifiedMissingCellCompletionChecks':knownProof,'sourceStateDomain':ids,'sourceProfileOnly':True,'sourceOutputReplay':False,'beforeDagSha256':hashlib.sha256(v.before.read_bytes()).hexdigest(),'afterDagSha256':hashlib.sha256(v.after.read_bytes()).hexdigest()}
    v.out.write_text(json.dumps(out,indent=2)+'\n');print(out)
if __name__=='__main__':main()
