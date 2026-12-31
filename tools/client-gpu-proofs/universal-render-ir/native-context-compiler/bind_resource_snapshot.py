#!/usr/bin/env python3
"""Bind a complete original-source resource identity graph to the generic
client reference evaluator. Source output/ModelData arrays are ONLY compared
after selection computed from raw source cells. Unknown resource, runtime
dispatch, shape dependence or state data fails closed. Source caller outer
visibility/cullface guard remains separate, unlowered unless independently
certified, so compare only source-called face selectors (no hidden-face claim).
"""
from pathlib import Path
import argparse,collections,hashlib,json,re
from context_program_runtime import *
from compile_context_rule_bank import compile_bank,evaluate as finite_eval
def sha(f):return hashlib.sha256(Path(f).read_bytes()).hexdigest()
def load(p):return json.loads(Path(p).read_text())
def internal(s):return s.replace('.','/')
def signature(s):
    k=s.index('(');owner,name=s[:k].rsplit('.',1);return owner,name,s[k:]
def desc_args(d):
    i=1;out=[]
    while d[i]!=')':
        n=i
        while d[i]=='[':i+=1
        if d[i]=='L':i=d.index(';',i)+1
        else:i+=1
        out.append(d[n:i])
    return out,d[i+1:]
def program_id(p):return p['owner']+'.'+p['method']+p['descriptor']
def query_signature(q):return q['owner']+'#'+q['name']+q['descriptor']
class BoundGraph:
    def __init__(self,graph,programs,lambda_facts,stable_graph):
        self.graph=graph;self.gen=graph['sourceGeneration'];self.programs=programs;self.refs={};self.resources={};self.dispatch={};self.stable=stable_graph;self.unboundFields=[]
        require(graph['sourceObjectIdentityPreserved'],'source resource identity missing')
        require(stable_graph,'source resource generation graph not stable in private fixture')
        # Build stable identity representatives before resolving cyclic fields.
        for id,o in graph['objects'].items():
            cls=internal(o['runtimeClass']);hs=tuple(internal(x)for x in o['hierarchy'])
            if id.startswith('registry-block:'):key=('source-registry-block',id[len('registry-block:'):]);v=key[1]
            elif id.startswith('registry-state:'):key=('native-state',int(id.split(':')[1]));v=key[1]
            elif id.startswith('enum:'):key=('source-enum',internal(o['enumOwner']),o['enumConstant']);v=o['enumConstant']
            else:key=('source-resource-object',self.gen,id);v=None
            self.refs[id]=Ref(cls,key,v,hs)
        qs={query_signature(q):q for p in programs.values() for q in p.get('queries',[])}
        for sig,row in graph['staticFields'].items():
            if sig not in qs:continue
            q=qs[sig]
            try:self.resources[('static',q['owner'],q['name'],q['descriptor'])]={'generation':self.gen,'value':self.value(row['value'])}
            except Unknown as e:self.unboundFields.append((sig,str(e)))
        for id,o in graph['objects'].items():
            r=self.refs[id]
            for sig,v in o.get('queryFields',{}).items():
                if sig not in qs:continue
                q=qs[sig]
                try:self.resources[('field',r.identity,q['owner'],q['name'],q['descriptor'])]={'generation':self.gen,'value':self.value(v)}
                except Unknown as e:self.unboundFields.append((sig,str(e)))
            if o.get('mapComplete') and o.get('identitySemantics'):
                entries={}
                for x in o['mapEntries']:
                    key=self.value(x['key']);require(key is None or isinstance(key,Ref),'unknown actual map key type')
                    k=None if key is None else key.identity
                    require(k not in entries,'duplicate original identity-map key')
                    entries[k]=self.value(x['value'])
                self.resources[('resourceIdentityMap',r.identity)]={'generation':self.gen,'completeSnapshot':True,'identitySemantics':True,'entries':entries}
            if o.get('hidden') and o.get('instanceFieldCount')==0:
                for f in lambda_facts:
                    if f['sourceHost']!=internal(o['nestHost']) or f['sourceHostClassSha256']!=o['nestHostSourceClassResourceSha256'] or not r.assignable(f['functionalInterface']):continue
                    typed,tret=desc_args(f['typedDescriptor']);require(tret=='Z','unqualified lambda result')
                    self.resources[('pureLambda',r.identity,f['functionalInterface'],f['method'],f['erasedDescriptor'])]={'generation':self.gen,'constantBoolean':int(f['constantBoolean']),'typedArgs':typed}
        for key,d in graph['runtimeDispatch'].items():
            recv,query,kind=key.split('|');owner,nd=query.split('#',1);p=nd.index('(');name,desc=nd[:p],nd[p:]
            pid=internal(d['actualDeclaringClass'])+'.'+d['methodName']+d['descriptor']
            if pid not in programs:continue
            program=programs[pid]
            require(program['sourceClassSha256']==d['actualSourceClassResourceSha256'],'actual runtime source class SHA mismatch')
            self.dispatch[(internal(recv),owner,name,desc,int(kind[5:]))]={'generation':self.gen,'program':pid,'sourceClassSha256':program['sourceClassSha256']}
    def value(self,x):
        k=x['kind']
        if k=='null':return None
        if k=='bool':return int(x['value'])
        if k=='int':return i32(int(x['value']))
        if k=='ref':require(x['id'] in self.refs,'unknown source resource ref');return self.refs[x['id']]
        raise Unknown('unqualified source field atom '+k)
def canonical_resource(graph):
    # Current fixture captures stable identity map instances in one original
    # source generation. Reindex object-ID references by deterministic DFS
    # over source field paths and sorted original registry identity-map keys.
    obj=graph['objects'];seen={};out=[]
    def visit_value(x):
        if x.get('kind')!='ref':return x
        k=x['id']
        if k not in obj:raise Unknown('missing snapshot resource object')
        if k in seen:return {'kind':'ref','id':seen[k]}
        n=len(seen);seen[k]=n;out.append(None)
        o=obj[k];row={i:v for i,v in o.items() if i not in ('mapEntries','queryFields','array')}
        if 'queryFields' in o:row['queryFields']={f:visit_value(v) for f,v in sorted(o['queryFields'].items())}
        if 'array' in o:row['array']=[visit_value(v) for v in o['array']]
        if 'mapEntries' in o:
            # Unknown unordered object keys cannot be canonicalized by
            # identity without a witnessed stable resource key.
            es=o['mapEntries'];require(all(e['key'].get('kind')=='null' or e['key'].get('kind')=='ref' and e['key']['id'].startswith(('registry-block:','registry-state:','enum:')) for e in es),'unqualified identity map key order')
            row['mapEntries']=[{'key':visit_value(e['key']),'value':visit_value(e['value'])} for e in sorted(es,key=lambda e:e['key'].get('id',''))]
        out[n]=row;return {'kind':'ref','id':n}
    roots={k:visit_value(v) for k,v in sorted(graph['roots'].items())};statics={}
    for k,v in sorted(graph['staticFields'].items()):statics[k]={'sourceDeclaringClassSha256':v['sourceDeclaringClassSha256'],'value':visit_value(v['value'])}
    return {'roots':roots,'statics':statics,'objects':out,'dispatch':graph['runtimeDispatch']}
def state_methods(stages,method_proofs,generation):
    """The actual source state method declaring class/hash must match a
    context-independent source bytecode proof. All observed raw-world shape
    oracles must equal the source generation's immutable base shape.
    Final native source mesh/material/selector outputs are not used."""
    preds={(p['owner'],p['method'],p['descriptor']):p for p in method_proofs}
    states=collections.defaultdict(list)
    for x in stages:
        for r in x['actualSourceRawStateMethodBindings']:states[r['nativeStateId']].append(r)
    result={};refusals={}
    for i,rs in states.items():
        def proof(key):
            d=rs[0][key]
            if 'unknown' in d or not all(r[key]==d for r in rs):return None
            p=preds.get((internal(d['declaringClass']),d['methodName'],d['descriptor']))
            if not p or p.get('sourceClassSha256')!=d['sourceClassResourceSha256']:return None
            return p
        a=proof('appearanceDispatch')
        if a and a.get('exactShortcut')=='exactFirstArgumentIdentity':
            result[('stateAppearance',i)]={'generation':generation,'identityFirstArgument':True}
        else:refusals.setdefault(i,[]).append('unknown native appearance implementation')
        sh=proof('shapeDispatch')
        if sh and sh.get('stateResourceOnlyCandidate') and all('actualSourceOutline' in r and r['actualSourceOutline']==r['emptyContextOutline']==rs[0]['emptyContextOutline'] for r in rs):
            result[('stateShape',i)]={'generation':generation,'resourceStateOnly':True,'shape':rs[0]['emptyContextOutline'],'sourceGenerationFixtureOnly':True}
        else:refusals.setdefault(i,[]).append('unknown/dynamic native logical shape')
    return result,refusals
def bind_all(run,producer_path,closure_path,caller_path,rule_path,lambda_path,method_path,regpath,primitives_path,out):
    programs={program_id(p):p for path in (producer_path,closure_path) for p in load(path)}
    producer_list=load(producer_path);rules=load(rule_path);primitive=load(primitives_path);registry=load(regpath)['byNativeId'];callers=load(caller_path)
    phase_names=('baseline','state-edit','neighbor-edit','diagonal-edit','restore')
    resource=[load(run/(stage+'-resource-snapshot.json')) for stage in phase_names];native=[load(run/(stage+'-native-context.json')) for stage in phase_names]
    a={tuple(x['sourcePosition']):x['sourceResourceGraph'] for x in resource[0]['actualSourceResourceGraphs']};b={tuple(x['sourcePosition']):x['sourceResourceGraph'] for x in resource[-1]['actualSourceResourceGraphs']}
    contexts,fields,meta,words,payload=compile_bank(rules,producer_list)
    results=[];fail=[];matched=0;selectorCalls=0;calledFaceCount=0;calledFaceRefused=0;calledFaceMismatch=0
    for pos,graph in a.items():
        if not graph['roots']:continue
        try:
            require(pos in b and graph['sourceGeneration']==b[pos]['sourceGeneration'],'source graph lifetime mismatch')
            stable=canonical_resource(graph)==canonical_resource(b[pos]);bound=BoundGraph(graph,programs,load(lambda_path),stable)
            shape,refusals=state_methods(resource,load(method_path),bound.gen);bound.resources.update(shape)
            for caller in callers:
                field=caller['resourceReceiverField'];owner,rest=field.split('#',1);m=re.match(r'(\w+)L',rest);require(m is not None,'source original field descriptor shape')
                key=owner.replace('/','.')+'#'+m.group(1)
                if key not in graph['roots']:continue
                receiver=bound.value(graph['roots'][key])
                require(isinstance(receiver,Ref),'actual resource receiver absent')
                for phase,x in zip(phase_names,native):
                    sam=next(s for s in x['samples'] if tuple(s['sourcePosition'])==pos)
                    require(all(l['actualSourceModelBinding']['sourceClassResourceSha256']==caller['sourceCallerClassSha256'] for l in sam['sourceLayers']),'actual source caller class hash mismatch')
                    # Source original model output is oracle only, not read
                    # until after all client producer computations.
                    raw={tuple(a+b for a,b in zip(pos,c['offset'])):c['facts']['nativeStatePlusOne']-1 for c in sam['sourceOpticalContext']}
                    w=RawWorld(bound.gen,x['sourceFixtureLifetime'],x['sourceCaptureRevision'],raw,registry)
                    state=w.state(pos)
                    values={}
                    for direction in primitive['direction']:
                        beforeReads=len(w.reads);vm=ContextRuntime(primitive,w,programs,bound.resources,bound.dispatch)
                        p=vm.pos(pos);view=vm.view();d=vm.singleton('net/minecraft/core/Direction',direction['name']);baseArgs=[receiver,view,p,state,d]
                        def call(role,args):
                            owner,name,desc=signature(caller[role+'Call'])
                            q={'kind':'call:'+str(caller[role+'Opcode']),'owner':owner,'name':name,'descriptor':desc}
                            return vm.query(q,args,0)
                        try:
                            typ=call('typeSelector',baseArgs)
                            require(isinstance(typ,Ref),'source type selector returned null')
                            requirement=call('requirement',[typ])
                            require(isinstance(requirement,Ref),'source context requirement absent')
                            po,pn,pd=signature(caller['producerCall']);key2=(receiver.cls,po,pn,pd,caller['producerOpcode'])
                            require(key2 in bound.dispatch,'unbound exact source producer runtime dispatch')
                            witness=bound.dispatch[key2];prod=programs[witness['program']]
                            pa=list(baseArgs);pa.insert(caller['producerRequirementArgumentIndex']+1,requirement)
                            record=vm.run(prod,pa)
                            require(isinstance(record,dict),'source producer did not emit finite context')
                            candidates=[r for r in meta if r['sourceRule'].startswith(typ.cls+'.') and r['sourceRule'].split('.',1)[1].startswith(signature(caller['scalarSelectorCall'])[1])]
                            require(len(candidates)==1,'unbound original finite selector implementation')
                            rr=candidates[0];actualClass=[o for id,o in graph['objects'].items() if bound.refs[id].identity==typ.identity];require(len(actualClass)==1 and actualClass[0]['sourceClassResourceSha256']==rr['sourceClassSha256'],'actual finite source selector class hash mismatch');rk=rr['contextSlot'];ff=fields[contexts[rk]];known=(1<<len(ff))-1;value=sum(int(record[name])<<i for i,name in enumerate(ff))
                            selected=finite_eval(meta,words,rr['slot'],rk,known,value);require(selected is not None,'client finite selector refused')
                            values[direction['ordinal']]={'face':direction['name'],'clientComputedRuleValue':selected,'clientContextMask':value,'rawReads':len(w.reads)-beforeReads,'sourceRule':rr['sourceRule'],'sourceProducer':witness['program']}
                            selectorCalls+=1
                        except Unknown as e:values[direction['ordinal']]={'face':direction['name'],'refusal':str(e)}
                    # Actual original derived ModelData source output is
                    # independently read after selection. Outer program
                    # visibility gate not yet lowered, so hidden -1 fields
                    # are not claimed or used to select client path.
                    oracle=[]
                    for layer in sam['sourceLayers']:
                        for prop in layer['actualSourceModelBinding']['derivedModelDataProperties']:
                            obj=prop['derivedValue']
                            for objf in obj.get('fields',{}).values():
                                if objf.get('valueType')=='array' and len(objf.get('values',[]))==len(primitive['direction']) and all(q.get('valueType')=='java.lang.Integer' for q in objf['values']):
                                    oracle.append(tuple(int(q['value'])for q in objf['values']))
                    oracle=list(dict.fromkeys(oracle));require(len(oracle)==1,'unknown source derived selector oracle shape')
                    for i,expected in enumerate(oracle[0]):
                        if expected>=0:
                            calledFaceCount+=1
                            if 'clientComputedRuleValue' not in values[i]:calledFaceRefused+=1
                            elif values[i]['clientComputedRuleValue']==expected:matched+=1
                            else:calledFaceMismatch+=1
                    results.append({'position':pos,'phase':phase,'oracleOriginalDerivedSelectorValues':oracle[0],'clientComputedAllFaces':values,'outerVisibilityGateLowered':False,'resourceFieldGraphStable':stable,'stateMethodRefusals':refusals,'resourceUnboundFields':bound.unboundFields})
        except (Unknown,KeyError,ValueError) as e:fail.append({'position':pos,'reason':str(e)})
    receipt={'schema':'cim.actual-source-context-rule-runtime-proof.v1','sourceRun':str(run),'clientSelectorCallsCompleted':selectorCalls,'actualSourceCalledFacesExact':matched,'actualSourceCalledFaceCount':calledFaceCount,'actualSourceCalledFacesRefused':calledFaceRefused,'actualSourceCalledFacesMismatch':calledFaceMismatch,'outerVisibilityGateLowered':False,'sourceDerivedOutputsUsedOnlyForComparison':True,'scenes':results,'refusals':fail}
    out.write_text(json.dumps(receipt,indent=2)+'\n');print({k:v for k,v in receipt.items() if k!='scenes'})
def main():
    a=argparse.ArgumentParser()
    for name in ('run','producers','closure','caller','rules','lambdas','methods','registry','primitives','out'):a.add_argument(name,type=Path)
    p=a.parse_args();bind_all(p.run,p.producers,p.closure,p.caller,p.rules,p.lambdas,p.methods,p.registry,p.primitives,p.out)
if __name__=='__main__':main()
