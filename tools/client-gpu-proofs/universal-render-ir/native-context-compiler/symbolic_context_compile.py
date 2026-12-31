#!/usr/bin/env python3
"""Specialize generic admitted native context programs into a compact typed
forward SSA DAG. The original source runtime resource graph is immutable
generation-bound, raw scene states remain dynamic query nodes. No mod-specific
selector logic, final source indices or source geometry snapshots as inputs.
GLSL lowering is straight-line, not a bytecode loop per fragment.
"""
from pathlib import Path
from dataclasses import dataclass
import argparse,collections,copy,hashlib,json
from context_program_runtime import *
from bind_resource_snapshot import sha,BoundGraph,canonical_resource,state_methods,load,program_id,signature,internal
from compile_context_rule_bank import compile_bank,evaluate as finite_eval
@dataclass(frozen=True)
class V:
    kind:str
    x:object
    domain:tuple=()
UNSET=V('unset',None);OWN=V('owned',None);NULL=V('null',0)
class Dag:
    def __init__(self):
        self.nodes=[];self.intern={};self.tables=[];self.tableIDs={};self.zero=self.const(0);self.one=self.const(1)
    def node(self,op,args=(),data=None):
        k=(op,tuple(args),data)
        if k not in self.intern:self.intern[k]=len(self.nodes);self.nodes.append(k)
        return self.intern[k]
    def const(self,x):return self.node('const',data=i32(x))
    def c(self,n):return self.nodes[n][2] if self.nodes[n][0]=='const' else None
    def neg(self,x):return self.const(-self.c(x)) if self.c(x) is not None else self.node('neg',(x,))
    def bool_expr(self,x):
        op,a,d=self.nodes[x]
        return op in ('eq','lt','le','and','or','not') or op=='const' and d in (0,1) or op=='lookup' and all(v in (None,0,1) for v in [*self.tables[d]['entries'].values(),self.tables[d]['default']]) or op=='ite' and self.bool_expr(a[1]) and self.bool_expr(a[2])
    def bitnot(self,x):
        if self.c(x) is not None:return self.const(int(not self.c(x)))
        if self.nodes[x][0]=='not':return self.nodes[x][1][0]
        if self.nodes[x][0]=='lookup' and self.bool_expr(x):
            t=self.tables[self.nodes[x][2]];invert=lambda v:None if v is None else int(not v)
            return self.lookup('not:'+t['name'],{k:invert(v)for k,v in t['entries'].items()},self.nodes[x][1][0],invert(t['default']))
        return self.node('not',(x,))
    def bool_terms(self,op,x):
        if self.nodes[x][0]==op:
            return set().union(*(self.bool_terms(op,a)for a in self.nodes[x][1]))
        return {x}
    def bool_join(self,k,a,b):
        terms=self.bool_terms(k,a)|self.bool_terms(k,b);identity=self.one if k=='and' else self.zero;absorb=self.zero if k=='and' else self.one
        if absorb in terms:return absorb
        terms.discard(identity)
        if not terms:return identity
        if len(terms)==1:return next(iter(terms))
        for v in list(terms):
            if self.nodes[v][0]=='not' and self.nodes[v][1][0] in terms:return absorb
        other='or' if k=='and' else 'and'
        # Absorption of an already-known term inside a dual expression.
        for v in list(terms):
            if self.nodes[v][0]==other and (self.bool_terms(other,v)&(terms-{v})):terms.remove(v)
        if len(terms)==1:return next(iter(terms))
        # Factor shared path prefix across each dual conjunction of case
        # guards. This is generic Boolean logic, not source mod knowledge.
        if len(terms)==2:
            u,v=sorted(terms);A=self.bool_terms(other,u);B=self.bool_terms(other,v);common=A&B
            if common:
                def make(op,values):
                    z=self.one if op=='and' else self.zero
                    for x in sorted(values):z=self.op(op,z,x)
                    return z
                return self.op(other,make(other,common),self.op(k,make(other,A-common),make(other,B-common)))
        vals=sorted(terms);r=vals[0]
        for x in vals[1:]:r=self.node(k,(r,x))
        return r
    def op(self,k,a,b):
        x,y=self.c(a),self.c(b)
        if x is not None and y is not None:return self.const({'add':lambda:i32(x+y),'sub':lambda:i32(x-y),'mul':lambda:i32(x*y),'band':lambda:x&y,'bor':lambda:x|y,'xor':lambda:x^y,'eq':lambda:int(x==y),'lt':lambda:int(x<y),'le':lambda:int(x<=y),'and':lambda:int(bool(x) and bool(y)),'or':lambda:int(bool(x) or bool(y))}[k]())
        if k=='eq':
            for e,c in ((a,y),(b,x)):
                if c is not None:
                    if self.bool_expr(e) and c in (0,1):return e if c==1 else self.bitnot(e)
                    if self.nodes[e][0]=='lookup':
                        t=self.tables[self.nodes[e][2]];f=lambda v:None if v is None else int(v==c)
                        return self.lookup('eq:'+t['name'],{i:f(v)for i,v in t['entries'].items()},self.nodes[e][1][0],f(t['default']))
        if k in ('and','or') and self.nodes[a][0]==self.nodes[b][0]=='lookup' and self.nodes[a][1]==self.nodes[b][1] and self.bool_expr(a) and self.bool_expr(b):
            A,B=self.tables[self.nodes[a][2]],self.tables[self.nodes[b][2]]
            def q(u,v):
                if k=='and':return 0 if 0 in (u,v) else (None if None in (u,v) else 1)
                return 1 if 1 in (u,v) else (None if None in (u,v) else 0)
            return self.lookup(k+':'+A['name']+'|'+B['name'],{i:q(A['entries'].get(i,A['default']),B['entries'].get(i,B['default']))for i in A['entries'].keys()|B['entries'].keys()},self.nodes[a][1][0],q(A['default'],B['default']))
        if k in ('and','or'):return self.bool_join(k,a,b)
        if k in ('eq','le') and a==b:return self.one
        if k=='lt' and a==b:return self.zero
        if k=='and':
            if x==0 or y==0:return self.zero
            if x==1:return b
            if y==1:return a
            if a==b:return a
            if self.nodes[a]==('not',(b,),None) or self.nodes[b]==('not',(a,),None):return self.zero
        if k=='or':
            if x==1 or y==1:return self.one
            if x==0:return b
            if y==0:return a
            if a==b:return a
            if self.nodes[a]==('not',(b,),None) or self.nodes[b]==('not',(a,),None):return self.one
            # Forward join of the same prefix guard and complementary branch.
            A,B=self.nodes[a],self.nodes[b]
            if A[0]==B[0]=='and':
                shared=set(A[1])&set(B[1])
                for z in shared:
                    u=next((i for i in A[1] if i!=z),z);v=next((i for i in B[1] if i!=z),z)
                    if self.nodes[u]==('not',(v,),None) or self.nodes[v]==('not',(u,),None):return z
        if k in ('eq','lt','le'):
            A,B=self.nodes[a],self.nodes[b]
            # Source absolute BlockPos axis values: equality of same origin
            # axis plus relative offsets is invariant under Java int wrap.
            if A[0]==B[0]=='coord' and A[2][0]==B[2][0] and k=='eq':return self.const(int(A[2][1]==B[2][1]))
        return self.node(k,(a,b))
    def ite(self,c,a,b):
        if a==b:return a
        v=self.c(c)
        if v is not None:return a if v else b
        if self.c(a)==1 and self.c(b)==0:return c
        if self.c(a)==0 and self.c(b)==1:return self.bitnot(c)
        if self.bool_expr(a) and self.bool_expr(b):
            if self.c(b)==0:return self.op('and',c,a)
            if self.c(a)==1:return self.op('or',c,b)
            if self.c(a)==0:return self.op('and',self.bitnot(c),b)
            if self.c(b)==1:return self.op('or',self.bitnot(c),a)
        return self.node('ite',(c,a,b))
    def table(self,name,entries,default=None):
        # Distinct exact numeric source resource table, all unknown keys
        # explicit unless original source map proves a complete null default.
        key=(tuple(sorted(entries.items())),default)
        if key in self.tableIDs:return self.tableIDs[key]
        i=len(self.tables);self.tableIDs[key]=i;self.tables.append({'name':name,'entries':dict(entries),'default':default});return i
    def lookup(self,name,entries,n,default=None):
        c=self.c(n)
        if c is not None:
            v=entries.get(c,default)
            return self.node('unknown') if v is None else self.const(v)
        if self.nodes[n][0]=='lookup':
            before=self.tables[self.nodes[n][2]]
            def compose(v):return None if v is None else entries.get(v,default)
            return self.lookup(before['name']+'>'+name,{k:compose(v)for k,v in before['entries'].items()},self.nodes[n][1][0],compose(before['default']))
        return self.node('lookup',(n,),self.table(name,entries,default))
@dataclass
class State:
    loc:list
    stk:list
    fields:list
    guard:int
    def clone(self):return State(self.loc[:],self.stk[:],self.fields[:],self.guard)
class Compiler:
    def __init__(self,bound,resources,primitives,registry,programs,centerStatePlusOne):
        self.b=bound;self.r=resources;self.p=programs;self.d=Dag();self.registry=registry;self.dirs={r['name']:r for r in primitives['direction']};self.axes={r['name']:r for r in primitives['axis']};self.dirByAxis={(x['axis'],x['axisDirection']):x['direction'] for x in primitives['axisSign']}
        self.refs={i+1:v for i,v in enumerate(bound.refs.values())};self.refID={v.identity:i for i,v in self.refs.items()}
        # Block IDs unique source native resource keys, independent of world.
        self.blockIDs={b:i+1 for i,b in enumerate(sorted(set(s.split('[',1)[0] for s in registry.values())))}
        self.blockById={i:b for b,i in self.blockIDs.items()}
        self.memo={};self.active=set();self.callStats=collections.Counter();self.centerState=centerStatePlusOne
    def N(self,x):return V('int',self.d.const(x))
    def static(self,x):
        if x is None:return NULL
        if type(x) is int:return self.N(x)
        require(isinstance(x,Ref),'unsupported static source resource atom')
        if x.identity in self.refID:return V('resource',self.d.const(self.refID[x.identity]),(self.refID[x.identity],))
        if x.identity[0]=='source-enum':return V('engine-enum',x)
        raise Unknown('unbound static source reference identity')
    def enum(self,cls,n):return V('engine-enum',Ref(cls,('source-enum',cls,n),n))
    def pos(self,v):return V('pos',tuple(v))
    def world(self):return V('world',None)
    def state(self,p):require(p.kind=='pos','unknown source raw query position');return V('state',self.d.const(self.centerState) if p.x==(0,0,0) else self.d.node('rawState',data=p.x))
    def ref_static(self,v):return self.refs[self.d.c(v.x)] if v.kind=='resource' and self.d.c(v.x) not in (None,0) else None
    def int(self,v):require(v.kind=='int','expected source scalar');return v.x
    def code(self,v):
        if v.kind=='null':return self.d.zero
        require(v.kind in ('int','state','resource','block','shape'),'expected numeric source value')
        return v.x
    def phi(self,g,a,b):
        if a==b:return a
        if a.kind=='unset' or b.kind=='unset':return UNSET
        if a.kind=='null' and b.kind in ('resource','state','block'):a=V(b.kind,self.d.zero,(0,) if b.kind=='resource' else ())
        if b.kind=='null' and a.kind in ('resource','state','block'):b=V(a.kind,self.d.zero,(0,) if a.kind=='resource' else ())
        require(a.kind==b.kind and a.kind in ('int','resource','state','block','shape'),'unsupported dynamic source value merge '+a.kind+'/'+b.kind)
        return V(a.kind,self.d.ite(g,a.x,b.x),tuple(sorted(set(a.domain+b.domain))))
    def compare(self,a,b):
        if a==b:return self.d.one
        if a.kind=='engine-enum' and b.kind=='engine-enum':return self.d.const(int(a.x.identity==b.x.identity))
        if a.kind=='null':return self.d.op('eq',self.code(b),self.d.zero)
        if b.kind=='null':return self.d.op('eq',self.code(a),self.d.zero)
        require(a.kind==b.kind and a.kind in ('resource','state','block'),'unknown source ref identity comparison')
        return self.d.op('eq',a.x,b.x)
    def merge(self,states):
        v=states[0].clone()
        for n in states[1:]:
            require(len(v.stk)==len(n.stk) and len(v.fields)==len(n.fields),'source CFG stack/frame mismatch')
            g=n.guard;v.loc=[self.phi(g,x,y)for x,y in zip(n.loc,v.loc)];v.stk=[self.phi(g,x,y)for x,y in zip(n.stk,v.stk)];v.fields=[self.phi(g,x,y)for x,y in zip(n.fields,v.fields)];v.guard=self.d.op('or',v.guard,g)
        return v
    def lookup_resource_field(self,q,v):
        require(v.kind=='resource','source resource field receiver type')
        vals={};kind=None;dom=[]
        for i in v.domain:
            if i==0:continue
            ref=self.refs[i];key=('field',ref.identity,q['owner'],q['name'],q['descriptor'])
            if key not in self.r:continue
            w=self.static(self.r[key]['value'])
            if w.kind=='null':w=V('resource',self.d.zero,(0,))
            require(w.kind in ('resource','int'),'unsupported resource field domain')
            require(kind is None or kind==w.kind,'mixed resource field data type')
            kind=w.kind;vals[i]=self.d.c(w.x);dom.extend(w.domain)
        require(kind is not None,'unbound exact source resource field')
        return V(kind,self.d.lookup('field:'+q['owner']+'#'+q['name'],vals,v.x),tuple(sorted(set(dom))))
    def source_static(self,q):
        owner,name,desc=q['owner'],q['name'],q['descriptor']
        D='net/minecraft/core/Direction';A=D+'$Axis';S=D+'$AxisDirection'
        if owner==D and name in self.dirs:return self.enum(D,name)
        if owner==A and name in self.axes:return self.enum(A,name)
        if owner==S and name in {v['axisDirection']for v in self.dirs.values()}:return self.enum(S,name)
        k=('static',owner,name,desc);require(k in self.r,'unbound original static field '+str(k));return self.static(self.r[k]['value'])
    def query(self,q,a):
        owner,name,desc=q['owner'],q['name'],q['descriptor'];kind=q['kind'];self.callStats[owner+'.'+name+desc]+=1
        if kind=='static-field':return self.source_static(q)
        if kind=='instance-field':return self.lookup_resource_field(q,a[0])
        if kind=='checked-cast':
            v=a[0]
            if v.kind=='null':return v
            if v.kind=='resource':
                valid={i:i for i in v.domain if i==0 or self.refs[i].assignable(owner)}
                return V('resource',self.d.lookup('checkedCast:'+owner,valid,v.x),tuple(sorted(valid)))
            raise Unknown('unsupported source checked cast type')
        opcode=int(kind[5:]);recv=a[0] if opcode!=184 else None
        if recv is not None and recv.kind=='resource':
            witnesses=[]
            for i in recv.domain:
                if i==0:continue
                k=(self.refs[i].cls,owner,name,desc,opcode)
                if k in self.b.dispatch:witnesses.append(self.b.dispatch[k]['program'])
            if witnesses and len(set(witnesses))==1 and len(witnesses)==sum(i!=0 for i in recv.domain):
                return self.run(self.p[witnesses[0]],a)
            if witnesses:raise Unknown('mixed dynamic source callback dispatch')
        return self.engine(q,a)
    def engine(self,q,a):
        owner,name,desc=q['owner'],q['name'],q['descriptor']
        D='net/minecraft/core/Direction';A=D+'$Axis';S=D+'$AxisDirection';P='net/minecraft/core/BlockPos';W='net/minecraft/world/level/BlockAndTintGetter';B='net/minecraft/world/level/block/state/BlockState'
        if owner==D:
            if name=='fromAxisAndDirection':return self.enum(D,self.dirByAxis[a[0].x.value,a[1].x.value])
            d=self.dirs[a[0].x.value]
            if name=='getAxis':return self.enum(A,d['axis'])
            if name=='getAxisDirection':return self.enum(S,d['axisDirection'])
            if name=='getOpposite':return self.enum(D,d['opposite'])
            if name=='getClockWise':require(d['clockwise'] is not None,'source illegal clockwise');return self.enum(D,d['clockwise'])
        if owner==A:
            ax=self.axes[a[0].x.value]
            if name=='choose':return a[1+ax['chooseIndex']]
            if name=='isHorizontal':return self.N(int(ax['horizontal']))
            if name=='isVertical':return self.N(int(ax['vertical']))
        if owner==P:
            require(a[0].kind=='pos','dynamic source pos not supported')
            if name in ('getX','getY','getZ'):
                axis=('getX','getY','getZ').index(name);return V('int',self.d.node('coord',data=(axis,a[0].x[axis])))
            if name=='relative':
                off=self.dirs[a[1].x.value]['offset'];n=self.d.c(self.int(a[2])) if len(a)==3 else 1
                require(n is not None,'dynamic source relative signed distance')
                return self.pos([x+y*n for x,y in zip(a[0].x,off)])
        if owner==W and name=='getBlockState':require(a[0].kind=='world','unknown raw source view');return self.state(a[1])
        if owner==B and name=='getBlock':
            require(a[0].kind=='state','raw state ref expected')
            # Only actual certified state profile requires GPU state mapping;
            # other raw states fail closed rather than use guessed resources.
            entries={int(k[1])+1:self.blockIDs[self.registry[str(k[1])].split('[',1)[0]] for k in self.r if k[0]=='stateAppearance'}
            return V('block',self.d.lookup('sourceStateBlock',entries,a[0].x))
        if owner==B and name=='getAppearance':
            require(a[0].kind=='state' and a[1].kind=='world','unknown source appearance input')
            entries={int(k[1])+1:int(k[1])+1 for k,v in self.r.items() if k[0]=='stateAppearance' and v['identityFirstArgument']}
            return V('state',self.d.lookup('sourceAppearanceIdentity',entries,a[0].x))
        if owner==B and name=='getShape':
            require(a[0].kind=='state' and a[1].kind=='world' and a[2].kind=='pos','unknown source logical shape query')
            return V('shape',a[0].x)
        if owner=='net/minecraft/world/level/block/Block' and name=='isFaceFull':
            require(a[0].kind=='shape','source logical shape ref expected')
            face=self.dirs[a[1].x.value]['ordinal'];entries={int(k[1])+1:(v['shape']['facesFullMask']>>face)&1 for k,v in self.r.items() if k[0]=='stateShape' and v['resourceStateOnly']}
            return V('int',self.d.lookup('sourceShapeFaceFull:'+str(face),entries,a[0].x))
        if owner=='java/util/Map' and name=='get' and a[0].kind=='resource' and a[1].kind=='block':
            mp=self.ref_static(a[0]);require(mp is not None,'dynamic source map object')
            k=('resourceIdentityMap',mp.identity);m=self.r.get(k);require(m is not None and m['completeSnapshot'] and m['identitySemantics'],'unbound original complete identity map')
            entries={};dom=[0]
            for key,val in m['entries'].items():
                require(key[0]=='source-registry-block','unknown source resource map key')
                w=self.static(val);i=0 if w.kind=='null' else self.d.c(w.x);entries[self.blockIDs[key[1]]]=i;dom.append(i)
            return V('resource',self.d.lookup('sourceIdentityMap',entries,a[1].x,0),tuple(sorted(set(dom))))
        if a and a[0].kind=='resource':
            vals={}
            for i in a[0].domain:
                if i==0:continue
                proof=self.r.get(('pureLambda',self.refs[i].identity,owner,name,desc))
                if proof is not None:
                    # Actual hidden source callable argument casts from the
                    # source original stateless lambda method handle.
                    require(len(a)-1==len(proof['typedArgs']),'source lambda arg arity')
                    for v,t in zip(a[1:],proof['typedArgs']):
                        if t=='L'+B+';':require(v.kind=='state','source lambda state type')
                        elif t=='L'+D+';':require(v.kind=='engine-enum' and v.x.cls==D,'source lambda direction type')
                        else:raise Unknown('unqualified stateless lambda arg type')
                    vals[i]=proof['constantBoolean']
            if vals:return V('int',self.d.lookup('sourcePureLambda',vals,a[0].x))
        raise Unknown('unbound symbolic source query '+owner+'.'+name+desc)
    def run(self,p,args):
        key=(program_id(p),tuple(args))
        if key in self.memo:return self.memo[key]
        require(key not in self.active and len(self.active)<24,'unbounded symbolic source recursion')
        self.active.add(key)
        try:
            loc=[UNSET]*p['localCount'];loc[:len(args)]=args
            incoming=collections.defaultdict(list);incoming[0].append(State(loc,[],[self.N(0)for _ in p['fields']],self.d.one))
            returns=[]
            for pc,x in enumerate(p['program']):
                if pc not in incoming:continue
                st=self.merge(incoming.pop(pc));s=st.stk;l=st.loc;k=x['op'];op=x['data'];n=pc+1
                if k=='LOAD':require(l[op].kind!='unset','source load unset local');s.append(l[op])
                elif k=='STORE':l[op]=s.pop()
                elif k=='CONST':s.append(self.N(op))
                elif k=='NEW':s.append(OWN)
                elif k=='CTOR':require(s.pop()==OWN,'source owned constructor')
                elif k=='READ_OWN':require(s.pop()==OWN,'source owned read');s.append(st.fields[op])
                elif k=='WRITE_OWN':v=s.pop();require(s.pop()==OWN,'source owned write');st.fields[op]=v
                elif k=='QUERY':
                    q=p['queries'][x['query']];argc=q['arity'];argv=s[-argc:] if argc else []
                    if argc:del s[-argc:]
                    s.append(self.query(q,argv))
                elif k=='BRANCH':
                    if op==167:incoming[x['target']].append(st);continue
                    if op in (198,199):c=self.compare(s.pop(),NULL);c=c if op==198 else self.d.bitnot(c)
                    elif op in (165,166):v=s.pop();u=s.pop();c=self.compare(u,v);c=c if op==165 else self.d.bitnot(c)
                    elif 153<=op<=158:
                        v=self.int(s.pop());z=self.d.zero;c=(self.d.op('eq',v,z),self.d.bitnot(self.d.op('eq',v,z)),self.d.op('lt',v,z),self.d.bitnot(self.d.op('lt',v,z)),self.d.op('lt',z,v),self.d.op('le',v,z))[op-153]
                    elif 159<=op<=164:
                        v=self.int(s.pop());u=self.int(s.pop());c=(self.d.op('eq',u,v),self.d.bitnot(self.d.op('eq',u,v)),self.d.op('lt',u,v),self.d.bitnot(self.d.op('lt',u,v)),self.d.op('lt',v,u),self.d.op('le',u,v))[op-159]
                    else:raise Unknown('unsupported source branch')
                    known=self.d.c(c)
                    if known is not None:incoming[x['target'] if known else n].append(st);continue
                    a=st.clone();a.guard=self.d.op('and',st.guard,c);b=st.clone();b.guard=self.d.op('and',st.guard,self.d.bitnot(c))
                    if self.d.c(a.guard)!=0:incoming[x['target']].append(a)
                    if self.d.c(b.guard)!=0:incoming[n].append(b)
                    continue
                else:
                    if op==0:pass
                    elif op==1:s.append(NULL)
                    elif 2<=op<=8:s.append(self.N(op-3))
                    elif op==87:s.pop()
                    elif op==89:s.append(s[-1])
                    elif op==95:s[-2],s[-1]=s[-1],s[-2]
                    elif op==116:s.append(V('int',self.d.neg(self.int(s.pop()))))
                    elif op in (172,176):
                        a=s.pop();require(not s,'source return stack');returns.append((st.guard,tuple(st.fields) if a==OWN else a));continue
                    else:
                        v=self.int(s.pop());u=self.int(s.pop());ops={96:'add',100:'sub',104:'mul',126:'band',128:'bor',130:'xor'};require(op in ops,'unknown symbolic source arithmetic');s.append(V('int',self.d.op(ops[op],u,v)))
                incoming[n].append(st)
            require(returns,'no symbolic source return')
            out=returns[0][1]
            for g,v in returns[1:]:
                if isinstance(out,tuple):
                    require(isinstance(v,tuple) and len(v)==len(out),'source returned context mismatch');out=tuple(self.phi(g,a,b)for a,b in zip(v,out))
                else:out=self.phi(g,v,out)
            self.memo[key]=out;return out
        finally:self.active.remove(key)
def eval_dag(d,n,raw,origin,memo):
    if n in memo:return memo[n]
    op,args,data=d.nodes[n];v=None
    if op=='const':v=data
    elif op=='unknown':v=None
    elif op=='rawState':v=raw.get(data)
    elif op=='coord':v=i32(origin[data[0]]+data[1])
    else:
        a=[eval_dag(d,x,raw,origin,memo)for x in args]
        if op=='lookup':v=None if a[0] is None else d.tables[data]['entries'].get(a[0],d.tables[data]['default'])
        elif op=='not':v=None if a[0] is None else int(not a[0])
        elif op=='neg':v=None if a[0] is None else i32(-a[0])
        elif op=='ite':v=(a[1] if a[0] else a[2]) if a[0] is not None else (a[1] if a[1] is not None and a[1]==a[2] else None)
        elif op=='and':v=0 if 0 in a else (None if None in a else int(bool(a[0]) and bool(a[1])))
        elif op=='or':v=1 if 1 in a else (None if None in a else int(bool(a[0]) or bool(a[1])))
        elif None not in a:
            x,y=a;v={'add':lambda:i32(x+y),'sub':lambda:i32(x-y),'mul':lambda:i32(x*y),'band':lambda:x&y,'bor':lambda:x|y,'xor':lambda:x^y,'eq':lambda:int(x==y),'lt':lambda:int(x<y),'le':lambda:int(x<=y)}[op]()
    memo[n]=v;return v
def reachable(d,roots):
    got=set()
    def visit(i):
        if i in got:return
        got.add(i)
        for a in d.nodes[i][1]:visit(a)
    for x in roots:visit(x)
    return sorted(got)
def glsl(d,faces,center,rule_bank):
    out=['// Generated source-IR SSA under actual source resource-generation proof.',
         'struct CimCtxVal { int value; bool known; };',
         'CimCtxVal cimCtxReadState(CimCluster h, ivec3 absoluteSourceCell);',
         'CimCtxVal cimCtxUnknown(){return CimCtxVal(0,false);}',
         'CimCtxVal cimCtxAnd(CimCtxVal a,CimCtxVal b){return CimCtxVal((a.value!=0&&b.value!=0)?1:0,(a.known&&b.known)||(a.known&&a.value==0)||(b.known&&b.value==0));}',
         'CimCtxVal cimCtxOr(CimCtxVal a,CimCtxVal b){return CimCtxVal((a.value!=0||b.value!=0)?1:0,(a.known&&b.known)||(a.known&&a.value!=0)||(b.known&&b.value!=0));}',
         'CimCtxVal cimCtxIte(CimCtxVal a,CimCtxVal b,CimCtxVal c){if(a.known)return a.value!=0?b:c;if(b.known&&c.known&&b.value==c.value)return b;return cimCtxUnknown();}']
    allused=set().union(*(reachable(d,f['roots']) for f in faces))
    usedTables={d.nodes[i][2]for i in allused if d.nodes[i][0]=='lookup'}
    for t in sorted(usedTables):
        x=d.tables[t];body=['CimCtxVal cimCtxTable'+str(t)+'(CimCtxVal x){if(!x.known)return cimCtxUnknown();switch(x.value){']
        for k,v in sorted(x['entries'].items()):body.append(f'case {k}:return '+('cimCtxUnknown();' if v is None else f'CimCtxVal({v},true);'))
        v=x['default'];body.append('default:return '+('cimCtxUnknown();' if v is None else f'CimCtxVal({v},true);')+'}}')
        out.extend(body)
    out.append(rule_bank)
    def line(i):
        op,args,data=d.nodes[i];a=[f'v{n}' for n in args]
        if op=='const':return f'CimCtxVal({data},true)'
        if op=='unknown':return 'cimCtxUnknown()'
        if op=='rawState':return 'cimCtxReadState(h,pos+ivec3('+','.join(map(str,data))+'))'
        if op=='coord':return f'CimCtxVal(int(uint(pos[{data[0]}])+uint({data[1]})),true)'
        if op=='lookup':return f'cimCtxTable{data}({a[0]})'
        if op=='not':return f'CimCtxVal({a[0]}.value==0?1:0,{a[0]}.known)'
        if op=='neg':return f'CimCtxVal(int(0u-uint({a[0]}.value)),{a[0]}.known)'
        if op in ('and','or','ite'):return 'cimCtx'+op.capitalize()+'('+','.join(a)+')'
        if op in ('add','sub','mul'):
            symbol={'add':'+','sub':'-','mul':'*'}[op];return f'CimCtxVal(int(uint({a[0]}.value){symbol}uint({a[1]}.value)),{a[0]}.known&&{a[1]}.known)'
        if op in ('eq','lt','le'):
            symbol={'eq':'==','lt':'<','le':'<='}[op];return f'CimCtxVal(({a[0]}.value{symbol}{a[1]}.value)?1:0,{a[0]}.known&&{a[1]}.known)'
        if op in ('band','bor','xor'):
            symbol={'band':'&','bor':'|','xor':'^'}[op];return f'CimCtxVal({a[0]}.value{symbol}{a[1]}.value,{a[0]}.known&&{a[1]}.known)'
        raise ValueError(op)
    for f in faces:
        face=f['faceOrdinal'];out.append(f'bool cimContextSourceFace{face}(CimCluster h,ivec3 pos,out uint sourceIndex){{')
        # Root variant state identity must be exact raw source native state.
        out.append(f'sourceIndex=0u; CimCtxVal center=cimCtxReadState(h,pos); if(!center.known||center.value!={center})return false;')
        use=reachable(d,f['roots'])
        for i in use:out.append(f'CimCtxVal v{i}={line(i)};')
        out.append('uint known=0u;uint value=0u;')
        for k,i in enumerate(f['roots']):
            out.append(f'if(v{i}.known)known|={1<<k}u;if(v{i}.value!=0)value|={1<<k}u;')
        out.append(f'int selected;if(!cimContextSelect({f["ruleSlot"]},{f["contextSlot"]},known,value,selected))return false;sourceIndex=uint(selected);return true;}}')
    out.append('bool cimContextSourceFaceIndex(CimCluster h,ivec3 absoluteSourceCell,int sourceDirection,out uint sourceIndex){')
    out.append('switch(sourceDirection){')
    for f in faces:
        i=f['faceOrdinal'];out.append(f'case {i}:return cimContextSourceFace{i}(h,absoluteSourceCell,sourceIndex);')
    out.append('default:sourceIndex=0u;return false;}}')
    return '\n'.join(out)+'\n'
def compile_scene(run,paths,out):
    out.mkdir(parents=True,exist_ok=True)
    producers=load(paths['producer']);closure=load(paths['closure']);programs={program_id(p):p for p in producers+closure}
    callers=load(paths['caller']);rules=load(paths['rules']);prim=load(paths['primitives']);R=load(paths['registry'])['byNativeId'];lambdas=load(paths['lambdas']);proofs=load(paths['methods'])
    phase_names=('baseline','state-edit','neighbor-edit','diagonal-edit','restore')
    resources=[load(run/(q+'-resource-snapshot.json')) for q in phase_names];native=[load(run/(q+'-native-context.json')) for q in phase_names]
    a={tuple(x['sourcePosition']):x for x in resources[0]['actualSourceResourceGraphs']};b={tuple(x['sourcePosition']):x for x in resources[-1]['actualSourceResourceGraphs']}
    contexts,fields,meta,words,payload=compile_bank(rules,producers)
    all_receipts=[]
    for pos,sample in a.items():
        g=sample['sourceResourceGraph']
        if not g['roots']:continue
        bound=BoundGraph(g,programs,lambdas,canonical_resource(g)==canonical_resource(b[pos]['sourceResourceGraph']))
        profile,refusal=state_methods(resources,proofs,bound.gen);bound.resources.update(profile)
        C=Compiler(bound,bound.resources,prim,R,programs,sample['sourceNativeId']+1);faces=[]
        for caller in callers:
            owner,rest=caller['resourceReceiverField'].split('#',1);rootkey=owner.replace('/','.')+'#'+rest.split('L',1)[0]
            if rootkey not in g['roots']:continue
            recv=C.static(bound.value(g['roots'][rootkey]))
            require(recv.kind=='resource','source resource receiver missing')
            for d in prim['direction']:
                p=C.pos((0,0,0));w=C.world();st=C.state(p);face=C.enum('net/minecraft/core/Direction',d['name']);base=[recv,w,p,st,face]
                def call(role,args):
                    o,n,desc=signature(caller[role+'Call'])
                    return C.query({'kind':'call:'+str(caller[role+'Opcode']),'owner':o,'name':n,'descriptor':desc},args)
                typ=call('typeSelector',base);typRef=C.ref_static(typ);require(typRef is not None,'dynamic source type selector not specialized')
                req=call('requirement',[typ]);require(C.ref_static(req) is not None,'dynamic source context requirement')
                pa=list(base);pa.insert(caller['producerRequirementArgumentIndex']+1,req)
                result=call('producer',pa);require(isinstance(result,tuple),'source symbolic producer context tuple expected')
                pp=programs[bound.dispatch[(C.ref_static(recv).cls,*signature(caller['producerCall']),caller['producerOpcode'])]['program']]
                rule=[r for r in meta if r['sourceRule'].startswith(typRef.cls+'.') and r['sourceRule'].split('.',1)[1].startswith(signature(caller['scalarSelectorCall'])[1])]
                require(len(rule)==1,'source selector binding missing')
                r=rule[0];actual=[o for id,o in g['objects'].items() if bound.refs[id].identity==typRef.identity]
                require(len(actual)==1 and actual[0]['sourceClassResourceSha256']==r['sourceClassSha256'],'actual source finite selector SHA mismatch')
                rr={k:v for k,v in zip(pp['fields'],result)}
                roots=[C.int(rr[x]) for x in fields[contexts[r['contextSlot']]]]
                faces.append({'faceOrdinal':d['ordinal'],'name':d['name'],'roots':roots,'ruleSlot':r['slot'],'contextSlot':r['contextSlot'],'nodeCount':len(reachable(C.d,roots))})
        require(len(faces)==6,'source actual direction face coverage')
        reference=load(paths['actualRuntime']);checked=0;oracle=0;refused=0;totalNodes=0;rows=[]
        for phase,x in zip(phase_names,native):
            s=next(s for s in x['samples'] if tuple(s['sourcePosition'])==pos);raw={tuple(c['offset']):c['facts']['nativeStatePlusOne'] for c in s['sourceOpticalContext']}
            actual=next(z for z in reference['scenes'] if z['phase']==phase and tuple(z['position'])==pos)
            vals=[]
            for f in faces:
                mem={};m=0;k=0
                for bit,node in enumerate(f['roots']):
                    v=eval_dag(C.d,node,raw,pos,mem)
                    if v is not None:k|=1<<bit;m|=int(v!=0)<<bit
                sel=finite_eval(meta,words,f['ruleSlot'],f['contextSlot'],k,m)
                cpu=actual['clientComputedAllFaces'][str(f['faceOrdinal'])]
                require(sel==cpu.get('clientComputedRuleValue') and m==cpu.get('clientContextMask'),'symbolic DAG vs independent actual typed source runtime differs')
                checked+=1
                exp=actual['oracleOriginalDerivedSelectorValues'][f['faceOrdinal']]
                if exp>=0:
                    require(sel==exp,'symbolic DAG vs independent source actual selector mismatch');oracle+=1
                vals.append({'face':f['name'],'selected':sel,'contextMask':m,'knownMask':k,'sourceOracle':exp})
            rows.append({'phase':phase,'faces':vals})
        rule_bank=Path(paths['bankGlsl']).read_text();shader=glsl(C.d,faces,sample['sourceNativeId']+1,rule_bank)
        (out/'context_source_ssa.glsl').write_text(shader)
        used=set().union(*(reachable(C.d,f['roots'])for f in faces));rawOffsets=sorted({C.d.nodes[i][2]for i in used if C.d.nodes[i][0]=='rawState'})
        receipt={'schema':'cim.actual-native-context-ssa-proof.v1','sourcePosition':pos,'sourceCenterNativeStatePlusOne':sample['sourceNativeId']+1,'sourceResourceGeneration':bound.gen,'sourceProgramsSHA':{k:sha(paths[k])for k in ('producer','closure','caller','rules','lambdas','methods','actualRuntime')},'actualIndependentClientFaceCallsExact':checked,'actualOriginalCalledFacesExact':oracle,'sourceOuterVisibilityGateLowered':False,'sourceRawQueryOffsets':rawOffsets,'sourceDagNodesTotal':len(C.d.nodes),'reachableDagNodes':len(used),'tablesTotal':len(C.d.tables),'facePrograms':faces,'perStage':rows,'sourceShapeRefusal':refusal,'generatedGlslSha256':sha(out/'context_source_ssa.glsl'),'glslChars':len(shader)}
        (out/'source-context-ssa-dag.json').write_text(json.dumps({'nodes':C.d.nodes,'tables':C.d.tables,'faces':faces},indent=2)+'\n')
        (out/'receipt.json').write_text(json.dumps(receipt,indent=2)+'\n')
        all_receipts.append(receipt);print({k:v for k,v in receipt.items() if k not in ('facePrograms','perStage')})
    require(len(all_receipts)==1,'expected one actual bound source context runtime root')
def main():
    a=argparse.ArgumentParser();a.add_argument('run',type=Path);a.add_argument('out',type=Path)
    for k in ('producer','closure','caller','rules','lambdas','methods','registry','primitives','actualRuntime','bankGlsl'):a.add_argument(k,type=Path)
    v=a.parse_args();compile_scene(v.run,vars(v),v.out)
if __name__=='__main__':main()
