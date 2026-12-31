#!/usr/bin/env python3
"""Add a distinct Voxy packed-source page capability to a common native text
pack, using only existing flat varyings and an even proxy marker. Does not
publish original Voxy assets or shaders. No change to unrelated pack entries.
"""
import argparse,zipfile,json,hashlib,subprocess,copy
from pathlib import Path
H=Path(__file__).parent
COND='#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(OIT) && !defined(OIT_ALPHA_ONLY) && !defined(IS_GRAYSCALE)'
sha=lambda x:hashlib.sha256(x).hexdigest()
def patch(s,vert):
 assert 'CIM_VOXY_COMMON_MAGIC' not in s and s.count('void main() {')==1 and 'cimOpticalSymbol' in s and 'cimClusterMeta2' in s and '0xfffffff8u' not in s
 paths=['native_voxy_mesh_abi.glsl','voxy_native_mesh_wire.glsl']
 if not vert:paths+=['voxy_native_material_wire.glsl','native_voxy_face_geometry.glsl']
 # Native original packed source ABI authored separately from upstream.
 helpers='\n'.join((H.parent/p).read_text()for p in paths)+'\n'+(H/'voxy_common_page.glsl').read_text()
 if not vert:helpers+='\n'+(H/'voxy_native_face_bank.glsl').read_text()+'\n'+(H/'voxy_common_fragment.glsl').read_text()
 s=s.replace('void main() {',COND+'\n'+helpers+'\n#endif\nvoid main() {')
 i=s.index('void main() {');body=s[i:];head=s[:i]
 anchor='cimResidentSelected=uvec4(0xffffffffu);' if vert else 'gl_FragDepth=gl_FragCoord.z;'
 assert body.count(anchor)==1
 addition=(H/('voxy_common_vertex_main.glsl'if vert else 'voxy_common_fragment_main.glsl')).read_text()
 return head+body.replace(anchor,anchor+'\n'+addition,1)
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('--base',type=Path,required=True);a.add_argument('--out',type=Path,required=True);a.add_argument('--linked-dir',type=Path);a=a.parse_args();a.out.mkdir(parents=True,exist_ok=False);v='assets/minecraft/shaders/core/text.vsh';f='assets/minecraft/shaders/core/text.fsh';z=zipfile.ZipFile(a.base);sv=patch(z.read(v).decode(),True);sf=patch(z.read(f).decode(),False);p=a.out/'CIM-NATIVE-COMMON-VOXY-SOURCE-QA.zip';(a.out/'text.vsh').write_text(sv);(a.out/'text.fsh').write_text(sf)
 with zipfile.ZipFile(p,'w',zipfile.ZIP_DEFLATED)as dst:
  for i in z.infolist():dst.writestr(copy.copy(i),sv.encode()if i.filename==v else sf.encode()if i.filename==f else z.read(i.filename))
 # Verify non-shader entries unchanged exactly.
 zz=zipfile.ZipFile(p);assert all(z.read(n)==zz.read(n)for n in z.namelist()if n not in (v,f))
 links=[]
 if a.linked_dir:
  for vert in sorted(a.linked_dir.glob('*.vert')):
   frag=vert.with_suffix('.frag')
   if not frag.exists() or 'cimClusterMeta2' not in vert.read_text():continue
   vv=a.out/vert.name;ff=a.out/frag.name;vv.write_text(patch(vert.read_text(),True));ff.write_text(patch(frag.read_text(),False));r=subprocess.run(['glslangValidator','-l',str(vv),str(ff)],capture_output=True,text=True,timeout=60);(a.out/(vert.stem+'.log')).write_text(r.stdout+r.stderr);links.append({'variant':vert.stem,'exit':r.returncode})
   if r.returncode:
    baseline=subprocess.run(['glslangValidator','-l',str(vert),str(frag)],capture_output=True,text=True,timeout=60)
    # Some prior offline OIT diagnostic variants were already rejected for
    # a missing external native preprocessor constant. Never claim these as
    # passing. A new failure or a different error is a hard refusal.
    if baseline.returncode and 'OIT_COEFF_COUNT' in baseline.stdout+baseline.stderr and 'OIT_COEFF_COUNT' in r.stdout+r.stderr:
     links[-1]['priorVariantMissingOITConstant']=True
    else:raise RuntimeError(r.stdout+r.stderr)
 receipt={'scope':__doc__,'basePackSha1':hashlib.sha1(a.base.read_bytes()).hexdigest(),'packSha1':hashlib.sha1(p.read_bytes()).hexdigest(),'packSha256':sha(p.read_bytes()),'allNonShaderEntriesExact':True,'newVaryingLocations':0,'mode':'0xfffffff8','sourceMapMagic':'0x43495658','linkedVariants':links,'nativeShaderBytes':{'vertex':len(sv),'fragment':len(sf)},'nativeSourceMeshOnly':True,'nativeSourceFaceBankVersion':2,'sourceNativeSamplerContract':'nearest + nearest-mip-linear; actual source mip texels, source hardware parity pending','stockTargetVisualEquivalence':False}
 (a.out/'receipt.json').write_text(json.dumps(receipt,indent=2)+'\n');print(receipt)
if __name__=='__main__':main()
