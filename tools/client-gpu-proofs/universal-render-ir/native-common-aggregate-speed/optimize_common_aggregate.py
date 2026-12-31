#!/usr/bin/env python3
"""Exact source-only common native text optimizer for the pinned aggregate.
No original source material, page ABI, pack resource, shader varying count
or rendering feature changes. Pinned source transforms fail closed on drift.
Actual GPU cold link or visual parity must be measured separately.
"""
import argparse,collections,copy,hashlib,json,pathlib,re,struct,subprocess,zipfile
P=pathlib.Path
EXPECTED='5932f2322fa1280fd2e7d623ea1f13c6951d3d9f'
VP='assets/minecraft/shaders/core/text.vsh';FP='assets/minecraft/shaders/core/text.fsh'
sha=lambda x:hashlib.sha256(x).hexdigest()
def need(x,msg):
 if not x:raise ValueError(msg)
def replace(s,a,b):
 need(s.count(a)==1,'source anchor occurrence '+repr(a[:120])+' count='+str(s.count(a)));return s.replace(a,b)
def fn(s,n):
 m=re.search(r'\b[A-Za-z_][A-Za-z_0-9]*\s+'+re.escape(n)+r'\s*\([^;{}]*\)\s*\{',s)
 need(m is not None,'source function missing '+n);j=m.end();depth=1
 while j<len(s)and depth:
  depth+=(s[j]=='{')-(s[j]=='}');j+=1
 need(depth==0,'source function braces '+n)
 return m.start(),j,s[m.start():j]
def textnorm(s):
 s=re.sub(r'/\*.*?\*/','',s,flags=re.S);s=re.sub(r'//[^\n]*','',s)
 return re.sub(r'\s+','',s)
def dropfn(s,n):
 a,b,_=fn(s,n);return s[:a]+s[b:]
def modfn(s,n,func):
 a,b,t=fn(s,n);return s[:a]+func(t)+s[b:]
def word_fast(s,report):
 # Every native source symbol is an integer 0..191 and the accumulator
 # starts at zero. 192**4-1 = 1,358,954,495 < u32 max. Thus overflow
 # impossible in first four digits. Fifth and later exact quotient guard.
 a='v>(0xffffffffu-s)/192u'
 s=modfn(s,'cimOpticalWord',lambda t:replace(t,a,'(j>=4u&&(v>22369621u||(v==22369621u&&s>63u)))'));report['genericOpticalOverflowSimplified']=True
 for n in ('cimVoxyMeshRead32','cimVoxyMaterialNumber'):
  if re.search(r'\bbool '+n+r'\(',s):
   def edit(t):
    need(t.count('v>(0xffffffffu-d)/192u')==1,'source native Voxy word overflow anchor')
    return t.replace('v>(0xffffffffu-d)/192u','(i>=4u&&(v>22369621u||(v==22369621u&&d>63u)))')
   s=modfn(s,n,edit);report[n+'OverflowSimplified']=True
 if re.search(r'\bbool cimGui_rawWord\(',s):
  s=modfn(s,'cimGui_rawWord',lambda t:replace(t,'v>(0xffffffffu-a)/192u','(j>=4&&(v>22369621u||(v==22369621u&&a>63u)))'))
  report['guiWordOverflowSimplified']=True
 if re.search(r'\bbool cimPWord\(',s):
  s=modfn(s,'cimPWord',lambda t:replace(t,'value>22369621u||(value==22369621u&&sym>63u)','(k>=4u&&(value>22369621u||(value==22369621u&&sym>63u)))'))
  report['particleWordOverflowSimplified']=True
 return s
def marker_once(s,report):
 # Read the five original source prefix texels once. Preserve native RGB
 # conversion, GUI clamp path, and stricter particle alpha gate separately.
 helper="""// Shared native page marker prepass: one source texture prefix, same
// original RGB / alpha rules for all source capabilities.
void cimAggregateMarkerPrefix(out uint nativeMagic,out uint guiMagic,out bool particleOpaque){
    nativeMagic=0u;guiMagic=0u;particleOpaque=false;
    if(textureSize(Sampler0,0)!=ivec2(128))return;
    uint nv=0u,gv=0u;bool nativeOK=true,guiOK=true,opaque=true;
    for(uint i=0u;i<5u;i++){
        vec4 p=texelFetch(Sampler0,ivec2(int(i),0),0);
        uvec3 rgb=uvec3(round(p.rgb*255.));
        uint code=(rgb.x<<16u)|(rgb.y<<8u)|rgb.z,ds=0u;
        bool ok=cimNativeMapSymbol(code,ds)&&ds<192u;
        if(!ok||(i==4u&&(nv>22369621u||(nv==22369621u&&ds>63u))))nativeOK=false;
        if(nativeOK)nv=nv*192u+ds;
        uint gc=cimGui_rgb24(p),gd=0u;bool go;
        if(gc==code){go=ok;gd=ds;}else go=cimNativeMapSymbol(gc,gd);
        if(!go||(i==4u&&(gv>22369621u||(gv==22369621u&&gd>63u))))guiOK=false;
        if(guiOK)gv=gv*192u+gd;
        if(p.a<.99)opaque=false;
        if(!nativeOK&&!guiOK)break;
    }
    if(nativeOK)nativeMagic=nv;if(guiOK)guiMagic=gv;
    particleOpaque=nativeOK&&opaque;
}
"""
 # insert helper in existing common guard by placing it before first Sable
 # marker; all required decoder functions are already in lexical scope.
 a,b,t=fn(s,'cimSableAggregateMarker');s=s[:a]+helper+s[b:]
 # All source marker calls replaced at known sites in main and Sable dispatch.
 s=modfn(s,'cimSableAggregateMain',lambda t:replace(replace(replace(t,'void cimSableAggregateMain()','void cimSableAggregateMain(bool fly)'), 'if(cimSable_cimFlyMarker()){','if(fly){'),'if(cimVisClusterMarker()){','if(!fly){'))
 s=modfn(s,'cimPRender',lambda t:replace(replace(t,'bool cimPRender()','bool cimPRender(bool marker)'),'if(!cimPMarker())return false;','if(!marker)return false;'))
 def main(t):
  t=replace(t,'cimResidentSelected=uvec4(0xffffffffu);','cimResidentSelected=uvec4(0xffffffffu);\n    uint cimNativeMagic,cimGuiMagic;bool cimParticleOpaque;cimAggregateMarkerPrefix(cimNativeMagic,cimGuiMagic,cimParticleOpaque);')
  t=replace(t,'if(cimVoxyCommonMarker()){','if(cimNativeMagic==CIM_VOXY_COMMON_MAGIC){')
  t=replace(t,'uint cimEntityMagic;\n    if(all(equal(textureSize(Sampler0,0),ivec2(128)))&&cimNativeEntityWord(Sampler0,0u,cimEntityMagic)&&cimEntityMagic==0x43494d45u){','if(cimNativeMagic==0x43494d45u){')
  t=replace(t,'if(cimItemPageMarker(Sampler0)){','if(cimNativeMagic==CIM_ITEM_PAGE_MAGIC){')
  t=replace(t,'uint cimGuiMg;\n    if(all(equal(textureSize(Sampler0,0),ivec2(128))) && cimGui_rawWord(Sampler0,0,cimGuiMg) && cimGuiMg==0x43494d47u){','if(cimGuiMagic==0x43494d47u){')
  t=replace(t,'if(cimPRender())return;','if(cimPRender(cimNativeMagic==CIM_PARTICLE_MAGIC&&cimParticleOpaque))return;')
  t=replace(t,'if(cimSableAggregateMarker()){cimSableAggregateMain();return;}','uint cimClusterAbi;bool cimFly=cimNativeMagic==cimSable_CIM_FLY_MAGIC;\n    if(cimFly||(cimNativeMagic==0x43494d43u&&cimOpticalWord(Sampler0,ivec2(0),5u,5u,cimClusterAbi)&&cimClusterAbi==5u)){cimSableAggregateMain(cimFly);return;}')
  t=replace(t,'if(cimVisClusterMarker()){','if(cimNativeMagic==0x43494d43u){')
  return t
 s=modfn(s,'main',main)
 # Drop now-unused duplicate source marker helpers; prove no other references.
 for n in ('cimVoxyCommonMarker','cimItemPageMarker','cimPMarker','cimSable_cimFlyMarker','cimVisClusterMarker'):
  need(len(re.findall(r'\b'+n+r'\b',s))==1,'unexpected other marker call '+n);s=dropfn(s,n)
 report['sharedMarkerPrefix']=True;report['removedMarkerHelpers']=5;return s
def merge_dag(s,report):
 # Exact normalized duplicate source-bound context interpreter. Globals are
 # assigned at each source context entry; common and Sable branches are
 # mutually exclusive in main. Only duplicate DAG callbacks/base/length
 # state is shared, not unrelated moving/source rendering state.
 names=['cimCtxReadState','cimCtxDagReadSymbol','cimCtxDagGet','cimCtxDagStateRow','cimCtxDagTable','cimContextDagFaceIndex']
 hashes={}
 for n in names:
  _,_,a=fn(s,n);_,_,b=fn(s,'cimSable_'+n);need(textnorm(a)==textnorm(b.replace('cimSable_','')),'non-identical source context function '+n);hashes[n]=sha(textnorm(a).encode())
 _,_,p=fn(s,'cimSable_cimCtxFaceProgram')
 need('cimSable_cimCtxPhysicalBase=base;cimSable_cimCtxPhysicalWords=words;'in p and p.index('cimSable_cimCtxPhysicalBase=')<p.index('cimSable_cimContextDagVisibleFace('),'source moving context physical assignments missing')
 # Only the Sable read callback and source context entry refer to old state.
 for n in ('cimSable_cimCtxPhysicalBase','cimSable_cimCtxPhysicalWords'):
  _,_,rd=fn(s,'cimSable_cimCtxDagReadSymbol')
  need(s.count(n)==1+rd.count(n)+p.count(n),'unexpected shared context state reference '+n)
 need(len(re.findall(r'\bcimSable_cimCtxFaceProgram\(',s))==2,'source Sable context call graph drift')
 for n in names:
  s=dropfn(s,'cimSable_'+n)
  # Duplicate forward declarations (raw source callbacks) no longer needed.
  s=re.sub(r'\b(?:bool|CimCtxVal)\s+cimSable_'+re.escape(n)+r'\s*\([^;{}]*\)\s*;', '', s)
 for n in ('cimSable_cimCtxPhysicalBase','cimSable_cimCtxPhysicalWords'):
  s=replace(s,'uint '+n+';','')
  s=re.sub(r'\b'+n+r'\b',n.removeprefix('cimSable_'),s)
 for n in names:s=re.sub(r'\bcimSable_'+re.escape(n)+r'\b',n,s)
 report['deduplicatedExactContextFunctions']=hashes
 return s
def cime_vertex(s,report):
 # One validated raw source state array is reused by prepass and pose VM.
 def pose(t):
  t=replace(t,'out uint pose[144],out vec3 position,out float bodyYaw,out float sourceScale,out uint packedLight,out bool baby){\n uint w[81];if(!cimNativeEntityRawState(raw,h,w))return false;packedLight=w[6];for(int i=0;i<144;i++)pose[i]=0u;','uint w[81],out uint pose[144],out vec3 position,out float bodyYaw,out float sourceScale,out uint packedLight,out bool baby){\n packedLight=w[6];for(int i=0;i<144;i++)pose[i]=0u;')
  return t
 s=modfn(s,'cimNativeEntityEvaluateRawPose',pose)
 def pre(t):
  t=replace(t,'out uvec4 actorRoot,out uvec4 anglesPacked[6],out vec4 screen,out uint sourceLight){\n if(h.abi!=2u||h.parts==0u||h.parts>8u||!cimNativeEntitySourceGeometryEnvironmentCandidate(raw,h))return false;','out uvec4 actorRoot,out uvec4 anglesPacked[6],out vec4 screen,out uint sourceLight,out uint fogBits,out uint fogShape){\n uint state[81];if(h.abi!=2u||h.parts==0u||h.parts>8u||h.envMode!=1u||!cimNativeEntityRawState(raw,h,state)||state[5]==1u)return false;\n fogBits=state[78];fogShape=state[79];')
  return replace(t,'cimNativeEntityEvaluateRawPose(z,raw,h,cameraI,cameraF,poseWords,','cimNativeEntityEvaluateRawPose(z,raw,h,cameraI,cameraF,state,poseWords,')
 s=modfn(s,'cimNativeEntityCompactPrepass',pre)
 def main(t):
  t=replace(t,'CimNativeEntityPage h;uvec4 root,angles[6];vec4 r;uint light,z;','CimNativeEntityPage h;uvec4 root,angles[6];vec4 r;uint light,z,fogBits,fogShape;')
  t=replace(t,'ProjMat*ModelViewMat,root,angles,r,light))return;','ProjMat*ModelViewMat,root,angles,r,light,fogBits,fogShape))return;')
  # All packed fields are bounded by source exact native PageHeader;
  # source lighting already computed/validated once per vertex.
  t=replace(t,'cimClusterMeta2=uvec4(h.parts,h.epoch,light,0xfffffff6u);','''cimClusterMeta2=uvec4(h.parts|(h.quads<<4u)|((h.width-1u)<<12u)|((h.height-1u)<<20u),h.textureOff|(h.end<<14u),fogBits,0xfffffff6u);
        uvec3 nativeLightBytes=uvec3(round(sourceLight*255.));
        cimClusterRect2=uvec4(floatBitsToUint(ld0),nativeLightBytes.x|(nativeLightBytes.y<<8u)|(nativeLightBytes.z<<16u)|(fogShape<<24u));
        cimResidentSelected=uvec4(floatBitsToUint(ld1),h.epoch);''')
  return t
 s=modfn(s,'main',main)
 need(len(re.findall(r'\bcimNativeEntitySourceGeometryEnvironmentCandidate\(',s))==1,'remaining vertex duplicate candidate call')
 s=dropfn(s,'cimNativeEntitySourceGeometryEnvironmentCandidate')
 report['cimeVertexValidatedStateReuse']=81;return s
def cime_fragment(s,report):
 def ray(t):
  t=replace(t,'uint sourcePackedLight,vec3 ro,vec3 rd,out CimNativeEntityHit best){\n if(h.abi!=2u||h.parts==0u||h.parts>8u||!cimNativeEntitySourceGeometryEnvironmentCandidate(raw,h))return false;\n uint state[81];if(!cimNativeEntityRawState(raw,h,state)||state[6]!=sourcePackedLight)return false;','vec3 ld0,vec3 ld1,vec3 sourceLight,float fogStart,uint fogShape,vec3 ro,vec3 rd,out CimNativeEntityHit best){\n if(h.abi!=2u||h.parts==0u||h.parts>8u||h.envMode!=1u||fogShape>1u||!cimSourceEntityFinite(fogStart))return false;')
  t=replace(t,'vec3 ld0,ld1,sourceLight;if(!cimNativeEntitySourceLight(raw,h,sourcePackedLight,ld0,ld1,sourceLight))return false;','')
  t=replace(t,'best=CimNativeEntityHit(1.e20,vec4(0),0u);float fogStart=uintBitsToFloat(state[78]);','best=CimNativeEntityHit(1.e20,vec4(0),0u);')
  return replace(t,'fogDistances[k]=state[79]==1u?','fogDistances[k]=fogShape==1u?')
 s=modfn(s,'cimNativeEntityCompactRay',ray)
 def main(t):
  # Preserve raw zero-word barrier read. No static zero constant substitution.
  t=replace(t,'CimNativeEntityPage h;uint z;if(!cimNativeEntityWord(Sampler0,530u,z)||z!=0u||!cimNativeEntityPageHeader(Sampler0,h)||h.parts!=cimClusterMeta2.x||h.epoch!=cimClusterMeta2.y)discard;','''uint z;if(!cimNativeEntityWord(Sampler0,530u,z)||z!=0u)discard;
        uint size=cimClusterMeta2.x,parts=size&15u,quads=(size>>4u)&255u,width=1u+((size>>12u)&255u),height=1u+((size>>20u)&255u);
        uint texOff=cimClusterMeta2.y&16383u,end=(cimClusterMeta2.y>>14u)&16383u,epoch=cimResidentSelected.w;
        uint directory=2048u+45u*parts,quad=directory+45u*parts;
        if(parts==0u||parts>8u||quads==0u||quads>128u||texOff<=quad||end<=texOff||end>15872u||epoch==0u||(size>>28u)!=0u||(cimClusterMeta2.y>>28u)!=0u)discard;
        CimNativeEntityPage h=CimNativeEntityPage(2u,epoch,parts,quads,2048u,directory,quad,0u,0u,0u,0u,0u,0u,0u,texOff,width,height,end,0u,1u,uvec4(0));
        vec3 ld0=uintBitsToFloat(cimClusterRect2.xyz),ld1=uintBitsToFloat(cimResidentSelected.xyz);
        uint packedLight=cimClusterRect2.w,fogShape=packedLight>>24u;
        vec3 sourceLight=vec3(packedLight&255u,(packedLight>>8u)&255u,(packedLight>>16u)&255u)/255.;
        float fogStart=uintBitsToFloat(cimClusterMeta2.z);''')
  return replace(t,'cimNativeEntityCompactRay(z,Sampler0,h,cimClusterMeta0,angles,cimClusterMeta2.z,ro,rd,hit)','cimNativeEntityCompactRay(z,Sampler0,h,cimClusterMeta0,angles,ld0,ld1,sourceLight,fogStart,fogShape,ro,rd,hit)')
 s=modfn(s,'main',main)
 # Remove only now-unreferenced implementations; all source validation
 # remains exactly once in the identical vertex source prepass.
 for n in ('cimNativeEntitySourceGeometryEnvironmentCandidate','cimNativeEntityPageHeader','cimNativeEntityRawState','cimNativeEntitySourceLight'):
  need(len(re.findall(r'\b'+n+r'\(',s))==1,'other fragment consumer '+n);s=dropfn(s,n)
 report['cimeFragmentHeaderWordsRemovedPerPixel']=32+81+81+37
 report['cimeFragmentNativeMapTexelReadsRemovedPerPixel']=5*(32+81+81+37)
 return s
def patch(src,vert):
 rep={};s=word_fast(src,rep)
 if vert:s=marker_once(s,rep);s=merge_dag(s,rep);s=cime_vertex(s,rep)
 else:s=cime_fragment(s,rep)
 # All prior source varying declarations unchanged, including legacy HUD 15.
 need(re.findall(r'layout\(location\s*=\s*\d+\)[^;]+;',src)==re.findall(r'layout\(location\s*=\s*\d+\)[^;]+;',s),'varying interface changed')
 # Preserve exact established legacy native fallback.
 a=src.rfind('#ifdef IS_GRAYSCALE')if not vert else src.rfind('vec3 cimLegacyPosition')
 if not vert:need(src[a:]==s[s.rfind('#ifdef IS_GRAYSCALE'):],'legacy fallback tail changed')
 rep['sourceBytesBefore']=len(src.encode());rep['sourceBytesAfter']=len(s.encode());rep['loopCountBefore']=len(re.findall(r'\b(?:for|while)\s*\(',src));rep['loopCountAfter']=len(re.findall(r'\b(?:for|while)\s*\(',s))
 return s,rep
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('--base',type=P,required=True);a.add_argument('--linked-dir',type=P,required=True);a.add_argument('--out',type=P,required=True);a=a.parse_args();need(hashlib.sha1(a.base.read_bytes()).hexdigest()==EXPECTED,'unexpected source aggregate pack');a.out.mkdir(parents=True,exist_ok=False)
 z=zipfile.ZipFile(a.base);sv,rv=patch(z.read(VP).decode(),True);sf,rf=patch(z.read(FP).decode(),False);(a.out/'text.vsh').write_text(sv);(a.out/'text.fsh').write_text(sf)
 p=a.out/'CIM-LIVE-NATIVE-RENDERER-SOURCE-OPTIMIZED-QA.zip'
 with zipfile.ZipFile(p,'w',zipfile.ZIP_DEFLATED)as dst:
  for i in z.infolist():dst.writestr(copy.copy(i),sv.encode()if i.filename==VP else sf.encode()if i.filename==FP else z.read(i.filename))
 zz=zipfile.ZipFile(p);need(z.namelist()==zz.namelist(),'source exact ZIP entries differ');unchanged=0
 for n in z.namelist():
  if n in (VP,FP):continue
  need(z.read(n)==zz.read(n),'unrelated original source resource changed '+n);unchanged+=1
 links=[]
 for vert in sorted(a.linked_dir.glob('text-*.vert')):
  frag=vert.with_suffix('.frag');need(frag.is_file(),'actual native variant missing')
  v,_=patch(vert.read_text(),True);f,_=patch(frag.read_text(),False);vv=a.out/vert.name;ff=a.out/frag.name;vv.write_text(v);ff.write_text(f)
  r=subprocess.run(['glslangValidator','-l',str(vv),str(ff)],capture_output=True,text=True,timeout=60);(a.out/(vert.stem+'.log')).write_text(r.stdout+r.stderr);links.append({'variant':vert.stem,'exit':r.returncode});need(r.returncode==0,r.stdout+r.stderr)
 need(len(links)==8,'exact eight native text variants required')
 out={'scope':__doc__,'basePackSHA1':EXPECTED,'candidatePackSHA1':hashlib.sha1(p.read_bytes()).hexdigest(),'candidatePackSHA256':sha(p.read_bytes()),'allNonTextResourceEntriesUnchanged':unchanged,'allEightNativeTextVariantsLinked':True,'varyingInterfaceUnchanged':True,'vertex':rv,'fragment':rf,'nativeRuntimeFPSMeasured':False,'nativeColdCompileMeasured':False,'nativeStockVisualEquivalentMeasured':False,'actualOwnerPackChanged':False}
 (a.out/'proof.json').write_text(json.dumps(out,indent=2)+'\n');print(json.dumps(out,indent=2))
if __name__=='__main__':main()
