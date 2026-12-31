#!/usr/bin/env python3
"""Lower exact source method bytecode for identity local model + native lerp root.
Source catalogue/admission only; no actual native Create live scene captured.
A generic opcode pattern is admitted; all nontrivial virtual paths remain explicit.
"""
import argparse,json,hashlib,zipfile,subprocess,re,pathlib,io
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
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('create',type=pathlib.Path);p.add_argument('native',type=pathlib.Path);p.add_argument('source_graphs',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--native-axis-proof',type=pathlib.Path);p.add_argument('--angle-proof',type=pathlib.Path);p.add_argument('--native-ordered-proof',type=pathlib.Path);a=p.parse_args()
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
  # This is exact source resource provenance for the generic typed operator
  # chain. No nested custom source execution admitted from approximate proof.
  nested={}
  for fn in z.namelist():
   if not fn.endswith('.jar'):continue
   with zipfile.ZipFile(io.BytesIO(z.read(fn))) as q:
    for klass in ('dev/engine_room/flywheel/lib/transform/Translate.class','dev/engine_room/flywheel/lib/transform/Rotate.class','dev/engine_room/flywheel/lib/transform/PoseTransformStack.class','net/createmod/catnip/math/AngleHelper.class'):
     if klass in q.namelist():nested[klass]=sha(q.read(klass))
  axis_ok=a.native_axis_proof and a.angle_proof and len(nested)==4
  if axis_ok:
   native_proof=json.loads(a.native_axis_proof.read_text());angle_proof=json.loads(a.angle_proof.read_text())
   axis_ok=(native_proof.get('actualOriginalNativeMatrixWordsExact')==600150 and native_proof.get('nativeJomlFma') is False and native_proof.get('nativeJomlFastMath') is False and angle_proof.get('quantizedIntegerExact')==200000 and angle_proof.get('quantizedEdgeExact')==1350)
  ordered_ok=axis_ok and a.native_ordered_proof
  if ordered_ok:
   p0=json.loads(a.native_ordered_proof.read_text())
   ordered_ok=(p0.get('actualOriginalNativeMatrixWordsExact')==600300 and p0.get('nativeJomlFma') is False and p0.get('nativeJomlFastMath') is False)
  rows=[]
  for file in sorted(x for x in z.namelist() if x.endswith('ContraptionEntity.class') and x.startswith('com/simibubi/create/')):
   c=file[:-6].replace('/','.');b=z.read(file);s=javap(a.create,c);r={'nativeEntityClass':c,'originalClassSHA256':sha(b),'sourceClassResource':'authorized local exact original mod jar','actualNativeSceneDraw':False}
   try:
    code=method_code(s,'void applyLocalTransforms(com.mojang.blaze3d.vertex.PoseStack, float)')
    r['sourceOpcodeSequence']=ops(code)
    if ops(code)==['return']:
     r['program']='NATIVE_ROOT_LERP_LOCAL_IDENTITY';r['rawSourceInputs']=['source native xOld/yOld/zOld f64','source native getX/Y/Z f64','original source float partial'];r['rendererAdmission']='source-only candidate; needs original native scene source/clock/draw receipt, topology/material and backend binding'
    elif axis_ok and ops(code)==['aload_0','fload_2','invokevirtual','fstore_3','aload_0','invokevirtual','astore','aload_1','invokestatic','aload_0','invokevirtual','invokevirtual','pop','aload','ifnull','aload_1','invokestatic','invokevirtual','checkcast','fload_3','aload','invokevirtual','checkcast','invokevirtual','pop','return'] and all(member(code,k)==count for k,count in (('Method getAngle:(F)F',1),('Method getRotationAxis:()',1),('TransformStack.of:',2),('Method getId:()I',1),('PoseTransformStack.nudge:',1),('PoseTransformStack.center:',1),('PoseTransformStack.rotateDegrees:',1),('PoseTransformStack.uncenter:',1))):
     diff=method_code(s,'float getAngle(float)');axis=method_code(s,'Direction$Axis getRotationAxis()')
     require(ops(diff)==['fload_1','fconst_1','fcmpl','ifne','aload_0','getfield','goto','fload_1','f2d','aload_0','getfield','f2d','aload_0','getfield','f2d','invokestatic','freturn'],'native angle opcode sequence changed')
     require(member(diff,'Field angle:F')==2 and member(diff,'Field prevAngle:F')==1 and member(diff,'AngleHelper.angleLerp:(DDD)F')==1,'native angle source fields changed')
     require(ops(axis)==['aload_0','getfield','areturn'] and member(axis,'Field rotationAxis:')==1,'native axis source getfield changed')
     r['program']='NATIVE_ROOT_LERP_TYPED_NUDGE_CENTER_AXIS_UNCENTER';r['rawSourceInputs']=['source native xOld/yOld/zOld f64','source native getX/Y/Z f64','original source float partial','original source runtime entity id',c+'.prevAngle:F',c+'.angle:F',c+'.rotationAxis:enum/null']
     r['rendererAdmission']='source-only candidate; exact current/quantized angle domain; original native runtime renderer graph, source backend/plottable geometry plus device sine and source pixel/clock proof still required'
     r['sourceAngleInputRule']='native raw unmodified multiples 1/128 degree, |a|<=65536, partial0 or >=2^-24; exact partial1 current special branch'
    elif ordered_ok and ops(code)==['aload_0','invokevirtual','fstore_3','aload_0','fload_2','invokevirtual','fstore','aload_0','fload_2','invokevirtual','fstore','aload_1','ldc_w','fconst_0','ldc_w','invokevirtual','aload_0','invokevirtual','astore','aload','instanceof','ifeq','aload_0','aload_1','fload_2','aload','invokevirtual','goto','aload','instanceof','ifeq','aload','invokevirtual','instanceof','ifeq','aload_0','aload_1','fload_2','aload','invokevirtual','invokevirtual','goto','aload_0','aload_1','fload_2','aload','invokevirtual','aload_1','invokestatic','aload_0','invokevirtual','invokevirtual','checkcast','invokevirtual','checkcast','fload','invokevirtual','checkcast','fload','invokevirtual','checkcast','fload_3','invokevirtual','checkcast','invokevirtual','pop','return'] and all(member(code,k)==count for k,count in (('Method getInitialYaw:()F',1),('Method getViewYRot:(F)F',1),('Method getViewXRot:(F)F',1),('PoseStack.translate:(FFF)',1),('Method repositionOnCart:',2),('Method repositionOnContraption:',1),('PoseTransformStack.nudge:',1),('PoseTransformStack.center:',1),('PoseTransformStack.rotateYDegrees:',2),('PoseTransformStack.rotateZDegrees:',1),('PoseTransformStack.uncenter:',1))):
     y=method_code(s,'float getViewYRot(float)');x=method_code(s,'float getViewXRot(float)');init=method_code(s,'float getInitialYaw()');present=method_code(s,'boolean isInitialOrientationPresent()')
     common=['fload_1','fconst_1','fcmpl','ifne','aload_0','getfield','goto','fload_1','f2d','aload_0','getfield','f2d','aload_0','getfield','f2d','invokestatic']
     require(ops(y)==common+['fneg','freturn'] and ops(x)==common+['freturn'],'native ordered angle source op changed')
     require(member(y,'Field yaw:F')==2 and member(y,'Field prevYaw:F')==1 and member(x,'Field pitch:F')==2 and member(x,'Field prevPitch:F')==1 and member(x,'AngleHelper.angleLerp:(DDD)F')==1 and member(y,'AngleHelper.angleLerp:(DDD)F')==1,'native ordered source field changed')
     require(member(init,'Field INITIAL_ORIENTATION:')==1 and member(init,'Direction.SOUTH:')==1 and member(init,'Direction.toYRot:()F')==1 and member(present,'Field INITIAL_ORIENTATION:')==1 and member(present,'Direction$Axis.isHorizontal:()Z')==1,'native orientation source accessor changed')
     r['program']='NATIVE_ROOT_LERP_TYPED_ORDERED_NO_RIDER';r['rawSourceInputs']=['source native xOld/yOld/zOld f64','source native getX/Y/Z f64','original source float partial','original source runtime entity id',c+'.prevYaw:F',c+'.yaw:F',c+'.prevPitch:F',c+'.pitch:F',c+'.INITIAL_ORIENTATION:synched accessor enum','original source vehicle explicitly absent'];r['rendererAdmission']='source-only explicit no-rider branch; dynamic minecart/nested contraption/source vehicle branches refused; actual draw, native device trig, clock and binding required'
    else:r['rendererAdmission']='REFUSED_NONTRIVIAL_VIRTUAL_LOCAL_TRANSFORMS' 
   except ValueError:r['rendererAdmission']='REFUSED_INHERITED_OR_ABSTRACT_SOURCE_PATH_UNQUALIFIED'
   rows.append(r)
  graph=json.loads((a.source_graphs/'renderer-source-graph-catalog.json').read_text())
  qualified=[x for x in graph['renderers'] if x['entityId'].startswith('create:') and 'contraption' in x['entityId']]
  rep={'scope':'Exact original native source bytecode pattern catalogue, actual renderer registration graph. Not native Create scene draw or GPU acceptance. No per-mod curve or physics endpoints substituted.',
       'nativeSetupClassSHA256':sha(z.read(matrix_cls.replace('.','/')+'.class')),'nativeMathClassSHA256':sha(n.read('net/minecraft/util/Mth.class')),'nativeTranslateRootBytecode':root,'nativeLerpBytecode':math,'actualRegisteredSourceContraptionRenderers':qualified,'rows':rows,
       'nestedOriginalSourceClassSHA256':nested,'actualSourceDraws':0,'rawClientProgramCount':sum('program'in r for r in rows)}
  a.out.write_text(json.dumps(rep,indent=2)+'\n');print(json.dumps({'programs':rep['rawClientProgramCount'],'sourceClasses':len(rows),'actualSourceDraws':0}))
if __name__=='__main__':main()
