#!/usr/bin/env python3
"""Generic source-native typed pair predicate execution. Read admitted source
IR, exact original runtime state/type/dispatch, native engine primitives and
actual scalar facts. Missing blocksMotion stays missing; actual world selected
quad/callback outputs are only independent comparison oracles."""
import argparse,collections,hashlib,json,struct
from pathlib import Path
from context_program_runtime import ContextRuntime,Ref,RawWorld,Unknown,require
B='net/minecraft/world/level/block/state/BlockState'
BLOCK='net/minecraft/world/level/block/Block'
D='net/minecraft/core/Direction'; PHASES=('baseline','state-edit','neighbor-edit','diagonal-edit','restore')
QS=struct.Struct('>I4Bi36I')
def l(p):return json.loads(Path(p).read_text())
def internal(c):return c.replace('.','/')
def key(r):
    return (internal(r['declaringClass']),r['methodName'],r['descriptor'],r['sourceClassResourceSha256'])
def pkey(p):return (p['owner'],p['method'],p['descriptor'],p['sourceClassSha256'])
def data(f):return f['actualValue'] if f is not None else None
class NativePairRuntime(ContextRuntime):
    def __init__(self,primitives,world,profiles):
        super().__init__(primitives,world,{})
        self.profiles=profiles
    def profile(self,s):
        x=self.ref(B,s);require(x.value in self.profiles,'missing original source predicate state')
        r=self.profiles[x.value];require(r['generation']==self.world.generation,'stale source state predicate generation')
        return r
    def block(self,v):
        x=self.profile(v)
        require(x.get('runtimeBlockHierarchy') and x.get('runtimeBlockClassResourceSha256'),'original runtime block type unavailable')
        return Ref(internal(x['runtimeBlockClass']),('source-registry-block',x['nativeBlock']),x['nativeBlock'],tuple(map(internal,x['runtimeBlockHierarchy'])))
    def engine(self,q,args):
        owner,name,desc=q['owner'],q['name'],q['descriptor']
        if (owner,name,desc)==(B,'getBlock','()L'+BLOCK+';'):return self.block(args[0])
        if owner==B and desc=='()Z' and name in ('blocksMotion','isSolid','isAir'):
            row=self.profile(args[0]);f=row['sourceRawStatePredicates'].get(name)
            require(f is not None and type(f.get('actualValue'))is bool,'missing original native scalar '+name)
            require(f.get('methodDispatch') is not None or row.get('baseCensusControlOnly'),'source scalar lacks native dispatch witness')
            return int(f['actualValue'])
        return super().engine(q,args)
    def query(self,q,args,depth):
        if q['kind']=='instanceof':
            require(len(args)==1 and (args[0] is None or isinstance(args[0],Ref)),'source type query reference missing')
            self.callTrace.append((q['kind'],q['owner'],q['name'],q['descriptor']))
            return int(args[0] is not None and args[0].assignable(q['owner']))
        return super().query(q,args,depth)

def execute(programs,prim,prof,center,neighbor,face,generation):
    require(center in prof and neighbor in prof,'unknown original source state profile')
    p0=prof[center];k=key(p0['skipRenderingDispatch'])
    require(k in programs,'source center state-pair method not admitted')
    w=RawWorld(generation,'local-source-state-pair',0,{},{});vm=NativePairRuntime(prim,w,prof)
    a=Ref(B,('native-state',center),center);b=Ref(B,('native-state',neighbor),neighbor)
    d=next(x for x in prim['direction']if x['ordinal']==face);direction=vm.singleton(D,d['name'])
    val=vm.run(programs[k],[vm.block(a),a,b,direction]);require(val in (0,1),'source pair result not Boolean')
    return bool(val)

def base_profiles(snapshots,census,generation):
    p={}
    for s in snapshots:
        for r in s['actualSourceRawStateMethodBindings']:
            i=r['nativeStateId']
            q={'generation':generation,'nativeBlock':r['nativeBlock'],'runtimeBlockClass':r['runtimeBlockClass'],'runtimeBlockClassResourceSha256':r['runtimeBlockClassResourceSha256'],'runtimeBlockHierarchy':r['runtimeBlockHierarchy'],'skipRenderingDispatch':r['skipRenderingDispatch'],'sourceRawStatePredicates':{'isAir':{'actualValue':census[i]['air']}},'baseCensusControlOnly':True}
            require(i not in p or p[i]==q,'source raw predicate profile unstable')
            p[i]=q
    return p

def live_profiles(s,generation):
    p={}
    for r in s['actualSourceNativeStateScalarFacts']:
        i=r['nativeStateId'];q=dict(r,generation=generation,nativeBlock=r['sourceBlock'])
        require(i not in p,'duplicate source state scalar')
        for k in ('blocksMotion','isSolid','isAir'):
            f=q['sourceRawStatePredicates'][k]
            require(type(f['actualValue'])is bool and 'sourceClassResourceSha256'in f['methodDispatch'],'missing actual original scalar dispatch')
        p[i]=q
    return p

def complete_live(programs,prim,snaps):
    count=0;nativeTrue=0;actualSets=collections.defaultdict(list);resources=[]
    for s in snaps:
        generation=(s['sourceFixtureLifetime'],s['sourceCaptureRevision']);p=live_profiles(s,generation)
        observed=set()
        for row in s['actualSourcePairOracleOnly']:
            a,b,d=row['centerNativeStateId'],row['neighborNativeStateId'],row['sourceDirection']
            require((a,b,d)not in observed and key(row['sourceMethodDispatch'])==key(p[a]['skipRenderingDispatch']),'wrong original pair oracle method/duplicate')
            observed.add((a,b,d));value=execute(programs,prim,p,a,b,d,generation)
            require(value==row['actualOriginalSkip'],'native actual source pair oracle mismatch')
            count+=1;nativeTrue+=value
        expected={(a,b,d)for a in p if key(p[a]['skipRenderingDispatch'])in programs for b in p for d in range(6)}
        require(observed==expected,'partial original pair oracle coverage')
        for i,r in p.items():
            rr={k:v for k,v in r.items()if k!='generation'};actualSets[i].append(rr)
        resources.append(s['actualSourceNativeShapeResourceFacts'])
    require(all(all(z==rows[0]for z in rows)for rows in actualSets.values()),'native state predicate changes within observed source lifetime')
    # Baseline/restore compare exact actual in-process resource identity and
    # complete source map logical values. No claim mutation cannot happen later.
    require(resources[0]==resources[-1] and resources[0],'source shape resource baseline/restore differs or absent')
    return {'nativeSourcePairCallbacksExact':count,'actualTrueResults':nativeTrue,'actualNativeStatePredicateProfiles':len(actualSets),'actualSourceResourceBaselineRestoreExact':True,'generationInvarianceForAllFutureTimeProven':False}

def boxnorm(b):return tuple(float(struct.unpack('>d',struct.pack('>Q',int(v)&((1<<64)-1)))[0])for v in b)
def inside_onlyfirst(center,adj,face):
    axis=(1,1,2,2,0,0)[face];tg=[i for i in range(3)if i!=axis]
    A=[boxnorm(x)for x in center];B0=[boxnorm(x)for x in adj]
    if not A:return True
    coords=[sorted({0.0,1.0,*[a[t]for a in A+B0],*[a[t+3]for a in A+B0]})for t in tg]
    require(all(b-a>1e-7 for vs in coords for a,b in zip(vs,vs[1:])),'native epsilon-sensitive face grid')
    def cover(b0,u,v):
        return any(a[tg[0]]<=u<a[tg[0]+3] and a[tg[1]]<=v<a[tg[1]+3]for a in b0)
    return any(cover(A,(x0+x1)/2,(y0+y1)/2)and not cover(B0,(x0+x1)/2,(y0+y1)/2)for x0,x1 in zip(coords[0],coords[0][1:])for y0,y1 in zip(coords[1],coords[1][1:]))
def main():
    a=argparse.ArgumentParser()
    for k in ('rules','primitives','run','shapeCensus','faceProfile','baseStates','baseRaw','shapeResourceProof','out'):a.add_argument(k,type=Path)
    p=a.parse_args();programs={pkey(x):x for x in l(p.rules)};prim=l(p.primitives);snap=[l(p.run/(s+'-resource-snapshot.json'))for s in PHASES]
    # Future native fixture exact actual scalar snapshots and callback oracle.
    if all('actualSourceNativeStateScalarFacts'in v for v in snap):
        rec=complete_live(programs,prim,snap);p.out.write_text(json.dumps(rec,indent=2)+'\n');print(rec);return
    ids={r['nativeStateId']for s in snap for r in s['actualSourceRawStateMethodBindings']}
    census={}
    for line in p.shapeCensus.open():
        x=json.loads(line)
        if x.get('nativeId')in ids:census[x['nativeId']]=x
        if len(census)==len(ids):break
    generation='previous-original-state-base-census-control-only'
    prof=base_profiles(snap,census,generation)
    byshape={x['nativeStateId']:x for x in l(p.faceProfile)['orderedProfile']}
    shapeProof=l(p.shapeResourceProof)
    shapeID={r['nativeStateId']for x in shapeProof['results']for r in x['actualSourceRows']}
    # Source constructor/world probe establishes previous capture geometry
    # equivalence only; this deliberately does not enable persistent resource.
    qualified=lambda i:byshape[i]['sourceStaticOcclusionQualified'] or i in shapeID
    states={}
    for line in p.baseStates.open():
        x=json.loads(line)
        if x.get('nativeId')in ids:states[x['nativeId']]=x
        if len(states)==len(ids):break
    models={m['geometrySha']:m for m in l(p.baseRaw/'models.json')}
    refs=(p.baseRaw/'model-quad-ids.symbols').read_bytes();raw=(p.baseRaw/'quad-raw.bin').read_bytes()
    dirs=[next(x for x in prim['direction']if x['ordinal']==i)for i in range(6)]
    names=[x['name'].lower()for x in dirs]
    def buckets(sha):
        m=models[sha];c=collections.Counter()
        for i in range(m['quadCount']):
            a,b,d=refs[m['quadIndexOffset']+i*3:m['quadIndexOffset']+(i+1)*3];q=QS.unpack_from(raw,(a*192**2+b*192+d)*QS.size);c['unculled' if q[1]==0 else names[q[1]-1]]+=1
        return c
    outcomes=collections.Counter();comparisons=[];known=unknown=nonempty=0;exactUnculled=0
    for a0 in prof:
        if key(prof[a0]['skipRenderingDispatch'])not in programs:continue
        for b in prof:
            for d in range(6):
                try:value=execute(programs,prim,prof,a0,b,d,generation);outcomes['knownTrue'if value else'knownFalse']+=1
                except Unknown:outcomes['unknown']+=1
    for phase in PHASES:
        d0=l(p.run/(phase+'-native-context.json'))
        for s in d0['samples']:
            a0=s['sourceNativeId']
            if a0 not in shapeID:continue
            cnt=buckets(states[a0]['baseGeometry0']);require(cnt==buckets(states[a0]['baseGeometry1']),'source neutral seed face buckets changed')
            oracle=collections.Counter(q['bucket']for layer in s['sourceLayers']for q in layer['sourceBakedQuads'])
            require(cnt.get('unculled',0)==oracle.get('unculled',0),'native unculled source count differs');exactUnculled+=1
            bycell={tuple(q['offset']):q['facts']for q in s['sourceOpticalContext']}
            for i,di in enumerate(dirs):
                n=bycell[tuple(di['offset'])];b=n['nativeStatePlusOne']-1;db=names[i]
                row={'phase':phase,'nativeStateId':a0,'neighborNativeStateId':b,'direction':i,'sourceNeutralQuadCount':cnt[db]}
                try:
                    skip=execute(programs,prim,prof,a0,b,i,generation)
                    require(byshape[b]['externalHideExactFalse'],'unknown original adjacent external hide')
                    if skip:vis=False
                    elif not n['flags']&16:vis=True
                    else:
                        require(qualified(a0)and qualified(b),'source occlusion shape missing')
                        vis=inside_onlyfirst(byshape[a0]['sourceFaceBoxes'][i],byshape[b]['sourceFaceBoxes'][i^1],i)
                    require(oracle[db]==(cnt[db]if vis else 0),'actual known native face bucket discrepancy')
                    known+=1;nonempty+=bool(cnt[db]);row.update(known=True,visible=vis,sourceNativeVisibleQuadCount=oracle[db])
                except Unknown as exc:
                    unknown+=1;row.update(known=False,reason=str(exc),sourceNativeOutputOracleOnly=oracle[db])
                comparisons.append(row)
    result={'schema':'cim.native-state-pair-previous-source-controls.v1','originalSourceBasePredicateFactsOnly':True,'noBlocksMotionFactsInPreviousArchive':True,'allOriginalShapeResourceFutureInvarianceProven':False,'completeSourcePairMatrixKnownControls':dict(outcomes),'actualOriginalKnownFaceBucketsExact':known,'actualOriginalUnknownFaceBucketsRefused':unknown,'actualOriginalKnownNonemptyFaceBucketsExact':nonempty,'actualUnculledNativeSourceCountsExact':exactUnculled,'comparisons':comparisons}
    p.out.write_text(json.dumps(result,indent=2)+'\n');print({k:v for k,v in result.items()if k!='comparisons'})
if __name__=='__main__':main()
