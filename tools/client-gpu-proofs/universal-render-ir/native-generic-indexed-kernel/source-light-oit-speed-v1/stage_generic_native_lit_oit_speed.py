#!/usr/bin/env python3
"""Native GKL mode2 alpha-only exact coverage specialization (source-only).
Stricter common vertex validates every source light input once. Color recipe,
AO and final RGBA omitted from depth-only variants; ordinary source geometry,
hit alpha and reconstructed depth preserved. GPU/runtime proof still required.
"""
import argparse,hashlib,json,pathlib,re,subprocess,zipfile,collections
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
VP='assets/minecraft/shaders/core/text.vsh';FP='assets/minecraft/shaders/core/text.fsh'
def need(b,m):
 if not b:raise ValueError(m)
def once(s,a,b):
 need(s.count(a)==1,'source anchor drift: '+a[:120]);return s.replace(a,b)
def fn(s,n):
 m=re.search(r'\b[A-Za-z_][A-Za-z_0-9]*\s+'+re.escape(n)+r'\s*\([^;{}]*\)\s*\{',s)
 need(m is not None,'missing '+n);j=m.end();d=1
 while j<len(s)and d:
  d+=(s[j]=='{')-(s[j]=='}');j+=1
 need(d==0,'unbalanced '+n);return s[m.start():j]
def prove_weights(a):
 s=a[a.index('CIM_LIGHT_WEIGHT_FIELDS'):a.index('bool cimNativeLightOpen')]
 rows=re.findall(r'uvec4\((\d+)u,(\d+)u,(\d+)u,(\d+)u\)',s)
 need(len(rows)==24,'source native 24 weight tuples')
 def atom(i):
  need(0<=i<12,'source original shape coordinate')
  return {():1,(i-6,):-1}if i>=6 else {(i,):1}
 for row in rows:
  p=collections.Counter()
  for w in map(int,row):
   for a,v in atom(w&15).items():
    for b,u in atom(w>>4).items():p[tuple(sorted(a+b))]+=v*u
  need({k:v for k,v in p.items()if v}=={():1},'source weight sum not exact symbolic unity')
 return len(rows)
def main():
 a=argparse.ArgumentParser(description=__doc__)
 for name in ['stock','base','source_aolite','source_recipe','out']:a.add_argument(name,type=P)
 a=a.parse_args();o=a.out;o.mkdir(parents=True,exist_ok=True)
 ao=a.source_aolite.read_text();recipe=a.source_recipe.read_text();cert=P(__file__).with_name('generic_native_light_coverage.glsl').read_text()
 weights=prove_weights(ao)
 need(recipe.count('#ifndef CIM_SOURCE_LIGHTMAP_RECIPE')==1 and recipe.rstrip().endswith('#endif'),'source original recipe guard drift')
 raw=recipe[recipe.index('struct CimSourceLightmapInput'):recipe.rindex('#endif')]
 i=raw.index('vec3 cimLightmapMix(');envType,recipeColor=raw[:i],raw[i:]
 with zipfile.ZipFile(a.stock)as stock,zipfile.ZipFile(a.base)as base:
  resources={n:base.read(n)for n in base.namelist()};v=resources[VP].decode();f=resources[FP].decode()
  before_v,before_f=v,f;env=fn(f,'cimGklEnv')
  v=once(v,'bool cimGklSourcePair(',envType+'\n'+env+'\n'+cert+'\nbool cimGklSourcePair(')
  v=once(v,'!cimGklBind(w,h,lighting,visibleMask)))return;','(!cimGklBind(w,h,lighting,visibleMask)||!cimGklAllCoverageKnown(lighting,h))))return;')
  # Remove raw environment parser from old color-only segment and retain
  # exact function body + input scalar validation once, before #ifndef.
  f=once(f,env,'')
  f=once(f,recipe,recipeColor)
  # AO includes common header guard; only color variants need it. Place raw
  # environment input definition before it and keep entire color recipe.
  f=once(f,ao,'#ifndef OIT_ALPHA_ONLY\n'+envType+'\n'+env+'\n'+ao)
  f=once(f,'bool cimGenericFragment(out vec4 color,out float sourceDepth){','''#endif
bool cimGklDepthCoverage(vec3 worldHit){
    uint w;
    return cimGklWord(gkHigh(gk8.w)+35u+80u,5u,w)&&
       length((ModelViewMat*vec4(worldHit,1.)).xyz)<=uintBitsToFloat(w);
}
bool cimGenericFragment(out vec4 color,out float sourceDepth){''')
  f=once(f,'if((gk6.w&64u)!=0u&&!cimGklIlluminate(h,hit,ro+hit.distance*rd,color))return false;','''if((gk6.w&64u)!=0u){
        vec3 worldHit=ro+hit.distance*rd;
        if(!cimGklDepthCoverage(worldHit))return false;
#ifndef OIT_ALPHA_ONLY
        if(!cimGklIlluminate(h,hit,worldHit,color))return false;
#endif
    }''')
  resources[VP]=v.encode();resources[FP]=f.encode()
  def expand(t,stack=()):
   def inc(m):
    n='assets/'+m[1]+'/shaders/include/'+m[2];need(n not in stack,'native include recursion')
    return expand((resources[n]if n in resources else stock.read(n)).decode(),stack+(n,))
   return re.sub(r'^\s*#include\s+<([^:>]+):([^>]+)>\s*$',inc,t,flags=re.M)
  ve,fe=expand(v),expand(f);oldfe=expand(before_f)
  standard=[(),('IS_GUI',),('IS_SEE_THROUGH',),('IS_GRAYSCALE',),('OIT_ALPHA_ONLY',),('IS_GUI','IS_GRAYSCALE'),('IS_SEE_THROUGH','IS_GRAYSCALE'),('RENDERPEARL_DEPTH_IS_ZERO_TO_ONE',)]
  common=('OIT','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2','RENDERPEARL_DEPTH_IS_ZERO_TO_ONE','RENDERPEARL_EXPLICIT_DEPTH_INVARIANCE')
  variants=standard+[common+('OIT_ALPHA_ONLY','OIT_DEPTH_BOUNDS'),common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE'),common+('OIT_ACCUMULATE',),
                           common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE','OIT_ADDITIVE'),common+('OIT_ACCUMULATE','OIT_ADDITIVE')]
  def inject(t,defs):return t.replace('#version 330\n','#version 330\n'+''.join('#define '+d+(''if ' 'in d else ' 1')+'\n'for d in defs),1)
  comparisons=[]
  for i,defs in enumerate(variants):
   vv=o/f'text-{i}.vert';ff=o/f'text-{i}.frag';ffold=o/f'before-text-{i}.frag'
   vv.write_text(inject(ve,defs));ff.write_text(inject(fe,defs));ffold.write_text(inject(oldfe,defs))
   p=subprocess.run(['glslangValidator','-l',str(vv),str(ff)],capture_output=True,text=True)
   (o/f'text-{i}.link.log').write_text(p.stdout+p.stderr);need(p.returncode==0,'native offline link '+str(i))
   old=subprocess.check_output(['glslangValidator','-E',str(ffold)],text=True);new=subprocess.check_output(['glslangValidator','-E',str(ff)],text=True)
   if 'OIT_ALPHA_ONLY'in defs:
    for fnName in ('cimNativeTerrainQuadLight','cimSourceLightmapTexel','cimGklIlluminate','cimNativeSourceRGBA'):
     need(fnName in old and fnName not in new,'expensive color function still in actual alpha-only variant')
   elif any(d in defs for d in ('IS_GUI','IS_SEE_THROUGH','IS_GRAYSCALE')):
    need(re.sub(r'\s+','',old)==re.sub(r'\s+','',new),'unrelated original shader pipeline changed')
   comparisons.append({'variant':i,'defines':defs,'beforePreprocessedFragmentBytes':len(old),'afterPreprocessedFragmentBytes':len(new),'alphaOnlyNoNativeColorMath':'OIT_ALPHA_ONLY'in defs})
  pack=o/'CIM-GENERIC-NATIVE-LIT-OIT-SPEED-QA.zip'
  with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as z:
   for n,b in sorted(resources.items()):z.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
  (o/'text.vsh').write_text(v);(o/'text.fsh').write_text(f)
  assert all(resources[n]==base.read(n)for n in resources if n not in (VP,FP))
  receipt={'scope':__doc__,'packSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'packSHA256':sha(pack.read_bytes()),
   'basePackSHA256':sha(a.base.read_bytes()),'actualSourceSymbolicBilinearWeightUnityPolynomials':weights,
   'sameGeometryKernel':True,'existingNativeMode1CoverageUnchanged':True,'sourceMode2NowWholePageCertificate':True,
   'actualGpuOrStockVisual':False,'variantComparisons':comparisons}
  (o/'stage-receipt.json').write_text(json.dumps(receipt,indent=2)+'\n');print(json.dumps(receipt,indent=2))
if __name__=='__main__':main()
