#!/usr/bin/env python3
"""Source-only native original Voxy local face-bank and moving-scene
validated flat handoff. Exact existing page formats and varying locations;
fallback unchanged for larger/unqualified banks or moving instance batches.
No source/target final frame or geometry generation.
"""
import argparse,copy,hashlib,json,pathlib,re,subprocess,zipfile
P=pathlib.Path
EXPECTED='a900a4401bb58dd7d77dc9cd0aa89459ca4ea1d4'
VP='assets/minecraft/shaders/core/text.vsh';FP='assets/minecraft/shaders/core/text.fsh'
sha=lambda b:hashlib.sha256(b).hexdigest()
def need(x,msg):
 if not x:raise ValueError(msg)
def replace(s,a,b):
 need(s.count(a)==1,'source anchor '+a[:120]+' count '+str(s.count(a)));return s.replace(a,b)
def fn(s,n):
 m=re.search(r'\b[A-Za-z_][A-Za-z_0-9]*\s+'+re.escape(n)+r'\s*\([^;{}]*\)\s*\{',s);need(m is not None,'source function '+n)
 i=m.end();b=1
 while b and i<len(s):b+=(s[i]=='{')-(s[i]=='}');i+=1
 need(b==0,'source braces '+n);return m.start(),i,s[m.start():i]
def modfn(s,n,func):
 a,b,t=fn(s,n);return s[:a]+func(t)+s[b:]
def insert_before_fn(s,n,helper):
 a,_,_=fn(s,n);return s[:a]+helper+'\n'+s[a:]
def voxy_vertex(s,fragment):
 # Copy only our prior exact source-interoperability validators (not native
 # Voxy original source code). Used once per vertex, not every candidate
 # fragment. Material body exact guard remains the original one.
 p=fn(fragment,'cimVoxyMaterialNumber')[2]
 p+='\n'+re.search(r'struct CimVoxyFaceMaterial\s*\{[^}]+\};',fragment).group()
 p+='\n'+fn(fragment,'cimVoxyFaceMaterialHeader')[2]
 p+="""
void cimVoxyFlatPut(inout uint b[24],uint at,uint width,uint value){
 uint i=at>>5u,shift=at&31u;b[i]|=value<<shift;
 if(shift+width>32u)b[i+1u]|=value>>(32u-shift);
}
bool cimVoxyPrepareFlatMaterialBank(CimVoxyCommonPage h,out uint b[24]){
 if(h.matCount==0u||h.matCount>15u)return false;
 for(uint i=0u;i<24u;i++)b[i]=0u;uint prior=0u;
 for(uint i=0u;i<h.matCount;i++){
  uint key,at,size,p=CIM_VOXY_COMMON_BANK+10u*i;
  if(!cimVoxyCommonWord(p,3u,key)||key>=393216u||(i>0u&&key<=prior)||!cimVoxyCommonWord(p+3u,4u,at)||!cimVoxyCommonWord(p+7u,3u,size)||at<CIM_VOXY_COMMON_BANK+10u*h.matCount||at>=h.colorOff||size>h.colorOff-at)return false;
  cimVoxyLocalMaterialBase=at;CimVoxyFaceMaterial m;
  if(!cimVoxyFaceMaterialHeader(size,key/6u,key%6u,m))return false;
  uint bit=50u*i;cimVoxyFlatPut(b,bit,19u,key);cimVoxyFlatPut(b,bit+19u,14u,at);
  cimVoxyFlatPut(b,bit+33u,9u,m.palette);cimVoxyFlatPut(b,bit+42u,5u,m.radixGroup);cimVoxyFlatPut(b,bit+47u,3u,m.radixDigits);prior=key;
 }
 return true;
}
"""
 # Generic helper currently later than header; place before shared marker
 # function in same guarded source region but AFTER common Voxy definitions.
 s=insert_before_fn(s,'cimSable_cimClusterHeader',p)
 def main(t):
  return replace(t,'cimClusterMeta3=uvec4(h.colorOff,h.colorSize,h.bankEnd,h.modelWidth);','''uint nativeFaceBank[24];bool faceBank=false;
        vec2 viewportPixels=max(bounds.zw-bounds.xy,vec2(0.))*ScreenSize*.5;
        // Exact fallback for small projected source pages; this only chooses
        // which mathematically identical material lookup route is used.
        if(h.matCount<=15u&&viewportPixels.x*viewportPixels.y>=64.*float(h.matCount))faceBank=cimVoxyPrepareFlatMaterialBank(h,nativeFaceBank);
        cimClusterMeta3=uvec4(h.colorOff,h.colorSize,h.bankEnd,h.modelWidth|(faceBank?0x80000000u:0u));
        if(faceBank){
            cimClusterMeta4=uvec4(nativeFaceBank[0],nativeFaceBank[1],nativeFaceBank[2],nativeFaceBank[3]);cimClusterMeta5=uvec4(nativeFaceBank[4],nativeFaceBank[5],nativeFaceBank[6],nativeFaceBank[7]);
            cimClusterRect0=uvec4(nativeFaceBank[8],nativeFaceBank[9],nativeFaceBank[10],nativeFaceBank[11]);cimClusterRect1=uvec4(nativeFaceBank[12],nativeFaceBank[13],nativeFaceBank[14],nativeFaceBank[15]);
            cimClusterRect2=uvec4(nativeFaceBank[16],nativeFaceBank[17],nativeFaceBank[18],nativeFaceBank[19]);cimResidentSelected=uvec4(nativeFaceBank[20],nativeFaceBank[21],nativeFaceBank[22],nativeFaceBank[23]);
        }''')
 return modfn(s,'main',main)
def voxy_fragment(s):
 p="""bool cimVoxyFlatMaterialBank;
uint cimVoxyFlatWord(uint i){
 uint g=i>>2u,k=i&3u;
 if(g==0u)return cimClusterMeta4[k];if(g==1u)return cimClusterMeta5[k];
 if(g==2u)return cimClusterRect0[k];if(g==3u)return cimClusterRect1[k];
 if(g==4u)return cimClusterRect2[k];return cimResidentSelected[k];
}
uint cimVoxyFlatGet(uint at,uint width){
 uint i=at>>5u,shift=at&31u,value=cimVoxyFlatWord(i)>>shift;
 if(shift+width>32u)value|=cimVoxyFlatWord(i+1u)<<(32u-shift);
 return value&((1u<<width)-1u);
}
bool cimVoxyFlatFind(CimVoxyCommonPage h,uint model,uint face,out CimVoxyFaceMaterial m){
 if(h.matCount==0u||h.matCount>15u)return false;
 uint wanted=model*6u+face,lo=0u,hi=h.matCount;
 for(uint i=0u;i<4u&&lo<hi;i++){uint mid=(lo+hi)>>1u,k=cimVoxyFlatGet(50u*mid,19u);if(k<wanted)lo=mid+1u;else hi=mid;}
 if(lo>=h.matCount)return false;uint bit=50u*lo;
 if(cimVoxyFlatGet(bit,19u)!=wanted)return false;
 uint at=cimVoxyFlatGet(bit+19u,14u),pal=cimVoxyFlatGet(bit+33u,9u),g=cimVoxyFlatGet(bit+42u,5u),d=cimVoxyFlatGet(bit+47u,3u);
 if(at<CIM_VOXY_COMMON_BANK+10u*h.matCount||at>=h.colorOff||pal<2u||pal>405u||g==0u||d==0u||d>4u)return false;
 cimVoxyLocalMaterialBase=at;m=CimVoxyFaceMaterial(model,face,pal,g,d);return true;
}
"""
 s=insert_before_fn(s,'cimVoxyFindOriginalMaterial',p)
 s=modfn(s,'cimVoxyFindOriginalMaterial',lambda t:replace(t,'uint wanted=model*6u+face,lo=0u,hi=h.matCount;','if(cimVoxyFlatMaterialBank)return cimVoxyFlatFind(h,model,face,m);\n uint wanted=model*6u+face,lo=0u,hi=h.matCount;'))
 def main(t):
  t=replace(t,'if(cimClusterMeta2.w==CIM_VOXY_MODE){','if(cimClusterMeta2.w==CIM_VOXY_MODE){\n        cimVoxyFlatMaterialBank=(cimClusterMeta3.w&0x80000000u)!=0u;')
  return replace(t,'cimClusterMeta0.z,cimClusterMeta3.w,cimClusterMeta1.x','cimClusterMeta0.z,cimClusterMeta3.w&255u,cimClusterMeta1.x')
 return modfn(s,'main',main)
def moving_vertex(s):
 p="""
// The six-instance route still uses all screen rectangles normally. The
// native single-instance moving route has ten unused flat words. Bind the
// exact vertex-validated scene directory and BVH root to this primitive.
bool cimMovingOneCache(CimCluster h,CimClusterInstance m,CimClusterAccel a,out uint w[10]){
 ivec3 cell=m.sourcePosition-h.cellOrigin;
 if(any(lessThan(cell,ivec3(0)))||any(greaterThanEqual(cell,ivec3(h.dimensions)))||any(greaterThan(cell,ivec3(127)))||m.id>65535u||m.quadCount==0u||m.quadCount>64u||m.materialCount==0u||m.materialCount>16u||m.quadStart>=16384u||m.materialStart>=16384u||m.bvhStart>=4096u||a.nodeCount>128u||a.ordinalCount>64u||(a.root!=0xffffffffu&&a.root>=128u))return false;
 w[0]=m.id|(m.quadCount<<16u)|(m.materialCount<<23u);
 w[1]=m.quadStart|(m.materialStart<<14u);
 w[2]=m.bvhStart|(a.nodeCount<<12u)|(a.ordinalCount<<20u);
 w[3]=uint(cell.x)|(uint(cell.y)<<7u)|(uint(cell.z)<<14u)|((a.root==0xffffffffu?255u:a.root)<<21u);
 w[4]=floatBitsToUint(a.lo.x);w[5]=floatBitsToUint(a.lo.y);w[6]=floatBitsToUint(a.lo.z);
 w[7]=floatBitsToUint(a.hi.x);w[8]=floatBitsToUint(a.hi.y);w[9]=floatBitsToUint(a.hi.z);return true;
}
"""
 s=insert_before_fn(s,'cimSableAggregateMain',p)
 def edit(t):
  t=replace(t,'uvec2 contextFaces[6];for(int i=0;i<6;i++)','uvec2 contextFaces[6];uint oneCache[10];bool cachedOne=false;for(int i=0;i<6;i++)')
  t=replace(t,'if((contextFaces[int(i)].x&0x80000000u)!=0u&&!cimSable_cimCtxValidateMaterialBank(h,m,resident.end))return;','if((contextFaces[int(i)].x&0x80000000u)!=0u&&!cimSable_cimCtxValidateMaterialBank(h,m,resident.end))return;\n            if(cimSable_cimMovingScene&&resident.count==1u)cachedOne=cimMovingOneCache(h,m,a,oneCache);')
  t=replace(t,'cimClusterRect0=uvec4(rects[0],rects[1]);cimClusterRect1=uvec4(rects[2],rects[3]);cimClusterRect2=uvec4(rects[4],rects[5]);','''cimClusterRect0=uvec4(rects[0],rects[1]);cimClusterRect1=uvec4(rects[2],rects[3]);cimClusterRect2=uvec4(rects[4],rects[5]);
        if(cachedOne){cimResidentSelected.w|=0x40000000u;cimClusterRect0.zw=uvec2(oneCache[0],oneCache[1]);cimClusterRect1=uvec4(oneCache[2],oneCache[3],oneCache[4],oneCache[5]);cimClusterRect2=uvec4(oneCache[6],oneCache[7],oneCache[8],oneCache[9]);}''')
  return t
 return modfn(s,'cimSableAggregateMain',edit)
def moving_fragment(s):
 p="""
// Unused in multi-instance route. Directory sourceHash/nativeState are
// already validated on the same native draw's vertex; downstream readers
// consume only the preserved actual program ranges/position and accel.
bool cimMovingReadOneCache(CimCluster h,out CimClusterInstance m,out CimClusterAccel a){
 uint x=cimClusterRect0.z,y=cimClusterRect0.w,z=cimClusterRect1.x,w=cimClusterRect1.y;
 uint id=x&65535u,quads=(x>>16u)&127u,mats=(x>>23u)&31u,qStart=y&16383u,mStart=(y>>14u)&16383u;
 uint bStart=z&4095u,nodes=(z>>12u)&255u,ords=(z>>20u)&127u,root=(w>>21u)&255u;
 ivec3 pos=ivec3(w&127u,(w>>7u)&127u,(w>>14u)&127u);
 if(any(greaterThanEqual(pos,ivec3(h.dimensions)))||quads==0u||quads>64u||mats==0u||mats>16u||nodes>128u||ords>64u||(root!=255u&&root>=nodes))return false;
 vec3 lo=uintBitsToFloat(uvec3(cimClusterRect1.zw,cimClusterRect2.x)),hi=uintBitsToFloat(cimClusterRect2.yzw);
 if(!cimVisFinite(lo)||!cimVisFinite(hi)||any(greaterThan(lo,hi)))return false;
 a=CimClusterAccel(nodes,ords,root==255u?0xffffffffu:root,lo,hi);
 m=CimClusterInstance(id,h.cellOrigin+pos,qStart,quads,mStart,mats,bStart,12u+4u*nodes+((ords+1u)>>1u),0u,uvec3(0));return true;
}
"""
 s=insert_before_fn(s,'cimSableAggregateMain',p)
 def main(t):
  t=replace(t,'uint instanceCount=(cimResidentSelected.w>>16u)&255u,instanceOff=cimResidentSelected.w&65535u;','uint instanceCount=(cimResidentSelected.w>>16u)&255u,instanceOff=cimResidentSelected.w&65535u;\n        bool cachedOne=cimSable_cimMovingScene&&instanceCount==1u&&(cimResidentSelected.w&0x40000000u)!=0u;')
  t=replace(t,'ivec3 pos;uint first,count;if(!cimResidentPosition(instanceOff,i,pos,first,count))discard;\n            CimClusterInstance m;CimClusterAccel a;\n            if(!cimSable_cimVisClusterInstance(cimVisCluster,program,pos,m,a))discard;','''CimClusterInstance m;CimClusterAccel a;
            if(cachedOne){if(!cimMovingReadOneCache(cimVisCluster,m,a))discard;}
            else{ivec3 pos;uint first,count;if(!cimResidentPosition(instanceOff,i,pos,first,count)||!cimSable_cimVisClusterInstance(cimVisCluster,program,pos,m,a))discard;}''')
  # Current source environment header/FNV validated by same native vertex.
  # The fragment still reads original raw scalar fields and validates known
  # source environment before computing source native lighting.
  t=replace(t,'if(cimSable_cimMovingEraMode!=0u){uint currentMode;if(!cimSable_cimMovingScene||!cimSable_cimMovingSourceEnvironment(cimCtxMaterialEnd,currentMode,cimSable_cimMovingEraInput)||currentMode!=cimSable_cimMovingEraMode)discard;}','if(cimSable_cimMovingEraMode!=0u){if(!cimSable_cimMovingScene||!cimSable_cimMovingSourceEnvironmentValidated(cimCtxMaterialEnd,cimSable_cimMovingEraMode,cimSable_cimMovingEraInput))discard;}')
  return t
 s=modfn(s,'cimSableAggregateMain',main)
 def env(t):
  # Preserve identical typed constructor expression and source-known gate.
  start=t.index('    e=CimSourceLightmapInput(');end=t.index('    mode=w[2];return true;')
  payload=t[start:end]
  return '''bool cimSable_cimMovingSourceEnvironmentValidated(uint residentEnd,uint mode,out CimSourceLightmapInput e){
    if(residentEnd>16000u||(mode!=2u&&mode!=6u))return false;
    uint w[22];for(uint i=3u;i<=18u;i++)if(!cimOpticalWord(Sampler0,ivec2(0),16000u+5u*i,5u,w[i]))return false;
'''+payload+'''    return true;
}'''
 need(len(re.findall(r'\bcimSable_cimMovingSourceEnvironment\(',s))==1,'other source fragment environment consumer')
 s=modfn(s,'cimSable_cimMovingSourceEnvironment',env)
 def light(t):
  t=replace(t,'vec4 lit[3];vec3 sph,cyl;','vec4 lit[3],priorLm[3];ivec2 priorUv[3];vec3 sph,cyl;')
  t=replace(t,'''vec4 lm;
        if(cimSable_cimMovingEraMode!=0u){if(!cimSable_cimMovingSourceSample(cimSable_cimMovingEraInput,luv,lm))return false;}
        else lm=cimSable_cimMovingScene?texture(Sampler2,clamp(vec2(luv)/256.,vec2(.5/16.),vec2(15.5/16.))):sample_lightmap(Sampler2,luv);''','''vec4 lm;bool reused=false;
        for(int p=0;p<j;p++)if(all(equal(priorUv[p],luv))){lm=priorLm[p];reused=true;break;}
        if(!reused){
            if(cimSable_cimMovingEraMode!=0u){if(!cimSable_cimMovingSourceSample(cimSable_cimMovingEraInput,luv,lm))return false;}
            else lm=cimSable_cimMovingScene?texture(Sampler2,clamp(vec2(luv)/256.,vec2(.5/16.),vec2(15.5/16.))):sample_lightmap(Sampler2,luv);
        }
        priorUv[j]=luv;priorLm[j]=lm;''')
  return t
 # Only cache source-era raw recipe; target texture calls use implicit
 # derivatives? lightmap texture has ordinary bilinear known but preserve
 # original legacy sampling when mode zero for all unsupported settings.
 def light_source_only(t):
  u=light(t)
  return replace(u,'for(int p=0;p<j;p++)if(all(equal(priorUv[p],luv)))','for(int p=0;p<j&&cimSable_cimMovingEraMode!=0u;p++)if(all(equal(priorUv[p],luv)))')
 s=modfn(s,'cimSable_cimVisLight',light_source_only)
 return s
def patch(v,f):
 vv=voxy_vertex(v,f);ff=voxy_fragment(f);vv=moving_vertex(vv);ff=moving_fragment(ff)
 for old,new in ((v,vv),(f,ff)):
  need(re.findall(r'layout\(location\s*=\s*\d+\)[^;]+;',old)==re.findall(r'layout\(location\s*=\s*\d+\)[^;]+;',new),'native text varying locations changed')
 return vv,ff
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('--base',type=P,required=True);a.add_argument('--linked-dir',type=P,required=True);a.add_argument('--out',type=P,required=True);a=a.parse_args();need(hashlib.sha1(a.base.read_bytes()).hexdigest()==EXPECTED,'source pinned aggregate base mismatch');a.out.mkdir(parents=True,exist_ok=False)
 z=zipfile.ZipFile(a.base);v=z.read(VP).decode();f=z.read(FP).decode();vv,ff=patch(v,f);p=a.out/'CIM-LIVE-NATIVE-RENDERER-HANDOFF-CACHE-QA.zip';(a.out/'text.vsh').write_text(vv);(a.out/'text.fsh').write_text(ff)
 with zipfile.ZipFile(p,'w',zipfile.ZIP_DEFLATED)as dst:
  for i in z.infolist():dst.writestr(copy.copy(i),vv.encode()if i.filename==VP else ff.encode()if i.filename==FP else z.read(i.filename))
 zz=zipfile.ZipFile(p);need(z.namelist()==zz.namelist(),'source archive entry identity');n=0
 for name in z.namelist():
  if name in (VP,FP):continue
  need(z.read(name)==zz.read(name),'unrelated source resource changed');n+=1
 links=[]
 for vert in sorted(a.linked_dir.glob('text-*.vert')):
  frag=vert.with_suffix('.frag');a0,b0=patch(vert.read_text(),frag.read_text());va=a.out/vert.name;fa=a.out/frag.name;va.write_text(a0);fa.write_text(b0);r=subprocess.run(['glslangValidator','-l',str(va),str(fa)],capture_output=True,text=True,timeout=60);(a.out/(vert.stem+'.log')).write_text(r.stdout+r.stderr);links.append(r.returncode);need(r.returncode==0,r.stdout+r.stderr)
 need(len(links)==8,'all 8 source native variants required')
 out={'scope':__doc__,'basePackSha1':EXPECTED,'candidateSHA1':hashlib.sha1(p.read_bytes()).hexdigest(),'candidateSHA256':sha(p.read_bytes()),'allEightNativeVariantsLinked':True,'nonTextResourcesExact':n,'noNewVaryings':True,'nativeVoxyFaceMaterialCacheCap':15,'nativeVoxyCacheMinimumProjectedPixelsPerMaterial':64,'movingSingleInstanceCache':True,'movingSourceRecipeRepeatedIdenticalUvReuse':True,'movingSourceEnvironmentRawWordsRemoved':7,'vertexBytesBefore':len(v.encode()),'vertexBytesAfter':len(vv.encode()),'fragmentBytesBefore':len(f.encode()),'fragmentBytesAfter':len(ff.encode()),'runtimeFPSMeasured':False,'nativeColdCompileMeasured':False,'stockVisualParityMeasured':False}
 (a.out/'proof.json').write_text(json.dumps(out,indent=2)+'\n');print(out)
if __name__=='__main__':main()
