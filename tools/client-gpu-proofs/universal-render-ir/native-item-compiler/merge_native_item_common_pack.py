#!/usr/bin/env python3
"""Add CIMI held/qualified stationary-clock original items to existing common renderer.
Reuse the existing flat world varyings (four actors/page), original stock fallback,
palette decoder, source recipe helper and native compressed material reader.
No new resource pack assets except replacement core text shaders.
"""
import argparse,pathlib,zipfile,hashlib,re,json,subprocess,copy
P=pathlib.Path(__file__).parent;IR=P.parent
p=argparse.ArgumentParser();p.add_argument('base_pack',type=pathlib.Path);p.add_argument('base_sha1');p.add_argument('stock_client',type=pathlib.Path);p.add_argument('native_sine_glsl',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
sha=lambda b:hashlib.sha256(b).hexdigest();assert hashlib.sha1(a.base_pack.read_bytes()).hexdigest()==a.base_sha1
B=zipfile.ZipFile(a.base_pack);Z=zipfile.ZipFile(a.stock_client)
name=lambda ext:'assets/minecraft/shaders/core/text.'+ext
v,f=[B.read(name(x)).decode()for x in ('vsh','fsh')]
assert '0xfffffffc' not in v and '0xfffffffc' not in f
guard='!defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(OIT) && !defined(OIT_ALPHA_ONLY) && !defined(IS_GRAYSCALE)'
def src(n):return (P/n).read_text()
def extract(s,fn):
 # Original source helper body is copied exactly, not reimplemented.
 m=re.search(r'(?:^|\n)(?:bool|void|uint|vec[234]|uvec[234]|float) '+fn+r'\(',s);assert m,fn
 i=m.start();j=s.index('{',i);depth=1;k=j+1
 while depth:
  if s[k]=='{':depth+=1
  elif s[k]=='}':depth-=1
  k+=1
 return s[i:k]
def strip(s,fn):return s.replace(extract(s,fn),'\n')
page=src('native_stock_item_page.glsl')
page=page.replace('w[3]>8u','w[3]>4u').replace('CIM_ITEM_MAX_ROWS=8u','CIM_ITEM_MAX_ROWS=4u').replace('w[16]>CIM_ITEM_PAGE_CAP','w[16]>15872u')
page=page.replace('uint runtimeZero;};','uint runtimeZero,clockMode,targetAnchorMod,horizon,targetAnchorLow,lease;};')
page=page.replace('for(uint i=33u;i<39u;i++)if(w[i]!=0u)return false; // held mode only: no inferred target lifetime clock','''if(w[33]!=0u||w[34]>1u)return false;
 if(w[34]==0u){for(uint i=35u;i<39u;i++)if(w[i]!=0u)return false;}
 else if(w[35]>=24000u||w[36]==0u||w[36]>6000u||w[37]%24000u!=w[35]||w[38]==0u||w[6]>0x7fffffffu-w[36]-2u||w[10]<w[6])return false;''')
page=page.replace('uvec4 identity=uvec4','if(w[34]==1u&&(partial>=1.||any(notEqual(pi,ci))||any(notEqual(pf,cf))))return false;\n uvec4 identity=uvec4')
page=page.replace('identity,pi,ci,pf,cf,w[33]);','identity,pi,ci,pf,cf,w[33],w[34],w[35],w[36],w[37],w[38]);')
page=page.replace('bool cimItemHeldPose(CimItemEntity e,CimItemProgram p,ivec3 cameraI,vec3 cameraF,out CimRawItemPose pose){','''bool cimItemPoseAt(CimItemEntity e,CimItemProgram p,ivec3 cameraI,vec3 cameraF,float gameTime,out CimRawItemPose pose){
 CimNativeLocalClock c;if(e.clockMode==0u)c=CimNativeLocalClock(uint(e.age),uint(e.age),uint(e.age),e.partial);else if(!cimNativeLocalClockAt(gameTime,e.targetAnchorMod,uint(e.age),e.partial,e.horizon,c))return false;
 // Full source entity identity and target clock lease duration are validated
 // by the native runtime; modulo shader time alone cannot identify stale wraps.''')
page=page.replace('e.runtimeZero,e.age,e.partial,e.bobPhase','e.runtimeZero,int(c.nominalTick),c.partial,e.bobPhase')
assert 'cimItemHeldPose' not in page and 'clockMode,targetAnchorMod' in page
vp=page
for fn in ('cimItemReadTexture','cimItemColorBits','cimItemSampleTexture'):vp=strip(vp,fn)
fp=strip(strip(page,'cimItemPoseAt'),'cimItemPageMarker')
ray=src('native_stock_item_ray.glsl');pose=src('native_stock_item_pose.glsl');light=src('native_stock_item_source_light.glsl')
recipe,tail=light.split('// Actual source raw shader light vectors',1);tail='// Actual source raw shader light vectors'+tail
assert recipe.strip() in v,'base original source recipe differs'
assert 'struct CimSourceLightmapInput' not in f,'base fragment source recipe changed'
material=(IR/'native_compressed_material.glsl').read_text();assert extract(material,'cimCompressedMaterialPixel').strip() in f
assert 'cimCompressedMaterialHeader(' not in f
header=extract(material,'cimCompressedMaterialHeader')
clock=(IR/'native_local_animation_clock.glsl').read_text()
vhelpers='\n'.join([a.native_sine_glsl.read_text(),pose,clock,vp,tail,extract(ray,'cimItemPackScreen'),src('native_stock_item_screen.glsl')])
fhelpers='\n'.join([header,extract(pose,'cimStockItemApplyBasis'),extract(pose,'cimStockItemInverseBasis'),fp,light,ray])
def declare(s,helper):assert s.count('void main() {')==1;return s.replace('void main() {',f'#if {guard}\n{helper}\n#endif\nvoid main() {{')
v=declare(v,vhelpers);f=declare(f,fhelpers)
vbranch=r'''
    // CIMI: original source raw item program; same existing shared varyings.
    if(cimItemPageMarker(Sampler0)){
        vertexColor=vec4(1);texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;
        gl_Position=vec4(2,2,2,1);cimClusterMeta2.w=0xfffffffc.
        CimItemPage h;vec3 light0,light1;uint gray;
        if(!cimItemHeader(Sampler0,h)||!cimItemSourceLight(Sampler0,h,light0,light1,gray))return;
        vec4 total=vec4(2.,2.,-2.,-2.);uint priorAlias=0u;
        uvec4 poses[4],rects[4];for(int i=0;i<4;i++){poses[i]=uvec4(0);rects[i]=uvec4(0xffffffffu);}
        for(uint i=0u;i<h.count;i++){
            CimItemEntity e;CimItemProgram p;CimItemCopy c;CimRawItemPose pose;
            if(!cimItemReadEntity(Sampler0,h,i,e)||e.alias<=priorAlias||e.light!=0x00f00000u||!cimItemReadProgram(Sampler0,h,e.program,p)||!cimItemReadCopy(Sampler0,h,e.copyProfile,c)||c.count!=e.copies||!cimItemPoseAt(e,p,CameraBlockPos,CameraOffset,GameTime,pose))return;priorAlias=e.alias;
            for(uint j=0u;j<p.count;j++){CimItemVertex q;if(!cimItemReadVertex(Sampler0,h,p,j,q))return;}
            vec3 basis=cimStockItemNativeBasis(pose.spin,e.runtimeZero);vec4 r;
            if(!cimItemProjectBounds(Sampler0,h,p,c,pose,basis,ProjMat*ModelViewMat,r))return;
            poses[int(i)]=floatBitsToUint(vec4(pose.worldPosition+vec3(0,pose.y,0),basis.x));
            rects[int(i)]=uvec4(cimItemPackScreen(r),floatBitsToUint(basis.yz));
            if(rects[int(i)].x!=0xffffffffu){total.xy=min(total.xy,r.xy);total.zw=max(total.zw,r.zw);}
        }
        if(any(greaterThan(total.xy,total.zw)))return;
        cimClusterMeta0=poses[0];cimClusterMeta1=poses[1];cimClusterMeta3=poses[2];cimClusterMeta4=poses[3];
        cimClusterMeta5=rects[0];cimClusterRect0=rects[1];cimClusterRect1=rects[2];cimClusterRect2=rects[3];
        cimClusterMeta2=uvec4(h.count,h.epoch,gray,0xfffffffcu);
        cimClusterNdc=mix(total.xy,total.zw,vec2(UV0.x,1.-UV0.y));gl_Position=vec4(cimClusterNdc,0.,1.);return;
    }
'''.replace('0xfffffffc.','0xfffffffcu;')
fbranch=r'''
    // CIMI raw original source material, pose and native source lighting.
    if(cimClusterMeta2.w==0xfffffffcu){
        CimItemPage h;if(!cimItemHeader(Sampler0,h)||h.count!=cimClusterMeta2.x||h.epoch!=cimClusterMeta2.y)discard;
        mat4 invView=inverse(ModelViewMat),invProj=inverse(ProjMat);vec3 ro=(invView*vec4(0,0,0,1)).xyz;
        vec4 farP=invProj*vec4(cimClusterNdc,0,1);vec3 rd=normalize((invView*vec4(farP.xyz,0)).xyz);
        uint gray;if(!cimItemSourceLight(Sampler0,h,cimItemLightDir0,cimItemLightDir1,gray)||gray!=cimClusterMeta2.z)discard;
        cimItemSourceGray=float(gray)/255.;CimItemRayHit best=CimItemRayHit(1.e20,vec4(0),0u,0u,0u);
        uvec4 poses[4]=uvec4[4](cimClusterMeta0,cimClusterMeta1,cimClusterMeta3,cimClusterMeta4);
        uvec4 rects[4]=uvec4[4](cimClusterMeta5,cimClusterRect0,cimClusterRect1,cimClusterRect2);
        for(uint i=0u;i<h.count;i++){
            if(!cimItemInScreen(cimClusterNdc,rects[int(i)].xy))continue;
            CimItemEntity e;CimItemProgram p;CimItemCopy c;vec4 pose=uintBitsToFloat(poses[int(i)]);
            if(!cimItemReadEntity(Sampler0,h,i,e)||!cimItemReadProgram(Sampler0,h,e.program,p)||!cimItemReadCopy(Sampler0,h,e.copyProfile,c)||!cimItemRayEntity(Sampler0,h,e,p,c,pose,vec3(pose.w,uintBitsToFloat(rects[int(i)].zw)),ro,rd,best))discard;
        }
        if(best.alias==0u||best.light!=0x00f00000u)discard;
        vec3 hitPos=ro+rd*best.t;vec4 clip=ProjMat*ModelViewMat*vec4(hitPos,1.);if(clip.w<=0.)discard;
        #ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
        float depth=clip.z/clip.w;
        #else
        float depth=.5*clip.z/clip.w+.5;
        #endif
        if(depth<0.||depth>1.)discard;gl_FragDepth=depth;
        if(fog_spherical_distance(hitPos)>12.||fog_cylindrical_distance(hitPos)>12.)discard;
        fragColor=best.rgba;return;
    }
'''
assert v.count('    uint cimGuiMg;')==1 and f.count('    if(cimClusterMeta2.w==0xfffffffeu){')==1
v=v.replace('    uint cimGuiMg;',vbranch+'    uint cimGuiMg;')
f=f.replace('    if(cimClusterMeta2.w==0xfffffffeu){',fbranch+'    if(cimClusterMeta2.w==0xfffffffeu){')
def expand(s):return re.sub(r'^\s*#include\s+<minecraft:([^>]+)>\s*$',lambda m:expand(Z.read('assets/minecraft/shaders/include/'+m.group(1)).decode()),s,flags=re.M)
results=[]
for j,defs in enumerate([[],['IS_GUI'],['IS_SEE_THROUGH'],['IS_GRAYSCALE'],['OIT_ALPHA_ONLY'],['IS_GUI','IS_GRAYSCALE'],['IS_SEE_THROUGH','IS_GRAYSCALE'],['RENDERPEARL_DEPTH_IS_ZERO_TO_ONE']]):
 files=[]
 for ext,s in [('vert',v),('frag',f)]:
  lines=expand(s).splitlines();q=a.out/f'link-{j}.{ext}';q.write_text('\n'.join([lines[0],*(f'#define {k} 1'for k in defs),*lines[1:]])+'\n');files.append(q)
 r=subprocess.run(['glslangValidator','-l',*map(str,files)],capture_output=True,text=True);(a.out/f'link-{j}.log').write_text(r.stdout+r.stderr);assert r.returncode==0,(defs,r.stdout,r.stderr)
 results.append({'defines':defs,'exit':r.returncode})
pack=a.out/'CIM-NATIVE-COMMON-WORLD-GUI-ITEM-QA.zip';new={name('vsh'):v.encode(),name('fsh'):f.encode()}
with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as q:
 for meta in B.infolist():q.writestr(copy.copy(meta),new.get(meta.filename,B.read(meta)))
with zipfile.ZipFile(pack)as q:
 assert q.namelist()==B.namelist() and all(q.read(n)==B.read(n)for n in q.namelist()if n not in new)
(a.out/'text.vsh').write_text(v);(a.out/'text.fsh').write_text(f)
report={'scope':'Common original world kind4/5 + GUI text + original item held/stationary-local-clock native source ground programs. Same existing flat varying budget. Max4 source item actors/page; native authority/clock leases required; actual graphics not yet run.','basePackSHA1':a.base_sha1,'sha1':hashlib.sha1(pack.read_bytes()).hexdigest(),'sha256':sha(pack.read_bytes()),'changedEntries':list(new),'variantLinks':results,'itemCarrierMode':'0xfffffffc','maxItemActorsPerPage':4}
(a.out/'pack-proof.json').write_text(json.dumps(report,indent=2));print(json.dumps(report,indent=2))
