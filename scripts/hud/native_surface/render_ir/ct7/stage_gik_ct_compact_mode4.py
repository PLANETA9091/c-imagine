#!/usr/bin/env python3
"""Compose CT GIK4 raw vertex program and material hook onto shared GIK lit base.
All other modes retain same single intersection and original lighting code.
"""
import argparse,pathlib,json,hashlib,subprocess,re
P=pathlib.Path
HERE=P(__file__).parent
def sha(x):return hashlib.sha256(x).hexdigest()
def patch(s,old,new):
 if s.count(old)!=1:raise ValueError(f'expected unique compatible shared GIK anchor: {old[:100]}')
 return s.replace(old,new,1)
def vertex(s):
 helpers='\n'.join((HERE/f).read_text()for f in ('gik_ct_source_selector.glsl','gik_ct_position_seed.glsl','gik_ct_compact_relation.glsl','gik_ct_compact_vertex_bind.glsl'))
 s=patch(s,'bool cimGenericReadBinding(out uint w[40]){',helpers+'\nbool cimGenericReadBinding(out uint w[40]){')
 s=patch(s,'(w[1]==2u&&w[33]==2u&&w[38]>0u));','(w[1]==2u&&w[33]==2u&&w[38]>0u)||(w[1]==4u&&w[33]==4u&&w[38]>0u));')
 s=patch(s,'bool lit=w[1]==2u&&w[33]==2u;','bool lit=w[1]==2u&&w[33]==2u;bool ct=w[1]==4u&&w[33]==4u;')
 s=patch(s,'if((!lit&&w[33]!=1u)||','if((!lit&&!ct&&w[33]!=1u)||')
 s=patch(s,'CimGkl lighting;uint visibleMask=0u;','uvec2 ctTokens=uvec2(0u);uint ctMeta=0u;if(ct&&!cimGikCTBind(w,h,ctTokens,ctMeta))return;\n    CimGkl lighting;uint visibleMask=0u;')
 s=patch(s,'    gkNdc=mix(lo,hi,vec2(UV0.x,1.-UV0.y));','    if(ct){gk2.w=4u;gk6.w=ctTokens.x;gk7.w=ctTokens.y;gk8.w=ctMeta;}\n    gkNdc=mix(lo,hi,vec2(UV0.x,1.-UV0.y));')
 return s
def fragment(s):
 helpers='\n'.join((HERE/f).read_text()for f in ('gik_ct_source_material.glsl','gik_ct_fragment_material.glsl'))
 s=patch(s,'bool cimIndexedTriangle(sampler2D raw,ivec2 o,CimIndexedMesh h,',helpers+'\nbool cimIndexedTriangle(sampler2D raw,ivec2 o,CimIndexedMesh h,')
 s=patch(s,'||!cimIndexedMaterial(raw,o,h,mat,atlasUV,rgba)||rgba.a<nativeAlphaCutoff)', '||!(gk2.w==4u?cimGikCTTriangleMaterial(raw,o,h,t,mat,atlasUV,rgba):cimIndexedMaterial(raw,o,h,mat,atlasUV,rgba))||rgba.a<nativeAlphaCutoff)')
 s=patch(s,'if(!cimGklTriangleVisible(cullMeta,visibleMask,id))continue;', 'if(gk2.w==4u?!cimGikCTTriangleVisible(raw,o,h,id):!cimGklTriangleVisible(cullMeta,visibleMask,id))continue;')
 s=patch(s,'if(gk2.w!=1u)return false;', 'if(gk2.w!=1u&&gk2.w!=4u)return false;')
 s=patch(s,'if((gk6.w&64u)!=0u&&!cimGklIlluminate','if(gk2.w!=4u&&(gk6.w&64u)!=0u&&!cimGklIlluminate')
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
 report={'sourceMode4PrivateRenderer':True,'originalOtherSourceModesPreserved':True,'sourceOneSharedTriangleIntersection':True,'sourceNativeLightingOrTransparencyParityAdmitted':False,'nativeGraphicsExecuted':False,'offlineLinks':result};(a.out/'receipt.json').write_text(json.dumps(report,indent=2));print(json.dumps(report));return int(any(x['link']for x in result))
if __name__=='__main__':raise SystemExit(main())
