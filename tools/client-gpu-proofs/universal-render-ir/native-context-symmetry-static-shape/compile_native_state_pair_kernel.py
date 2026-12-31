#!/usr/bin/env python3
"""Generic finite native state-pair rule kernel, not source-selected face output.
Original typed source method IR specialized only against original native enum
primitives. Raw source state scalar/type facts remain dynamic client inputs.
Refuse unmodelled source reference comparisons/callbacks/mutation. Boolean
truth kernel also represents explicit unknown input by exact all-completion
agreement. Source final visibility is NOT an input.
"""
import argparse,collections,hashlib,itertools,json
from pathlib import Path
from verify_native_state_pair_runtime import B,BLOCK,D,PHASES,key,pkey,base_profiles,execute,live_profiles
from context_program_runtime import Unknown
A=D+'$Axis';S=D+'$AxisDirection'
SCALARS={'blocksMotion','isSolid','isAir'}
def need(x,m):
    if not x:raise ValueError(m)
def load(p):return json.loads(Path(p).read_text())
def qkeys(p):
    z=set()
    for q in p['queries']:
        o,n,d=q['owner'],q['name'],q['descriptor']
        if o==B and n in SCALARS and d=='()Z':
            z.update(('scalar',role,n)for role in ('center','neighbor'))
        elif q['kind']=='instanceof':
            z.update(('type',role,o)for role in ('center','neighbor'))
    need(len(z)<=10,'native pair fact domain cap')
    return sorted(z)
def run(p,prim,direction,bits):
    dirs={x['name']:x for x in prim['direction']};axes={x['name']:x for x in prim['axis']}
    enum=lambda k,v:('enum',k,v)
    I=lambda i:('int',int(i))
    def val(x):
        need(type(x)is tuple and x[0]=='int','native pair integer type');return x[1]
    ctx=lambda x,k:need(type(x)is tuple and x[0]==k,'native pair '+k+' type')
    def callback(q,args):
        o,n,d=q['owner'],q['name'],q['descriptor'];k=q['kind']
        if k=='static-field' and o==D and n in dirs and d=='L'+D+';':return enum(D,n)
        if k=='static-field' and o==A and n in axes and d=='L'+A+';':return enum(A,n)
        if k=='instanceof':
            ctx(args[0],'block');return I(bits[('type',args[0][1],o)])
        if o==B:
            ctx(args[0],'state');role=args[0][1]
            if n=='getBlock' and d=='()L'+BLOCK+';':return ('block',role)
            if n in SCALARS and d=='()Z':return I(bits[('scalar',role,n)])
        if o==D and n=='getAxis' and d=='()L'+A+';':
            x=args[0];need(x[:2]==('enum',D),'native source direction');return enum(A,dirs[x[2]]['axis'])
        if o==A and n in ('isHorizontal','isVertical') and d=='()Z':
            x=args[0];need(x[:2]==('enum',A),'native source axis');return I(axes[x[2]]['horizontal'if n=='isHorizontal'else'vertical'])
        raise ValueError('unbound native pair source query '+str((k,o,n,d)))
    need(p['argumentCount']==4 and not p['fields'] and len(p['program'])<=128,'native pair source method ABI')
    loc=[None]*p['localCount'];loc[:4]=[('receiver',p['owner']),('state','center'),('state','neighbor'),enum(D,direction)]
    stk=[];pc=0;seen=set()
    while 0<=pc<len(p['program']):
        need(pc not in seen,'native pair source control cycle');seen.add(pc)
        a=p['program'][pc];op=a['data'];kind=a['op'];n=pc+1
        if kind=='LOAD':need(loc[op]is not None,'source undefined local');stk.append(loc[op])
        elif kind=='STORE':loc[op]=stk.pop()
        elif kind=='CONST':stk.append(I(op))
        elif kind=='QUERY':
            q=p['queries'][a['query']];argc=q['arity'];args=stk[-argc:]if argc else []
            if argc:del stk[-argc:]
            stk.append(callback(q,args))
        elif kind=='BRANCH':
            if op==167:take=True
            elif op in (198,199):
                r=stk.pop();need(r is None or r[0]in ('enum','receiver','state','block'),'unknown source null-test');take=(r is None)==(op==198)
            elif op in (165,166):
                v,u=stk.pop(),stk.pop();need(v[0]==u[0]=='enum' and v[1]==u[1],'unqualified source reference comparison');take=(v==u)==(op==165)
            elif op in range(153,159):
                v=val(stk.pop());take=(v==0,v!=0,v<0,v>=0,v>0,v<=0)[op-153]
            elif op in range(159,165):
                v,u=val(stk.pop()),val(stk.pop());take=(u==v,u!=v,u<v,u>=v,u>v,u<=v)[op-159]
            else:raise ValueError('unsupported source branch')
            if take:n=a['target']
        elif kind=='SIMPLE':
            if 2<=op<=8:stk.append(I(op-3))
            elif op==172:
                r=val(stk.pop());need(r in (0,1)and not stk,'source pair boolean return');return r
            elif op==1:stk.append(None)
            elif op==0:pass
            elif op==87:stk.pop()
            elif op==89:stk.append(stk[-1])
            elif op==95:stk[-1],stk[-2]=stk[-2],stk[-1]
            else:raise ValueError('unbound native source pair operation '+str(op))
        else:raise ValueError('source pair mutation or unsupported operation')
        need(pc<n,'native pair source forward control');pc=n
    raise ValueError('native source method lacks return')
def compile_rule(p,prim):
    facts=qkeys(p);dnames=[next(x['name']for x in prim['direction']if x['ordinal']==d)for d in range(6)]
    vals=[[run(p,prim,d,{f:i>>j&1 for j,f in enumerate(facts)})for i in range(1<<len(facts))]for d in dnames]
    # Remove inputs irrelevant to every possible source program result.
    used=[j for j in range(len(facts))if any(v[i]!=v[i^(1<<j)]for v in vals for i in range(1<<len(facts)))]
    actual=[facts[j]for j in used];n=len(actual);need(n<=7,'ternary source pair domain cap')
    rows=[[v[sum((i>>k&1)<<j for k,j in enumerate(used))]for i in range(1<<n)]for v in vals]
    t=[];dirrows=[]
    for row in rows:
        result=[]
        for i in range(3**n):
            q=[(i//(3**j))%3 for j in range(n)]
            poss={row[m]for m in range(1<<n)if all(x==2 or x==(m>>j&1)for j,x in enumerate(q))}
            result.append(next(iter(poss))if len(poss)==1 else 2)
        if result not in t:t.append(result)
        dirrows.append(t.index(result))
    # Compact two-bit truth symbols, 12 trits per u24, no selected source face output.
    wire=[]
    for row in t:
        for i in range(0,len(row),12):wire.append(sum(v<<(k*2)for k,v in enumerate(row[i:i+12])))
    return {'sourceMethod':pkey(p),'sourceDerivedPrimitiveFacts':actual,'originalBooleanInputCount':len(facts),'relevantBooleanInputs':n,'ternaryValueCount':3**n,'wordsPerTable':(3**n+11)//12,'directionTable':dirrows,'tableCount':len(t),'u24TruthSymbols':wire,'symbolCount':len(wire),'sourcePureIRControlCases':6*(1<<len(facts)),'exactAllCompletionUnknownSemantics':True}
def select(rule,prof,a,b,d):
    vals=[]
    for kind,role,name in rule['sourceDerivedPrimitiveFacts']:
        x=prof[a if role=='center'else b]
        if kind=='scalar':f=x['sourceRawStatePredicates'].get(name);v=None if f is None else f['actualValue'];vals.append(2 if v is None else int(v))
        else:
            h=x.get('runtimeBlockHierarchy');vals.append(2 if not h else int(name in {z.replace('.','/')for z in h}))
    n=sum(v*3**i for i,v in enumerate(vals));o=rule['directionTable'][d]*rule['wordsPerTable']+n//12
    value=rule['u24TruthSymbols'][o]>>((n%12)*2)&3
    return None if value==2 else bool(value)
def main():
    p=argparse.ArgumentParser()
    for k in ('rules','primitives','run','shapeCensus','out'):p.add_argument(k,type=Path)
    a=p.parse_args();ps=load(a.rules);prim=load(a.primitives);r={pkey(x):compile_rule(x,prim)for x in ps};by={pkey(x):x for x in ps}
    snaps=[load(a.run/(p+'-resource-snapshot.json'))for p in PHASES];ids={x['nativeStateId']for s in snaps for x in s['actualSourceRawStateMethodBindings']};census={}
    for line in a.shapeCensus.open():
        x=json.loads(line)
        if x.get('nativeId')in ids:census[x['nativeId']]=x
        if len(census)==len(ids):break
    generation='previous-original-state-base-census-control-only'
    profiles=base_profiles(snaps,census,generation);exact=unknown=refined=0
    for A0 in profiles:
        k=key(profiles[A0]['skipRenderingDispatch'])
        if k not in r:continue
        for B0 in profiles:
            for d in range(6):
                v=select(r[k],profiles,A0,B0,d)
                try:expected=execute(by,prim,profiles,A0,B0,d,generation)
                except Unknown:
                    if v is not None:refined+=1
                    else:unknown+=1
                else:need(v==expected,'compiled native pure predicate differs from typed source reference');exact+=1
    rec={'schema':'cim.native-state-pair-finite-rule-bank.v1','rules':list(r.values()),'priorOriginalSourceKnownTypedControlsExact':exact,'priorOriginalSourceUnknownControlsRefused':unknown,'additionalAllCompletionAgreementControls':refined,'sourceOutputReplay':False,'actualSourceBlocksMotionStillUnbound':True,'nativeActualPairOracleFutureFixtureRequired':True}
    a.out.write_text(json.dumps(rec,indent=2)+'\n');print({k:v for k,v in rec.items()if k!='rules'})
    for x in r.values():print(x['sourceMethod'][0],x['sourceDerivedPrimitiveFacts'],x['directionTable'],'words',x['symbolCount'])
if __name__=='__main__':main()
