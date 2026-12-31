#!/usr/bin/env python3
"""Build a source-generation shader/material command ABI from exact native
preprocessor + compiler/link receipts, not source final frame output.
Runtime GPU state and custom code assembly remain explicit unbound inputs.
"""
import argparse,pathlib,json,hashlib,collections
P=argparse.ArgumentParser(description=__doc__);P.add_argument('source_evidence',type=pathlib.Path);P.add_argument('out',type=pathlib.Path);a=P.parse_args();a.out.mkdir(parents=True,exist_ok=False);D=a.source_evidence
sha=lambda b:hashlib.sha256(b).hexdigest();canonical=lambda x:json.dumps(x,sort_keys=True,separators=(',',':')).encode();read=lambda p:json.loads(p.read_text())
summary=read(D/'pipeline-ir/summary.json');typed=read(D/'typed-ast-v1/proof.json');ast={x['sourceResource']:x for x in read(D/'typed-ast-v1/typed-ast-receipts.json')};programs=read(D/'pipeline-ir/native-program-bindings.json');posts=read(D/'pipeline-ir/native-post-graph.json');custom=read(D/'native-custom-source-component-receipt.json');customInventory=read(D/'pipeline-ir/custom-components-boundary.json');commands=read(D/'native-render-command-census-uniforms.json')
assert summary['glslangOriginalStageParseSuccess']==len(ast)==135 and typed['unclassifiedActualCompilerAstNodes']==0 and summary['linkedOriginalSourceProgramConfigs']==len(programs)and all(x['exactNativeStageLinkComplete'] for x in programs)
GL={'1406':('float',1),'1404':('int',1),'8b50':('float',2),'8b51':('float',3),'8b52':('float',4),'8b5c':('matrix4x4',16),'8b5e':('sampler2D',1)}
bindingChecks=0;uniformChecks=0;samplerChecks=0;typedProgramRows={};nameToProgram={}
for x in programs:
 vs,fs=ast[x['sourceVertex']],ast[x['sourceFragment']]
 samplers={y['name']:y for y in x['sourceSamplerBindings']};uniforms={y['name']:y for y in x['sourceUniformBindings']};binds=[];assert not set(samplers)&set(uniforms)
 for y in x['activeLinkedUniformReflection']:
  name=y['name'];ref=y['reflection'];g=ref['type'];assert g in GL,('unbound original active GLSL type',g);typ,arity=GL[g];size=int(ref['size']);assert size==1,'original unknown array boundary requires generic array binding'
  if typ=='sampler2D':assert name in samplers;samplerChecks+=1;binds.append({'name':name,'bindingKind':'sampler2D','sourceConfigFileBound':samplers[name]['fileBound'],'actualSourceGLType':g,'actualSourceStageMask':int(ref['stages'])})
  else:assert name in uniforms and (uniforms[name]['type'],uniforms[name]['count'])==(typ,arity);uniformChecks+=1;binds.append({'name':name,'bindingKind':'uniform','sourceType':typ,'componentCount':arity,'sourceDefaultSHA256':uniforms[name]['defaultValuesSHA256'],'actualSourceGLType':g,'actualSourceStageMask':int(ref['stages'])})
  bindingChecks+=1
 row={'schema':'original-source-shader-command-abi/v1','sourceConfigResource':x['sourceResource'],'sourceConfigSHA256':x['sourceSHA256'],'sourceVertexSHA256':vs['sourceSHA256'],'sourceFragmentSHA256':fs['sourceSHA256'],'nativePreprocessedStageHashes':[vs['nativePreprocessedSHA256'],fs['nativePreprocessedSHA256']],'typedOperationTreeHashes':[vs['structuralTypedTreeSHA256'],fs['structuralTypedTreeSHA256']],'activeOriginalBindingABI':binds,'sourceDeclaredAttributeNames':x['sourceAttributes'],'activeOriginalInputABI':x['activeLinkedInputs'],'activeOriginalOutputABI':x['activeLinkedOutputs'],'sourceConfiguredBlend':x['sourceBlend'],'runtimeProgramStateRequired':['active vertex attribute layout and instance state','actual original uniform/sampler texture resources','current blend/depth/stencil/cull/write-mask/raster state','native render target/depth attachments and draw order','actual runtime shader selection'], 'stockTargetCompilationUnbound':True}
 row['sourceProgramIdentity']=sha(canonical(row));typedProgramRows[x['sourceResource']]=row
 ns=x['sourceResource'].split('/')[1];folder='program'if '/shaders/program/'in x['sourceResource']else'core';name=pathlib.PurePosixPath(x['sourceResource']).stem
 nameToProgram[(ns,folder,name)]=row
operand=read(D/'native-shader-operand-flow.json');exactProgramConstructorBindings=[];unboundProgramConstructorBindings=[];autoPostNames=set()
for b in operand['actualExactOperandBindings']:
 value=b['actualSourceLiteralOrNativeResourceLocation']
 if b['originalTargetOwner'].endswith('/ShaderInstance')and b['originalTargetMethod']=='<init>':
  ns,name=value.split(':',1)if ':'in value else('minecraft',value);key=(ns,'core',name)
  (exactProgramConstructorBindings if key in nameToProgram else unboundProgramConstructorBindings).append(b)
 if b['sourceClass']=='net/minecraft/client/renderer/PostPass'and b['sourceMethod']=='process'and b['originalTargetOwner'].endswith('/EffectInstance')and b['originalTargetMethod']=='safeGetUniform':autoPostNames.add(value)
postRows=[];postPassChecks=0;postAuxChecks=0;postDepthReads=0;postSamplerChecks=0
for post in posts:
 targets={x if isinstance(x,str)else x['name']for x in post['sourceTargets']}|{'minecraft:main'};written=set();externalReads=set();passes=[]
 def checkRead(target):
  assert target in targets,('unknown actual original post target',target)
  if target not in written:externalReads.add(target)
 for p in post['orderedSourcePasses']:
  name=p['programName'];ns,name=name.split(':',1)if ':'in name else('minecraft',name);prog=nameToProgram[(ns,'program',name)];inp=p['inputTarget'];out=p['outputTarget'];assert out in targets;checkRead(inp)
  activeSamplers={b['name']for b in prog['activeOriginalBindingABI']if b['bindingKind']=='sampler2D'};activeUniforms={b['name']for b in prog['activeOriginalBindingABI']if b['bindingKind']=='uniform'}
  samplerAttachments={'DiffuseSampler':{'kind':'color_target','sourceTarget':inp}};aux=[]
  for b in p['auxiliaryTargets']:
   nm=b['name'];rid=b['id'];depth=rid.endswith(':depth');target=rid.removesuffix(':depth')if depth else rid;assert target in targets,('actual original aux external texture path not admitted',target);checkRead(target);assert nm not in samplerAttachments;kind='depth_target'if depth else'color_target';samplerAttachments[nm]={'kind':kind,'sourceTarget':target};aux.append({'sampler':nm,'kind':kind,'sourceTarget':target});postAuxChecks+=1;postDepthReads+=int(depth)
  assert activeSamplers==set(samplerAttachments),(post['sourceResource'],name,activeSamplers,samplerAttachments)
  assert set(p['uniformOverrideNames'])<=activeUniforms,(name,p['uniformOverrideNames'],activeUniforms)
  postSamplerChecks+=len(activeSamplers);postPassChecks+=1;written.add(out);passes.append({'ordinal':p['ordinal'],'sourceProgramIdentity':prog['sourceProgramIdentity'],'sourceProgramResource':prog['sourceConfigResource'],'samplerAttachments':samplerAttachments,'outputTarget':out,'sourceUniformOverrideNames':p['uniformOverrideNames'],'actualNativePostPassAutomaticUniformOperandNames':sorted(activeUniforms&autoPostNames),'otherActiveSourceUniformValueBindingsUnverified':sorted(activeUniforms-autoPostNames-set(p['uniformOverrideNames'])),'dynamicNativeTargetSizeAndProjectionRequired':True})
 postRows.append({'sourcePostChainResource':post['sourceResource'],'sourcePostChainSHA256':post['sourceSHA256'],'sourceTargets':sorted(targets),'sourceOrderedPasses':passes,'initialSourceTargetsRequired':sorted(externalReads),'actualSourceGpuRenderStateUnbound':True})
# Native custom component graph exact source identity + closure, no synthetic
# generated GL macro/struct sources or per-mod program whitelist.
customNodes={x['sourceResource']:x for x in custom['receipts']};inventory={x['sourceResource'].split('/')[1]+':'+x['sourceResource'].split('/',3)[3]:x for x in customInventory}
assert len(customNodes)==len(inventory)==custom['nativeCustomSourceParseSuccess'];edges=0
for id,x in customNodes.items():
 assert x['nativeSourceComponentParseComplete']and x['sourceSHA256']==inventory[id]['sourceSHA256']
 for child in x['orderedDirectNativeIncludeResources']:assert child in customNodes;edges+=1
assert edges==custom['nativeSourceImportEdges'];depthMemo={}
def depth(n,seen):
 assert n not in seen;seen=seen|{n}
 if n in depthMemo:return depthMemo[n]
 d=1+max([depth(c,seen)for c in customNodes[n]['orderedDirectNativeIncludeResources']]+[0]);depthMemo[n]=d;return d
maxDepth=max(depth(n,set())for n in customNodes)
# Actual source callsites with original active shader/texture ABI literal
# sightings. A literal in a method is not operand flow proof; explicit.
uniformNames={b['name']for x in typedProgramRows.values()for b in x['activeOriginalBindingABI']};callsiteRows=[]
for c in commands['sourceRenderCommandReceipts']:
 for m in c['directOriginalRenderBoundaryMethods']:
  hits=sorted(set(m['sourceResourceLiterals'])&uniformNames)
  if hits and set(m['cats'])&{'uniform_bind','sampler_texture_bind'}:callsiteRows.append({'sourceClass':c['sourceClass'],'sourceClassSHA256':c['sourceClassSHA256'],'sourceMethod':m['name'],'sourceDescriptor':m['descriptor'],'sourceObservedShaderUniformSymbolLiterals':hits,'actualOriginalDirectBoundaryCategories':m['cats'],'operandFlowNotProved':True})
result={'scope':'Static source-authenticated shader command ABI and ordered post pass graph. Exact original source linked active uniform/sampler types and source-config binding; dynamic source actual Java calls are presence/literal evidence, not executed draw/state or shader operand-flow claim. Stock target compilation, custom generated assembly and runtime source data remain unbound.','actualOriginalShaderPrograms':len(typedProgramRows),'typedOriginalShaderStages':len(ast),'actualOriginalTypedAstNodes':typed['actualOriginalCompilerAstNodes'],'typedOriginalOperationKinds':typed['distinctTypedOperationKinds'],'unclassifiedOriginalTypedAstNodes':typed['unclassifiedActualCompilerAstNodes'],'actualOriginalActiveBindingTypeChecks':bindingChecks,'actualOriginalUniformTypeCountChecks':uniformChecks,'actualOriginalSamplerTypeChecks':samplerChecks,'distinctOriginalActiveBindingNames':len(uniformNames),'actualOriginalPostPassProgramAndTargetChecks':postPassChecks,'actualOriginalPostAuxiliaryTargetChecks':postAuxChecks,'actualOriginalPostDepthTargetChecks':postDepthReads,'actualOriginalPostSamplerAttachmentChecks':postSamplerChecks,'actualOriginalCustomSourceComponents':len(customNodes),'actualOriginalCustomIncludeEdges':edges,'actualOriginalCustomSourceDepth':maxDepth,'actualOriginalCustomGeneratedAssemblyUnbound':True,'actualOriginalUniformLiteralDirectBoundaryMethods':len(callsiteRows),'actualOriginalDirectSourceOperandBindingChecks':operand['exactSourceOperandBindingChecks'],'actualOriginalDynamicUnboundSourceOperands':operand['dynamicUnboundSourceOperandBoundaries'],'actualOriginalCoreShaderConstructorConfigMatches':len(exactProgramConstructorBindings),'originalCoreShaderConstructorLiteralConfigUnbound':len(unboundProgramConstructorBindings),'actualOriginalNativePostAutomaticUniformOperandNames':sorted(autoPostNames),'runtimeSourceCommandIR':['begin_pass/target attachments','bind original typed program','bind source original resource sampler and uniform inputs','bind vertex/instance layout and raw state','set actual native blend/depth/stencil/raster/write-mask state','ordered draw or dispatch with original raw resources','end pass/blit/resolve'],'graphicsInvocations':0}
(a.out/'summary.json').write_text(json.dumps(result,indent=2));(a.out/'source-shader-command-abi.json').write_text(json.dumps(list(typedProgramRows.values()),indent=2));(a.out/'source-post-command-abi.json').write_text(json.dumps(postRows,indent=2));(a.out/'original-active-binding-literal-boundary-receipts.json').write_text(json.dumps(callsiteRows,indent=2));print(json.dumps(result,indent=2))
