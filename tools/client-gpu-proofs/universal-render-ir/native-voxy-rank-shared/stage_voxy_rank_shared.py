#!/usr/bin/env python3
"""Stage original Voxy packed source output onto latest shared native text
shader. Exact source page/face bank, no LOD builder or synthetic geometry.
Opaque diagnostic only: target stock lightmap/fog, original Voxy compositor,
live section/receiver coverage and target visual are not admitted."""
import argparse,pathlib,re,hashlib,zipfile,subprocess,json
P=pathlib.Path
V='assets/minecraft/shaders/core/text.vsh';F='assets/minecraft/shaders/core/text.fsh'
sha=lambda b:hashlib.sha256(b).hexdigest();sha1=lambda b:hashlib.sha1(b).hexdigest()
COND='#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE) && !defined(OIT) && !defined(OIT_ALPHA_ONLY)'
MARK='''bool cimVoxyRankMarker(){
    return textureSize(Sampler0,0)==ivec2(128)&&
        cimOpticalRGB(Sampler0,ivec2(0),0u)==16640u&&cimOpticalRGB(Sampler0,ivec2(0),1u)==6827076u&&
        cimOpticalRGB(Sampler0,ivec2(0),2u)==7697781u&&cimOpticalRGB(Sampler0,ivec2(0),3u)==5120307u&&
        cimOpticalRGB(Sampler0,ivec2(0),4u)==6717235u;
}'''
VMAIN='''void cimVoxyRankVertex(){
    vertexColor=vec4(1);texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;
    gl_Position=vec4(2.,2.,2.,1.);gkNdc=vec2(2.);gk2.w=0xfffffff2u;
    CimVoxyCommonPage h;if(!cimVoxyCommonHeader(h))return;
    CimVoxySectionKey key=cimDecodeOriginalVoxySectionKey(h.key);
    if(!key.known||!cimVoxyNativeVisibleGroup(key,h.group,CameraBlockPos))return;
    ivec3 cell=cimOriginalVoxySectionBlockOrigin(key);
    if(any(greaterThan(abs(cell),ivec3(30001024,65536,30001024))))return;
    vec3 origin=vec3(cell-CameraBlockPos)+CameraOffset,lo,hi;uint meta;
    float scale=float(1u<<key.level);
    if(!cimVoxyCommonNode(h,0u,lo,hi,meta))return;
    vec2 lower=vec2(1.e20),upper=vec2(-1.e20);bool near=false;
    for(int k=0;k<8;k++){
        vec3 p=origin+scale*vec3((k&1)==0?lo.x:hi.x,(k&2)==0?lo.y:hi.y,(k&4)==0?lo.z:hi.z);
        vec4 v=ProjMat*ModelViewMat*vec4(p,1.);
        if(v.w<=.01){near=true;continue;}
        vec2 q=v.xy/v.w;lower=min(lower,q);upper=max(upper,q);
    }
    if(near){lower=vec2(-1.);upper=vec2(1.);}
    else if(upper.x< -1.||upper.y< -1.||lower.x>1.||lower.y>1.)return;
    else{lower=clamp(lower-vec2(.0001),-1.,1.);upper=clamp(upper+vec2(.0001),-1.,1.);}
    gk0=uvec4(h.key,h.quadCount,h.group);gk1=uvec4(h.palette,h.radixGroup,h.radixDigits,h.bvhOff);
    gk2=uvec4(h.nodes,h.ordOff,h.matCount,CIM_VOXY_MODE);
    gk3=uvec4(h.colorOff,h.colorSize,h.bankEnd,h.modelWidth);
    gk4=uvec4(floatBitsToUint(origin),floatBitsToUint(scale));
    gkNdc=mix(lower,upper,vec2(UV0.x,1.-UV0.y));gl_Position=vec4(gkNdc,0.,1.);
}'''
FMAIN='''void cimVoxyRankFragment(){
    CimVoxyCommonPage h=CimVoxyCommonPage(gk0.xy,gk0.w,gk0.z,gk3.w,gk1.x,gk1.y,gk1.z,gk1.w,gk2.x,gk2.y,gk2.z,gk3.z,gk3.x,gk3.y);
    CimVoxySectionKey key=cimDecodeOriginalVoxySectionKey(h.key);if(!key.known)discard;
    vec3 origin=uintBitsToFloat(gk4.xyz);float scale=uintBitsToFloat(gk4.w);
    if(any(isnan(origin))||any(isinf(origin))||scale!=float(1u<<key.level))discard;
    mat4 invView=inverse(ModelViewMat),invProj=inverse(ProjMat);vec3 ro=(invView*vec4(0,0,0,1)).xyz;
    vec4 farP=invProj*vec4(gkNdc,0,1);vec3 rd=normalize((invView*vec4(farP.xyz,0)).xyz);
    vec3 dx=dFdx(rd),dy=dFdy(rd);
    float sx=(int(floor(gl_FragCoord.x))&1)==0?1.:-1.,sy=(int(floor(gl_FragCoord.y))&1)==0?1.:-1.;
    CimVoxyCommonHit hit;if(!cimVoxyCommonNearest(h,(ro-origin)/scale,rd/scale,(rd+sx*dx)/scale,(rd+sy*dy)/scale,hit))discard;
    vec3 point=ro+rd*hit.t;vec4 clip=ProjMat*ModelViewMat*vec4(point,1.);if(clip.w<=0.)discard;
    #ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    float depth=clip.z/clip.w;
    #else
    float depth=.5*clip.z/clip.w+.5;
    #endif
    if(depth<0.||depth>1.)discard;gl_FragDepth=depth;
    // Source actual Voxy raw block/sky light ID; current stock lightmap and
    // fog are explicitly diagnostic, not source compositor equivalence.
    vec2 lm=(vec2((hit.light>>4u)&15u,hit.light&15u)+.5)/16.;
    vec4 light=texture(Sampler2,lm);
    fragColor=apply_fog(vec4(hit.rgba.rgb*light.rgb,1.),fog_spherical_distance(point),fog_cylindrical_distance(point),FogEnvironmentalStart,FogEnvironmentalEnd,FogRenderDistanceStart,FogRenderDistanceEnd,FogColor);
}'''
def need(x,m):
 if not x:raise ValueError(m)
def once(s,a,b):
 need(s.count(a)==1,'source anchor drift: '+a[:120]);return s.replace(a,b)
def helpers(source,vertex):
 b=source/'native-voxy-common-page-bridge-v2-face-bank'
 if not b.exists():b=source/'v2'
 ss=(source/'native_voxy_mesh_abi.glsl').read_text()+'\n'+(source/'voxy_native_mesh_wire.glsl').read_text()+'\n'
 if not vertex:ss+=(source/'voxy_native_material_wire.glsl').read_text()+'\n'+(source/'native_voxy_face_geometry.glsl').read_text()+'\n'
 page=(b/'voxy_common_page.glsl').read_text()
 page=once(page,'index<16128u-cimVoxyLocalMaterialBase','cimVoxyLocalMaterialBase<15800u&&index<15800u-cimVoxyLocalMaterialBase')
 page=once(page,'w[17]>16128u','w[17]>15800u')
 # Exact RGB marker is independently recognized before malformed tail
 # decode in the shared main, not by reading untrusted header symbols.
 page=once(page,'bool cimVoxyCommonMarker(){uint magic;return textureSize(Sampler0,0)==ivec2(128)&&cimVoxyCommonWord(0u,5u,magic)&&magic==CIM_VOXY_COMMON_MAGIC;}\n','')
 ss+=page+'\n'
 if vertex:
  gp=source/'native-voxy-client-group-selection-v1/native_voxy_client_groups.glsl'
  if not gp.exists():gp=P(__file__).parent/'native_voxy_client_groups.glsl'
  ss+=gp.read_text()+'\n'+VMAIN
 else:
  fr=(b/'voxy_common_fragment.glsl').read_text()
  # Actual original native Voxy disables GL_CULL_FACE; source groups are
  # command-level selection, individual per-ray directional cull is invalid.
  fr=once(fr,' if(h.group>=2u&&((q.face&1u)==0u?rd[normal]<=0.:rd[normal]>=0.))return true;\n','')
  ss+=(b/'voxy_native_face_bank.glsl').read_text()+'\n'+fr+'\n'+FMAIN
 return ss
def patch(s,vertex,source):
 need(s.count('void main() {')==1 and 'CIM_VOXY_COMMON_MAGIC' not in s and '0xfffffff8u' not in s,'new source Voxy sentinel / native shader')
 # Add marker in the regular and stripped alpha branches without introducing
 # duplicate active function definition; each has its own existing marker.
 if vertex:
  need(s.count('bool cimGikRawMarker(sampler2D raw)')==2,'native regular and stripped-alpha marker anchors')
  s=s.replace('bool cimGikRawMarker(sampler2D raw)',MARK+'\nbool cimGikRawMarker(sampler2D raw)')
  s=once(s,'if(cimPMarker()||cimGikRawMarker(Sampler0))return true;','if(cimPMarker()||cimGikRawMarker(Sampler0)||cimVoxyRankMarker())return true;')
  s=once(s,'bool particle=cimPMarker(),generic=cimGikRawMarker(Sampler0);','bool particle=cimPMarker(),generic=cimGikRawMarker(Sampler0),voxy=cimVoxyRankMarker();')
  s=once(s,'if(particle||generic||groundItem){','if(particle||generic||groundItem||voxy){')
  s=once(s,'            if(groundItem){','''            if(voxy){
#if !defined(OIT) && !defined(OIT_ALPHA_ONLY)
                cimVoxyRankVertex();
#else
                // Original opaque Voxy source output never becomes raw map
                // pixels or an invented weighted transparency pass.
                gk2.w=0xfffffff2u;gkNdc=vec2(2.);gl_Position=vec4(2.,2.,2.,1.);vertexColor=vec4(1.);
                texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;
#endif
                return;
            }
            if(groundItem){''')
 else:
  s=once(s,'if(gk2.w==0xfffffffcu){cimRankGroundItemFragment();return;}','if(gk2.w==CIM_VOXY_MODE){cimVoxyRankFragment();return;}\n    if(gk2.w==0xfffffffcu){cimRankGroundItemFragment();return;}')
 return once(s,'void main() {',COND+'\n'+helpers(source,vertex)+'\n#endif\nvoid main() {')
def main():
 p=argparse.ArgumentParser(description=__doc__);[p.add_argument(n,type=P)for n in ('base','expanded','voxySourceRoot','rank','out')];a=p.parse_args()
 rank=json.loads(a.rank.read_bytes());v=0x43495658;digits=[]
 for i in range(5):digits.append(v%192);v//=192
 need([rank['rgb'][x]for x in digits[::-1]]==[16640,6827076,7697781,5120307,6717235],'exact rank raw Voxy marker')
 a.out.mkdir(parents=True,exist_ok=False);pack=a.out/'CIM-GIK-RANK-ORIGINAL-VOXY-QA.zip'
 with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack,'w')as o:
  for info in z.infolist():
   x=z.read(info.filename);o.writestr(info,patch(x.decode(),info.filename==V,a.voxySourceRoot).encode() if info.filename in(V,F) else x)
 links=[];unchanged=[]
 for vv in sorted(a.expanded.glob('text-*.vert')):
  i=int(vv.stem.split('-')[-1]);ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name
  ov.write_text(patch(vv.read_text(),True,a.voxySourceRoot));of.write_text(patch(ff.read_text(),False,a.voxySourceRoot));r=subprocess.run(['glslangValidator','-l',str(ov),str(of)],text=True,capture_output=True);(a.out/(vv.stem+'.link.log')).write_text(r.stdout+r.stderr);need(r.returncode==0,'native offline link '+str(i)+': '+r.stdout+r.stderr);links.append(i)
  if i in (1,2,3,5,6):
   for u,v in [(vv,ov),(ff,of)]:
    x=subprocess.check_output(['glslangValidator','-E',str(u)],text=True);y=subprocess.check_output(['glslangValidator','-E',str(v)],text=True);need(re.sub(r'\s+','',x)==re.sub(r'\s+','',y),'unrelated native variant changed')
   unchanged.append(i)
 need(len(links)==13,'13 actual stock text variants')
 with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack)as o:need(all(z.read(n)==o.read(n)for n in z.namelist()if n not in(V,F)),'unrelated assets changed')
 result={'schema':'cim.native.original.voxy.rank.source.v1','baseSHA1':sha1(a.base.read_bytes()),'packSHA1':sha1(pack.read_bytes()),'packSHA256':sha(pack.read_bytes()),'originalVoxyOutputOnly':True,'newVaryings':0,'nativeOriginalOpaqueSourceOnly':True,'nativeActualDriverTest':False,'nativeActualStockVisualTest':False,'sourceOriginalVoxyLightingFogSSAOTranslucencyUnqualified':True,'offlineNativeLinks':links,'unrelatedVariantsTokenExact':unchanged}
 (a.out/'receipt.json').write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(result,indent=2))
if __name__=='__main__':main()
