#!/usr/bin/env python3
"""Private actual stock 26.3 native text map-carrier item geometry candidate.
Normal native text variants preserved; unique CIMI page marker, no source-frame mesh.
Source native light/diffuse parity NOT yet certified; visible texture branch uses native target lightmap.
"""
import argparse,pathlib,zipfile,re,hashlib,json,subprocess
P=pathlib.Path(__file__).parent;I=P.parent
p=argparse.ArgumentParser();p.add_argument('client',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--palette-glsl',type=pathlib.Path,required=True);p.add_argument('--native-sine-glsl',type=pathlib.Path,required=True);a=p.parse_args();a.out.mkdir(exist_ok=True)
z=zipfile.ZipFile(a.client);read=lambda n:z.read('assets/minecraft/shaders/'+n).decode();v=read('core/text.vsh');f=read('core/text.fsh');guard='!defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(OIT) && !defined(OIT_ALPHA_ONLY)'
palette=a.palette_glsl.read_text();src=(I/'scene_optical_decode.glsl').read_text();word='\n'.join(re.search(r'^bool '+n+r'\(.*?^}',src,re.M|re.S).group(0)for n in ('cimOpticalSymbol','cimOpticalWord'))
common=palette+'\n'+word+'\n'+(I/'native_compressed_material.glsl').read_text()+'\n'+a.native_sine_glsl.read_text()+'\n'+''.join((P/n).read_text()+'\n'for n in ['native_stock_item_pose.glsl','native_stock_item_page.glsl','native_stock_item_source_light.glsl','native_stock_item_ray.glsl'])
vdecl=f'''\n#if {guard}
#include <minecraft:globals.glsl>
uniform sampler2D Sampler0;
layout(location=4) flat out vec4 cimItemPoses[8];
layout(location=12) flat out uvec4 cimItemRects[8];
layout(location=20) flat out uint cimItemMeta;
layout(location=21) out vec2 cimItemNdc;
layout(location=22) flat out vec3 cimItemL0;
layout(location=23) flat out vec3 cimItemL1;
layout(location=24) flat out uint cimItemLightGray;
{common}
{(P/'native_stock_item_screen.glsl').read_text()}
#endif
'''
v=v.replace('void main() {',vdecl+'\nvoid main() {\n'+f'''#if {guard}
    cimItemMeta=0u;cimItemL0=vec3(0);cimItemL1=vec3(0);cimItemLightGray=0u;cimItemNdc=vec2(0);for(int i=0;i<8;i++){{cimItemPoses[i]=vec4(0);cimItemRects[i]=uvec4(0xffffffffu);}}
    if(cimItemPageMarker(Sampler0)){{
        cimItemMeta=0x80000000u;vertexColor=vec4(1);texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;gl_Position=vec4(2,2,2,1);
        CimItemPage h;if(!cimItemHeader(Sampler0,h)||!cimItemSourceLight(Sampler0,h,cimItemL0,cimItemL1,cimItemLightGray))return;vec4 total=vec4(2.,2.,-2.,-2.);
        uint priorAlias=0u;
        for(uint i=0u;i<h.count;i++){{
            CimItemEntity e;CimItemProgram p;CimItemCopy c;CimRawItemPose pose;
            if(!cimItemReadEntity(Sampler0,h,i,e)||e.alias<=priorAlias||e.light!=0x00f00000u||!cimItemReadProgram(Sampler0,h,e.program,p)||!cimItemReadCopy(Sampler0,h,e.copyProfile,c)||c.count!=e.copies||!cimItemHeldPose(e,p,CameraBlockPos,CameraOffset,pose))return;priorAlias=e.alias;
            // Every raw original vertex must lie within the immutable exact bounds;
            // reject incomplete acceleration data instead of hiding a valid face.
            for(uint j=0u;j<p.count;j++){{CimItemVertex q;if(!cimItemReadVertex(Sampler0,h,p,j,q))return;}}
            vec3 basis=cimStockItemNativeBasis(pose.spin,e.runtimeZero);vec4 r;if(!cimItemProjectBounds(Sampler0,h,p,c,pose,basis,ProjMat*ModelViewMat,r))return;
            cimItemPoses[int(i)]=vec4(pose.worldPosition+vec3(0,pose.y,0),basis.x);cimItemRects[int(i)]=uvec4(cimItemPackScreen(r),floatBitsToUint(basis.yz));
            if(cimItemRects[int(i)].x!=0xffffffffu){{total.xy=min(total.xy,r.xy);total.zw=max(total.zw,r.zw);}}
        }}
        if(any(greaterThan(total.xy,total.zw)))return;cimItemMeta=0x80000000u|h.count;cimItemNdc=mix(total.xy,total.zw,vec2(UV0.x,1.-UV0.y));gl_Position=vec4(cimItemNdc,0.,1.);return;
    }}
#endif
''')
fdecl=f'''\n#if {guard}
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>
uniform sampler2D Sampler2;
layout(location=4) flat in vec4 cimItemPoses[8];
layout(location=12) flat in uvec4 cimItemRects[8];
layout(location=20) flat in uint cimItemMeta;
layout(location=21) in vec2 cimItemNdc;
layout(location=22) flat in vec3 cimItemL0;
layout(location=23) flat in vec3 cimItemL1;
layout(location=24) flat in uint cimItemLightGray;
{common}
#endif
'''
f=f.replace('void main() {',fdecl+'\nvoid main() {\n'+f'''#if {guard}
    gl_FragDepth=gl_FragCoord.z;
    if((cimItemMeta&0x80000000u)!=0u){{
        CimItemPage h;if(!cimItemHeader(Sampler0,h)||h.count!=(cimItemMeta&255u))discard;
        mat4 invView=inverse(ModelViewMat),invProj=inverse(ProjMat);vec3 ro=(invView*vec4(0,0,0,1)).xyz;
        vec4 farP=invProj*vec4(cimItemNdc,0,1);vec3 rd=normalize((invView*vec4(farP.xyz,0)).xyz);
        cimItemLightDir0=cimItemL0;cimItemLightDir1=cimItemL1;cimItemSourceGray=float(cimItemLightGray)/255.;vec3 dummyL0,dummyL1;uint dummyGray;if(!cimItemSourceLight(Sampler0,h,dummyL0,dummyL1,dummyGray))discard;CimItemRayHit best=CimItemRayHit(1.e20,vec4(0),0u,0u,0u);
        for(uint i=0u;i<h.count;i++){{
            if(!cimItemInScreen(cimItemNdc,cimItemRects[int(i)].xy))continue;
            CimItemEntity e;CimItemProgram p;CimItemCopy c;
            if(!cimItemReadEntity(Sampler0,h,i,e)||!cimItemReadProgram(Sampler0,h,e.program,p)||!cimItemReadCopy(Sampler0,h,e.copyProfile,c)||!cimItemRayEntity(Sampler0,h,e,p,c,cimItemPoses[int(i)],vec3(cimItemPoses[int(i)].w,uintBitsToFloat(cimItemRects[int(i)].zw)),ro,rd,best))discard;
        }}
        if(best.alias==0u)discard;
        // Target native sampled lightmap only for first geometry qualification.
        // Do not mistake this for original source directional / source-era light parity.
        if(best.light!=0x00f00000u)discard;vec4 color=best.rgba;
        vec3 hitPos=ro+rd*best.t;vec4 clip=ProjMat*ModelViewMat*vec4(hitPos,1.);if(clip.w<=0.)discard;
        #ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
        float depth=clip.z/clip.w;
        #else
        float depth=.5*clip.z/clip.w+.5;
        #endif
        if(depth<0.||depth>1.)discard;gl_FragDepth=depth;
        if(fog_spherical_distance(hitPos)>12.||fog_cylindrical_distance(hitPos)>12.)discard;fragColor=color;return;
    }}
#endif
''')
# Native GLSL source and compiled variant link, local include expansion from original stock client.
(a.out/'text.vsh').write_text(v);(a.out/'text.fsh').write_text(f)
def expand(s):
 return re.sub(r'^\s*#include\s+<minecraft:([^>]+)>\s*$',lambda m:expand(read('include/'+m.group(1))),s,flags=re.M)
variants=[[],['IS_GUI'],['IS_SEE_THROUGH'],['IS_GRAYSCALE'],['OIT_ALPHA_ONLY'],['IS_GUI','IS_GRAYSCALE'],['IS_SEE_THROUGH','IS_GRAYSCALE'],['RENDERPEARL_DEPTH_IS_ZERO_TO_ONE']]
results=[]
for j,defs in enumerate(variants):
 files=[]
 for ext,s in [('vert',v),('frag',f)]:
  x=expand(s);lines=x.splitlines();x='\n'.join([lines[0],*(f'#define {k} 1'for k in defs),*lines[1:]])+'\n';q=a.out/f'link-{j}.{ext}';q.write_text(x);files.append(q)
 r=subprocess.run(['glslangValidator','-l',*map(str,files)],capture_output=True,text=True);(a.out/f'link-{j}.log').write_text(r.stdout+r.stderr);results.append({'defines':defs,'exit':r.returncode});assert r.returncode==0,(defs,r.stdout,r.stderr)
pack=a.out/'CIM-NATIVE-RANDOM-ITEM-MATERIAL-SOURCE-ERA-QA.zip';
with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as q:
 q.writestr('pack.mcmeta',json.dumps({'pack':{'description':'CIM fixed random native original item source-era generic compressed material QA','min_format':[97,1],'max_format':[97,1]}}));q.writestr('assets/minecraft/shaders/core/text.vsh',v);q.writestr('assets/minecraft/shaders/core/text.fsh',f)
report={'scope':'Private native stock text raw item marker candidate. Actual source immutable model/texture/copy, held raw source item age/position/phase; same-frame actual original source LightTexture recipe provenance independently prevalidated by compiler. Source raw admission exact known single-pass entity_cutout model, no selected final rendered pose/color. Actual graphics not run.','sha1':hashlib.sha1(pack.read_bytes()).hexdigest(),'sha256':hashlib.sha256(pack.read_bytes()).hexdigest(),'variantLinks':results};(a.out/'pack-proof.json').write_text(json.dumps(report,indent=2));print(json.dumps(report,indent=2))
