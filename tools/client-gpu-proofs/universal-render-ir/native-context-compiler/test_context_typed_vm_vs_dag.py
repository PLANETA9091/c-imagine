#!/usr/bin/env python3
"""Independent source typed callback runtime vs compact client DAG payload on
randomized raw source state pages. Uses actual original resource graph/shape
method certificates, not original source final geometry or ModelData output.
Synthetic pages are algorithm controls, not actual original world captures."""
import argparse,random,json,hashlib
from pathlib import Path
from bind_resource_snapshot import BoundGraph,canonical_resource,state_methods,load,program_id,signature
from context_program_runtime import *
from compile_context_rule_bank import compile_bank,evaluate as finite_eval
from compile_context_dag_payload import evaluate
def main():
    a=argparse.ArgumentParser()
    for k in ('run','payload','ssareceipt','producer','closure','caller','rules','lambdas','methods','registry','primitives','out'):a.add_argument(k,type=Path)
    p=a.parse_args();prods=load(p.producer);programs={program_id(x):x for x in prods+load(p.closure)};caller=load(p.caller)[0];rules=load(p.rules);prim=load(p.primitives);reg=load(p.registry)['byNativeId'];r=load(p.ssareceipt);w=load(p.payload)
    phases=[load(p.run/(x+'-resource-snapshot.json'))for x in ('baseline','state-edit','neighbor-edit','diagonal-edit','restore')]
    pos=tuple(r['sourcePosition']);g=next(x['sourceResourceGraph']for x in phases[0]['actualSourceResourceGraphs']if tuple(x['sourcePosition'])==pos);g0=next(x['sourceResourceGraph']for x in phases[-1]['actualSourceResourceGraphs']if tuple(x['sourcePosition'])==pos)
    bound=BoundGraph(g,programs,load(p.lambdas),canonical_resource(g)==canonical_resource(g0));facts,ref=state_methods(phases,load(p.methods),bound.gen);bound.resources.update(facts);_,_,meta,words,_=compile_bank(rules,prods)
    owner,rest=caller['resourceReceiverField'].split('#',1);receiver=bound.value(g['roots'][owner.replace('/','.')+'#'+rest.split('L',1)[0]])
    states=[x[1]for x in facts if x[0]=='stateShape' and ('stateAppearance',x[1])in facts];rng=random.Random(0x937be);checked=refused=0;examples=[]
    for trial in range(64):
        raw={tuple(a+b for a,b in zip(pos,(x,y,z))):rng.choice(states)for x in range(-2,3)for y in range(-2,3)for z in range(-2,3)};raw[pos]=r['sourceCenterNativeStatePlusOne']-1
        rawLocal={tuple(a-b for a,b in zip(k,pos)):v+1 for k,v in raw.items()}
        world=RawWorld(bound.gen,'synthetic-source-profile-control',trial,raw,reg)
        for dir in prim['direction']:
            vm=ContextRuntime(prim,world,programs,bound.resources,bound.dispatch);pp=vm.pos(pos);view=vm.view();st=world.state(pos);d=vm.singleton('net/minecraft/core/Direction',dir['name']);baseArgs=[receiver,view,pp,st,d]
            def call(role,args):
                o,n,desc=signature(caller[role+'Call']);return vm.query({'kind':'call:'+str(caller[role+'Opcode']),'owner':o,'name':n,'descriptor':desc},args,0)
            try:
                typ=call('typeSelector',baseArgs);req=call('requirement',[typ]);o,n,desc=signature(caller['producerCall']);wit=bound.dispatch[(receiver.cls,o,n,desc,caller['producerOpcode'])];prod=programs[wit['program']];aa=list(baseArgs);aa.insert(caller['producerRequirementArgumentIndex']+1,req);record=vm.run(prod,aa)
                rr=next(x for x in meta if x['sourceRule'].startswith(typ.cls+'.'));ctx=prods[0]['fields'];known=(1<<len(ctx))-1;value=sum(record[k]<<i for i,k in enumerate(ctx));idx=finite_eval(meta,words,rr['slot'],rr['contextSlot'],known,value)
                val,k,m=evaluate(w,rawLocal,pos,dir['ordinal']);require((idx,known,value)==(val,k,m),'typed callback runtime vs encoded compact DAG differs')
                checked+=1
            except Unknown as e:
                refused+=1;examples.append({'trial':trial,'face':dir['name'],'reason':str(e)})
    receipt={'schema':'cim.native-context-typed-vm-vs-dag-controls.v1','randomCompleteRawPageCount':64,'typedCallbackRuntimeExactEncodedDagFaces':checked,'typedRuntimeOrDagRefusals':refused,'refusalExamples':examples[:20],'sourceActualResourceGraphOnly':True,'nativeWorldCaptureClaim':False}
    p.out.write_text(json.dumps(receipt,indent=2)+'\n');print(receipt)
if __name__=='__main__':main()
