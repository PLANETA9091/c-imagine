#!/usr/bin/env python3
"""Compact GKL source-declared moving light operation, based on OIT coverage
specialization. Current source original moving native draw has known raw
same-frame environment, normal operation and conservative near-fog bound.
No new geometry ray, varying, source-selected palette or final vertex light.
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
 moving=P(__file__).with_name('generic_native_scene_light.glsl').read_text();uniforms=fn(moving,'cimGklMovingUniforms')
 with zipfile.ZipFile(a.stock)as stock,zipfile.ZipFile(a.base)as base:
  resources={n:base.read(n)for n in base.namelist()};v=resources[VP].decode();f=resources[FP].decode()
  before_v,before_f=v,f
  v=once(v,'bool cimGklAllCoverageKnown(CimGkl g,CimIndexedMesh h){',uniforms+'\nbool cimGklAllCoverageKnown(CimGkl g,CimIndexedMesh h,bool dynamicScene,out float fogStart){')
  v=once(v,'CimSourceLightmapInput e;float fogStart;\n    if(!cimGklEnv(g.env,e,fogStart))return false;', '''CimSourceLightmapInput e;
    if(!cimGklEnv(g.env,e,fogStart))return false;
    float enable,scale;if(dynamicScene&&!cimGklMovingUniforms(g.env,enable,scale))return false;''')
  v=once(v,'vec3 mn=vec3(1.),mx=vec3(0.);','vec3 mn=vec3(1.e20),mx=vec3(-1.e20);')
  v=once(v,'''if(!all(greaterThanEqual(v,vec3(0.)))||!all(lessThanEqual(v,vec3(1.)))||
               !cimGklNativeAttr''','''if(any(isnan(v))||any(isinf(v))||
               !cimGklNativeAttr''')
  v=once(v,'''// Exact conservative shape gate below: each native corner currently
        // lives on one planar axis-aligned quad, no degenerate slanted case.
        int axis=face<2u?1:face<4u?2:0;
        if(mn[axis]!=mx[axis])return false;
        bool ao=(bits&8u)!=0u&&((bits&4u)!=0u||((bits&256u)!=0u&&((pr>>4u)&15u)==0u));
        if(!ao||(bits&2u)==0u){
            bool offset=(pr&1024u)!=0u||((face&1u)!=0u?mx[axis]>.9999:mn[axis]<.0001);''','''// Source flat path permits finite nonunit/nonplanar geometry: actual
        // native shape offset is false unless flat on nominal face axis.
        // Weighted AO still requires unit bounds for exact coverage proof.
        int axis=face<2u?1:face<4u?2:0;
        bool ao=(bits&8u)!=0u&&((bits&4u)!=0u||((bits&256u)!=0u&&((pr>>4u)&15u)==0u));
        if(ao&&(bits&2u)!=0u){
            if(any(lessThan(mn,vec3(0.)))||any(greaterThan(mx,vec3(1.))))return false;
        }else{
            bool offset=mn[axis]==mx[axis]&&((pr&1024u)!=0u||((face&1u)!=0u?mx[axis]>.9999:mn[axis]<.0001));''')
  v=once(v,'out CimGkl g,out uint mask){','out CimGkl g,out uint mask,out bool dynamicScene){')
  v=once(v,'w[14]!=3u||w[15]!=hash','(w[14]!=3u&&w[14]!=7u)||w[15]!=hash')
  v=once(v,'g=CimGkl(w[7],w[8],w[9],w[10],w[11],w[12]);mask=0u;','g=CimGkl(w[7],w[8],w[9],w[10],w[11],w[12]);mask=0u;dynamicScene=w[14]==7u;')
  v=once(v,'uint rel=g.env+85u,n;','uint rel=g.env+(dynamicScene?95u:85u),n;')
  v=once(v,'''CimGkl lighting;uint visibleMask=0u;
    if(lit&&(w[32]==3u||(w[35]&0x1bfu)!=0x1bfu||(!cimGklBind(w,h,lighting,visibleMask)||!cimGklAllCoverageKnown(lighting,h))))return;''','''CimGkl lighting;uint visibleMask=0u;bool dynamicScene=false;float sourceFogStart=0.;
    if(lit&&(w[32]==3u||(w[35]&0x1bfu)!=0x1bfu||(!cimGklBind(w,h,lighting,visibleMask,dynamicScene)||!cimGklAllCoverageKnown(lighting,h,dynamicScene,sourceFogStart))))return;''')
  # Conservative original native per-vertex fog gate. All source geometry
  # within transformed AABB; norm convex, so any source vertex (and its
  # interpolated fog coordinate) is within max distance of eight corners.
  v=once(v,'vec4 v=ProjMat*ModelViewMat*vec4(p,1.);','''if(lit&&length((ModelViewMat*vec4(p,1.)).xyz)>sourceFogStart)return;
        vec4 v=ProjMat*ModelViewMat*vec4(p,1.);''')
  v=once(v,'gk6.w=64u|visibleMask|(lighting.count<<8u);','gk6.w=64u|(dynamicScene?128u:0u)|visibleMask|(lighting.count<<8u);')
  f=once(f,'bool cimGklIlluminate(CimIndexedMesh h,CimIndexedHit hit,vec3 worldHit,out vec4 color){',moving+'\nbool cimGklIlluminate(CimIndexedMesh h,CimIndexedHit hit,vec3 worldHit,out vec4 color){')
  f=once(f,'cimGklCurrent=g;','''cimGklCurrent=g;
    bool dynamicScene=(gk6.w&128u)!=0u;
    float enable=0.,skyScale=1.,axisShade[6];
    if(dynamicScene){
        if(!cimGklMovingUniforms(g.env,enable,skyScale))return false;
        for(uint i=0u;i<6u;i++){
            uint b;if(!cimGklWord(g.shade+5u*i,5u,b))return false;
            axisShade[i]=uintBitsToFloat(b);
        }
    }''')
  f=once(f,'pos,uintBitsToFloat(dirShade),ao,','pos,dynamicScene?1.:uintBitsToFloat(dirShade),ao,')
  f=once(f,'''vec4 lm;if(!cimGklSample(e,cimNativeBakedUV2(lights[k],baked),lm))return false;
        c+=(vec4(vc)/255.)*lm*hit.bary[j];''','''uint uv2=cimNativeBakedUV2(lights[k],baked);
        if(dynamicScene)uv2=cimGklApplySourceSkyScale(uv2,skyScale);
        vec4 lm;if(!cimGklSample(e,uv2,lm))return false;
        vec4 vertexLit=(vec4(vc)/255.)*lm;
        if(dynamicScene){
            uint normal;if(!cimIndexedAttribute(Sampler0,ivec2(0),h,ids[k],8u,normal))return false;
            vec3 local=(bits&1u)!=0u?cimGklOriginalNormal(normal):vec3(0.,1.,0.);
            mat3 m=mat3(uintBitsToFloat(gk6.xyz),uintBitsToFloat(gk7.xyz),uintBitsToFloat(gk8.xyz));
            vec3 n=m*local;
            vertexLit.rgb*=mix(1.,cimGklDirectionPower(n,axisShade),enable);
        }
        c+=vertexLit*hit.bary[j];''')
  # Alpha-only common vertex validates actual original normal attribute
  # availability before color-only operation, no undefined late refusal.
  v=once(v,'(packedUV>>16u)>240u)return false;','(packedUV>>16u)>240u)return false;\n            uint normal;if(dynamicScene&&!cimGklNativeAttr(h,ids[k],8u,normal))return false;')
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
   if 'OIT_ALPHA_ONLY'in defs:
    t=subprocess.check_output(['glslangValidator','-E',str(ff)],text=True)
    need(all(x not in t for x in ('cimNativeTerrainQuadLight','cimSourceLightmapTexel','cimGklDirectionPower')),'source moving color leaked to alpha-only')
  pack=o/'CIM-GENERIC-NATIVE-MOVING-LIT-QA.zip'
  with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as z:
   for n,b in sorted(resources.items()):z.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
  (o/'text.vsh').write_text(v);(o/'text.fsh').write_text(f)
  need(all(resources[n]==base.read(n)for n in resources if n not in (VP,FP)),'source unrelated resources')
  r={'scope':__doc__,'packSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'packSHA256':sha(pack.read_bytes()),'basePackSHA256':sha(a.base.read_bytes()),
   'sourceMovingGKLFlag':7,'sourceStaticGKLFlag':3,'sameGenericGeometryKernel':True,'nativeAlphaOnlyColorOperationsAbsent':True,'offlineVariants':len(variants),
   'sourceOriginalRawMovingSkyScaleAndDirectionalInputs':True,'sourceNearFogAllBoundsConservative':True,'sourceFlatNonunitAllowed':True,'sourceActualNativeLinkOrVisual':False}
  (o/'stage-receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(r)
if __name__=='__main__':main()
