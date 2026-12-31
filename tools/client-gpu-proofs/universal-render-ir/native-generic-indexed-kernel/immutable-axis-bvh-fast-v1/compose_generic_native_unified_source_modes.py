#!/usr/bin/env python3
"""Merge exact original GIK actor modes3/6 and optional actor light onto the
same already-composed moving terrain GKL2 and scheduled opaque CT4 rank ABI.
One original shared ray/attribute/depth path; preserving source family rules,
layer/alpha gates, source source VM, original map rank symbol decoder. Add
optional exact CIJ1 geometry ABI2/3 using the reviewed source transforms.
"""
import argparse,hashlib,json,pathlib,re,subprocess,sys,zipfile
P=pathlib.Path;sha=lambda b:hashlib.sha256(b).hexdigest();sha1=lambda b:hashlib.sha1(b).hexdigest()
# Find authored sibling ABI2/3 source tools in either the private proof
# directory layout or source-only repository layout. Never look up native data.
for parent in P(__file__).resolve().parents:
 for candidate in (parent,parent/'src'):
  if (candidate/'stage_generic_native_axis_bvh_fast.py').is_file():
   sys.path.insert(0,str(candidate));break
 else:continue
 break
from stage_generic_native_axis_bvh_fast import transform as endpoint_nodes,fn,once,need,VP,FP
from stage_generic_native_axis_vertex_fast import transform as endpoint_vertices

def compact(s):return re.sub(r'\s+','',s)
def struct_source(s,name):
 m=re.search(r'\bstruct\s+'+re.escape(name)+r'\s*\{[^{}]*\};',s);need(m is not None,'source missing struct '+name);return m.group(0)
def names(s):return set(re.findall(r'(?m)^\s*(?:bool|float|uint|int|void|[biu]?vec[234]|mat[234])\s+(cim\w+)\s*\([^;{}]*?\)\s*\{',s))
def actor_modules(av,af,v):
 start=av.index('uvec4 cimItemFixedMulQ48(');end=av.index('#ifndef CIM_SOURCE_LIGHTMAP_RECIPE',start)
 native_actor=av[start:end]
 need('bool cimGenericActorTransform('in native_actor and 'bool cimGenericExtendedActorTransform('in native_actor,'exact reached native actor modes')
 need(not(names(native_actor)&names(v)),'duplicate actor source helper name in common rank base')
 # Actor source recipe input schema and input validation ALREADY exist in
 # generic GKL vertex. Prove exact identity and add only missing functions;
 # no duplicate native light recipe declarations or alternate formula.
 need(compact(struct_source(av,'CimSourceLightmapInput'))==compact(struct_source(v,'CimSourceLightmapInput')),'source light input schema drift')
 for n in ('cimLightmapUnit','cimSourceLightmapInputKnown'):
    need(compact(fn(av,n))==compact(fn(v,n)),'native source light validation drift '+n)
 rstart=av.index('vec3 cimLightmapMix(',end);rend=av.index('#endif',rstart);recipe=av[rstart:rend]
 need('cimSourceLightmapTexel('in recipe and not(names(recipe)&names(v)),'native recipe duplicate or missing formula')
 light=fn(av,'cimGikOriginalActorLight')
 # `packed` is a reserved NVIDIA GLSL token (actual previous native compiler
 # failure). This authored exact identifier rename is lexical only.
 need(len(re.findall(r'\bpacked\b',light))==5,'actor native light reserved token drift')
 light=re.sub(r'\bpacked\b','actorPackedUV2',light)
 hit=fn(af,'cimGikOriginalActorLightHit')
 return native_actor+'\n'+recipe+'\n'+light+'\n',hit

def merge(v,f,av,af):
 actor,hit=actor_modules(av,af,v)
 v=once(v,'bool cimGenericReadBinding(out uint w[40]){',actor+'\nbool cimGenericReadBinding(out uint w[40]){')
 v=once(v,'(w[1]==4u&&w[33]==4u&&w[38]>0u));','(w[1]==4u&&w[33]==4u&&w[38]>0u)||((w[1]==3u&&w[33]==3u||w[1]==6u&&w[33]==6u)&&w[38]==10000u));')
 v=once(v,'bool lit=w[1]==2u&&w[33]==2u;bool ct=w[1]==4u&&w[33]==4u;',
        'bool lit=w[1]==2u&&w[33]==2u;bool ct=w[1]==4u&&w[33]==4u;bool actor3=w[1]==3u&&w[33]==3u,actor6=w[1]==6u&&w[33]==6u;bool actor=actor3||actor6,actorLit=actor&&w[34]==2u;')
 v=once(v,'(!lit&&!ct&&w[33]!=1u)||w[34]!=1u','(!lit&&!ct&&!actor&&w[33]!=1u)||(w[34]!=1u&&!actorLit)')
 # Keep GKL/CT original raw scene affine and source context validation
 # unchanged, add exact original actor transforms as exclusive alternatives.
 i=v.index('    ivec3 cell=ivec3(w[11]');j=v.index('    vec2 lo=vec2(1.e20)',i)
 original=v[i:j];need(original.count('mat3 m=mat3(')==1 and original.count('vec3 origin=vec3(cell)')==1,'original terrain affine anchor')
 original=original.replace('mat3 m=mat3(','m=mat3(').replace('vec3 origin=vec3(cell)','origin=vec3(cell)')
 v=v[:i]+'''    mat3 m;vec3 origin;mat3 sourceNormal;uvec4 lightRef;uint fogShape;
    if(actor3){if(!cimGenericActorTransform(w,h.end,m,origin,sourceNormal,lightRef,fogShape))return;}
    else if(actor6){if(!cimGenericExtendedActorTransform(w,h.end,m,origin,sourceNormal,lightRef,fogShape))return;}
    else{
'''+original+'''    }
    uint actorRGB=0u;float actorDiffuse[6];if(actorLit&&!cimGikOriginalActorLight(lightRef,sourceNormal,actorRGB,actorDiffuse))return;
'''+v[j:]
 v=once(v,'if(lit&&length((ModelViewMat*vec4(p,1.)).xyz)>sourceFogStart)return;',
         'if(lit&&length((ModelViewMat*vec4(p,1.)).xyz)>sourceFogStart)return;\n        if(actorLit){float distance=fogShape==1u?max(length(p.xz),abs(p.y)):length(p);if(fogShape>1u||distance>uintBitsToFloat(lightRef.w))return;}')
 act_main=fn(av,'cimGenericIndexedVertex');statement=re.search(r'if\(actorLit\)\{uint d5=[^{}]+\}',act_main);need(statement is not None,'exact actor light varying handoff')
 v=once(v,'    gkNdc=mix(lo,hi,vec2(UV0.x,1.-UV0.y));','    '+statement.group(0)+'\n    gkNdc=mix(lo,hi,vec2(UV0.x,1.-UV0.y));')
 # Actor-light varying fields are mode2 ONLY, GKL geometry mode1 and CT4
 # metadata cannot be interpreted as each other's source context.
 f=once(f,'if(gk2.w!=4u&&!cimGklTriangleVisible(cullMeta,visibleMask,id))continue;','if(gk2.w==1u&&!cimGklTriangleVisible(cullMeta,visibleMask,id))continue;')
 f=once(f,'bool cimGenericFragment(out vec4 color,out float sourceDepth){',hit+'\nbool cimGenericFragment(out vec4 color,out float sourceDepth){')
 f=once(f,'if(gk2.w!=1u&&gk2.w!=4u)return false;','if(gk2.w!=1u&&gk2.w!=2u&&gk2.w!=4u)return false;bool actorLit=gk2.w==2u;')
 f=once(f,'float cutoff=gk2.w==4u?0.:uintBitsToFloat(gk4.w);','float cutoff=gk2.w==4u?0.:(actorLit?.1:uintBitsToFloat(gk4.w));')
 # Do not let actor RGB/normal sideband words be mistaken for GKL masks.
 f=once(f,'if(gk2.w!=4u&&(gk6.w&64u)!=0u){','if(gk2.w==1u&&(gk6.w&64u)!=0u){')
 f=once(f,'color=hit.rgba;','color=hit.rgba;if(actorLit&&!cimGikOriginalActorLightHit(h,hit,color))return false;')
 f=once(f,'if(gk2.w==1u||gk2.w==4u){cimGenericOutput();return;}','if(gk2.w==1u||gk2.w==2u||gk2.w==4u){cimGenericOutput();return;}')
 need(f.count('bool cimIndexedNearest(')==1 and f.count('bool cimIndexedTriangle(')==1,'one shared original geometry intersection path')
 return v,f

def main():
 ap=argparse.ArgumentParser(description=__doc__)
 for n in ('stock','rankGklCtBase','actor6litBase','out'):ap.add_argument(n,type=P)
 a=ap.parse_args();o=a.out;o.mkdir(parents=True,exist_ok=False)
 need(sha1(a.rankGklCtBase.read_bytes())=='c187d71bc32ba4290b4477fa1d6bdf3054bc2518','exact root GKL/CT rank pack source')
 need(sha1(a.actor6litBase.read_bytes())=='d9c067fd59bdc74b90705a5a6abeb339596a2f3f','exact actor6/3 light source peer pack')
 with zipfile.ZipFile(a.stock)as stock,zipfile.ZipFile(a.rankGklCtBase)as base,zipfile.ZipFile(a.actor6litBase)as act:
  resources={n:base.read(n)for n in base.namelist()};ov=resources[VP].decode();of=resources[FP].decode();av=act.read(VP).decode();af=act.read(FP).decode();v,f=merge(ov,of,av,af)
  # The source actor transform helpers remain the exact existing peers' code;
  # common generic geometry is accelerated separately after source merge.
  v,f=endpoint_nodes(v,f);v,f=endpoint_vertices(v,f);resources[VP]=v.encode();resources[FP]=f.encode()
  need(fn(v,'cimGenericActorTransform')==fn(av,'cimGenericActorTransform') and fn(v,'cimGenericExtendedActorTransform')==fn(av,'cimGenericExtendedActorTransform'),'actor original transform source drift')
  need(fn(f,'cimGikOriginalActorLightHit')==fn(af,'cimGikOriginalActorLightHit'),'actor original source light hit source drift')
  for n in ('cimGklBind','cimGklAllCoverageKnown','cimGikCTBind','cimOpticalSymbol','cimOpticalWord'):
   need(fn(v,n)==fn(ov,n),'original shared GKL/CT/rank source rule drift '+n)
  for n in ('cimGklIlluminate','cimGklDepthCoverage','cimGikCTTriangleMaterial','cimIndexedTriangle','cimOpticalSymbol','cimOpticalWord'):
   need(fn(f,n)==fn(of,n),'original shared source material/light/ray rule drift '+n)
  def expand(t,stack=()):
   def inc(m):
    n='assets/'+m[1]+'/shaders/include/'+m[2];need(n not in stack,'native include recursion');return expand((resources[n]if n in resources else stock.read(n)).decode(),stack+(n,))
   return re.sub(r'^\s*#include\s+<([^:>]+):([^>]+)>\s*$',inc,t,flags=re.M)
  ve,fe=expand(v),expand(f);oldve,oldfe=expand(ov),expand(of)
  standard=[(),('IS_GUI',),('IS_SEE_THROUGH',),('IS_GRAYSCALE',),('OIT_ALPHA_ONLY',),('IS_GUI','IS_GRAYSCALE'),('IS_SEE_THROUGH','IS_GRAYSCALE'),('RENDERPEARL_DEPTH_IS_ZERO_TO_ONE',)]
  common=('OIT','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2','RENDERPEARL_DEPTH_IS_ZERO_TO_ONE','RENDERPEARL_EXPLICIT_DEPTH_INVARIANCE')
  variants=standard+[common+('OIT_ALPHA_ONLY','OIT_DEPTH_BOUNDS'),common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE'),common+('OIT_ACCUMULATE',),common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE','OIT_ADDITIVE'),common+('OIT_ACCUMULATE','OIT_ADDITIVE')]
  def inject(t,defs):return t.replace('#version 330\n','#version 330\n'+''.join('#define '+d+(''if ' 'in d else ' 1')+'\n'for d in defs),1)
  preserved=[];links=[]
  for i,defs in enumerate(variants):
   vv=o/f'text-{i}.vert';ff=o/f'text-{i}.frag';vv.write_text(inject(ve,defs));ff.write_text(inject(fe,defs));r=subprocess.run(['glslangValidator','-l',str(vv),str(ff)],capture_output=True,text=True);(o/f'text-{i}.link.log').write_text(r.stdout+r.stderr);need(r.returncode==0,'native offline link '+str(i)+': '+r.stdout+r.stderr);links.append({'variant':i,'vertexSHA256':sha(vv.read_bytes()),'fragmentSHA256':sha(ff.read_bytes())})
   if any(d in defs for d in ('IS_GUI','IS_SEE_THROUGH','IS_GRAYSCALE')):
    oldv=o/f'old-text-{i}.vert';oldf=o/f'old-text-{i}.frag';oldv.write_text(inject(oldve,defs));oldf.write_text(inject(oldfe,defs))
    for t0,t1 in ((oldv,vv),(oldf,ff)):
     p0=subprocess.check_output(['glslangValidator','-E',str(t0)],text=True);p1=subprocess.check_output(['glslangValidator','-E',str(t1)],text=True);need(compact(p0)==compact(p1),'native unrelated original preprocessed branch changed')
    preserved.append(i)
  pack=o/'CIM-GIK-SHARED-LIT-CT-ACTOR6-ENDPOINT-QA.zip'
  with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as z:
   for n,b in sorted(resources.items()):z.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
  need(all(resources[n]==base.read(n)for n in resources if n not in(VP,FP)),'unrelated resource changed');(o/'text.vsh').write_text(v);(o/'text.fsh').write_text(f)
  r={'schema':'cim.gik-shared-source-rank-modes-endpoint-v1','scope':__doc__,'packSHA1':sha1(pack.read_bytes()),'packSHA256':sha(pack.read_bytes()),'sourceRankGKLCTPackSHA1':sha1(a.rankGklCtBase.read_bytes()),'originalActorModes3And6LitSourceSHA1':sha1(a.actor6litBase.read_bytes()),'sourceGIKModes':[1,2,3,4,6],'sourceGeometryCIJ1ABIs':[1,2,3],'separateModeSpecificContextVaryingContracts':True,'exactNativeOriginSourceActorPoseOperators':True,'exactOriginalNativeGKLAndCTSourceRules':True,'exactOriginalRankDecoder':True,'nativeActorLightReservedTokenOnlyRename':True,'oneSharedNativeTriangleTraversal':True,'unrelatedResourcesUnchanged':True,'identicalUnrelatedPreprocessedVariants':preserved,'nativeOfflineLinks':links,'actualDriverOrStockVisual':False,'productionVisualAdmission':False,'sourceVertexBytes':len(v),'sourceFragmentBytes':len(f)};(o/'receipt.json').write_text(json.dumps(r,indent=2)+'\n');print({k:r[k]for k in r if k not in('scope','nativeOfflineLinks')})
if __name__=='__main__':main()
