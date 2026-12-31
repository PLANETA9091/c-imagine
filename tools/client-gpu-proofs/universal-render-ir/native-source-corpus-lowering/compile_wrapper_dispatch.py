#!/usr/bin/env python3
"""Discover installed generic weighted and selector-list composition operators.
Strict ordered opcode templates + actual native call roles gate each operator.
Only immutable child graph references and raw native seed/state inputs can be
transported. Unbound child data/layers/predicates/runtime callback stay refused.
"""
import argparse, json, pathlib, re, subprocess, hashlib, collections
sha=lambda x:hashlib.sha256(x).hexdigest()

def obtain(cp, cls):
 return subprocess.check_output(['javap','-p','-c','-cp',cp,cls.replace('/','.')],text=True)
def functions(s):
 out=[]; method=None; rows=[]
 for l in s.splitlines()+['']:
  if re.match(r'^  \S.*\([^;]*\);$',l):
   if method and rows:out.append((method,rows))
   method=l.strip();rows=[]
  else:
   m=re.match(r'^\s+(\d+):\s+(\S+)(.*)$',l)
   if m and method:rows.append((int(m[1]),m[2],m[3].strip()))
   elif not l.strip() and method and rows:out.append((method,rows));method=None;rows=[]
 return out
def body(f,name,match=None):
 rows=[r for n,r in f if re.search(r'\b'+re.escape(name)+r'\(',n) and (match is None or match in n)];assert len(rows)==1,(name,len(rows));return rows[0]
def field_name(row, expected):
 text=row[2];m=re.search(r'Field ([^:]+):(.+)$',text);assert m and m[2]==expected, (text,expected);return m[1]
def gate(rows,ops,roles,branches=()):
 assert ' '.join(x[1] for x in rows)==ops,'unsupported opcode structure'
 calls=[r[2] for r in rows if r[1].startswith('invoke')]
 assert len(calls)==len(roles),(calls,roles)
 for actual,required in zip(calls,roles):assert required in actual,(required,actual)
 offsets={a:i for i,(a,_,__)in enumerate(rows)}
 resolved=[(i,offsets[int(rest.split()[0])])for i,(a,opc,rest)in enumerate(rows)if opc.startswith('if') or opc=='goto']
 assert resolved==list(branches),(resolved,branches)
 return sha(json.dumps(rows,separators=(',',':')).encode())

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('census',type=pathlib.Path);p.add_argument('classpath',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 census=json.loads(a.census.read_text());cp=a.classpath.read_text().strip();plans=[];refused=[]
 methods={(x['owner'],x['name'],x['descriptor']):x for x in census['sourceMethods']}
 for f in census['families']:
  roots=[methods[(m['owner'],m['name'],m['desc'])]for m in f['nativeDispatchMethods'] if m['name']=='getQuads' and 'ModelData;'in m['desc']];c=roots[0] if roots else None
  if c is None:continue
  calls=c['calls'];flags=(any('WeightedRandom.getWeightedItem:'in x or 'WeightedRandom.getWeightedItem('in x for x in calls),any('java/util/BitSet.get('in x for x in calls))
  if not any(flags):refused.append({'class':f['modelClass'],'nativeStates':f['nativeStates'],'reason':'no exact admitted composition operation template'});continue
  try:
   source=obtain(cp,c['owner']);fs=functions(source);q=body(fs,'getQuads','ModelData');
   if flags[0] and not flags[1]:
    g=gate(q,'aload_0 getfield aload_3 invokeinterface l2i invokestatic aload_0 getfield irem invokestatic aload_1 aload_2 aload_3 aload aload invokedynamic invokevirtual invokestatic invokevirtual checkcast areturn', ['RandomSource.nextLong:()J','Math.abs:(I)I','WeightedRandom.getWeightedItem:','apply:','Optional.map:','Collections.emptyList:','Optional.orElse:'])
    # The source main branch delegates through actual native lambda; bytecode
    # binding of the selected child is separately verified by original JVM oracle.
    layer=body(fs,'getRenderTypes','BlockState');lg=gate(layer,'aload_0 getfield aload_2 invokeinterface l2i invokestatic aload_0 getfield irem invokestatic aload_1 aload_2 aload_3 invokedynamic invokevirtual invokestatic invokevirtual checkcast areturn',['RandomSource.nextLong:()J','Math.abs:(I)I','WeightedRandom.getWeightedItem:','apply:','Optional.map:','ChunkRenderTypeSet.none:','Optional.orElse:'])
    wg=functions(obtain(cp,'net/minecraft/util/random/WeightedRandom'));w=body(wg,'getWeightedItem');loop=gate(w,'aload_0 invokeinterface astore_2 aload_2 invokeinterface ifeq aload_2 invokeinterface checkcast astore_3 iload_1 aload_3 invokeinterface invokevirtual isub istore_1 iload_1 ifge aload_3 invokestatic areturn goto invokestatic areturn',['List.iterator:','Iterator.hasNext:','Iterator.next:','WeightedEntry.getWeight:','Weight.asInt:','Optional.of:','Optional.empty:'],[(5,22),(17,21),(21,3)])
    plan={'operation':'ordered_weighted_child','orderedChildrenField':field_name(q[1],'Ljava/util/List;'),'totalWeightField':field_name(q[7],'I'),'selectorMethod':'','sourceQuadMethodInstructionDigest':g,'sourceRenderLayersMethodInstructionDigest':lg,'sourceCumulativeSelectionDigest':loop,'rawInputs':['legacy_rng_state','immutable_ordered_child_resource_weights'],'outputs':['selectedChildResourceId','postSelectionRngState'],'nativeMath':'java signed int narrowing, abs with INT_MIN retained, signed remainder, ordered 32-bit subtraction; no final geometry sent','unbound':['original actual child resource identities and weights','native lambda target runtime witness and child ModelData/render layers','source position seed state binding']}
   elif flags[1] and not flags[0]:
    g=gate(q,'aload_1 ifnonnull invokestatic areturn aload_0 aload_1 invokevirtual astore invokestatic astore aload_3 invokeinterface lstore iconst_0 istore iload aload invokevirtual if_icmpge aload iload invokevirtual ifeq aload_0 getfield iload invokeinterface checkcast invokevirtual checkcast astore aload ifnull aload aload_1 aload_3 aload invokeinterface aload invokevirtual ifeq aload aload aload_1 aload_2 lload invokestatic aload aload invokestatic aload invokeinterface invokeinterface pop iinc goto aload invokestatic areturn',['Collections.emptyList:','getSelectors:','Lists.newArrayList:','RandomSource.nextLong:','BitSet.length:','BitSet.get:','List.get:','Pair.getRight:','BakedModel.getRenderTypes:','ChunkRenderTypeSet.contains:','RandomSource.create:','MultipartModelData.resolve:','BakedModel.getQuads:','List.add:','ConcatenatedListView.of:'],[(1,4),(18,56),(22,54),(32,41),(40,54),(55,15)])
    sels=body(fs,'getSelectors');sg=gate(sels,'aload_0 getfield aload_1 invokeinterface checkcast astore_2 aload_2 ifnonnull new dup invokespecial astore_2 iconst_0 istore_3 iload_3 aload_0 getfield invokeinterface if_icmpge aload_0 getfield iload_3 invokeinterface checkcast astore aload invokevirtual checkcast aload_1 invokeinterface ifeq aload_2 iload_3 invokevirtual iinc goto aload_0 getfield aload_1 aload_2 invokeinterface pop aload_2 areturn',['Map.get:','BitSet."<init>":','List.size:','List.get:','Pair.getLeft:','Predicate.test:','BitSet.set:','Map.put:'],[(7,42),(18,36),(30,34),(35,14)])
    plan={'operation':'ordered_selector_children_reseed','orderedChildrenField':field_name(q[24],'Ljava/util/List;'),'totalWeightField':'','selectorMethod':'getSelectors','sourceQuadMethodInstructionDigest':g,'sourceSelectorCacheMethodInstructionDigest':sg,'rawInputs':['nativeStateId','source_runtime_selector_mask','legacy_rng_state','ordered_child_resource_identities'],'outputs':['ordered child queue','same child seed for each active child','parent post-nextLong state (additional native layer callbacks unresolved)'],'nativeMath':'source nextLong once; each selected child receives independently recreated source RandomSource(seed); original layer predicate and ModelData resolver still required','unbound':['actual original predicate bytecode/static state certificate and source child resource graph','render layer callback and parent RNG effects','actual MultipartModelData per-child binding','source position seed state binding']}
   else:raise ValueError('conflicting source template')
   plan.update({'actualRootClass':f['modelClass'],'sourceMethodDeclaringClass':c['owner'],'actualSourceClassSHA256':f['sourceClassSha256'],'actualRootNativeStates':f['nativeStates']});plans.append(plan)
  except (AssertionError,ValueError) as e:refused.append({'class':f['modelClass'],'nativeStates':f['nativeStates'],'reason':str(e)})
 # Source original legacy RNG implementation and seed recreation are exact native method paths.
 rnd=functions(obtain(cp,'net/minecraft/world/level/levelgen/LegacyRandomSource'));n=body(rnd,'next');seed=body(rnd,'setSeed');bits=body(functions(obtain(cp,'net/minecraft/world/level/levelgen/BitRandomSource')),'nextLong');create=body(functions(obtain(cp,'net/minecraft/util/RandomSource')),'create','long');
 nd=gate(n,'aload_0 getfield invokevirtual lstore_2 lload_2 ldc2_w lmul ldc2_w ladd ldc2_w land lstore aload_0 getfield lload_2 lload invokevirtual ifne ldc aconst_null invokestatic athrow lload bipush iload_1 isub lshr l2i ireturn',['AtomicLong.get:','AtomicLong.compareAndSet:','ThreadingDetector.makeThreadingException:'],[(17,22)]);
 sd=gate(seed,'aload_0 getfield aload_0 getfield invokevirtual lload_1 ldc2_w lxor ldc2_w land invokevirtual ifne ldc aconst_null invokestatic athrow aload_0 getfield invokevirtual return',['AtomicLong.get:','AtomicLong.compareAndSet:','ThreadingDetector.makeThreadingException:','MarsagliaPolarGaussian.reset:'],[(11,16)]);
 bd=gate(bits,'aload_0 bipush invokeinterface istore_1 aload_0 bipush invokeinterface istore_2 iload_1 i2l bipush lshl lstore_3 lload_3 iload_2 i2l ladd lreturn',['next:(I)I','next:(I)I']);cd=gate(create,'new dup lload_0 invokespecial areturn',['LegacyRandomSource."<init>":(J)V']);
 const=[int(re.search(r'long (\d+)l',r[2])[1])for r in n if r[1]=='ldc2_w'];assert const[2]==(1<<48)-1 and const[0]<1<<48 and const[1]<1<<16;assert [int(re.search(r'long (\d+)l',r[2])[1])for r in seed if r[1]=='ldc2_w']==[const[0],const[2]]
 report={'scope':'Actual source opcode/branch/call-role generic composition compiler; native runtime data/resource binding explicitly pending. Not source world rendering claim.','originalRegistryGeneration':census['sourceRegistry'],'sourceModelRoots':census['actualModelClassRoots'],'candidatePlans':plans,'candidateRootStates':sum(x['actualRootNativeStates']for x in plans),'explicitRefusals':refused,'legacyRandomSource':{'nativeNextMethodDigest':nd,'nativeSeedMethodDigest':sd,'nativeNextLongMethodDigest':bd,'nativeCreateMethodDigest':cd,'multiplier':const[0],'increment':const[1],'mask':const[2],'bits':48}}
 (a.out/'wrapper-dispatch-plan.json').write_text(json.dumps(report,indent=2));print(json.dumps({'plans':[(x['operation'],x['actualRootNativeStates'])for x in plans],'refusedCandidates':[x for x in refused if x['reason']!='no exact admitted composition operation template'],'candidateRootStates':report['candidateRootStates'],'nativeRandomConstants':const},indent=2))
if __name__=='__main__':main()
