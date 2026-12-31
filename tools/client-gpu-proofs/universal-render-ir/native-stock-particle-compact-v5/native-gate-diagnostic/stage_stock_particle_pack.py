#!/usr/bin/env python3
import argparse,zipfile,pathlib,re,hashlib,subprocess,json
p=argparse.ArgumentParser();p.add_argument('client',type=pathlib.Path);p.add_argument('palette_glsl',type=pathlib.Path);p.add_argument('source',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
z=zipfile.ZipFile(a.client);guard='#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE) && !defined(OIT) && !defined(OIT_ALPHA_ONLY) && !defined(OIT_ACCUMULATE)\n';base='assets/minecraft/shaders/';src=a.source;pal=a.palette_glsl.read_text();common=(src/'native_particle_page_common.glsl').read_text();files={}
for suffix,stage in [('vsh','vertex'),('fsh','fragment')]:
 path=base+'core/text.'+suffix;stock=z.read(path).decode();extra=guard+'#include <minecraft:globals.glsl>\n'+('#include <minecraft:projection.glsl>\n#include <minecraft:sample_lightmap.glsl>\nuniform sampler2D Sampler2;\n' if suffix=='fsh' else 'uniform sampler2D Sampler0;\n')+pal+'\n'+common+'\n'+(src/f'native_particle_page_{stage}.glsl').read_text()+'\n#endif\n';stock=stock.replace('void main() {',extra+'\nvoid main() {\n'+guard+('    if(cimPRender())return;\n' if suffix=='vsh' else '    gl_FragDepth=gl_FragCoord.z; if(cimPDraw())return;\n')+'#endif\n',1);files[path]=stock.encode()
# Actual original text pipelines expanded with exact original includes, independently link each ABI variant.
def expand(s):
 return re.sub(r'#include <minecraft:([^>]+)>',lambda m:expand(z.read(base+'include/'+m.group(1)).decode()),s)
variants=[[],['IS_GUI'],['IS_SEE_THROUGH'],['IS_GRAYSCALE'],['OIT_ALPHA_ONLY'],['IS_GUI','IS_GRAYSCALE'],['IS_SEE_THROUGH','IS_GRAYSCALE'],['RENDERPEARL_DEPTH_IS_ZERO_TO_ONE']]
for i,defs in enumerate(variants):
 paths=[]
 for suffix,ext in [('vsh','vert'),('fsh','frag')]:
  txt=expand(files[base+'core/text.'+suffix].decode());txt=txt.replace('#version 330\n','#version 330\n'+''.join('#define '+x+'\n' for x in defs),1);f=a.out/f'text-{i}.{ext}';f.write_text(txt);paths.append(str(f))
 with (a.out/f'link-{i}.log').open('w')as log:subprocess.run(['glslangValidator','-l',*paths],stdout=log,stderr=subprocess.STDOUT,check=True)
files['pack.mcmeta']=json.dumps({'pack':{'description':'CIM private native source particle lifetime candidate','min_format':[97,1],'max_format':[97,1]}}).encode();target=a.out/'CIM-NATIVE-PARTICLE-LIFETIME-QA.zip';
with zipfile.ZipFile(target,'w',compression=zipfile.ZIP_DEFLATED)as dst:
 for k,v in files.items():dst.writestr(k,v)
(a.out/'receipt.json').write_text(json.dumps({'actualStockOriginalJarSHA256':hashlib.sha256(a.client.read_bytes()).hexdigest(),'packSha1':hashlib.sha1(target.read_bytes()).hexdigest(),'packSha256':hashlib.sha256(target.read_bytes()).hexdigest(),'linkedActualStockTextVariants':variants,'nativeRuntimePending':True,'scope':'Candidate vanilla native map/text shader; raw source particle lifetime init and static sprite resources, target clock and target AIR raw collision authority, bounded camera-facing per-page billboard, normal stock depth/lightmap/fog. No uploaded final source positions or final source rendered frames.'},indent=2));print(target)
