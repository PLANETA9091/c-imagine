#!/usr/bin/env python3
"""Lossless original native terrain local optical fact collection convergence.
Reuse already-read source center; dynamic ahead/tangent/used-diagonal reads at
one source fact callback site. Source lighting arithmetic/visibility/depth and
all noncolor variants unchanged.
"""
import argparse,hashlib,json,pathlib,re,subprocess,zipfile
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
 return s[m.start():j]
def main():
 a=argparse.ArgumentParser(description=__doc__)
 for name in ['stock','base','out']:a.add_argument(name,type=P)
 a=a.parse_args();o=a.out;o.mkdir(parents=True,exist_ok=True)
 loop=P(__file__).with_name('generic_native_light_fact_loop.glsl').read_text()
 with zipfile.ZipFile(a.stock)as stock,zipfile.ZipFile(a.base)as base:
  resources={n:base.read(n)for n in base.namelist()};v=resources[VP].decode();f=resources[FP].decode();old=f
  prior=fn(f,'cimNativeTerrainQuadLight');need(prior.count('cimReadNativeLightFact(')==4 and loop.count('cimReadNativeLightFact(')==1,'source original callback count')
  f=once(f,prior,'')
  f=once(f,'bool cimReadNativeFlatLight(ivec3 centerStateCell, ivec3 sampleCell, out uint uv2);','')
  f=once(f,fn(f,'cimReadNativeFlatLight'),loop)
  f=once(f,'if(!cimNativeTerrainQuadLight(ivec3(0),int(face),pos,dynamicScene?1.:uintBitsToFloat(dirShade),ao,(bits&2u)!=0u,bucket<6u,int(bucket),shades,lights))return false;',
    '''uint centerEmission=(pr>>4u)&15u;bool centerEmissive=(pr&2048u)!=0u;
    CimNativeLightFact centerFact=CimNativeLightFact(shade,cimNativeEffectiveUV2(sky,bl,centerEmission,centerEmissive),pr>>8u,pr&15u);
    if(!cimGklNativeLocalQuadLight(int(face),pos,dynamicScene?1.:uintBitsToFloat(dirShade),ao,(bits&2u)!=0u,bucket<6u,int(bucket),centerFact,centerEmission,centerEmissive,shades,lights))return false;''')
  resources[FP]=f.encode()
  def expand(t,stack=()):
   def inc(m):
    n='assets/'+m[1]+'/shaders/include/'+m[2];need(n not in stack,'native include recursion')
    return expand((resources[n]if n in resources else stock.read(n)).decode(),stack+(n,))
   return re.sub(r'^\s*#include\s+<([^:>]+):([^>]+)>\s*$',inc,t,flags=re.M)
  ve,fe=expand(v),expand(f);oldfe=expand(old)
  standard=[(),('IS_GUI',),('IS_SEE_THROUGH',),('IS_GRAYSCALE',),('OIT_ALPHA_ONLY',),('IS_GUI','IS_GRAYSCALE'),('IS_SEE_THROUGH','IS_GRAYSCALE'),('RENDERPEARL_DEPTH_IS_ZERO_TO_ONE',)]
  common=('OIT','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2','RENDERPEARL_DEPTH_IS_ZERO_TO_ONE','RENDERPEARL_EXPLICIT_DEPTH_INVARIANCE')
  variants=standard+[common+('OIT_ALPHA_ONLY','OIT_DEPTH_BOUNDS'),common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE'),common+('OIT_ACCUMULATE',),
                           common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE','OIT_ADDITIVE'),common+('OIT_ACCUMULATE','OIT_ADDITIVE')]
  def inject(t,defs):return t.replace('#version 330\n','#version 330\n'+''.join('#define '+d+(''if ' 'in d else ' 1')+'\n'for d in defs),1)
  preserved=[]
  for i,defs in enumerate(variants):
   vv=o/f'text-{i}.vert';ff=o/f'text-{i}.frag';vv.write_text(inject(ve,defs));ff.write_text(inject(fe,defs))
   p=subprocess.run(['glslangValidator','-l',str(vv),str(ff)],capture_output=True,text=True)
   (o/f'text-{i}.link.log').write_text(p.stdout+p.stderr);need(p.returncode==0,'native offline link '+str(i))
   if 'OIT_ALPHA_ONLY'in defs or any(d in defs for d in ('IS_GUI','IS_SEE_THROUGH','IS_GRAYSCALE')):
    oldf=o/f'before-text-{i}.frag';oldf.write_text(inject(oldfe,defs))
    a0=subprocess.check_output(['glslangValidator','-E',str(oldf)],text=True);a1=subprocess.check_output(['glslangValidator','-E',str(ff)],text=True)
    need(re.sub(r'\s+','',a0)==re.sub(r'\s+','',a1),'non-color pipeline changed');preserved.append(i)
  pack=o/'CIM-GENERIC-NATIVE-MOVING-LIT-OPTICAL-SPEED-QA.zip'
  with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as z:
   for n,b in sorted(resources.items()):z.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
  (o/'text.vsh').write_text(v);(o/'text.fsh').write_text(f)
  need(all(resources[n]==base.read(n)for n in resources if n!=FP),'source unrelated resources')
  r={'scope':__doc__,'packSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'packSHA256':sha(pack.read_bytes()),'basePackSHA256':sha(a.base.read_bytes()),
   'nativeSourceFactCallsitesBefore':4,'nativeSourceFactCallsitesAfter':1,'reuseAlreadyReadSourceCenter':True,'sameRawSourceGeometryMaterialDepth':True,
   'identicalNonColorPreprocessedVariants':preserved,'sourceVertexShaderAndResourcesByteEqual':True,'offlineVariants':len(variants),'actualDriverOrStockVisual':False}
  (o/'stage-receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(r)
if __name__=='__main__':main()
