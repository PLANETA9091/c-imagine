#!/usr/bin/env python3
"""Compose CT GIK4 raw vertex program and material hook onto shared GIK lit base.
All other modes retain same single intersection and original lighting code.
"""
import argparse,pathlib,json,hashlib,subprocess,re,zipfile
P=pathlib.Path
HERE=P(__file__).parent
def sha(x):return hashlib.sha256(x).hexdigest()
def patch(s,old,new):
 if s.count(old)!=1:raise ValueError(f'expected unique compatible shared GIK anchor: {old[:100]}')
 return s.replace(old,new,1)
def vertex(s):
 helpers='\n'.join((HERE/f).read_text()for f in ('gik_ct_source_selector.glsl','gik_ct_position_seed.glsl','gik_ct_scheduled_relation.glsl','gik_ct_scheduled_opaque_vertex_bind.glsl'))
 s=patch(s,'bool cimGenericReadBinding(out uint w[40]){',helpers+'\nbool cimGenericReadBinding(out uint w[40]){')
 s=patch(s,'w[1]==1u&&w[39]==hash&&w[38]==0u;', 'w[39]==hash&&((w[1]==1u&&w[33]==1u&&w[38]==0u)||(w[1]==4u&&w[33]==4u&&w[38]>0u));')
 s=patch(s,'if(w[33]!=1u||w[34]!=1u','bool ct=w[1]==4u&&w[33]==4u;\n    if((!ct&&w[33]!=1u)||w[34]!=1u')
 s=patch(s,'ivec3 cell=ivec3(w[11],w[12],w[13])-CameraBlockPos;','uvec2 ctTokens=uvec2(0u);uint ctMeta=0u;uvec2 ctVisible=uvec2(0u);if(ct&&!cimGikCTBind(w,h,ctTokens,ctMeta,ctVisible))return;\n    ivec3 cell=ivec3(w[11],w[12],w[13])-CameraBlockPos;')
 s=patch(s,'    gkNdc=mix(lo,hi,vec2(UV0.x,1.-UV0.y));','    if(ct){gk2.w=4u;gk6.w=ctTokens.x;gk7.w=ctTokens.y;gk8.w=ctMeta;gk4.w=ctVisible.x;gk5.w=(gk5.w&3u)|(ctVisible.y<<2u);gk3.w=(gk3.w&3u)|((ctVisible.y>>30u)<<2u);}\n    gkNdc=mix(lo,hi,vec2(UV0.x,1.-UV0.y));')
 return s
def fragment(s):
 helpers='\n'.join((HERE/f).read_text()for f in ('gik_ct_source_material.glsl','gik_ct_opaque_fragment_material.glsl'))
 s=patch(s,'bool cimIndexedTriangle(sampler2D raw,ivec2 o,CimIndexedMesh h,',helpers+'\nbool cimIndexedTriangle(sampler2D raw,ivec2 o,CimIndexedMesh h,')
 # The vertex stage already qualified all currently visible CT material tiles
 # opaque. The nearest CT candidate therefore needs geometry and barycentric
 # coordinates only. All other source modes preserve exact alpha traversal.
 s=patch(s,'for(uint k=0u;k<3u;k++)if(!cimIndexedAtlasUV(raw,o,h,ids[k],uv[int(k)]))return false;', 'if(gk2.w==4u){hit=CimIndexedHit(d,t,ids,vec3(1.-u-v,u,v),vec2(0.),0u,vec4(1.));return true;}\n    for(uint k=0u;k<3u;k++)if(!cimIndexedAtlasUV(raw,o,h,ids[k],uv[int(k)]))return false;')
 s=patch(s,'float cutoff=uintBitsToFloat(gk4.w);uint layer=gk3.w;', 'float cutoff=gk2.w==4u?0.:uintBitsToFloat(gk4.w);uint layer=gk3.w&3u;')
 s=patch(s,'    color=hit.rgba;', '''    color=hit.rgba;
    if(gk2.w==4u){vec2 uv=vec2(0.);uint mat;
      for(uint k=0u;k<3u;k++){vec2 corner;if(!cimIndexedAtlasUV(Sampler0,ivec2(0),h,hit.ids[k],corner))return false;uv+=corner*hit.bary[int(k)];}
      if(!cimOpticalWord(Sampler0,ivec2(0),h.triMats+hit.triangle*h.materialWidth,h.materialWidth,mat)||!cimGikCTTriangleMaterial(Sampler0,ivec2(0),h,hit.triangle,mat,uv,color)||color.a!=1.)return false;
    }''')
 s=patch(s,'if(gk3.w==3u)discard;', 'if((gk3.w&3u)==3u)discard;')
 s=patch(s,'if(t>=h.triangles)return false;uvec3 ids;', 'if(t>=h.triangles||(gk2.w==4u&&!cimGikCTTriangleVisible(raw,o,h,t)))return false;uvec3 ids;')
 s=patch(s,'if(gk2.w!=1u)return false;', 'if(gk2.w!=1u&&gk2.w!=4u)return false;')
 s=patch(s,'if(gk2.w==1u){cimGenericOutput();return;}','if(gk2.w==1u||gk2.w==4u){cimGenericOutput();return;}')
 return s
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--parent',type=P,required=True);p.add_argument('--out',type=P,required=True);a=p.parse_args();a.out.mkdir(exist_ok=False)
 result=[]
 for v in [a.parent/'text.vsh',*sorted(a.parent.glob('text-*.vert'))]:
  f=(a.parent/'text.fsh')if v.suffix=='.vsh'else v.with_suffix('.frag')
  # GUI and see-through variants may preprocess away the GIK implementation.
  sv,sf=v.read_text(),f.read_text()
  if 'bool cimGenericReadBinding(' in sv:
   sv,sf=vertex(sv),fragment(sf)
  (a.out/v.name).write_text(sv);(a.out/f.name).write_text(sf)
  if v.suffix=='.vert':
   r=subprocess.run(['glslangValidator','-l',str(a.out/v.name),str(a.out/f.name)],capture_output=True,text=True)
   (a.out/(v.stem+'.log')).write_text(r.stdout+r.stderr);result.append({'variant':v.stem,'link':r.returncode,'vertexSHA256':sha(sv.encode()),'fragmentSHA256':sha(sf.encode())})
 pack=a.out/'CIM-GIK4-SCHEDULED-OPAQUE-QA.zip'
 base=a.parent/'CIM-GENERIC-NATIVE-INDEXED-KERNEL-QA.zip'
 with zipfile.ZipFile(base)as z,zipfile.ZipFile(pack,'w',compression=zipfile.ZIP_DEFLATED)as o:
  for name in z.namelist():
   if name=='assets/minecraft/shaders/core/text.vsh':data=(a.out/'text.vsh').read_bytes()
   elif name=='assets/minecraft/shaders/core/text.fsh':data=(a.out/'text.fsh').read_bytes()
   else:data=z.read(name)
   assert name==name.lower()
   o.writestr(name,data)
 report={'sourceMode4PrivateRenderer':True,'exactPackSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'originalOtherSourceModesPreserved':True,'sourceOneSharedTriangleIntersection':True,'sourceNativeLightingOrTransparencyParityAdmitted':False,'nativeGraphicsExecuted':False,'offlineLinks':result};(a.out/'receipt.json').write_text(json.dumps(report,indent=2));print(json.dumps(report));return int(any(x['link']for x in result))
if __name__=='__main__':raise SystemExit(main())
