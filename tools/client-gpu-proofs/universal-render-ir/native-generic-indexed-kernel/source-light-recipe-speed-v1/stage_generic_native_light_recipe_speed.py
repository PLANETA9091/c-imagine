#!/usr/bin/env python3
"""Lossless compact source LightTexture sampling convergence and local UV2
deduplication. No source geometry/material/coverage change, same exact source
UNORM8 tap order and vertex-color interpolation arithmetic.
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
 sample=P(__file__).with_name('generic_native_light_recipe_loop.glsl').read_text()
 with zipfile.ZipFile(a.stock)as stock,zipfile.ZipFile(a.base)as base:
  resources={n:base.read(n)for n in base.namelist()};v=resources[VP].decode();f=resources[FP].decode();old=f
  before=fn(f,'cimGklSample');need(before.count('cimSourceLightmapTexel(')==4 and sample.count('cimSourceLightmapTexel(')==1,'unexpected source sample callsites')
  f=once(f,before,sample)
  oldLight=fn(f,'cimGklIlluminate')
  new=once(oldLight,'vec4 c=vec4(0.);bool odd=(hit.triangle&1u)!=0u;','''vec4 c=vec4(0.);bool odd=(hit.triangle&1u)!=0u;
    uint lightKeys[3],lightIndex[3],lightCount=0u;
    vec4 rawVertexColor[3];float originalDirection[3];''')
  new=once(new,'''vec4 lm;if(!cimGklSample(e,uv2,lm))return false;
        vec4 vertexLit=(vec4(vc)/255.)*lm;
        if(dynamicScene){''','''uint slot=lightCount;
        for(uint i=0u;i<lightCount;i++)if(lightKeys[i]==uv2){slot=i;break;}
        if(slot==lightCount){lightKeys[lightCount]=uv2;lightCount++;}
        lightIndex[j]=slot;rawVertexColor[j]=vec4(vc)/255.;originalDirection[j]=1.;
        if(dynamicScene){''')
  new=once(new,'''vertexLit.rgb*=mix(1.,cimGklDirectionPower(n,axisShade),enable);
        }
        c+=vertexLit*hit.bary[j];
    }
    color=vec4(hit.rgba.rgb*c.rgb,hit.rgba.a);return true;''','''originalDirection[j]=mix(1.,cimGklDirectionPower(n,axisShade),enable);
        }
    }
    // One finite data-dependent callsite for all source corners. Original
    // local UV2 equal => exact same original lightmap result.
    vec4 sourceLight[3];
    for(uint i=0u;i<lightCount;i++)if(!cimGklSample(e,lightKeys[i],sourceLight[i]))return false;
    for(uint j=0u;j<3u;j++){
        vec4 vertexLit=rawVertexColor[j]*sourceLight[lightIndex[j]];
        if(dynamicScene)vertexLit.rgb*=originalDirection[j];
        c+=vertexLit*hit.bary[j];
    }
    color=vec4(hit.rgba.rgb*c.rgb,hit.rgba.a);return true;''')
  f=once(f,oldLight,new);resources[FP]=f.encode()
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
  pack=o/'CIM-GENERIC-NATIVE-MOVING-LIT-RECIPE-SPEED-QA.zip'
  with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as z:
   for n,b in sorted(resources.items()):z.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
  (o/'text.vsh').write_text(v);(o/'text.fsh').write_text(f)
  need(all(resources[n]==base.read(n)for n in resources if n!=FP),'source unrelated resources')
  r={'scope':__doc__,'packSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'packSHA256':sha(pack.read_bytes()),'basePackSHA256':sha(a.base.read_bytes()),
   'nativeSourceLightmapTexelColorCallsitesBefore':4,'nativeSourceLightmapTexelColorCallsitesAfter':1,'sameRawSourceGeometryMaterialDepth':True,
   'identicalNonColorPreprocessedVariants':preserved,'sourceVertexShaderAndResourcesByteEqual':True,'offlineVariants':len(variants),'actualDriverOrStockVisual':False}
  (o/'stage-receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(r)
if __name__=='__main__':main()
