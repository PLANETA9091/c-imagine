#!/usr/bin/env python3
"""Source-only single native ordinary/moving top-level terrain execution loop.
All native mode-specific bounds, contextual wrapper order, original resource
generation, source moving cache/pose and per-corner lighting/fog retained.
CIJ1/Voxy/CIME/item/particle and legacy fallback unchanged.
"""
import argparse,pathlib,re,hashlib,copy,json,zipfile,subprocess
from converge_native_ray_kernels import fn,replace_exact,need,sha,FP
P=pathlib.Path
def normalize(s):
 s=re.sub(r'/\*.*?\*/','',s,flags=re.S);s=re.sub(r'//[^\n]*','',s);return re.sub(r'\s+','',s)
def braces_block(s,anchor):
 i=s.index(anchor);b=s.index('{',i);d=1;j=b+1
 while d and j<len(s):
  if s[j]=='{':d+=1
  if s[j]=='}':d-=1
  j+=1
 need(d==0,'native block unbalanced');return s[i:j],s[b+1:j-1]
def patch(s):
 before=s;ordinaryReader=fn(s,'cimVisClusterInstance');movingReader=fn(s,'cimSable_cimVisClusterInstance')
 # Verify byte-identical common reader sections, retain native mode-specific
 # semantic checks for raw generation/state identity and closed-box capability.
 exact=['m.sourcePosition=instancePosition;ivec3 p=m.sourcePosition;if(p.x< -30000000||p.x>30000000||p.y< -4096||p.y>4096||p.z< -30000000||p.z>30000000)return false;',
 'uint w[12],fnv=0x811c9dc5u;','for(uint k=0u;k<12u;k++){if(!cimClusterBVHWord(Sampler0,ivec2(0),h,m,k,w[k]))return false;if(k<11u)fnv=(fnv^w[k])*0x01000193u;}',
 'vec3 lo=uintBitsToFloat(uvec3(w[5],w[6],w[7])),hi=uintBitsToFloat(uvec3(w[8],w[9],w[10]));',
 'if(!cimVisFinite(lo)||!cimVisFinite(hi)||any(greaterThan(lo,hi))||any(lessThan(lo,vec3(-1.)))||any(greaterThan(hi,vec3(3.))))return false;',
 'b=CimClusterAccel(w[2],w[3],w[4],lo,hi);return true;']
 for x in exact:need(x in ordinaryReader and x in movingReader,'native common directory reader source drift')
 # Distinct source native initial resource identity checks copied verbatim.
 o0='m.quadCount>CIM_VIS_MAX_QUADS||m.materialCount>CIM_VIS_MAX_MATERIALS||m.nativeState!=0xffffffffu||any(notEqual(m.sourcePosition,ivec3(0)))||m.sourceHash.z!=CIM_VIS_SOURCE_GENERATION'
 m0='m.quadCount>cimSable_CIM_VIS_MAX_QUADS||m.materialCount>cimSable_CIM_VIS_MAX_MATERIALS||m.nativeState>=77600u||m.sourceHash.z!=(cimSable_cimMovingScene?cimSable_CIM_MOVING_GEOMETRY_GENERATION:CIM_VIS_SOURCE_GENERATION)'
 need(o0 in ordinaryReader and m0 in movingReader,'native source directory authority changed')
 need('center.sourceStatePlusOne==0u||center.emission!=0u' in ordinaryReader and 'center.sourceStatePlusOne!=m.nativeState+1u' in movingReader,'native source center raw identity changed')
 need('m.nativeState=center.sourceStatePlusOne-1u;' in ordinaryReader,'native ordinary dynamic source state changed')
 need('w[4]==0xfffffffeu' in ordinaryReader and 'w[4]==0xfffffffeu' not in movingReader,'native closed box source capability changed')
 reader='''bool cimVisClusterInstance(CimCluster h,uint i,ivec3 instancePosition,out CimClusterInstance m,out CimClusterAccel b){
    if(!cimClusterInstance(Sampler0,ivec2(0),h,i,m)||m.id>=65536u||(m.sourceHash.x|m.sourceHash.y)==0u)return false;
    if(cimNativeCommonMovingRay){if('''+m0+''')return false;}
    else if('''+o0+''')return false;
    '''+exact[0]+'''
    CimExtendedOptical center;
    if(!cimClusterCell(Sampler0,ivec2(0),h,p,center)||!center.known)return false;
    if(cimNativeCommonMovingRay){if(center.sourceStatePlusOne!=m.nativeState+1u)return false;}
    else{if(center.sourceStatePlusOne==0u||center.emission!=0u)return false;m.nativeState=center.sourceStatePlusOne-1u;}
    '''+exact[1]+'\n    '+exact[2]+'''
    if(w[0]!=0x43494256u||w[1]!=1u||w[11]!=fnv||w[2]>128u)return false;
    if(!cimNativeCommonMovingRay&&w[4]==0xfffffffeu){
        if(m.quadCount!=6u||w[2]!=0u||(w[3]&1u)==0u||w[3]>=524288u||m.bvhCount!=12u)return false;
    }else{
        if(w[3]>(cimNativeCommonMovingRay?cimSable_CIM_VIS_MAX_QUADS:CIM_VIS_MAX_QUADS))return false;
        if(w[4]==0xffffffffu){if(m.quadCount>8u||w[2]!=0u||w[3]!=0u)return false;}
        else if(w[2]==0u||w[3]!=m.quadCount||w[4]>=w[2])return false;
        if(12u+4u*w[2]+((w[3]+1u)>>1u)!=m.bvhCount)return false;
    }
    '''+'\n    '.join(exact[3:])+'''
}'''
 # Both readers only called by ordinary/moving main; moving constants now
 # declared before shared reader. Keep native geometry source digest binding.
 need(len(re.findall(r'\bcimVisClusterInstance\(',s))==2,'unexpected native ordinary reader callsites')
 need(s.count('cimSable_cimVisClusterInstance(')==2,'unexpected native moving reader callsites')
 s=replace_exact(s,ordinaryReader,'');s=replace_exact(s,movingReader,reader)
 # Existing moving standalone fly branch unchanged. Extract exact ordinary
 # main source branch, moving source branch and use their validation snippets.
 movingFn=fn(s,'cimSableAggregateMain')
 fly,flyBody=braces_block(movingFn,'if(cimClusterMeta2.w==0xfffffff4u)')
 movingBlock,M=braces_block(movingFn,'if((cimClusterMeta2.w&1u)!=0u)')
 ordinaryBlock,O=braces_block(s,'if((cimClusterMeta2.w&1u)==1u)')
 # Source unpair helper exact same implementation; remove duplicate.
 unpair=fn(s,'cimSable_cimMovingUnpair');need(normalize(unpair.replace('cimSable_cimMovingUnpair','cimCtxUnpair'))==normalize(fn(s,'cimCtxUnpair')),'native source header unpair mismatch')
 s=replace_exact(s,unpair,'')
 # Header common after replacing exact unpair source name.
 common=M[M.index('uvec2 a0='):M.index('cimSable_cimMovingScene=')].replace('cimSable_cimMovingUnpair','cimCtxUnpair')
 ordinaryCommon=O[O.index('uvec2 a0='):O.index('cimKind2SourceEra=')]
 need(normalize(common)==normalize(ordinaryCommon),'native shared cluster header mismatch')
 # Before instance count set original moving and ordinary context branches.
 movingCtx=M[M.index('cimSable_cimMovingScene='):M.index('uint instanceCount=')]
 movingCtx=replace_exact(movingCtx,'uvec2 contextFaces[6];','')
 ordinaryCtx=O[O.index('cimKind2SourceEra='):O.index('uint instanceCount=')]
 ordinaryCtx=replace_exact(ordinaryCtx,'uvec3 queues[2]=uvec3[2](cimClusterMeta3.xyz,uvec3(cimClusterMeta3.w,cimClusterMeta4.xy));','queues[0]=cimClusterMeta3.xyz;queues[1]=uvec3(cimClusterMeta3.w,cimClusterMeta4.xy);')
 ct7='bool ct7=' in ordinaryCtx
 if ct7:
  ordinaryCtx=replace_exact(ordinaryCtx,'bool ct7=cimClusterMeta4.w==0x435437u;uvec2 ct7Faces=uvec2(cimClusterMeta3.w,cimClusterMeta4.x);','ct7=cimClusterMeta4.w==0x435437u;ct7Faces=uvec2(cimClusterMeta3.w,cimClusterMeta4.x);')
 # Preserve source exact instance/offset validation, cache marker mode.
 movingCount=M[M.index('uint instanceCount='):M.index('vec3 ro=cimNativeCommonRO')]
 ordinaryCount=O[O.index('uint instanceCount='):O.index('vec3 ro=cimNativeCommonRO')]
 commonCount='uint instanceCount=(cimResidentSelected.w>>16u)&255u,instanceOff=cimResidentSelected.w&65535u;'
 movingCount=replace_exact(movingCount,commonCount,'');ordinaryCount=replace_exact(ordinaryCount,commonCount,'')
 cached='bool cachedOne=' in movingCount
 if cached:movingCount=replace_exact(movingCount,'bool cachedOne=','cachedOne=')
 # Distinct source native wrapper queue and CT7 source mixed path.
 ordSetup=O[O.index('ivec3 pos;uint first,count;if(!cimResidentPosition'):O.index('vec3 origin=vec3(pos-CameraBlockPos)')]
 ordSetup=replace_exact(ordSetup,'ivec3 pos;uint first,count;if(!cimResidentPosition(instanceOff,i,pos,first,count))discard;','if(!cimResidentPosition(instanceOff,i,pos,first,count))discard;')
 ordSetup=replace_exact(ordSetup,'uint n,layer;uvec2 faces;bool parentAO;uvec3 q=queues[int(i)];','uint layer;bool parentAO;q=queues[int(i)];')
 ordSetup=replace_exact(ordSetup,'bool mixed=q.z==0x80000000u;','mixed=q.z==0x80000000u;')
 # Original moving directory cache remains exact; keep source actual per-
 # instance geometry range as prevalidated moving source cached candidate.
 movSetup=M[M.index('CimClusterInstance m;CimClusterAccel a;'):M.index('vec3 origin=cimSable_cimMovingScene?')]
 movSetup=replace_exact(movSetup,'CimClusterInstance m;CimClusterAccel a;','')
 movSetup=movSetup.replace('cimSable_cimVisClusterInstance(','cimVisClusterInstance(')
 if not cached:
  need('ivec3 pos;uint first,count;if(!cimResidentPosition(instanceOff,i,pos,first,count))discard;' in M,'native moving uncached source position read changed')
  movSetup='if(!cimResidentPosition(instanceOff,i,pos,first,count))discard;\n'+movSetup
 # Native wrapper leaf ordinal and validation, exact per source original
 # program queue; no changes to source actual tie/layer/bucket order.
 ordLeaf=O[O.index('uint leaf=mixed?1u:'):O.index('if(!cimVisSlab(a.lo,a.hi,ro-origin,rd,0.00001,best.t))continue;')]
 ordLeaf=replace_exact(ordLeaf,'CimClusterInstance m;CimClusterAccel a;','')
 ordTie=O[O.index('uint flags,lcode;if(!cimTypedQ(hit.ordinal,3u'):O.index('\n            }\n        }\n        if(!found)discard;')]
 # Actual source era environment prevalidated moving cache or old native
 # source raw environment fallback is copied from original source.
 env=M[M.index('if(cimSable_cimMovingEraMode!=0u)'):M.index('vec4 color;float sph,cyl;')]
 # Check common ray and final original native depth source output identical.
 mFinal=M[M.index('vec4 clip=ProjMat*ModelViewMat*vec4(ro+rd*best.t,1.);'):M.index('if(cimSable_cimMovingEraMode==6u)')]
 oFinal=O[O.index('vec4 clip=ProjMat*ModelViewMat*vec4(ro+rd*best.t,1.);'):O.index('if(cimKind2SourceEra){if(cyl>')]
 need(normalize(mFinal)==normalize(oFinal),'native target depth/projection mismatch')
 mFog=M[M.index('if(cimSable_cimMovingEraMode==6u)'):].strip();oFog=O[O.index('if(cimKind2SourceEra){if(cyl>'):].strip()
 need(mFog.endswith('return;') and oFog.endswith('return;'),'native final output branch drift')
 mFog=mFog[:-len('return;')];oFog=oFog[:-len('return;')]
 # One actual nearest traversal and one heavy native light callsite.
 combined='''void cimNativeTerrainAggregateMain(){
    '''+fly+'''
    if((cimClusterMeta2.w&1u)==0u)return;
    '''+common+'''
    uvec2 contextFaces[6];uvec3 queues[2];'''+('bool ct7=false;uvec2 ct7Faces=uvec2(0);'if ct7 else '')+'''
    if(cimNativeCommonMovingRay){
        '''+movingCtx+'''
    }else{
        '''+ordinaryCtx+'''
    }
    '''+commonCount+('bool cachedOne=false;' if cached else '')+'''
    if(cimNativeCommonMovingRay){'''+movingCount+'''}else{'''+ordinaryCount+'''}
    vec3 ro=cimNativeCommonRO,rd=cimNativeCommonRD;
    vec3 sceneRo=ro,sceneRd=rd;
    if(cimNativeCommonMovingRay&&cimSable_cimMovingScene){sceneRo=cimSable_cimMovingInversePoint(cimSable_cimMovingPose,ro);sceneRd=cimSable_cimMovingInverseDirection(cimSable_cimMovingPose,rd);}
    uvec2 rects[6]=uvec2[6](cimClusterRect0.xy,cimClusterRect0.zw,cimClusterRect1.xy,cimClusterRect1.zw,cimClusterRect2.xy,cimClusterRect2.zw);
    CimVisibleHit best=CimVisibleHit(1.e20,0u,0u,vec3(0),vec4(0),vec3(0),vec3(0),vec3(0),vec3(0),uvec3(0));
    bool found=false;uint bestCell=0u,bestBucket=0u,bestLayer=0u;CimClusterInstance chosen;CimVisibleRayPage selected;vec3 selectedOrigin=vec3(0);
    for(uint i=0u;i<instanceCount;i++){
        if(!cimVisInScreen(cimClusterNdc,rects[int(i)]))continue;
        uint program=(cimResidentSelected[int(i>>1u)]>>((i&1u)*16u))&65535u;
        if(program==0xffffu)continue;
        ivec3 pos=ivec3(0);uint first=0u,count=0u,n=1u;uvec2 faces=uvec2(0);uvec3 q=uvec3(0);bool mixed=false;
        if(cimNativeCommonMovingRay){faces=contextFaces[int(i)];}
        else{'''+ordSetup+'''}
        for(uint j=0u;j<n;j++){
            CimClusterInstance m;CimClusterAccel a;
            if(cimNativeCommonMovingRay){'''+movSetup+'''}
            else{'''+ordLeaf+'''}
            vec3 origin=(cimNativeCommonMovingRay&&cimSable_cimMovingScene)?vec3(m.sourcePosition):vec3(m.sourcePosition-CameraBlockPos)+CameraOffset;
            if(!cimVisSlab(a.lo,a.hi,sceneRo-origin,sceneRd,0.00001,best.t))continue;
            cimVisInstance=m;cimCtxFaceWords=faces;cimCtxFaceTile=0u;
            CimVisibleRayPage h=CimVisibleRayPage(m.id,m.quadCount,m.materialCount,CIM_CL_MTABLE,CIM_CL_PIXELS,CIM_CL_BVH,CIM_CL_BVH+60u,CIM_CL_BVH+60u+20u*a.nodeCount,a.nodeCount,a.ordinalCount,a.root,0u,0u);
            CimVisibleHit hit;if(!cimVisNearest(h,a.lo,a.hi,sceneRo-origin,sceneRd,hit))continue;
            if(cimNativeCommonMovingRay){if(!found||hit.t<=best.t){found=true;chosen=m;selected=h;best=hit;selectedOrigin=origin;}}
            else{'''+ordTie+'''}
        }
    }
    if(!found)discard;cimVisInstance=chosen;
    if(cimNativeCommonMovingRay){'''+env+'''}
    vec4 color;float sph,cyl;if(!cimVisLight(selected,best,selectedOrigin,color,sph,cyl))discard;
    '''+mFinal+'''
    if(cimNativeCommonMovingRay){'''+mFog+'''}else{'''+oFog+'''}
}
'''
 s=replace_exact(s,movingFn,combined)
 s=replace_exact(s,ordinaryBlock,'')
 dispatch='if(cimClusterMeta2.w==0xfffffff4u||((cimClusterMeta2.w&0x08000001u)==0x08000001u)){cimSableAggregateMain();return;}'
 s=replace_exact(s,dispatch,'if(cimClusterMeta2.w==0xfffffff4u||(cimClusterMeta2.w&1u)!=0u){cimNativeTerrainAggregateMain();return;}')
 need(s.count('cimVisLight(')==2 and s.count('cimVisNearest(')==2,'native terrain main not converged')
 return s,{'sourceBytesBefore':len(before.encode()),'sourceBytesAfter':len(s.encode()),'nativeNearestSiteBeforeAfter':[2,1],'nativeTerrainLightSiteBeforeAfter':[2,1],'originalOrdinaryReaderSHA256':sha(ordinaryReader),'originalMovingReaderSHA256':sha(movingReader),'originalMovingMainSHA256':sha(movingFn),'originalOrdinaryMainSHA256':sha(ordinaryBlock),'nativeMovingCachePreserved':cached,'nativeCT7Preserved':ct7,'sourceOnly':True}
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('--base',type=P,required=True);a.add_argument('--exact-base-sha1',required=True);a.add_argument('--linked-dir',type=P,required=True);a.add_argument('--out',type=P,required=True);a=a.parse_args()
 need(hashlib.sha1(a.base.read_bytes()).hexdigest()==a.exact_base_sha1,'unexpected source convergence base');a.out.mkdir(parents=True,exist_ok=False)
 with zipfile.ZipFile(a.base)as z:
  sf,proof=patch(z.read(FP).decode());(a.out/'text.fsh').write_text(sf);dest=a.out/'CIM-LIVE-NATIVE-RENDERER-TERRAIN-MAIN-CONVERGED-QA.zip'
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
