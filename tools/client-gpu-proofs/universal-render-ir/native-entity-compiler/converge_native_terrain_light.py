#!/usr/bin/env python3
"""Source-only native ordinary/moving lighting shared heavy AO entry.
Exact original source AO prefix token-equivalent. Preserve native moving world
pose, rotating directional shade, source original-era palette and ordinary
grayscale/native-target sample routes, no light approximation. Source driver
compiler resource use/visual runtime not measured.
"""
import argparse,pathlib,re,hashlib,copy,json,zipfile,subprocess
from converge_native_ray_kernels import fn,replace_exact,need,sha,FP
P=pathlib.Path
def normalize(s):
 s=re.sub(r'/\*.*?\*/','',s,flags=re.S);s=re.sub(r'//[^\n]*','',s);return re.sub(r'\s+','',s)
def patch(s):
 before=s;ordinary=fn(s,'cimVisLight');moving=fn(s,'cimSable_cimVisLight')
 key='uvec3 ks=hit.triangle==0u?uvec3(0,1,2):uvec3(2,3,0);'
 need(ordinary.count(key)==1 and moving.count(key)==1,'native source light prefix anchor')
 ordinaryprefix,ordinarytail=ordinary.split(key,1);movingprefix,movingtail=moving.split(key,1)
 need(normalize(ordinaryprefix.replace('cimVisLight(', 'sourceLight('))==normalize(movingprefix.replace('cimSable_cimVisLight(','sourceLight(')),'native ordinary/moving AO prefix not token-identical')
 # Shared source AO prefix unchanged, moving per-vertex source-era cache
 # and source original rotating direction shading separate.
 ordinarySample='vec4 lm;if(cimKind2SourceEra){if(!cimKind2EraSample(luv,lm))return false;}else lm=sample_lightmap(Sampler2,luv);'
 need(ordinarySample in ordinarytail,'native ordinary source LM semantics drift')
 movingSample0='''vec4 lm;
        if(cimSable_cimMovingEraMode!=0u){if(!cimSable_cimMovingSourceSample(cimSable_cimMovingEraInput,luv,lm))return false;}
        else lm=cimSable_cimMovingScene?texture(Sampler2,clamp(vec2(luv)/256.,vec2(.5/16.),vec2(15.5/16.))):sample_lightmap(Sampler2,luv);'''
 movingSample1='''vec4 lm;bool reused=false;
        for(int p=0;p<j&&cimSable_cimMovingEraMode!=0u;p++)if(all(equal(priorUv[p],luv))){lm=priorLm[p];reused=true;break;}
        if(!reused){
            if(cimSable_cimMovingEraMode!=0u){if(!cimSable_cimMovingSourceSample(cimSable_cimMovingEraInput,luv,lm))return false;}
            else lm=cimSable_cimMovingScene?texture(Sampler2,clamp(vec2(luv)/256.,vec2(.5/16.),vec2(15.5/16.))):sample_lightmap(Sampler2,luv);
        }
        priorUv[j]=luv;priorLm[j]=lm;'''
 cached=movingSample1 in movingtail
 sample=movingSample1 if cached else movingSample0
 need(sample in movingtail,'native moving source LM semantics drift')
 # Other prefix loop source code is identical, excluding declarations and
 # source per-corner tail. Verify exact common core between old modes.
 shared='''uint k=ks[j],v=hit.bakedColors[j],bakedUV;if(!cimTypedQ(hit.ordinal,20u+k,bakedUV))return false;
        uvec4 base=uvec4(v&255u,(v>>8u)&255u,(v>>16u)&255u,v>>24u);
        uvec4 rgba=cimNativeSourceRGBA(base,shade[int(k)],tint,1.0);uint uv=cimNativeBakedUV2(light[int(k)],bakedUV);ivec2 luv=ivec2(int(uv&65535u),int(uv>>16u));if(any(greaterThan(luv,ivec2(240))))return false;'''
 need(shared in ordinarytail and shared in movingtail,'native raw vertex light computation differs')
 tail='''color=hit.surface*(lit[0]*hit.bary.x+lit[1]*hit.bary.y+lit[2]*hit.bary.z);spherical=dot(sph,hit.bary);cylindrical=dot(cyl,hit.bary);return true;'''
 need(tail in ordinarytail and tail in movingtail,'native output interpolation changed')
 postmove='''if(cimSable_cimMovingScene){uint normalWord;if(!cimTypedQ(hit.ordinal,40u+k,normalWord))return false;lit[j].rgb*=cimSable_cimMovingNativeDirectionShade(cimSable_cimMovingPose,normalWord);}
        vec3 wp=cimSable_cimMovingWorldPoint(origin,pos[int(k)]);sph[j]=fog_spherical_distance(wp);cyl[j]=fog_cylindrical_distance(wp);'''
 postordinary='sph[j]=fog_spherical_distance(origin+pos[int(k)]);cyl[j]=fog_cylindrical_distance(origin+pos[int(k)]);'
 need(postmove in movingtail and postordinary in ordinarytail,'native source position/fog or rotated normal semantics drift')
 # Cache replacement keeps original earliest match order and only writes
 # entries that can be consumed later; no dynamic 3-element local LM arrays.
 cacheDecl='ivec2 priorUv0=ivec2(0),priorUv1=ivec2(0);vec4 priorLm0=vec4(0),priorLm1=vec4(0);' if cached else ''
 sampleMoving='''if(cimSable_cimMovingEraMode!=0u){
                '''+('''if(j>0&&all(equal(priorUv0,luv)))lm=priorLm0;
                else if(j>1&&all(equal(priorUv1,luv)))lm=priorLm1;
                else ''' if cached else '')+'''if(!cimSable_cimMovingSourceSample(cimSable_cimMovingEraInput,luv,lm))return false;
            }else lm=cimSable_cimMovingScene?texture(Sampler2,clamp(vec2(luv)/256.,vec2(.5/16.),vec2(15.5/16.))):sample_lightmap(Sampler2,luv);'''
 if cached:sampleMoving+='\n            if(j==0){priorUv0=luv;priorLm0=lm;}else if(j==1){priorUv1=luv;priorLm1=lm;}'
 unified=ordinaryprefix+'''uvec3 ks=cimNativeQuadTriangleIndices(hit.triangle);vec4 lit[3];vec3 sph,cyl;
    '''+cacheDecl+'''
    for(int j=0;j<3;j++){
        '''+shared+'''
        vec4 lm;
        if(cimNativeCommonMovingRay){
            '''+sampleMoving+'''
        }else{if(cimKind2SourceEra){if(!cimKind2EraSample(luv,lm))return false;}else lm=sample_lightmap(Sampler2,luv);}
        lit[j]=vec4(rgba)/255.*lm;
        if(cimNativeCommonMovingRay){
            '''+postmove+'''
        }else{'''+postordinary+'''}
    }
    '''+tail+'\n}'
 # Move shared function to existing moving definition so both source-mode
 # helper declarations are available. No caller before this point on frozen
 # sources; main and source Sable fragment both later.
 s=replace_exact(s,ordinary,'')
 s=replace_exact(s,moving,unified)
 s=replace_exact(s,'cimSable_cimVisLight(selected,best,selectedOrigin,color,sph,cyl)','cimVisLight(selected,best,selectedOrigin,color,sph,cyl)')
 need(s.count('cimVisLight(')==3 and 'cimSable_cimVisLight(' not in s,'native source light callsite mismatch')
 return s,{'sourceBytesBefore':len(before.encode()),'sourceBytesAfter':len(s.encode()),'originalAOIdenticalPrefixSHA256':sha(normalize(ordinaryprefix.replace('cimVisLight(','sourceLight('))),'originalNativeHeavyAOCallsitesBeforeAfter':[2,1],'sourceMovingCacheScalarized':cached,'oldOrdinaryFunctionSHA256':sha(ordinary),'oldMovingFunctionSHA256':sha(moving),'sharedFunctionSHA256':sha(unified),'sourceOnly':True}
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('--base',type=P,required=True);a.add_argument('--exact-base-sha1',required=True);a.add_argument('--linked-dir',type=P,required=True);a.add_argument('--out',type=P,required=True);a=a.parse_args()
 need(hashlib.sha1(a.base.read_bytes()).hexdigest()==a.exact_base_sha1,'unexpected source convergence base');a.out.mkdir(parents=True,exist_ok=False)
 with zipfile.ZipFile(a.base)as z:
  sf,proof=patch(z.read(FP).decode());(a.out/'text.fsh').write_text(sf);dest=a.out/'CIM-LIVE-NATIVE-RENDERER-TERRAIN-LIGHT-CONVERGED-QA.zip'
  with zipfile.ZipFile(dest,'w',zipfile.ZIP_DEFLATED)as dst:
   for i in z.infolist():dst.writestr(copy.copy(i),sf.encode()if i.filename==FP else z.read(i.filename))
  with zipfile.ZipFile(dest)as zz:
   need(z.namelist()==zz.namelist(),'source exact entry order changed');unchanged=0
   for n in z.namelist():
    if n==FP:continue
    need(z.read(n)==zz.read(n),'unrelated original source resource changed '+n);unchanged+=1
  links=[]
  for vert in sorted(a.linked_dir.glob('text-*.vert')):
   frag=vert.with_suffix('.frag');need(frag.is_file(),'actual native variant absent')
   vv=a.out/vert.name;ff=a.out/frag.name;vv.write_bytes(vert.read_bytes());f,_=patch(frag.read_text());ff.write_text(f)
   r=subprocess.run(['glslangValidator','-l',str(vv),str(ff)],capture_output=True,text=True,timeout=60);(a.out/(vert.stem+'.log')).write_text(r.stdout+r.stderr);links.append({'variant':vert.stem,'exit':r.returncode});need(r.returncode==0,r.stdout+r.stderr)
  need(len(links)==8,'exact eight native variants required')
  proof.update(basePackSHA1=a.exact_base_sha1,candidatePackSHA1=hashlib.sha1(dest.read_bytes()).hexdigest(),candidatePackSHA256=sha(dest.read_bytes()),unchangedResourceEntries=unchanged,allEightNativeLinked=True,actualStockGPUorVisualMeasured=False)
  (a.out/'proof.json').write_text(json.dumps(proof,indent=2)+'\n');print(json.dumps(proof))
if __name__=='__main__':main()
