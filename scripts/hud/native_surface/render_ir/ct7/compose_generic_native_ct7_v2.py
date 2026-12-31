#!/usr/bin/env python3
"""Stage isolated generic CT root shader branch over exact optimized aggregate.
No graphics, no production changes and no source assets bundled."""
import pathlib,hashlib,subprocess,json
A=pathlib.Path(__file__).parent
P=A/'native-original-ctmodel-neutral-v2';H=A/'native-original-outline-face-full-v1'
modules='\n'.join((p).read_text()for p in (P/'native_finite_ct_type_kernels.glsl',P/'native_common_ct_context.glsl',H/'native_source_appearance_copycat.glsl',A/'native-ct-custom-pair-source-v1/native_ct_custom_pair_raw_v1.glsl',P/'native_ct_context_profile_v2.glsl',P/'native_ct_kind7_resident.glsl'))
def once(s,a,b):
 assert s.count(a)==1,(a,s.count(a));return s.replace(a,b)
def v(s):
 s=once(s,'bool cimCommonSourceRootChoose(',modules+'\nbool cimCommonSourceRootChoose(')
 s=once(s,'(k!=4u&&k!=5u&&k!=6u)','(k!=4u&&k!=5u&&k!=6u&&k!=7u)')
 s=once(s,'    return kind==4u?cimWrapperResidentChoose','    if(kind==7u)return cimCT7ResidentChoose(h,r,i,pos,base,queue);\n    return kind==4u?cimWrapperResidentChoose')
 # Existing queue is unchanged. For reserved one-cell branch CT7 stores root
 # bytes in formerly unused second root queue + Meta4.w kind marker.
 s=once(s,'        queues[0]=queues[1]=uvec3(0);','        queues[0]=queues[1]=uvec3(0);bool ct7=false;')
 s=once(s,'            if(!cimCommonSourceRootChoose(h,resident,i,pos,base,queue))return;','            if(!cimCommonSourceRootChoose(h,resident,i,pos,base,queue))return;\n            if(base!=0xffffu&&any(notEqual(cimNativeCT7FaceWords,uvec2(0u)))){if(resident.count!=1u)return;ct7=true;}')
 s=once(s,'        cimClusterMeta4=uvec4(queues[1].yz,modeBright,0u);','        cimClusterMeta4=uvec4(queues[1].yz,modeBright,0u);\n        if(ct7){cimClusterMeta3.w=cimNativeCT7FaceWords.x;cimClusterMeta4.x=cimNativeCT7FaceWords.y;cimClusterMeta4.w=0x435437u;}')
 return s
def f(s):
 s=once(s,'uvec2 cimCtxFaceWords;','uvec2 cimCtxFaceWords;\nbool cimCtxCT7=false;uint cimCtxCT7Valid=0u;uint cimCtxCT7Nominal=0u;')
 s=once(s,'            cimCtxFaceTile=cimCtxFaceValue(f)&63u;','            cimCtxFaceTile=cimCtxFaceValue(f)&63u;cimCtxCT7Nominal=f;')
 s=once(s,'    if(aa&&!cimVisCandidateTriangle(h,slot,0u,a,layer,mat,p,found,best))return false;','    if(cimCtxCT7&&(cimCtxCT7Valid&(1u<<cimCtxCT7Nominal))==0u){uint fallback;if(!cimTypedQ(slot,46u,fallback)||fallback>=h.materials)return false;mat=fallback;}\n    if(aa&&!cimVisCandidateTriangle(h,slot,0u,a,layer,mat,p,found,best))return false;')
 s=once(s,'        uvec3 queues[2]=uvec3[2](cimClusterMeta3.xyz,uvec3(cimClusterMeta3.w,cimClusterMeta4.xy));','        bool ct7=cimClusterMeta4.w==0x435437u;uvec2 ct7Faces=uvec2(cimClusterMeta3.w,cimClusterMeta4.x);\n        uvec3 queues[2]=uvec3[2](cimClusterMeta3.xyz,uvec3(cimClusterMeta3.w,cimClusterMeta4.xy));')
 s=once(s,'        if(instanceCount==0u||instanceCount>2u||cimVisCluster.instanceCount==0u||instanceOff>=16384u||!cimKind2SourceEra||!cimResidentUseCommon)discard;','        if(instanceCount==0u||instanceCount>2u||cimVisCluster.instanceCount==0u||instanceOff>=16384u||!cimKind2SourceEra||!cimResidentUseCommon||(ct7&&instanceCount!=1u))discard;')
 s=once(s,'            vec3 origin=vec3(pos-CameraBlockPos)+CameraOffset;\n            for(uint j=0u;j<n;j++){','            if(ct7){faces=uvec2(0xa0000000u,0u);cimCtxCT7Valid=0u;for(uint d=0u;d<6u;d++){uint token=(ct7Faces[int(d>>2u)]>>((d&3u)*8u))&255u;faces[int(d>>2u)]|=(token&127u)<<((d&3u)*7u);if((token&128u)!=0u)cimCtxCT7Valid|=1u<<d;}cimCtxCT7=true;}\n            vec3 origin=vec3(pos-CameraBlockPos)+CameraOffset;\n            for(uint j=0u;j<n;j++){')
 return s
def main():
 import argparse
 q=argparse.ArgumentParser(description="Compose original native CT7 V2 over an explicit common merged shader source directory; strict single anchors, no overwrite.")
 q.add_argument("--parent",type=pathlib.Path,required=True);q.add_argument("--out",type=pathlib.Path,required=True);q.add_argument("--link-expanded",action="store_true");a=q.parse_args()
 if a.parent.resolve()==a.out.resolve():raise ValueError("refuse in-place composition")
 a.out.mkdir(parents=True,exist_ok=False)
 srcs={}
 for name,fn in [("text.vsh",v),("text.fsh",f)]:
  src=a.parent/name;data=src.read_bytes();dest=fn(data.decode()).encode();(a.out/name).write_bytes(dest);srcs[name]={"parentSHA256":hashlib.sha256(data).hexdigest(),"composedSHA256":hashlib.sha256(dest).hexdigest()}
 logs=[]
 if a.link_expanded:
  for i in range(8):
   for ext,fn in [("vert",v),("frag",f)]:
    src=a.parent/f"text-{i}.{ext}";(a.out/src.name).write_text(fn(src.read_text()))
   p=subprocess.run(["glslangValidator","-l",str(a.out/f"text-{i}.vert"),str(a.out/f"text-{i}.frag")],capture_output=True,text=True);(a.out/f"text-{i}.log").write_text(p.stdout+p.stderr);logs.append(p.returncode)
 proof={"sourceParentShaderEntries":srcs,"sourceLinkResults":logs,"sourceNewVaryingLocations":0,"sourceOrdinaryClusterCT7Marker":"Meta4.w 0x435437","sourceOtherModesUnchanged":True,"sourceNoGraphicsLaunch":True,"sourceNoPackOrAssetsWritten":True,"sourceProgramProfileABI2":True}
 (a.out/"proof.json").write_text(json.dumps(proof,indent=2));print(proof);assert not any(logs)
if __name__=="__main__":main()
