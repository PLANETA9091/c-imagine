#!/usr/bin/env python3
"""Original actual renderer virtual getBob -> raw native primitive field scalar SSA.
No species/model-specific animation curve; use exact native class instructions.
Only source-visible bounded pure float/int operations admitted, unknown calls refuse.
"""
import argparse,pathlib,json,hashlib,struct,subprocess,re,functools,collections
P=argparse.ArgumentParser();P.add_argument('source',type=pathlib.Path);P.add_argument('native_sine_table',type=pathlib.Path);P.add_argument('out',type=pathlib.Path);a=P.parse_args();a.out.mkdir(parents=True,exist_ok=True)
J=lambda p:json.loads(p.read_text());sha=lambda b:hashlib.sha256(b).hexdigest();F=lambda x:struct.unpack('<f',struct.pack('<I',x&0xffffffff))[0];B=lambda x:struct.unpack('<I',struct.pack('<f',x))[0];f=lambda x:F(B(x));need=lambda ok,msg:None if ok else (_ for _ in ()).throw(ValueError(msg))
sinbytes=a.native_sine_table.read_bytes();assert len(sinbytes)==65536*4;sine=struct.unpack('<65536f',sinbytes)
rows=J(a.source/'actual-source-entity-frames.json');sourceClasses={}
for r in rows:
 for c in r['sourceOriginalRendererClassResources']:
  n=c['sourceClass'];h=c['sourceClassResourceSha256'];file=a.source/'classes'/(h+'.class');need(sha(file.read_bytes())==h,'source renderer resource digest mismatch');sourceClasses[n]=(h,file)
@functools.lru_cache(None)
def methods(n):
 h,p=sourceClasses[n];out=subprocess.run(['javap','-p','-s','-c',str(p)],check=True,text=True,capture_output=True).stdout
 meth={};name=desc=None
 for l in out.splitlines():
  if l.startswith('  ')and not l.startswith('   ') and '('in l and l.strip().endswith(';'):
   name=l.split('(')[0].split()[-1];desc=None
  elif l.strip().startswith('descriptor:') and name:desc=l.strip().split()[1];meth[(name,desc)]=[]
  elif name and not desc:continue
  else:
   m=re.match(r'^\s+(\d+):\s+(\w+)\s*(.*?)\s*(?://\s*(.*))?$',l)
   if m and name and desc:meth[(name,desc)].append((m[2],m[3].strip(),m[4]or''))
 return meth
def resolve(row,desc):
 for c in row['sourceOriginalRendererClassResources']:
  n=c['sourceClass'];code=methods(n).get(('getBob',desc))
  if code:return n,code
 raise ValueError('missing original living renderer getBob')
def fieldBinding(row,detail):
 q=detail.removeprefix('Field ');left,typ=q.rsplit(':',1);owner,name=left.rsplit('.',1);owner=owner.replace('/','.')
 need(typ in ('I','F'),'unsupported original renderer native field type')
 keys=row['sourceNativeEntityPrimitiveStateFields']
 key=owner+'.'+name
 if key not in keys:
  matches=[k for k in keys if k.rsplit('.',1)[-1]==name];need(len(matches)==1,'ambiguous original inherited native field');key=matches[0]
 need(isinstance(keys[key],int) and not isinstance(keys[key],bool),'nonprimitive native raw field')
 return key,typ
def compileBob(row):
 desc='(Lnet/minecraft/world/entity/LivingEntity;F)F';owner,code=resolve(row,desc);bridge=None
 # Exact compiler bridge shape, source entity cast membership and virtual target are attested.
 if len(code)==6 and [x[0]for x in code]==['aload_0','aload_1','checkcast','fload_2','invokevirtual','freturn']:
  k=code[2][2].removeprefix('class ').replace('/','.')
  need(any(x['sourceClass']==k for x in row['sourceOriginalEntityClassResources']),'source renderer generic bridge cast mismatch')
  d=code[4][2].removeprefix('Method ');need(d.startswith('getBob:'),'unknown native virtual bridge')
  bridge={'owner':owner,'classSHA256':sourceClasses[owner][0],'typedDescriptor':d.split(':',1)[1]}
  desc=bridge['typedDescriptor'];owner,code=resolve(row,desc)
 stack=[];ops=[];locals={}
 def emit(op,*v):ops.append([op,*v]);return len(ops)-1
 def pop():
  v=stack.pop();need(isinstance(v,int),'expected native source scalar');return v
 result=None
 for op,arg,d in code:
  if op=='aload_1':stack.append(('entity',))
  elif op=='getfield':
   obj=stack.pop();need(obj==('entity',),'unsupported source getfield receiver')
   key,typ=fieldBinding(row,d);stack.append(emit('rawField'+typ,key))
  elif op=='i2f':stack.append(emit('i2f',pop()))
  elif op.startswith('fload'):
   slot=int(op[-1])if '_'in op else int(arg);stack.append(emit('partial')if slot==2 else locals[slot])
  elif op.startswith('fstore'):
   slot=int(op[-1])if '_'in op else int(arg);locals[slot]=pop()
  elif op.startswith('fconst_'):stack.append(emit('const',B(float(op[-1]))))
  elif op in ('ldc','ldc_w'):
   need(d.startswith('float '),'unsupported native literal');stack.append(emit('const',B(float(d.removeprefix('float ').rstrip('f')))))
  elif op in ('fadd','fsub','fmul','fdiv'):
   y=pop();x=pop();stack.append(emit(op[1:],x,y))
  elif op=='fneg':stack.append(emit('neg',pop()))
  elif op=='invokestatic'and d=='Method net/minecraft/util/Mth.lerp:(FFF)F':
   b=pop();a=pop();t=pop();d0=emit('sub',b,a);s0=emit('mul',t,d0);stack.append(emit('add',a,s0))
  elif op=='invokestatic'and d in ('Method net/minecraft/util/Mth.sin:(F)F','Method net/minecraft/util/Mth.cos:(F)F'):stack.append(emit(d.split('.')[-1].split(':')[0],pop()))
  elif op=='freturn':result=pop();need(not stack,'native return stack mismatch')
  else:raise ValueError('unsupported actual source renderer scalar '+op+' '+d)
 need(result is not None,'source result absent')
 return {'owner':owner,'originalClassSHA256':sourceClasses[owner][0],'method':'getBob','descriptor':desc,'bridge':bridge,'operations':ops,'result':result}
def evaluate(pr,row):
 v=[];raw=row['sourceNativeEntityPrimitiveStateFields']
 for op,*x in pr['operations']:
  if op=='partial':r=F(row['sourcePartialBits'])
  elif op=='const':r=F(x[0])
  elif op=='rawFieldI':r=int(raw[x[0]])
  elif op=='rawFieldF':r=F(raw[x[0]])
  elif op=='i2f':r=f(float(v[x[0]]))
  elif op=='neg':r=f(-v[x[0]])
  elif op in ('sin','cos'):
   q=f(v[x[0]]*f(10430.378));q=f(q+16384.)if op=='cos'else q;r=sine[int(q)&65535]
  else:
   u,w=(v[k]for k in x);r=f({'add':lambda:u+w,'sub':lambda:u-w,'mul':lambda:u*w,'div':lambda:u/w}[op]())
  v.append(r)
 return B(v[pr['result']])
programs={};witnesses=[]
for row in rows:
 for call in row['actualOriginalSourceModelAnimationCalls']:
  if call['originalNativeMethod']!='setupAnim':continue
  model=row['actualNativeRendererClass'];status={'sourceFrame':row['sourceFrame'],'sourceUUID':row['sourceUUID'],'renderer':model}
  try:
   if model not in programs:programs[model]=compileBob(row)
   actual=evaluate(programs[model],row);expected=call['actualSourceMethodArgumentF32Bits'][2]&0xffffffff;need(actual==expected,'actual source original renderer getBob output mismatch')
   status.update(admitted=True,actualCalculatedBits=actual,sourceRawFieldKeys=sorted({x[1]for x in programs[model]['operations']if x[0].startswith('rawField')}))
  except Exception as e:status.update(admitted=False,reason=str(e))
  witnesses.append(status)
admitted={x['renderer']for x in witnesses if x['admitted']}-{x['renderer']for x in witnesses if not x['admitted']}
programs={k:v for k,v in programs.items()if k in admitted}
for w in witnesses:
 if w['admitted']and w['renderer']not in admitted:w['admitted']=False;w['reason']='renderer program revoked after another invocation failed'
proof={'scope':'Actual source original renderer native getBob virtual method pure scalar from original primitive source entity fields and raw partial; native original source model setupAnim bob arg is oracle only, not wire. Unknown renderers explicitly refused.','nativeSineSHA256':sha(sinbytes),'programs':programs,'witnesses':witnesses,'admitted':sum(x['admitted']for x in witnesses),'total':len(witnesses)}
(a.out/'native-renderer-bob-ssa-proof.json').write_text(json.dumps(proof,indent=2));print({k:v for k,v in proof.items()if k not in ('programs','witnesses')})
