#!/usr/bin/env python3
"""Qualify a source external-face callback when raw source material dispatch
is constant false for the complete admitted candidate palette and the two
source block identities differ. Relies on original class resource + control
flow, not a preselected visibility mask or mod/block ID in renderer code.
"""
import argparse,hashlib,json,re,subprocess,zipfile
from pathlib import Path
D=((0,-1,0),(0,1,0),(0,0,-1),(0,0,1),(-1,0,0),(1,0,0))
def sha(x):return hashlib.sha256(x).hexdigest()
def need(ok,msg):
 if not ok:raise ValueError(msg)

def callback_proof(jar,cls,expected_sha):
 with zipfile.ZipFile(jar)as z:b=z.read(cls.replace('.','/')+'.class')
 need(sha(b)==expected_sha,'actual original external callback class identity mismatch')
 text=subprocess.run(['javap','-p','-c','-classpath',str(jar),cls],capture_output=True,check=True,text=True).stdout
 section=text.split('boolean hidesNeighborFace(',1)[1].split('\n  public ',1)[0];ins={}
 for ln in section.splitlines():
  m=re.match(r'\s*(\d+):\s+(\S+)(.*)',ln)
  if m:ins[int(m[1])]=(m[2],m[3].strip())
 # Original source different-block identity branch avoids same-kind material
 # special cases. The reached path can return true only if raw material's
 # original skipRendering callback returns true.
 need(ins[0][0]=='aload_3' and ins[1][0]=='aload_0' and ins[2][0]=='invokevirtual' and 'BlockState.is:'in ins[2][1],'native source first block identity check')
 need(ins[5][0]=='aload' and ins[5][1]=='4' and ins[7][0]=='aload_0' and ins[8][0]=='invokevirtual' and 'BlockState.is:'in ins[8][1],'native source second block identity check')
 branch=next(i for i,v in ins.items() if v[0]=='if_icmpne');start=int(ins[branch][1]);reachable=sorted(i for i in ins if i>=start)
 ops=[ins[i][0]for i in reachable];expected=['aload_3','getstatic','invokevirtual','aload','invokevirtual','if_acmpne','aload_1','aload_2','invokestatic','aload','aload','invokevirtual','invokevirtual','ifeq','iconst_1','goto','iconst_0','ireturn']
 need(ops==expected,'unrecognized external callback path; refuse')
 need('getMaterial:'in ins[reachable[8]][1] and 'BlockState.skipRendering:'in ins[reachable[12]][1],'native source raw material skipRendering gate')
 zero=reachable[-2];ret=reachable[-1];need(int(ins[reachable[5]][1])==zero and int(ins[reachable[13]][1])==zero and int(ins[reachable[15]][1])==ret,'source false-return control flow')
 shape=text.split('VoxelShape getShape(',1)[1].split('\n  protected ',1)[0].split('\n  public ',1)[0]; shapeops=[m[1] for ln in shape.splitlines() if (m:=re.match(r'\s*\d+:\s+(\S+)',ln))];need(shapeops==['getstatic','aload_1','getstatic','invokevirtual','checkcast','invokevirtual','areturn'] and 'BlockState.getValue:' in shape and 'VoxelShaper.get:' in shape,'source outline callback not immutable source direction resource');return {'sourceShapeStaticDirectionalResourceCallback':True,'runtimeSourceClass':cls,'sourceClassSha256':expected_sha,'sourceDifferentBlockIdentityRawMaterialSkipFalseImpliesNoExternalHide':True,'nativeCallbackControlFlowInstructions':len(reachable)}

def main():
 a=argparse.ArgumentParser();a.add_argument('run',type=Path);a.add_argument('jar',type=Path);a.add_argument('out',type=Path);a.add_argument('--static-outline',type=Path,required=True);v=a.parse_args();phases=['baseline','first-material','second-material','neighbor-remove','diagonal-remove','restore'];bindings=[];pairs=[];contexts=[]
 for phase in phases:
  x=json.loads((v.run/(phase+'-raw-bindings.json')).read_bytes());bindings.extend(x['actualSourceRawStateMethodBindings']);pairs.extend(x['actualSourceRawMaterialSkipOracle']);contexts.append(json.loads((v.run/(phase+'-native-context.json')).read_bytes()))
 bystate={r['nativeStateId']:r for r in bindings};materials={r['materialNativeId']for r in pairs};material_callbacks={r['sourceCallback']['sourceClassResourceSha256']for r in pairs};need(len(material_callbacks)==1 and all(not r['nativeSkipRendering']for r in pairs),'unsupported material skip dispatch')
 # All native runtime material callback identities are exact one original
 # default class. Independently validate original source method is constant
 # false using actual runtime class bytes available in native source witness.
 need(all(r['sourceCallback']['declaringClass']=='net.minecraft.world.level.block.state.BlockBehaviour' for r in pairs),'unrecognized material default callback')
 physical=set(bystate);original_material_ids={r['materialNativeId']for r in pairs};need(all(any(r['materialNativeId']==m and r['otherNativeId']==s and r['direction']==d for r in pairs)for m in materials for s in physical for d in range(6)),'source raw material pair palette not closed')
 # Discover source callback family from actual native external-support block
 # resource, not source block identifiers. Actual panel material source rows
 # identify original native roots requiring a dynamic material operand.
 external_ids=set();
 for ctx in contexts:
  external_ids.update(r['sourceNativeId']for r in ctx['samples']if r.get('material')is not None)
 need(len(external_ids)==1,'mixed/unrecognized native external callback families')
 outline=(v.static_outline/'source-native-state-outline-face-full.u8').read_bytes();outline_proof=json.loads((v.static_outline/'proof.json').read_bytes());need(sha(outline)==outline_proof['sourceNativeRawStateMaskSha256'],'actual original static outline bank identity');proof=[]
 for s in sorted(external_ids):
  z=bystate[s];current=[r for r in bindings if r['nativeStateId']==s];mask=outline[s];need(mask&64 and all(r['actualSourceOutline']==r['emptyContextOutline'] and r['actualSourceOutline']['facesFullMask']==(mask&63) and r['shapeDispatch']['sourceClassResourceSha256']==z['runtimeBlockClassResourceSha256'] for r in current),'original current outline resource differs from static source bank');proof.append({'nativeStatePlusOne':s+1,'sourceImmutableOutlineFaceFullMask':mask&63,'sourceCurrentOutlineBindingControls':len(current),**callback_proof(v.jar,z['runtimeBlockClass'],z['runtimeBlockClassResourceSha256'])})
 result={'schema':'cim.native-source-external-material-hide-qualification.v1','sourceMaterialNativeStatesPlusOne':sorted(x+1 for x in materials),'sourcePhysicalNativeStatesPlusOne':sorted(x+1 for x in physical),'sourceMaterialCallbackClassSha256':sorted(material_callbacks),'sourceOriginalNativeMaterialSkipControls':len(pairs),'sourceOriginalMaterialSkipAllFalse':True,'sourceDifferentBlockCallbackPrograms':proof,'sourceSameBlockExternalHideNotAdmitted':True,'sourceSelectedWorldVisibilityTransported':False};v.out.write_text(json.dumps(result,indent=2));print(json.dumps(result))
if __name__=='__main__':main()
