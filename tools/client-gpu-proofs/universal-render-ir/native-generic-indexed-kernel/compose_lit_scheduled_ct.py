#!/usr/bin/env python3
"""Compose actually witnessed GKL source lighting and optimized GIK4
scheduled opaque CT into a single geometry/ray/material kernel and rank
palette ABI. Existing GKL source arithmetic is unchanged. CT source raw
vertex certifies selected tile opaque; during alpha-only OIT it therefore
needs exact geometry/depth only, not a CT color sample. Source mode1 remains.
Staged private candidate, no native hardware/visual admission implied.
"""
import argparse,hashlib,importlib.util,json,pathlib,re,subprocess,zipfile
P=pathlib.Path
V='assets/minecraft/shaders/core/text.vsh';F='assets/minecraft/shaders/core/text.fsh'
def sha(b):return hashlib.sha256(b).hexdigest()
def need(x,msg):
    if not x:raise ValueError(msg)
def patch(s,a,b):
    need(s.count(a)==1,'Shared source GIK anchor differs: '+a[:110]);return s.replace(a,b,1)
def transform_vertex(s,d):
    helpers='\n'.join((d/f).read_text()for f in ('gik_ct_source_selector.glsl','gik_ct_position_seed.glsl','gik_ct_scheduled_relation.glsl','gik_ct_scheduled_opaque_vertex_bind.glsl'))
    s=patch(s,'bool cimGenericReadBinding(out uint w[40]){',helpers+'\nbool cimGenericReadBinding(out uint w[40]){')
    s=patch(s,'(w[1]==2u&&w[33]==2u&&w[38]>0u));','(w[1]==2u&&w[33]==2u&&w[38]>0u)||(w[1]==4u&&w[33]==4u&&w[38]>0u));')
    s=patch(s,'bool lit=w[1]==2u&&w[33]==2u;','bool lit=w[1]==2u&&w[33]==2u;bool ct=w[1]==4u&&w[33]==4u;')
    s=patch(s,'if((!lit&&w[33]!=1u)||','if((!lit&&!ct&&w[33]!=1u)||')
    s=patch(s,'CimGkl lighting;uint visibleMask=0u;','uvec2 ctTokens=uvec2(0u);uint ctMeta=0u;uvec2 ctVisible=uvec2(0u);if(ct&&!cimGikCTBind(w,h,ctTokens,ctMeta,ctVisible))return;\n    CimGkl lighting;uint visibleMask=0u;')
    s=patch(s,'    gkNdc=mix(lo,hi,vec2(UV0.x,1.-UV0.y));','    if(ct){gk2.w=4u;gk6.w=ctTokens.x;gk7.w=ctTokens.y;gk8.w=ctMeta;gk4.w=ctVisible.x;gk5.w=(gk5.w&3u)|(ctVisible.y<<2u);gk3.w=(gk3.w&3u)|((ctVisible.y>>30u)<<2u);}\n    gkNdc=mix(lo,hi,vec2(UV0.x,1.-UV0.y));')
    return s
def transform_fragment(s,d):
    helpers=(d/'gik_ct_opaque_fragment_material.glsl').read_text()
    i=helpers.index('bool cimGikCTTriangleMaterial(')
    # Exact scheduled original source vertex certificate proves opacity of
    # every selected CT material tile. Leave the geometry visibility helper
    # in all phases, only compile texture sampling in native color stages.
    helpers=helpers[:i]+'\n#ifndef OIT_ALPHA_ONLY\n'+(d/'gik_ct_source_material.glsl').read_text()+'\n'+helpers[i:]+'\n#endif\n'
    s=patch(s,'bool cimIndexedTriangle(sampler2D raw,ivec2 o,CimIndexedMesh h,',helpers+'\nbool cimIndexedTriangle(sampler2D raw,ivec2 o,CimIndexedMesh h,')
    s=patch(s,'if(t>=h.triangles)return false;uvec3 ids;','if(t>=h.triangles||(gk2.w==4u&&!cimGikCTTriangleVisible(raw,o,h,t)))return false;uvec3 ids;')
    s=patch(s,'for(uint k=0u;k<3u;k++)if(!cimIndexedAtlasUV(raw,o,h,ids[k],uv[int(k)]))return false;',
              'if(gk2.w==4u){hit=CimIndexedHit(d,t,ids,vec3(1.-u-v,u,v),vec2(0.),0u,vec4(1.));return true;}\n    for(uint k=0u;k<3u;k++)if(!cimIndexedAtlasUV(raw,o,h,ids[k],uv[int(k)]))return false;')
    s=patch(s,'if(!cimGklTriangleVisible(cullMeta,visibleMask,id))continue;','if(gk2.w!=4u&&!cimGklTriangleVisible(cullMeta,visibleMask,id))continue;')
    s=patch(s,'if(gk2.w!=1u)return false;','if(gk2.w!=1u&&gk2.w!=4u)return false;')
    s=patch(s,'float cutoff=uintBitsToFloat(gk4.w);uint layer=gk3.w;','float cutoff=gk2.w==4u?0.:uintBitsToFloat(gk4.w);uint layer=gk3.w&3u;')
    s=patch(s,'    color=hit.rgba;','''    color=hit.rgba;
#ifndef OIT_ALPHA_ONLY
    if(gk2.w==4u){vec2 uv=vec2(0.);uint mat;
      for(uint k=0u;k<3u;k++){vec2 corner;if(!cimIndexedAtlasUV(Sampler0,ivec2(0),h,hit.ids[k],corner))return false;uv+=corner*hit.bary[int(k)];}
      if(!cimOpticalWord(Sampler0,ivec2(0),h.triMats+hit.triangle*h.materialWidth,h.materialWidth,mat)||!cimGikCTTriangleMaterial(Sampler0,ivec2(0),h,hit.triangle,mat,uv,color)||color.a!=1.)return false;
    }
#endif''')
    s=patch(s,'if((gk6.w&64u)!=0u){','if(gk2.w!=4u&&(gk6.w&64u)!=0u){')
    s=patch(s,'if(gk3.w==3u)discard;','if((gk3.w&3u)==3u)discard;')
    s=patch(s,'if(gk2.w==1u){cimGenericOutput();return;}','if(gk2.w==1u||gk2.w==4u){cimGenericOutput();return;}')
    for sig in ('bool cimIndexedTriangle(', 'bool cimIndexedNearest(', 'bool cimGenericFragment('):need(s.count(sig)==1,'Duplicate source geometry traversal '+sig)
    return s
def main():
    a=argparse.ArgumentParser(description=__doc__);a.add_argument('lit_stage',type=P);a.add_argument('ct_source',type=P);a.add_argument('rank_manifest',type=P);a.add_argument('out',type=P);a=a.parse_args()
    o=a.out;o.mkdir(exist_ok=True,parents=True)
    spec=importlib.util.spec_from_file_location('rank',a.ct_source/'compile_gik_native_palette_texture.py');rank=importlib.util.module_from_spec(spec);spec.loader.exec_module(rank)
    r=json.loads(a.rank_manifest.read_text());g=rank.glsl(r)
    links=[]
    for v in [a.lit_stage/'text.vsh',*sorted(a.lit_stage.glob('text-*.vert'))]:
        f=a.lit_stage/'text.fsh' if v.suffix=='.vsh' else v.with_suffix('.frag')
        vv=rank.patch(transform_vertex(v.read_text(),a.ct_source),g,True)
        ff=rank.patch(transform_fragment(f.read_text(),a.ct_source),g,False)
        (o/v.name).write_text(vv);(o/f.name).write_text(ff)
        if v.suffix=='.vert':
            p=subprocess.run(['glslangValidator','-l',str(o/v.name),str(o/f.name)],capture_output=True,text=True);(o/(v.stem+'.link.log')).write_text(p.stdout+p.stderr);need(p.returncode==0,'Native shared GKL CT link failed '+v.name);links.append(v.stem)
    base=next(a.lit_stage.glob('*.zip'));out=o/'CIM-GIK-SHARED-LIT-CT-RANK-QA.zip'
    with zipfile.ZipFile(base)as z,zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)as w:
        for n in z.namelist():
            b=(o/'text.vsh').read_bytes()if n==V else (o/'text.fsh').read_bytes()if n==F else z.read(n)
            need(n==n.lower(),'Invalid native source resource path');w.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
    receipt={'schema':'cim.gik-luminous-scheduled-ct-rank.v1','packSHA1':hashlib.sha1(out.read_bytes()).hexdigest(),
      'actualSourceLightingBaseSHA1':hashlib.sha1(base.read_bytes()).hexdigest(),'actualRankManifestSHA256':sha(a.rank_manifest.read_bytes()),
      'oneSharedGeometryNearestKernel':True,'ctOpaqueAlphaOnlyMaterialLookupRemoved':True,'actualNativeGraphics':False,
      'productionVisualAdmission':False,'originalNativeLinks':links,'vertexBytes':(o/'text.vsh').stat().st_size,'fragmentBytes':(o/'text.fsh').stat().st_size}
    (o/'receipt.json').write_text(json.dumps(receipt,indent=2)+'\n');print(json.dumps(receipt,indent=2))
if __name__=='__main__':main()
