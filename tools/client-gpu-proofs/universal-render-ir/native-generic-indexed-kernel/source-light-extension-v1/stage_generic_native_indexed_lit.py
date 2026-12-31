#!/usr/bin/env python3
"""Separate compact GIK v2 source-native light extension; existing GIK1 unchanged.
No runtime visual admission. Ordinary source terrain only, raw optical/immutable
relation input, actual source LightTexture recipe; no final vertex color upload.
"""
import argparse,hashlib,json,pathlib,re,subprocess,zipfile
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
VP='assets/minecraft/shaders/core/text.vsh';FP='assets/minecraft/shaders/core/text.fsh'
WORLD='!defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE)'
def need(b,m):
 if not b:raise ValueError(m)
def once(s,a,b):
 need(s.count(a)==1,'source anchor drift: '+a[:120]);return s.replace(a,b)
def main():
 a=argparse.ArgumentParser(description=__doc__)
 for name in ['stock','base','source_aolite','source_recipe','out']:a.add_argument(name,type=P)
 a=a.parse_args();o=a.out;o.mkdir(parents=True,exist_ok=True)
 s=P(__file__).parent
 modules={p.stem:p.read_text()for p in s.glob('generic_native_light_*.glsl')}
 ao=a.source_aolite.read_text();recipe=a.source_recipe.read_text()
 # Exact authored source operation files are independently validated against
 # actual native source fixture; no original Java/shader bytes copied.
 need(sha(ao.encode()).startswith('fc982d70'),'unexpected generic source AO implementation')
 with zipfile.ZipFile(a.stock)as stock,zipfile.ZipFile(a.base)as base:
  resources={n:base.read(n)for n in base.namelist()};v=resources[VP].decode();f=resources[FP].decode()
  before_v,before_f=v,f
  v=once(v,'bool cimGenericReadBinding(out uint w[40]){',modules['generic_native_light_page']+'\n'+modules['generic_native_light_vertex']+'\nbool cimGenericReadBinding(out uint w[40]){')
  v=once(v,'w[0]==0x4349474bu&&w[1]==1u&&w[39]==hash&&w[38]==0u','w[0]==0x4349474bu&&w[39]==hash&&((w[1]==1u&&w[38]==0u)||(w[1]==2u&&w[33]==2u&&w[38]>0u))')
  v=once(v,'if(w[33]!=1u||w[34]!=1u||w[35]==0u||w[36]==0u||w[37]==0u||','bool lit=w[1]==2u&&w[33]==2u;\n    if((!lit&&w[33]!=1u)||w[34]!=1u||w[35]==0u||w[36]==0u||w[37]==0u||')
  v=once(v,'if(w[32]==3u&&h.triangles!=1u)return;','''if(w[32]==3u&&h.triangles!=1u)return;
    CimGkl lighting;uint visibleMask=0u;
    if(lit&&(w[32]==3u||(w[35]&0x1bfu)!=0x1bfu||!cimGklBind(w,h,lighting,visibleMask)))return;''')
  v=once(v,'gk8=uvec4(floatBitsToUint(m[2]),0u);','''gk8=uvec4(floatBitsToUint(m[2]),0u);
    if(lit){
        gk6.w=64u|visibleMask|(lighting.count<<8u);
        gk7.w=cimGenericPair(lighting.dict,lighting.cell);
        gk8.w=cimGenericPair(lighting.meta,lighting.shade);
    }''')
  # Shared page helper before the single traversal; visibility checked against
  # raw state relation computed once on vertex, not a server-selected mask.
  f=once(f,'bool cimIndexedNearest(',modules['generic_native_light_page']+'\nbool cimIndexedNearest(')
  f=once(f,'bool preferLaterTriangle,out CimIndexedHit hit){','bool preferLaterTriangle,uint cullMeta,uint visibleMask,out CimIndexedHit hit){')
  f=once(f,'CimIndexedHit trial;if(cimIndexedTriangle(','if(!cimGklTriangleVisible(cullMeta,visibleMask,id))continue;CimIndexedHit trial;if(cimIndexedTriangle(')
  f=once(f,'bool cimGenericFragment(out vec4 color,out float sourceDepth){',ao+'\n'+recipe+'\n'+modules['generic_native_light_fragment']+'\nbool cimGenericFragment(out vec4 color,out float sourceDepth){')
  f=once(f,'(gk5.w&1u)!=0u,cutoff,(gk5.w&2u)!=0u,hit))return false;','(gk5.w&1u)!=0u,cutoff,(gk5.w&2u)!=0u,gkLow(gk8.w),gk6.w&63u,hit))return false;')
  f=once(f,'color=hit.rgba;\n    if(layer==1u','color=hit.rgba;\n    if((gk6.w&64u)!=0u&&!cimGklIlluminate(h,hit,ro+hit.distance*rd,color))return false;\n    if(layer==1u')
  resources[VP]=v.encode();resources[FP]=f.encode()
  def expand(t,stack=()):
   def inc(m):
    n='assets/'+m[1]+'/shaders/include/'+m[2];need(n not in stack,'native include recursion')
    return expand((resources[n]if n in resources else stock.read(n)).decode(),stack+(n,))
   return re.sub(r'^\s*#include\s+<([^:>]+):([^>]+)>\s*$',inc,t,flags=re.M)
  ve,fe=expand(v),expand(f)
  standard=[(),('IS_GUI',),('IS_SEE_THROUGH',),('IS_GRAYSCALE',),('OIT_ALPHA_ONLY',),('IS_GUI','IS_GRAYSCALE'),('IS_SEE_THROUGH','IS_GRAYSCALE'),('RENDERPEARL_DEPTH_IS_ZERO_TO_ONE',)]
  common=('OIT','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2','RENDERPEARL_DEPTH_IS_ZERO_TO_ONE','RENDERPEARL_EXPLICIT_DEPTH_INVARIANCE')
  variants=standard+[common+('OIT_ALPHA_ONLY','OIT_DEPTH_BOUNDS'),common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE'),common+('OIT_ACCUMULATE',),
                           common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE','OIT_ADDITIVE'),common+('OIT_ACCUMULATE','OIT_ADDITIVE')]
  def inject(t,defs):return t.replace('#version 330\n','#version 330\n'+''.join('#define '+d+(''if ' 'in d else ' 1')+'\n'for d in defs),1)
  for i,defs in enumerate(variants):
   vv=o/f'text-{i}.vert';ff=o/f'text-{i}.frag';vv.write_text(inject(ve,defs));ff.write_text(inject(fe,defs))
   p=subprocess.run(['glslangValidator','-l',str(vv),str(ff)],capture_output=True,text=True)
   (o/f'text-{i}.link.log').write_text(p.stdout+p.stderr);need(p.returncode==0,'native offline link '+str(i))
  pack=o/'CIM-GENERIC-NATIVE-INDEXED-LIT-QA.zip'
  with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as z:
   for n,b in sorted(resources.items()):z.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
  (o/'text.vsh').write_text(v);(o/'text.fsh').write_text(f)
  assert all(resources[n]==base.read(n)for n in resources if n not in (VP,FP))
  receipt={'scope':__doc__,'packSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'packSHA256':sha(pack.read_bytes()),
   'basePackSHA256':sha(a.base.read_bytes()),'sourceNativeAO':sha(ao.encode()),'sourceNativeLightmapRecipe':sha(recipe.encode()),
   'geometryKernelCount':1,'vshBefore':len(before_v),'vshAfter':len(v),'fshBefore':len(before_f),'fshAfter':len(f),
   'offlineLinkedVariants':len(variants),'gpuDriverRuntime':False,'actualVisualRuntime':False,'originalRecipeRawInputOnly':True,
   'sourceOpaqueAndCutoutOnly':True,'sourceOriginalMovingCustomLightingQualified':False,'sourceNonwhiteContextTintQualified':False,
   'sourceFogNearOnly':True,'sourceFlatNeighborEmissionUnknownRefused':True,'nativeMode1UnchangedAdmission':True,
   'resourcesUnchangedExceptTextShaders':True,'sourceModuleHashes':{n:sha(t.encode())for n,t in modules.items()}}
  (o/'stage-receipt.json').write_text(json.dumps(receipt,indent=2)+'\n');print(json.dumps(receipt,indent=2))
if __name__=='__main__':main()
