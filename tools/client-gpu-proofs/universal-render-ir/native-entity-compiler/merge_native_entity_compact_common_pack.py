#!/usr/bin/env python3
"""CIME ABI2 into exact shared source-native candidate, preserving other modes.
No extra varyings or duplicated original native sine/light/material resources.
Source-only candidate; actual stock native body and independent dispatcher
shadow layer still require validation. Never deploy this private QA pack.
"""
import argparse,pathlib,zipfile,hashlib,re,json,subprocess,copy
P=pathlib.Path(__file__).parent;IR=P.parent
p=argparse.ArgumentParser();p.add_argument('base_pack',type=pathlib.Path);p.add_argument('base_sha1');p.add_argument('stock_client',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
sha=lambda b:hashlib.sha256(b).hexdigest();assert hashlib.sha1(a.base_pack.read_bytes()).hexdigest()==a.base_sha1
B=zipfile.ZipFile(a.base_pack);Z=zipfile.ZipFile(a.stock_client);name=lambda ext:'assets/minecraft/shaders/core/text.'+ext
v,f=[B.read(name(x)).decode()for x in ('vsh','fsh')]
mode='0xfffffff6u';assert mode not in v and mode not in f
guard='!defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(OIT) && !defined(OIT_ALPHA_ONLY) && !defined(IS_GRAYSCALE)'
def src(n):return (P/n).read_text()
def extract(s,fn):
 m=re.search(r'(?:^|\n)(?:bool|void|uint|vec[234]|uvec[234]|float) '+fn+r'\(',s);assert m,fn
 i=m.start();j=s.index('{',i);depth=1;k=j+1
 while depth:
  if s[k]=='{':depth+=1
  elif s[k]=='}':depth-=1
  k+=1
 return s[i:k]
def strip(s,fn):return s.replace(extract(s,fn),'\n')
ssa=src('native_entity_animation_ssa.glsl');scalar=src('native_entity_renderer_scalar.glsl');living=src('native_living_renderer_inputs.glsl');local=src('native_entity_local_transform.glsl');stack=src('native_entity_renderer_stack.glsl');page=src('native_entity_cube_page.glsl');ray=src('native_entity_source_ray.glsl');pre=src('native_entity_compact_prepass.glsl');compact=src('native_entity_compact_ray.glsl')
for base in (v,f):
 for fn in ('cimNativeMapSymbol','cimOpticalWord','cimCompressedMaterialHeader','cimSourceLightmapTexel'):assert fn+'(' in base,fn
pose=(IR/'native-item-compiler/native_stock_item_pose.glsl').read_text()
for fn in ('cimSourceRoundStock','cimStockItemNativeBasis'):
 assert extract(pose,fn).strip() in v,fn
 assert fn+'(' not in f,fn
assert 'cimStockItemSineBits('in v
vp=strip(strip(page,'cimNativeEntityEvaluateGeometry'),'cimNativeEntityOriginalMaterial')
fp=strip(strip(page,'cimNativeEntityEvaluateGeometry'),'cimNativeEntityEvaluateRawPose')
vr=extract(ray,'cimNativeEntitySourceLight')
fr=strip(ray,'cimNativeEntityOriginalRay')
fpre=strip(pre,'cimNativeEntityCompactPrepass')
vhelpers='\n'.join([ssa,scalar,living,local,stack,vp,vr,pre])
fhelpers='\n'.join([extract(pose,'cimSourceRoundStock'),extract(pose,'cimStockItemNativeBasis'),extract(ssa,'cimSourceEntityFinite'),local,stack,fp,fr,fpre,compact])
def declare(s,helper):
 assert s.count('void main() {')==1
 return s.replace('void main() {',f'#if {guard}\n{helper}\n#endif\nvoid main() {{')
v=declare(v,vhelpers);f=declare(f,fhelpers)
vb=r'''
    // CIME original native entity compact source program, not source-frame mesh.
    uint cimEntityMagic;
    if(all(equal(textureSize(Sampler0,0),ivec2(128)))&&cimNativeEntityWord(Sampler0,0u,cimEntityMagic)&&cimEntityMagic==0x43494d45u){
        vertexColor=vec4(1);texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;
        gl_Position=vec4(2,2,2,1);cimClusterMeta2.w=0xfffffff6u;
        CimNativeEntityPage h;uvec4 root,angles[6];vec4 r;uint light,z;
        if(!cimNativeEntityWord(Sampler0,530u,z)||z!=0u||!cimNativeEntityPageHeader(Sampler0,h)||!cimNativeEntityCompactPrepass(z,Sampler0,h,CameraBlockPos,CameraOffset,ProjMat*ModelViewMat,root,angles,r,light))return;
        vec3 ld0,ld1,sourceLight;if(!cimNativeEntitySourceLight(Sampler0,h,light,ld0,ld1,sourceLight))return;
        cimClusterMeta0=root;cimClusterMeta1=angles[0];cimClusterMeta3=angles[1];cimClusterMeta4=angles[2];cimClusterMeta5=angles[3];cimClusterRect0=angles[4];cimClusterRect1=angles[5];
        cimClusterMeta2=uvec4(h.parts,h.epoch,light,0xfffffff6u);
        cimClusterNdc=mix(r.xy,r.zw,vec2(UV0.x,1.-UV0.y));gl_Position=vec4(cimClusterNdc,0.,1.);return;
    }

'''
fb=r'''
    // CIME checked source original actor body. Original source dispatcher
    // shadow layer is separate and not silently approximated by a dark tint.
    if(cimClusterMeta2.w==0xfffffff6u){
        CimNativeEntityPage h;uint z;if(!cimNativeEntityWord(Sampler0,530u,z)||z!=0u||!cimNativeEntityPageHeader(Sampler0,h)||h.parts!=cimClusterMeta2.x||h.epoch!=cimClusterMeta2.y)discard;
        mat4 invView=inverse(ModelViewMat),invProj=inverse(ProjMat);vec3 ro=(invView*vec4(0,0,0,1)).xyz;
        vec4 farP=invProj*vec4(cimClusterNdc,0,1);vec3 rd=normalize((invView*vec4(farP.xyz,0)).xyz);
        uvec4 angles[6]=uvec4[6](cimClusterMeta1,cimClusterMeta3,cimClusterMeta4,cimClusterMeta5,cimClusterRect0,cimClusterRect1);
        CimNativeEntityHit hit;if(!cimNativeEntityCompactRay(z,Sampler0,h,cimClusterMeta0,angles,cimClusterMeta2.z,ro,rd,hit))discard;
        vec3 hitPos=ro+rd*hit.t;vec4 clip=ProjMat*ModelViewMat*vec4(hitPos,1.);if(clip.w<=0.)discard;
        #ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
        float depth=clip.z/clip.w;
        #else
        float depth=.5*clip.z/clip.w+.5;
        #endif
        if(depth<0.||depth>1.)discard;gl_FragDepth=depth;fragColor=hit.rgba;return;
    }

'''
assert v.count('    // CIMI: original source raw item program;')==1 and f.count('    // CIMI raw original source material,')==1
v=v.replace('    // CIMI: original source raw item program;',vb+'    // CIMI: original source raw item program;')
f=f.replace('    // CIMI raw original source material,',fb+'    // CIMI raw original source material,')
def expand(s):return re.sub(r'^\s*#include\s+<minecraft:([^>]+)>\s*$',lambda m:expand(Z.read('assets/minecraft/shaders/include/'+m.group(1)).decode()),s,flags=re.M)
results=[]
for j,defs in enumerate([[],['IS_GUI'],['IS_SEE_THROUGH'],['IS_GRAYSCALE'],['OIT_ALPHA_ONLY'],['IS_GUI','IS_GRAYSCALE'],['IS_SEE_THROUGH','IS_GRAYSCALE'],['RENDERPEARL_DEPTH_IS_ZERO_TO_ONE']]):
 files=[]
 for ext,s in [('vert',v),('frag',f)]:
  lines=expand(s).splitlines();q=a.out/f'link-{j}.{ext}';q.write_text('\n'.join([lines[0],*(f'#define {k} 1'for k in defs),*lines[1:]])+'\n');files.append(q)
 r=subprocess.run(['glslangValidator','-l',*map(str,files)],capture_output=True,text=True);(a.out/f'link-{j}.log').write_text(r.stdout+r.stderr);assert r.returncode==0,(defs,r.stdout,r.stderr)
 results.append({'defines':defs,'exit':r.returncode})
pack=a.out/'CIM-NATIVE-COMMON-CIME-COMPACT-QA.zip';new={name('vsh'):v.encode(),name('fsh'):f.encode()}
with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as q:
 for meta in B.infolist():q.writestr(copy.copy(meta),new.get(meta.filename,B.read(meta)))
with zipfile.ZipFile(pack)as q:
 assert q.namelist()==B.namelist() and all(q.read(n)==B.read(n)for n in q.namelist()if n not in new)
(a.out/'text.vsh').write_text(v);(a.out/'text.fsh').write_text(f)
report={'scope':'Exact shared native candidate preserving moving/GUI/items/particle/Voxy/world. New CIME compact original source native entity body ray; original dispatcher shadow separate, actual native stock target visual not yet verified and no owner deployment.','basePackSHA1':a.base_sha1,'sha1':hashlib.sha1(pack.read_bytes()).hexdigest(),'sha256':sha(pack.read_bytes()),'changedEntries':list(new),'variantLinks':results,'entityCarrierMode':mode,'maxSourcePartsPerPage':8,'newVaryingLocations':0}
(a.out/'pack-proof.json').write_text(json.dumps(report,indent=2));print(json.dumps(report,indent=2))
