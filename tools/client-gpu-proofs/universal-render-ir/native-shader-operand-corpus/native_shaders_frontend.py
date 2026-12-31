#!/usr/bin/env python3
"""Read authorized original shader resources, consume exact native CPU
preprocessing, classify glslang typed AST and link original pipeline configs.
No shader source or AST bytes written to receipts; no GPU/GL context.
"""
import argparse,pathlib,json,hashlib,zipfile,collections,re,subprocess
P=argparse.ArgumentParser(description=__doc__);P.add_argument('native_preprocess',type=pathlib.Path);P.add_argument('out',type=pathlib.Path);P.add_argument('jars',nargs='+',type=pathlib.Path);a=P.parse_args();a.out.mkdir(parents=True,exist_ok=False)
sha=lambda b:hashlib.sha256(b).hexdigest();resources={};duplicates=0
suffixes={'.vsh','.fsh','.vert','.frag','.comp','.geom','.glsl','.tes','.tcs'}
for p in a.jars:
 with zipfile.ZipFile(p)as z:
  for n in z.namelist():
   if n.startswith('assets/')and not n.endswith('/')and('/shaders/'in n or pathlib.PurePosixPath(n).suffix in suffixes):
    data=z.read(n)
    if n in resources:
     assert resources[n][1]==data,('ambiguous resource',n);duplicates+=1;continue
    resources[n]=(p.name,data)
native=json.loads((a.native_preprocess/'native-preprocess-receipt.json').read_text());nativeStage={r['sourceResource']:r for r in native['receipts']};assert native['sourceStages']==len(nativeStage)
operationPatterns={
'branch':r'^(?:Test condition|Branch:|Condition|true case|false case)','loop':r'^(?:Loop|Loop Condition|Loop Body|Loop Terminal|Branch: Break|Branch: Continue)',
'texture_sample':r'^(?:texture(?:Proj|Lod|Grad|Offset|Gather|Size|QueryLod|QueryLevels)?\b|texelFetch\b|sparseTexture\b)',
'index':r'^(?:direct index|indirect index|direct index for structure)',
'arithmetic':r'^(?:add|subtract|multiply|divide|mod|negative|vector-scale|matrix-scale|matrix-times|vector-times|matrix multiply|component-wise|Pre-Increment|Post-Increment|Pre-Decrement|Post-Decrement)',
'comparison':r'^(?:Compare |Negate conditional|logical |equal|not equal)',
'conversion':r'^(?:Convert |Construct |vector swizzle)',
'math_builtin':r'^(?:abs|sign|floor|ceil|fract|round|trunc|sqrt|inversesqrt|pow|exp|log|sin|cos|tan|atan|asin|acos|min|max|clamp|mix|step|smoothstep|length|distance|dot|cross|normalize|reflect|refract|fma|transpose|inverse|determinant)\b',
'derivative':r'^(?:dFdx|dFdy|fwidth)\b','call':r'^Function Call:','store':r'^(?:move second child|add second child|subtract second child|multiply second child|divide second child)',
'bitwise':r'^(?:bitwise|shift|and |or |xor |Complement)',
'kill':r'^(?:Branch: Kill|Branch: Discard)',
'function':r'^Function Definition:'
}
ops={k:re.compile(v,re.I)for k,v in operationPatterns.items()}
def execute(cmd):
 p=subprocess.run(cmd,capture_output=True,text=True,timeout=20);return p.returncode,p.stdout+p.stderr
def classify_ast(ast):
 c=collections.Counter();astNodes=0;types=collections.Counter();unknown=[]
 for l in ast.splitlines():
  m=re.match(r'^\d+:[\d?]+\s+(.*)',l)
  if not m:continue
  t=m[1].strip()
  if t.startswith("'")or t.startswith('Constant:')or t.startswith('Function Parameters:')or t.startswith('Linker Objects')or t.startswith('Sequence')or not t:continue
  astNodes+=1;found=[]
  for key,rx in ops.items():
   if rx.search(t):c[key]+=1;found.append(key)
  if not found: c['unclassified_ast_node']+=1
  if '( temp 'in t or '( global 'in t:
   typ=t.rsplit('(',1)[-1].rstrip(')');typ=' '.join(typ.split()[1:]);types[typ]+=1
 return dict(c),astNodes,dict(types)
def decls(text):
 text=re.sub(r'/\*.*?\*/|//[^\n]*','',text,flags=re.S)
 # Scan actual preprocessed native declarations; reflection below independently
 # identifies active sampler/uniform bindings after exact linked stage pair.
 out=[]
 for m in re.finditer(r'\b(uniform|in|out)\s+(?:(?:flat|smooth|centroid|noperspective|highp|mediump|lowp)\s+)*(\w+)\s+(\w+)\s*(\[[^\]]*\])?\s*;',text):
  out.append({'qualifier':m[1],'type':m[2],'name':m[3],'array':bool(m[4])})
 return out
stageRows=[];astCoverage=collections.Counter();astTyped=collections.Counter();failures=[]
for path,src in nativeStage.items():
 row={k:v for k,v in src.items()if k!='temporaryStageFile'};stage='vert'if path.endswith('.vsh')else'frag';row['stage']=stage
 if not src['nativePreprocessComplete']:failures.append(path);row['glslangParseComplete']=False;stageRows.append(row);continue
 tmp=a.native_preprocess/src['temporaryStageFile'];b=tmp.read_bytes();assert sha(b)==src['preprocessedSHA256'];rc,ast=execute(['glslangValidator','-i','-S',stage,str(tmp)]);row['glslangParseComplete']=rc==0
 if rc:row['parserDiagnosticSHA256']=sha(ast.encode());failures.append(path);stageRows.append(row);continue
 text=b.decode();category,nodes,types=classify_ast(ast);row['typedAstOperationCategoryCounts']=category;row['typedAstNodeCount']=nodes;row['typedExpressionCategoryCounts']=types;row['sourceDeclaredInterfaces']=decls(text);row['sourceBuiltinOutputBoundaries']=[v for v in ('gl_Position','gl_FragDepth','gl_FragCoord','gl_FrontFacing','gl_VertexID','gl_InstanceID','gl_ClipDistance','gl_SampleID','gl_PointSize')if re.search(r'\b'+v+r'\b',text)];astCoverage.update(category);astTyped.update(types);stageRows.append(row)
stageBy={x['sourceResource']:x for x in stageRows};configRows=[];postRows=[];configRefused=[];linked=0;activeUniforms=collections.Counter();blend=collections.Counter();boundaries=collections.Counter()
def stagepath(namespace,folder,name,suffix):
 # Native ShaderInstance/EffectInstance name is ResourceLocation default minecraft.
 if ':' in name:namespace,name=name.split(':',1)
 else:namespace='minecraft'
 return f'assets/{namespace}/shaders/{folder}/{name}{suffix}'
def reflect(out):
 groups={};group=None
 for l in out.splitlines():
  if l.endswith('reflection:'):group=l.removesuffix(' reflection:');groups[group]=[];continue
  if group and ': 'in l:
   name,data=l.split(': ',1);facts={}
   for t in data.split(', '):
    if ' 'in t:k,v=t.split(' ',1);facts[k]=v
   if 'type'in facts:groups[group].append({'name':name,'reflection':facts})
 return groups
for path,(jar,b) in resources.items():
 if not('/shaders/'in path and path.endswith('.json')) and not ('/shaders/post/'in path and path.endswith('.json')):continue
 cfg=json.loads(b);ns=path.split('/')[1];row={'sourceResource':path,'sourceArchive':jar,'sourceSHA256':sha(b)}
 if 'passes'in cfg:
  # Source native post chain graph, named render targets are runtime-bound.
  passes=[]
  for i,q in enumerate(cfg['passes']):
   passes.append({'ordinal':i,'programName':q.get('name'),'inputTarget':q.get('intarget'),'outputTarget':q.get('outtarget'),'auxiliaryTargets':[{k:v for k,v in x.items()if k in ('name','id','width','height','bilinear')}for x in q.get('auxtargets',[])],'uniformOverrideNames':[x.get('name')for x in q.get('uniforms',[])]})
  row.update({'sourceTargets':cfg.get('targets'),'orderedSourcePasses':passes,'runtimeRenderTargetsUnbound':True});postRows.append(row);continue
 if 'vertex'not in cfg or 'fragment'not in cfg:continue
 folder='program'if '/shaders/program/'in path else'core';v=stagepath(ns,folder,cfg['vertex'],'.vsh');f=stagepath(ns,folder,cfg['fragment'],'.fsh');row.update({'sourceVertex':v,'sourceFragment':f,'sourceAttributes':cfg.get('attributes',[]),'sourceSamplerBindings':[{'name':x.get('name'),'fileBound':bool(x.get('file'))}for x in cfg.get('samplers',[])],'sourceUniformBindings':[{'name':x.get('name'),'type':x.get('type'),'count':x.get('count'),'defaultValuesSHA256':sha(json.dumps(x.get('values'),separators=(',',':')).encode())}for x in cfg.get('uniforms',[])],'sourceBlend':cfg.get('blend'),'sourceBlendRuntimeOverrideUnbound':True,'sourceDepthCullWriteStateRequiresNativePipelineBinding':True})
 if cfg.get('blend'):blend.update([str(cfg['blend'].get('func','unspecified'))])
 else:blend.update(['config_unspecified'])
 if v not in nativeStage or f not in nativeStage:row['exactNativeStageLinkComplete']=False;row['refusal']='original source stage resource not in inventory';configRefused.append(path);configRows.append(row);continue
 if not stageBy[v]['glslangParseComplete']or not stageBy[f]['glslangParseComplete']:row['exactNativeStageLinkComplete']=False;row['refusal']='source stage parser incomplete';configRefused.append(path);configRows.append(row);continue
 rc,text=execute(['glslangValidator','-l','-q',str(a.native_preprocess/nativeStage[v]['temporaryStageFile']),str(a.native_preprocess/nativeStage[f]['temporaryStageFile'])]);row['exactNativeStageLinkComplete']=rc==0
 if rc:row['linkDiagnosticSHA256']=sha(text.encode());configRefused.append(path);configRows.append(row);continue
 refl=reflect(text);uni=refl.get('Uniform',[]);row['activeLinkedUniformReflection']=uni;row['activeLinkedInputs']=refl.get('Pipeline input',[]);row['activeLinkedOutputs']=refl.get('Pipeline output',[]);linked+=1
 cfgNames={q['name']for q in row['sourceUniformBindings']}|{q['name']for q in row['sourceSamplerBindings']};names={q['name']for q in uni};row['activeLinkedConfigMissingNames']=sorted(names-cfgNames);row['declaredConfigInactiveNames']=sorted(cfgNames-names);activeUniforms.update(names);boundaries.update(['uniform' for q in uni]);boundaries.update(['sampler' for q in row['sourceSamplerBindings']]);configRows.append(row)
customRows=[]
for path,(jar,b)in resources.items():
 if '/flywheel/'not in path or pathlib.PurePosixPath(path).suffix not in suffixes:continue
 text=b.decode('utf-8');customRows.append({'sourceResource':path,'sourceArchive':jar,'sourceSHA256':sha(b),'sourceDeclaredInterfaces':decls(text),'sourceIncludes':len(re.findall(r'^\s*#\s*include\b',text,re.M)),'sourceVersionDirective':bool(re.search(r'^\s*#\s*version\b',text,re.M)),'sourceMainEntry':bool(re.search(r'\bvoid\s+main\s*\(',text)),'sourceAssemblyUnbound':True})
properties=[{'sourceResource':p,'sourceArchive':j,'sourceSHA256':sha(b)}for p,(j,b)in resources.items()if p.endswith('.properties')]
summary={'scope':'Actual installed source native shader corpus: actual original native CPU include loader, glslang typed GLSL AST parser and linked stage interface reflection, original source program/post graph metadata. Material bindings, GL state, runtime draw/texture/depth/blend, generated custom program assembly and stock target visual parity unbound. No source pixels or shader text emitted.','actualShaderResources':len(resources),'duplicateIdenticalSourceResources':duplicates,'actualNativeStages':len(stageRows),'originalNativePreprocessSuccess':native['actualNativePreprocessSuccess'],'actualNativeIncludeResourceOpens':sum(len(r['sourceImports'])for r in native['receipts']),'glslangOriginalStageParseSuccess':len(stageRows)-len(failures),'stageParseRefusals':failures,'actualSourceProgramConfigs':len(configRows),'linkedOriginalSourceProgramConfigs':linked,'programLinkRefusals':configRefused,'actualSourcePostChains':len(postRows),'actualSourcePostPasses':sum(len(x['orderedSourcePasses'])for x in postRows),'actualCustomComponentResources':len(customRows),'compatibilityProperties':len(properties),'typedAstOperationCategoryCounts':dict(astCoverage),'typedAstTypedExpressionCounts':dict(astTyped),'sourceActiveLinkedUniformNames':dict(activeUniforms),'sourceConfiguredBlendModes':dict(blend),'glslangVersionSHA256':sha(execute(['glslangValidator','--version'])[1].encode()),'graphicsInvocations':0}
(a.out/'summary.json').write_text(json.dumps(summary,indent=2));(a.out/'native-stage-ir.json').write_text(json.dumps(stageRows,indent=2));(a.out/'native-program-bindings.json').write_text(json.dumps(configRows,indent=2));(a.out/'native-post-graph.json').write_text(json.dumps(postRows,indent=2));(a.out/'custom-components-boundary.json').write_text(json.dumps(customRows,indent=2));(a.out/'shader-compatibility-properties.json').write_text(json.dumps(properties,indent=2));print(json.dumps({k:v for k,v in summary.items()if k not in ('typedAstTypedExpressionCounts','sourceActiveLinkedUniformNames')},indent=2))
