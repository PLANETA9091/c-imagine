#!/usr/bin/env python3
"""Lower exact source method bytecode for identity local model + native lerp root.
Source catalogue/admission only; no actual native Create live scene captured.
A generic opcode pattern is admitted; all nontrivial virtual paths remain explicit.
"""
import argparse,json,hashlib,zipfile,subprocess,re,pathlib
def sha(x):return hashlib.sha256(x).hexdigest()
def require(ok,why):
 if not ok: raise ValueError(why)
def javap(jar,cls):return subprocess.check_output(['javap','-p','-c','-classpath',str(jar),cls],text=True)
def method_code(s,signature):
 # javap top-level signature has 2 leading spaces; isolate exact bytecode.
 lines=s.splitlines()
 starts=[i for i,l in enumerate(lines) if l.startswith('  ') and not l.startswith('   ') and signature in l]
 require(len(starts)==1,'ambiguous or missing source method '+signature)
 out=[]
 for l in lines[starts[0]+1:]:
  if l.startswith('  ') and not l.startswith('   '):break
  m=re.match(r'\s+\d+:\s+(\w+)(.*)',l)
  if m:out.append((m.group(1),m.group(2).strip()))
 return out
def ops(code):return [a for a,b in code]
def member(code,name):return sum(name in b for a,b in code)
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('create',type=pathlib.Path);p.add_argument('native',type=pathlib.Path);p.add_argument('source_graphs',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 with zipfile.ZipFile(a.create) as z,zipfile.ZipFile(a.native) as n:
  matrix_cls='com.simibubi.create.content.contraptions.render.ContraptionMatrices'
  mat=javap(a.create,matrix_cls)
  root=method_code(mat,'translateToEntity(org.joml.Matrix4f, net.minecraft.world.entity.Entity, float)')
  req=['fload_2','f2d','aload_1','getfield','aload_1','invokevirtual','invokestatic','dstore']
  require(ops(root)==req[:7]+['dstore_3']+req+req+['aload_0','dload_3','d2f','dload','d2f','dload','d2f','invokevirtual','pop','return'],'original translation bytecode differs')
  require(all(member(root,'Entity.'+x+'Old:D')==1 for x in 'xyz') and all(member(root,'Entity.get'+x+':()D')==1 for x in 'XYZ'),'native root operand access mismatch')
  require(member(root,'Mth.lerp:(DDD)D')==3 and member(root,'Matrix4f.setTranslation:(FFF)')==1,'native translation operator mismatch')
  math=method_code(javap(a.native,'net.minecraft.util.Mth'),'double lerp(double, double, double)')
  require(ops(math)==['dload_2','dload_0','dload','dload_2','dsub','dmul','dadd','dreturn'],'native lerp operation differs')
  setup=method_code(mat,'setup(com.mojang.blaze3d.vertex.PoseStack, com.simibubi.create.content.contraptions.AbstractContraptionEntity)')
  require(member(setup,'AbstractContraptionEntity.applyLocalTransforms:')==1 and member(setup,'Method translateToEntity:')==1,'native renderer setup differs')
  rows=[]
  for file in sorted(x for x in z.namelist() if x.endswith('ContraptionEntity.class') and x.startswith('com/simibubi/create/')):
   c=file[:-6].replace('/','.');b=z.read(file);s=javap(a.create,c);r={'nativeEntityClass':c,'originalClassSHA256':sha(b),'sourceClassResource':'authorized local exact original mod jar','actualNativeSceneDraw':False}
   try:
    code=method_code(s,'void applyLocalTransforms(com.mojang.blaze3d.vertex.PoseStack, float)')
    r['sourceOpcodeSequence']=ops(code)
    if ops(code)==['return']:
     r['program']='NATIVE_ROOT_LERP_LOCAL_IDENTITY';r['rawSourceInputs']=['source native xOld/yOld/zOld f64','source native getX/Y/Z f64','original source float partial'];r['rendererAdmission']='source-only candidate; needs original native scene source/clock/draw receipt, topology/material and backend binding'
    else:r['rendererAdmission']='REFUSED_NONTRIVIAL_VIRTUAL_LOCAL_TRANSFORMS'
   except ValueError:r['rendererAdmission']='REFUSED_INHERITED_OR_ABSTRACT_SOURCE_PATH_UNQUALIFIED'
   rows.append(r)
  graph=json.loads((a.source_graphs/'renderer-source-graph-catalog.json').read_text())
  qualified=[x for x in graph['renderers'] if x['entityId'].startswith('create:') and 'contraption' in x['entityId']]
  rep={'scope':'Exact original native source bytecode pattern catalogue, actual renderer registration graph. Not native Create scene draw or GPU acceptance. No per-mod curve or physics endpoints substituted.',
       'nativeSetupClassSHA256':sha(z.read(matrix_cls.replace('.','/')+'.class')),'nativeMathClassSHA256':sha(n.read('net/minecraft/util/Mth.class')),'nativeTranslateRootBytecode':root,'nativeLerpBytecode':math,'actualRegisteredSourceContraptionRenderers':qualified,'rows':rows,
       'actualSourceDraws':0,'rawClientProgramCount':sum('program'in r for r in rows)}
  a.out.write_text(json.dumps(rep,indent=2)+'\n');print(json.dumps({'programs':rep['rawClientProgramCount'],'sourceClasses':len(rows),'actualSourceDraws':0}))
if __name__=='__main__':main()
