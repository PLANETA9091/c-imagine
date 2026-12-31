#!/usr/bin/env python3
"""Fail-closed reference client executor for generic source contextual IR.
No mod-specific adapters, no source derived per-world selection table. Object
identity is explicit, positions are non-interned, source resource fields are
bound by exact generation, dynamic world reads use only loaded raw cells.
Unimplemented original rendering callbacks abort atomically (Unknown).
Production shader/compiler may lower admitted programs to straight-line ops;
this CPU reference is a proof bridge, not a per-pixel rendering backend.
"""
from dataclasses import dataclass
from pathlib import Path
import collections, json, hashlib, argparse
class Unknown(Exception):pass
def require(c,m):
    if not c:raise Unknown(m)
def i32(x):
    return ((x+2**31)%2**32)-2**31
def integer(x):
    require(type(x) is int,'integer expected');return x
@dataclass(frozen=True)
class Ref:
    cls:str
    identity:object
    value:object=None
    hierarchy:tuple=()
    def assignable(self,cls):return cls==self.cls or cls=='java/lang/Object' or cls in self.hierarchy
@dataclass
class Record:
    fields:list
    constructed:bool=False
class RawWorld:
    def __init__(self,generation,lifetime,revision,cells,registry):
        self.generation=generation;self.lifetime=lifetime;self.revision=revision
        self.cells=dict(cells);self.registry=registry;self.reads=[]
    def state(self,p):
        p=tuple(p)
        require(p in self.cells,'unloaded/missing raw cell '+str(p))
        i=self.cells[p]
        require(type(i) is int and str(i) in self.registry,'unknown raw source state')
        self.reads.append((p,i));return Ref('net/minecraft/world/level/block/state/BlockState',('native-state',i),i)
class ContextRuntime:
    def __init__(self,primitives,world,programs,resource_bindings=None,dispatch=None):
        self.world=world;self.programs=programs;self.resources=resource_bindings or {};self.dispatch=dispatch or {}
        self.dirs={d['name']:d for d in primitives['direction']};self.axes={a['name']:a for a in primitives['axis']};self.dirByAxis={(x['axis'],x['axisDirection']):x['direction'] for x in primitives['axisSign']}
        require(primitives['relativeZeroPreservesReference'],'source relative identity contract not certified')
        self.serial=0;self.budget=16384
        self.callTrace=[]
    def singleton(self,cls,val):return Ref(cls,('source-enum',cls,val),val)
    def pos(self,v):
        self.serial+=1;return Ref('net/minecraft/core/BlockPos',('pos',self.serial),tuple(v))
    def view(self):return Ref('net/minecraft/world/level/BlockAndTintGetter',('raw-world',self.world.lifetime,self.world.revision),self.world,('net/minecraft/world/level/BlockGetter',))
    def ref(self,cls,obj):
        require(isinstance(obj,Ref) and obj.assignable(cls),'unknown/incompatible source reference '+cls);return obj
    def static(self,owner,name,desc):
        if owner=='net/minecraft/core/Direction' and name in self.dirs:return self.singleton(owner,name)
        if owner=='net/minecraft/core/Direction$Axis' and name in self.axes:return self.singleton(owner,name)
        if owner=='net/minecraft/core/Direction$AxisDirection' and name in {v['axisDirection'] for v in self.dirs.values()}:return self.singleton(owner,name)
        key=('static',owner,name,desc)
        require(key in self.resources,'unbound exact source static field '+str(key))
        rec=self.resources[key];require(rec['generation']==self.world.generation,'stale source resource field')
        return rec['value']
    def field(self,owner,name,desc,receiver):
        self.ref(owner,receiver)
        key=('field',receiver.identity,owner,name,desc)
        require(key in self.resources,'unbound source instance field '+str(key))
        rec=self.resources[key];require(rec['generation']==self.world.generation,'stale source instance field')
        return rec['value']
    def engine(self,q,args):
        owner,name,desc=q['owner'],q['name'],q['descriptor']
        D='net/minecraft/core/Direction'; A=D+'$Axis'; S=D+'$AxisDirection'; P='net/minecraft/core/BlockPos'; W='net/minecraft/world/level/BlockAndTintGetter'; B='net/minecraft/world/level/block/state/BlockState'
        if owner==D:
            if name=='fromAxisAndDirection' and desc==f'(L{A};L{S};)L{D};':
                x=self.ref(A,args[0]).value;y=self.ref(S,args[1]).value
                require((x,y) in self.dirByAxis,'unknown source direction');return self.singleton(D,self.dirByAxis[x,y])
            d=self.dirs[self.ref(D,args[0]).value]
            if (name,desc)==('getAxis',f'()L{A};'):return self.singleton(A,d['axis'])
            if (name,desc)==('getAxisDirection',f'()L{S};'):return self.singleton(S,d['axisDirection'])
            if (name,desc)==('getOpposite',f'()L{D};'):return self.singleton(D,d['opposite'])
            if (name,desc)==('getClockWise',f'()L{D};'):
                require(d['clockwise'] is not None,'source clockwise illegal axis');return self.singleton(D,d['clockwise'])
        if owner==A:
            a=self.axes[self.ref(A,args[0]).value]
            if (name,desc)==('choose','(III)I'):return integer(args[a['chooseIndex']+1])
            if (name,desc)==('isHorizontal','()Z'):return int(a['horizontal'])
            if (name,desc)==('isVertical','()Z'):return int(a['vertical'])
        if owner==P:
            p=self.ref(P,args[0])
            if name in ('getX','getY','getZ') and desc=='()I':return p.value[('getX','getY','getZ').index(name)]
            if name=='relative' and desc in (f'(L{D};)L{P};',f'(L{D};I)L{P};'):
                d=self.dirs[self.ref(D,args[1]).value];n=integer(args[2]) if len(args)==3 else 1
                return p if n==0 else self.pos([i32(x+y*n) for x,y in zip(p.value,d['offset'])])
        if owner==W and name=='getBlockState' and desc==f'(L{P};)L{B};':
            w=self.ref(W,args[0]);require(w.value is self.world,'stale/wrong source raw view')
            return self.world.state(self.ref(P,args[1]).value)
        if owner==B and (name,desc)==('getBlock','()Lnet/minecraft/world/level/block/Block;'):
            state=self.ref(B,args[0]);block=self.world.registry[str(state.value)].split('[',1)[0]
            return Ref('net/minecraft/world/level/block/Block',('source-registry-block',block),block)
        if owner==B and name=='getAppearance' and desc==f'(L{W};L{P};L{D};L{B};L{P};)L{B};':
            state=self.ref(B,args[0]);w=self.ref(W,args[1]);require(w.value is self.world,'wrong appearance source scene')
            binding=self.resources.get(('stateAppearance',state.value));require(binding is not None and binding['generation']==self.world.generation and binding['identityFirstArgument'],'unqualified source appearance override')
            self.ref(P,args[2]);self.ref(D,args[3]);self.ref(B,args[4]);self.ref(P,args[5]);return state
        if owner==B and name=='getShape' and desc==f'(Lnet/minecraft/world/level/BlockGetter;L{P};)Lnet/minecraft/world/phys/shapes/VoxelShape;':
            state=self.ref(B,args[0]);w=self.ref('net/minecraft/world/level/BlockGetter',args[1]);require(w.value is self.world,'wrong source logical shape scene')
            pos=self.ref(P,args[2]);require(self.world.cells.get(pos.value)==state.value,'shape state/cell witness mismatch')
            binding=self.resources.get(('stateShape',state.value));require(binding is not None and binding['generation']==self.world.generation and binding['resourceStateOnly'],'unqualified dynamic source shape')
            return Ref('net/minecraft/world/phys/shapes/VoxelShape',('native-resource-shape',self.world.generation,state.value),binding['shape'])
        if (owner,name,desc)==('net/minecraft/world/level/block/Block','isFaceFull',f'(Lnet/minecraft/world/phys/shapes/VoxelShape;L{D};)Z'):
            shape=self.ref('net/minecraft/world/phys/shapes/VoxelShape',args[0]);face=self.ref(D,args[1])
            return (shape.value['facesFullMask']>>self.dirs[face.value]['ordinal'])&1
        # Source stateless lambda constant proof is per actual hidden source
        # nest host, functional interface and typed argument signature.
        if args and isinstance(args[0],Ref):
            proof=self.resources.get(('pureLambda',args[0].identity,owner,name,desc))
            if proof is not None:
                require(proof['generation']==self.world.generation,'stale source lambda proof')
                require(len(args)-1==len(proof['typedArgs']),'lambda arity')
                for a,t in zip(args[1:],proof['typedArgs']):
                    if t.startswith('L'):require(a is None or isinstance(a,Ref) and a.assignable(t[1:-1]),'source lambda checked cast refused')
                    else:require(type(a) is int,'source lambda scalar arg')
                return proof['constantBoolean']
        # Proven generation-bound identity-map lookup only. Map data must be
        # captured from exact original resource registry, not guessed geometry
        # similarity or dynamic source output. Missing certified key is null.
        if (owner,name,desc)==('java/util/Map','get','(Ljava/lang/Object;)Ljava/lang/Object;'):
            mp=self.ref('java/util/Map',args[0]);key=('resourceIdentityMap',mp.identity)
            require(key in self.resources,'unbound original source identity map')
            rec=self.resources[key];require(rec['generation']==self.world.generation and rec.get('completeSnapshot') and rec.get('identitySemantics'),'uncertified source map')
            k=args[1];require(isinstance(k,Ref) or k is None,'resource map requires ref key')
            return rec['entries'].get(None if k is None else k.identity)
        raise Unknown('unbound original engine/callback signature '+owner+'.'+name+desc)
    def query(self,q,args,depth):
        self.callTrace.append((q['kind'],q['owner'],q['name'],q['descriptor']))
        kind=q['kind'];owner=q['owner'];name=q['name'];desc=q['descriptor']
        if kind=='checked-cast':
            v=args[0];require(v is None or isinstance(v,Ref) and v.assignable(owner),'source checked cast unsupported')
            return v
        if kind=='static-field':return self.static(owner,name,desc)
        if kind=='instance-field':return self.field(owner,name,desc,args[0])
        require(kind.startswith('call:'),'unsupported callback kind')
        opcode=int(kind[5:]);receiver=None if opcode==184 else args[0]
        if opcode!=184:require(isinstance(receiver,Ref),'null/unknown native callback receiver')
        key=(None if receiver is None else receiver.cls,owner,name,desc,opcode)
        if key in self.dispatch:
            witness=self.dispatch[key]
            require(witness['generation']==self.world.generation,'stale exact native dispatch witness')
            pid=witness['program'];require(pid in self.programs,'source callback program missing')
            p=self.programs[pid];require(p['sourceClassSha256']==witness['sourceClassSha256'],'source callback build mismatch')
            return self.run(p,args,depth+1)
        return self.engine(q,args)
    def run(self,p,args,depth=0):
        require(depth<=16 and len(args)==p['argumentCount'] and len(p['program'])<=512,'source program bounds')
        loc=[None]*p['localCount'];loc[:len(args)]=args;s=[];pc=0;own=None
        while 0<=pc<len(p['program']):
            self.budget-=1;require(self.budget>=0,'source program budget exceeded')
            x=p['program'][pc];k=x['op'];op=x['data'];n=pc+1
            if k=='LOAD':s.append(loc[op])
            elif k=='STORE':loc[op]=s.pop()
            elif k=='CONST':s.append(op)
            elif k=='NEW':require(own is None,'duplicate record');own=Record([0]*len(p['fields']));s.append(own)
            elif k=='CTOR':v=s.pop();require(v is own and not v.constructed,'invalid record ctor');v.constructed=True
            elif k=='READ_OWN':v=s.pop();require(v is own and v.constructed,'foreign record read');s.append(v.fields[op])
            elif k=='WRITE_OWN':v=integer(s.pop());r=s.pop();require(r is own and r.constructed and v in (0,1),'foreign/nonboolean record write');r.fields[op]=v
            elif k=='QUERY':
                q=p['queries'][x['query']];argc=q['arity'];argv=s[-argc:] if argc else []
                if argc:del s[-argc:]
                require(all(not isinstance(a,Record) for a in argv),'owned record escaped')
                v=self.query(q,argv,depth);rt=q['result']
                if rt=='Z':require(type(v) is int and v in (0,1),'unknown source Boolean result')
                elif rt[0]=='L':require(v is None or isinstance(v,Ref) and v.assignable(rt[1:-1]),'unknown source reference result')
                else:require(type(v) is int,'unknown source scalar result')
                s.append(v)
            elif k=='BRANCH':
                if op==167:take=True
                elif op in (198,199):take=(s.pop() is None)==(op==198)
                elif op in (165,166):
                    v=s.pop();u=s.pop();require((v is None or isinstance(v,Ref)) and (u is None or isinstance(u,Ref)),'nonreference comparison')
                    eq=u is None and v is None or isinstance(u,Ref) and isinstance(v,Ref) and u.identity==v.identity
                    take=eq==(op==165)
                elif 153<=op<=158:
                    v=integer(s.pop());take=(v==0,v!=0,v<0,v>=0,v>0,v<=0)[op-153]
                elif 159<=op<=164:
                    v=integer(s.pop());u=integer(s.pop());take=(u==v,u!=v,u<v,u>=v,u>v,u<=v)[op-159]
                else:raise Unknown('invalid branch')
                if take:n=x['target']
                require(n>pc,'nonforward source program')
            else:
                if op==0:pass
                elif op==1:s.append(None)
                elif 2<=op<=8:s.append(op-3)
                elif op==87:s.pop()
                elif op==89:s.append(s[-1])
                elif op==95:s[-2],s[-1]=s[-1],s[-2]
                elif op==116:s.append(i32(-integer(s.pop())))
                elif op in (172,176):
                    v=s.pop();require(not s,'nonempty return stack')
                    if own is not None:require(v is own and own.constructed,'invalid context return');return dict(zip(p['fields'],own.fields))
                    return v
                else:
                    v=integer(s.pop());u=integer(s.pop());fn={96:lambda:u+v,100:lambda:u-v,104:lambda:u*v,126:lambda:u&v,128:lambda:u|v,130:lambda:u^v}
                    require(op in fn,'unsupported native arithmetic');s.append(i32(fn[op]()))
            pc=n
        raise Unknown('source program did not return')
def validate_actual_raw(run,registry,primitives):
    R=json.loads(registry.read_text())['byNativeId']; seen=0;scenes=0;missing=0;maxReads=0;stateChanges=0
    for f in sorted(run.glob('*-native-context.json')):
        x=json.loads(f.read_text());samples=x['samples']+x['vanillaNeighborSamples']
        state={}; perStage=0
        for sam in samples:
            t=sam['dependencyObservation']['sourceObservedTrace'];i=t['identity'];orig=tuple(sam['sourcePosition'])
            cells={}
            for c in sam['sourceOpticalContext']:
                p=tuple(a+b for a,b in zip(orig,c['offset']));st=c['facts']['nativeStatePlusOne']-1
                require(p not in state or state[p]==st,'source overlap disagreement');state[p]=st
                cells[p]=st
            w=RawWorld(i['generation'],i['lifetime'],i['revision'],cells,R);vm=ContextRuntime(primitives,w,{})
            q={'kind':'call:185','owner':'net/minecraft/world/level/BlockAndTintGetter','name':'getBlockState','descriptor':'(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;'}
            for ev in t['orderedEvents']:
                require(ev['operation']=='state' and not ev['opaque'],'unimplemented historical operation')
                rel=ev['relativeCell'];p=tuple(a+rel[k] for a,k in zip(orig,('x','y','z')));v=vm.query(q,[vm.view(),vm.pos(p)],0)
                require(ev['typedValue']=='i:'+str(v.value),'raw state query different from actual original native read')
                seen+=1
            maxReads=max(maxReads,len(w.reads));perStage+=len(w.reads)
            # Missing cell and stale scene use must refuse, never assume air.
            for bad in (vm.pos((2**29,0,0)),vm.pos((orig[0]+3,orig[1],orig[2]))):
                try:vm.query(q,[vm.view(),bad],0);raise AssertionError('missing cell accepted')
                except Unknown:missing+=1
            wrong=Ref(vm.view().cls,('stale-view',),object())
            try:vm.query(q,[wrong,vm.pos(orig)],0);raise AssertionError('stale view accepted')
            except Unknown:missing+=1
        scenes+=1
    return {'actualSourceScenes':scenes,'actualOrderedOriginalStateReadsExact':seen,'maxObservedNativeReadsPerSample':maxReads,'missingOrStaleRawRefusals':missing,'noSourceGeometryOutputUsed':True}
def main():
    a=argparse.ArgumentParser();a.add_argument('run',type=Path);a.add_argument('registry',type=Path);a.add_argument('primitives',type=Path);a.add_argument('out',type=Path);ns=a.parse_args();p=json.loads(ns.primitives.read_text());v=validate_actual_raw(ns.run,ns.registry,p);v.update({'schema':'cim.raw-context-native-operation-proof.v1','sourceRegistrySha256':hashlib.sha256(ns.registry.read_bytes()).hexdigest(),'sourceEnginePrimitiveSha256':hashlib.sha256(ns.primitives.read_bytes()).hexdigest(),'sourceContextProgramsRemainUnbound':True});ns.out.write_text(json.dumps(v,indent=2)+'\n');print(v)
if __name__=='__main__':main()
