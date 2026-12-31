#!/usr/bin/env python3
"""Compose mode7 raw-lifetime branch into existing single GIK decoder; local original assets only, no visual claim."""
import argparse,pathlib,json,hashlib,zipfile,re,subprocess
p=argparse.ArgumentParser()
for arg in ('base','stock','rank','out'):p.add_argument('--'+arg,type=pathlib.Path,required=True)
a=p.parse_args();d=a.out;d.mkdir(parents=True,exist_ok=False);source=pathlib.Path(__file__).parent
r=json.loads(a.rank.read_text());assert r['symbolBase']==192 and r['displacementAt']==15800 and r['keyTableAt']==15864 and r['tableEnd']==16120
sha=lambda x:hashlib.sha256(x).hexdigest();Z=zipfile.ZipFile(a.base);S=zipfile.ZipFile(a.stock);files={n:Z.read(n) for n in Z.namelist()};vp='assets/minecraft/shaders/core/text.vsh';fp='assets/minecraft/shaders/core/text.fsh'
magic=0x43494d50;digits=[]
for _ in range(5):digits.insert(0,magic%192);magic//=192
assert magic==0;marker=' && '.join(f'cimOpticalRGB(Sampler0,ivec2(0),{i}u)=={r["rgb"][v]}u' for i,v in enumerate(digits));shared=(source/'particle_mode7_common.glsl').read_text().replace('CIM_PARTICLE_RANK_MARKER',marker)
cond='#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE)\n';guard='\n#endif\n'
for name,stage,anchor,branch in [(vp,'vertex','    if(textureSize(Sampler0,0)==ivec2(128)&&cimGikRawMarker(Sampler0)){','    if(cimPRender())return;\n'),(fp,'fragment','    if(gk2.w==1u||gk2.w==2u||gk2.w==4u){','    if(cimPDraw())return;\n')]:
 old=files[name].decode();assert old.count(anchor)==1 and old.count('void main() {')==1 and 'cimPMarker' not in old
 assert all(str(v)+'u' in old for v in r['occupancyMasks']); assert all(str(v)+'u' in old for v in r['occupancyPrefixes'])
 extra='' if stage=='vertex' else '#include <minecraft:sample_lightmap.glsl>\nuniform sampler2D Sampler2;\n'
 addition=cond+extra+shared+'\n'+(source/f'particle_mode7_{stage}.glsl').read_text()+guard
 new=old.replace('void main() {',addition+'void main() {',1).replace(anchor,branch+anchor,1);assert new.replace(addition,'',1).replace(branch,'',1)==old;files[name]=new.encode()
pack=d/'CIM-GIK-SHARED-PARTICLE7-QA.zip'
with zipfile.ZipFile(pack,'w',compression=zipfile.ZIP_DEFLATED) as z:
 for n,b in sorted(files.items()):z.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
def expand(text,depth=0):
 assert depth<24
 def get(m):
  ns,name=m.group(1).split(':',1);key=f'assets/{ns}/shaders/include/{name}';return expand((files[key] if key in files else S.read(key)).decode(),depth+1)
 return re.sub(r'^\s*#include <([^>]+)>\s*$',get,text,flags=re.M)
oit=['OIT','OIT_WAVELET_RANK=2','OIT_COEFF_COUNT=8','OIT_COEFF_ATTACHMENT_COUNT=2','RENDERPEARL_DEPTH_IS_ZERO_TO_ONE','RENDERPEARL_EXPLICIT_DEPTH_INVARIANCE'];variants=[[],['IS_GUI'],['IS_SEE_THROUGH'],['IS_GRAYSCALE'],['OIT_ALPHA_ONLY'],['IS_GUI','IS_GRAYSCALE'],['IS_SEE_THROUGH','IS_GRAYSCALE'],['RENDERPEARL_DEPTH_IS_ZERO_TO_ONE'],oit+['OIT_ALPHA_ONLY','OIT_DEPTH_BOUNDS'],oit+['OIT_ALPHA_ONLY','OIT_TRANSMITTANCE'],oit+['OIT_ACCUMULATE'],oit+['OIT_ALPHA_ONLY','OIT_TRANSMITTANCE','OIT_ADDITIVE'],oit+['OIT_ACCUMULATE','OIT_ADDITIVE']]
for i,defs in enumerate(variants):
 paths=[];defstr=''.join('#define '+x.replace('=',' ',1)+('' if '=' in x else ' 1')+'\n'for x in defs)
 for name,ext in [(vp,'vert'),(fp,'frag')]:
  f=d/f'particle7-{i}.{ext}';f.write_text(expand(files[name].decode()).replace('#version 330\n','#version 330\n'+defstr,1));paths.append(str(f))
 result=subprocess.run(['glslangValidator','-l',*paths],text=True,capture_output=True,timeout=60);(d/f'link-{i}.log').write_text(result.stdout+result.stderr);assert result.returncode==0,result.stdout+result.stderr
receipt={'schema':'cim.gik-particle-mode7-candidate.v1','packSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'packSHA256':sha(pack.read_bytes()),'basePackSHA1':hashlib.sha1(a.base.read_bytes()).hexdigest(),'sourceModes':[1,2,3,4,6,7],'exactBaseShaderAfterRemoval':True,'additionalVaryings':0,'rankPaletteSHA256':sha(a.rank.read_bytes()),'nativeOfflineLinkedVariants':len(variants),'targetGpuVisualAdmission':False,'originalTranslucentOrderingAdmitted':False,'sourceParticleClockTargetSyncAdmitted':False,'sourceOriginalLightmapParityAdmitted':False,'priorStandaloneParticleVisibility':False,'sourceScope':'Client source-only raw lifetime and original static material words. Existing source renderer modes unchanged; no claim of stock visual parity. Distinct mode7 and original binary alpha-only material coverage.'};(d/'receipt.json').write_text(json.dumps(receipt,indent=2));print(receipt)
