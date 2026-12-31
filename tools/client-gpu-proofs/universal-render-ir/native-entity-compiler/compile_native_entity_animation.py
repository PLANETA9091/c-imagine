#!/usr/bin/env python3
"""Lower original loaded model class resource methods to bounded f32 pose SSA.
No renderer-specific model names or authored keyframes. Unknown fields/calls/control
flow fail closed. Native method pre/post witnesses verify every observed pose bit.
"""
import argparse,json,pathlib,hashlib,struct,subprocess,re,functools,collections
P=argparse.ArgumentParser();P.add_argument('source',type=pathlib.Path);P.add_argument('native_sine_table',type=pathlib.Path);P.add_argument('out',type=pathlib.Path);a=P.parse_args();a.out.mkdir(parents=True,exist_ok=True)
J=lambda p:json.loads(p.read_text());sha=lambda b:hashlib.sha256(b).hexdigest();F=lambda x:struct.unpack('<f',struct.pack('<I',x&0xffffffff))[0];B=lambda x:struct.unpack('<I',struct.pack('<f',x))[0];f=lambda x:F(B(x));need=lambda ok,msg:None if ok else (_ for _ in ()).throw(ValueError(msg))
sinbytes=a.native_sine_table.read_bytes();need(len(sinbytes)==65536*4,'native sine LUT size');sine=struct.unpack('<65536f',sinbytes)
rows=J(a.source/'actual-source-entity-frames.json');sourceClasses={};hierarchy={}
for r in rows:
 for p in r['actualSourceModelPrograms']:
  cs=p['sourceOriginalModelClassResources'];names=[]
  for c in cs:
   n=c['sourceClass'];h=c['sourceClassResourceSha256'];file=a.source/'classes'/(h+'.class');need(sha(file.read_bytes())==h,'source class resource provenance');sourceClasses[n]=(h,file);names.append(n)
  hierarchy[p['nativeModelClass']]=names
@functools.lru_cache(None)
def methods(n):
 h,p=sourceClasses[n];out=subprocess.run(['javap','-p','-s','-c',str(p)],check=True,text=True,capture_output=True).stdout
 meth={};name=desc=None
 for l in out.splitlines():
  if l.startswith('  ')and not l.startswith('   ') and '('in l and l.strip().endswith(';'):
   name=l.split('(')[0].split()[-1];desc=None
  elif l.strip().startswith('descriptor:') and name:
   desc=l.strip().split()[1];meth[(name,desc)]=[]
  elif name and not desc:continue
  else:
   m=re.match(r'^\s+(\d+):\s+(\w+)\s*(.*?)\s*(?://\s*(.*))?$',l)
   if m and name and desc:meth[(name,desc)].append((m[2],m[3].strip(),m[4]or''))
 return meth
def resolve(model,name,desc):
 for n in hierarchy.get(model,[]):
  code=methods(n).get((name,desc))
  if code:return n,code
 raise ValueError('missing original method '+name+desc)
def field(v):return v.removeprefix('Field ').split(':')[0].split('.')[-1]
def paths(model):
 out={}
 for name in ('headParts','bodyParts'):
  owner,code=resolve(model,name,'()Ljava/lang/Iterable;');need(len(code)>=4 and code[-1][0]=='areturn' and code[-2][0]=='invokestatic' and code[-2][2].startswith('Method com/google/common/collect/ImmutableList.of:'),'unsupported original model part iterable construction')
  prefix=code[:-2];need(len(prefix)%2==0,'part-list sequence')
  for i in range(0,len(prefix),2):
   x,y=prefix[i:i+2];need(x[0]=='aload_0' and y[0]=='getfield' and y[2].endswith('Lnet/minecraft/client/model/geom/ModelPart;'),'nontrivial original part list binding')
   fld=field(y[2]);need(fld not in out,'duplicate original part field');out[fld]=[name+'/'+str(i//2),owner]
 return out
fields=('x','y','z','xRot','yRot','zRot','xScale','yScale','zScale')
def lower(model,name,arity):
 desc='(Lnet/minecraft/world/entity/Entity;'+'F'*arity+')V';owner,code=resolve(model,name,desc);parts=paths(model) if any(x[0]=='getfield'for x in code) else {};stack=[];ops=[]
 def emit(op,*inputs):
  ops.append([op,*inputs]);return len(ops)-1
 def popf():
  x=stack.pop();need(isinstance(x,int),'expected f32 original stack value');return x
 for op,arg,detail in code:
  if op=='aload_0':stack.append(('this',))
  elif op.startswith('fload'):
   slot=int(op[-1])if op[-1].isdigit()and '_'in op else int(arg);need(2<=slot<2+arity,'unexpected source float local');stack.append(emit('arg',slot-2))
  elif op in ('ldc','ldc_w'):
   need(detail.startswith('float '),'unsupported source literal '+detail);stack.append(emit('const',B(float(detail.removeprefix('float ').rstrip('f')))))
  elif op.startswith('fconst_'):stack.append(emit('const',B(float(op[-1]))))
  elif op=='getfield':
   obj=stack.pop();fld=field(detail)
   if obj==('this',) and detail.endswith('Lnet/minecraft/client/model/geom/ModelPart;'):need(fld in parts,'unbound original ModelPart field');stack.append(('part',parts[fld][0]))
   elif isinstance(obj,tuple)and obj[0]=='part'and detail.endswith(':F')and fld in fields:stack.append(emit('get',obj[1],fields.index(fld)))
   else:raise ValueError('unsupported source getfield '+detail)
  elif op=='putfield':
   val=popf();obj=stack.pop();fld=field(detail);need(isinstance(obj,tuple)and obj[0]=='part' and detail.endswith(':F')and fld in fields,'unsupported source putfield '+detail);emit('set',obj[1],fields.index(fld),val)
  elif op in ('fadd','fsub','fmul','fdiv'):
   y=popf();x=popf();stack.append(emit(op[1:],x,y))
  elif op=='fneg':stack.append(emit('neg',popf()))
  elif op=='invokestatic' and detail in ('Method net/minecraft/util/Mth.cos:(F)F','Method net/minecraft/util/Mth.sin:(F)F'):stack.append(emit(detail.split('.')[-1].split(':')[0],popf()))
  elif op=='return':need(not stack,'nonempty original operand stack at return')
  else:raise ValueError('unsupported native instruction '+op+' '+detail)
 need(code[-1][0]=='return','nonterminal original source method')
 return {'owner':owner,'classSHA256':sourceClasses[owner][0],'method':name,'descriptor':desc,'nativePartBindings':parts,'operations':ops}
def evalprog(pr,args,state):
 poses={p['path']:list(p['poseBits'])for p in state['sourceActualPartPoseState']};v=[]
 for op,*x in pr['operations']:
  if op=='arg':r=F(args[x[0]])
  elif op=='const':r=F(x[0])
  elif op=='get':r=F(poses[x[0]][x[1]])
  elif op=='set':poses[x[0]][x[1]]=B(v[x[2]]);r=None
  elif op=='neg':r=f(-v[x[0]])
  elif op in ('sin','cos'):
   q=f(v[x[0]]*f(10430.378));q=f(q+16384.)if op=='cos' else q;r=sine[int(q)&65535]
  else:
   u,w=(v[i]for i in x);r=f({'add':lambda:u+w,'sub':lambda:u-w,'mul':lambda:u*w,'div':lambda:u/w}[op]())
  v.append(r)
 return poses
programs={};obs=[];refused={};transformWitnesses=[]
for row in rows:
 for e in row['actualOriginalSourceModelAnimationCalls']:
  model=e['actualOriginalModelClass'];name=e['originalNativeMethod'];args=e['actualSourceMethodArgumentF32Bits'];key=(model,name,len(args));status={'model':model,'method':name,'sourceFrame':row['sourceFrame'],'sourceUUID':row['sourceUUID'],'rawArgumentF32Bits':args}
  try:
   if key not in programs:
    programs[key]=lower(*key)
   pr=programs[key];pre=e['actualSourcePreMethodNativeModelState'];post=e['actualSourcePostMethodNativeModelState'];got=evalprog(pr,args,pre);expected={x['path']:x['poseBits']for x in post['sourceActualPartPoseState']}
   need(got.keys()==expected.keys(),'source path lifecycle mismatch')
   mismatches=[(p,i,x&0xffffffff,y&0xffffffff)for p in got for i,(x,y)in enumerate(zip(got[p],expected[p]))if x&0xffffffff!=y&0xffffffff]
   need(not mismatches,'source f32 pose mismatch '+str(mismatches[:3]))
   need(pre['sourceActualModelPrimitiveState']==post['sourceActualModelPrimitiveState'],'native model primitive writes not lowered')
   need({x['path']:(x['visible'],x['skipDraw'])for x in pre['sourceActualPartPoseState']}=={x['path']:(x['visible'],x['skipDraw'])for x in post['sourceActualPartPoseState']},'native source visibility writes not lowered')
   status.update(admitted=True,posedFloatBits=sum(map(len,expected.values())))
   # Native immutable rest geometry + source raw method arguments: do not need
   # the actual source frame's dynamic output poses if writes reset all motion.
   if name=='setupAnim':
    matching=[x for x in row['actualSourceModelPrograms']if x.get('actualSourceModelAnimationIdentity')==e['sourceActualModelAnimationIdentity']]
    if len(matching)==1:
     h=matching[0]['sourceImmutableGeometryProgramSha256'];fp=a.source/'model-programs'/(h+'.json');rest=J(fp)
     if all((x&0xffffffff)==B(1.)for q in pre['sourceActualPartPoseState']for x in q['poseBits'][6:]):
      pose=[{'path':q['path'],'poseBits':q['initialSourcePartPoseF32Bits']+[B(1.)]*3}for q in rest['nativeStaticPartGeometry']]
      fromRest=evalprog(pr,args,{'sourceActualPartPoseState':pose})
      if fromRest.keys()==expected.keys() and all((x&0xffffffff)==(y&0xffffffff)for k in fromRest for x,y in zip(fromRest[k],expected[k])):
       status.update(immutableRestOnlyExact=True,immutableRestModelSHA256=h,immutableRestExactFloatBits=sum(map(len,expected.values())))
       for p in matching[0]['actualPostRenderSourcePartPoses']:
        path=p['path'];actualPose=p['sourcePostRenderPoseF32Bits']
        if path in fromRest and all((x&0xffffffff)==(y&0xffffffff)for x,y in zip(fromRest[path],actualPose)):
         transformWitnesses.append({'sourceFrame':row['sourceFrame'],'sourceUUID':row['sourceUUID'],'model':model,'path':path,'sourceProgramSHA256':h,'calculatedPoseBits':fromRest[path],'nativeOriginalLocalMatrixBits':p['nativeLocalTransformF32Bits'],'nativeOriginalNormalMatrixBits':p['nativeLocalNormalF32Bits']})
  except Exception as ex:
   refused[str(key)]=str(ex);status.update(admitted=False,reason=str(ex))
  obs.append(status)
admitted={tuple([e['model'],e['method'],len(e['rawArgumentF32Bits'])])for e in obs if e['admitted']}
# Require every observed native invocation of a program to pass; a single failure revokes.
admitted-={tuple([e['model'],e['method'],len(e['rawArgumentF32Bits'])])for e in obs if not e['admitted']}
programs={str(k):v for k,v in programs.items()if k in admitted}
for e in obs:
 if e['admitted'] and (e['model'],e['method'],len(e['rawArgumentF32Bits']))not in admitted:e['admitted']=False;e['reason']='program revoked after another actual native invocation failed'
proof={'scope':'Original source class-resource pure f32 model pose SSA, no source output keyframes. Native actual method raw arguments; pre-pose and exact source native sine LUT. Unknown dynamic calls refused.','nativeSineTableSHA256':sha(sinbytes),'programs':programs,'observations':obs,'refusedPrograms':refused,'admittedCalls':sum(e['admitted']for e in obs),'totalCalls':len(obs),'immutableRestOnlyExactSetupCalls':sum(e.get('immutableRestOnlyExact',False) and e['admitted']for e in obs),'immutableRestOnlyExactFloatBits':sum(e.get('immutableRestExactFloatBits',0)for e in obs if e['admitted']),'admittedPoseFloatBits':sum(e.get('posedFloatBits',0)for e in obs if e['admitted'])}
(a.out/'entity-local-transform-witnesses.json').write_text(json.dumps(transformWitnesses,indent=2));(a.out/'entity-animation-ssa-proof.json').write_text(json.dumps(proof,indent=2));print({k:v for k,v in proof.items()if k not in ('programs','observations')})
