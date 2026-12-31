#!/usr/bin/env python3
"""Compose CIMG onto admitted generic world text carrier, no extra varying and no idle post chain.
Inputs are isolated existing native candidate packs with source hashes verified by their own receipts.
No assets embedded in this authored source file; native original source comparisons remain separate."""
import argparse,pathlib,json,zipfile,hashlib,copy,re,subprocess
P=argparse.ArgumentParser();P.add_argument('--world',type=pathlib.Path,required=True);P.add_argument('--gui',type=pathlib.Path,required=True);P.add_argument('--stock',type=pathlib.Path,required=True);P.add_argument('--out',type=pathlib.Path,required=True);a=P.parse_args();D=a.out;D.mkdir(parents=True,exist_ok=True);Z=zipfile.ZipFile(a.world);G=zipfile.ZipFile(a.gui);S=zipfile.ZipFile(a.stock);sha=lambda b:hashlib.sha256(b).hexdigest();vp='assets/minecraft/shaders/core/text.vsh';fp='assets/minecraft/shaders/core/text.fsh';sv=Z.read(vp).decode();sf=Z.read(fp).decode();gv=G.read(vp).decode();gf=G.read(fp).decode()
COND='#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(OIT) && !defined(OIT_ALPHA_ONLY) && !defined(IS_GRAYSCALE)\n'
assert sv.count('if(cimVisClusterMarker()){')==1 and sv.count('cimClusterMeta2=uvec4(0)')==1 and sf.count('gl_FragDepth=gl_FragCoord.z;')==1 and sf.count('if((cimClusterMeta2.w&1u)==1u)')==1
assert sv.count('layout(location=6) flat out uvec4 cimClusterMeta2;')==1 and sf.count('layout(location=6) flat in uvec4 cimClusterMeta2;')==1
# Existing source carrier's material end + active bit always odd, normal is zero. Reserve even nonzero sentinel, never another world active branch value.
sent='0xfffffffeu'
# Preserve exact original native palette decoder once; CIMG raw words use it without duplicating.
start=gv.index('const uint CIMG_GEN=');end=gv.index('\n#endif\n\nvoid main()',start);raw=gv[start:end];assert 'bool rawHeader' in raw and 'cimNativeMapSymbol' in raw and 'CIM_PAL_DISP'not in raw
# Rename all helper symbols to guarantee no collision with other generic world lanes.
for name in ['rgb24','rgba24','rawSymbol','rawWord','rawHeader']:raw=re.sub(r'\b'+name+r'\b','cimGui_'+name,raw)
assert not any(x in sv for x in ['cimGui_rawWord','CIMG_GEN','cimClusterMeta2.w='+sent]) and 'cimClusterMeta2.w=='+sent not in sf
newv=COND+raw+'\n#endif\n'
vbranch=f'''    uint cimGuiMg;
    if(all(equal(textureSize(Sampler0,0),ivec2(128))) && cimGui_rawWord(Sampler0,0,cimGuiMg) && cimGuiMg==0x43494d47u){{
        uint w[13];if(cimGui_rawHeader(Sampler0,w)&&ScreenSize.x>=300.&&ScreenSize.y>=240.){{
            cimClusterMeta2.w={sent};
            vec2 base=vec2((int(ScreenSize.x)-128)/2,int(ScreenSize.y)/2);
            vec2 p=base+vec2(UV0.x*128.,1.-UV0.y);
            gl_Position=vec4((p/ScreenSize)*2.-1.,1.,1.);
        }}else gl_Position=vec4(3,3,3,1);
        sphericalVertexDistance=0.;cylindricalVertexDistance=0.;vertexColor=vec4(1);texCoord0=UV0;return;
    }}
'''
fbranch=f'''    if(cimClusterMeta2.w=={sent}){{
       int x=int(gl_FragCoord.x)-(int(ScreenSize.x)-128)/2;if(x<0||x>=128||int(gl_FragCoord.y)!=int(ScreenSize.y)/2)discard;
       fragColor=vec4(texelFetch(Sampler0,ivec2(x,0),0).rgb,1.);gl_FragDepth=1.;return;
    }}
'''
anchor='    if(cimVisClusterMarker()){' ;v=sv.replace('void main() {',newv+'void main() {',1).replace(anchor,vbranch+anchor,1)
a2='    gl_FragDepth=gl_FragCoord.z;\n';f=sf.replace(a2,a2+fbranch,1)
assert v.replace(newv,'',1).replace(vbranch,'',1)==sv and f.replace(fbranch,'',1)==sf
# Stock native post effects API activates only one in-session panel chain (no always-on end-of-frame pass).
files={n:Z.read(n)for n in Z.namelist()};files[vp]=v.encode();files[fp]=f.encode();chain=G.read('assets/minecraft/post_effect/end_of_frame.json');session='assets/c-imagine/post_effect/gui/raw_panel.json';assert session not in files
files[session]=chain
for n in G.namelist():
 if n.startswith('assets/cim/'):
  assert n not in files;files[n]=G.read(n)
# Actual source original/stock native blur graph relation independent from GUI screen. Six source-qualified radius5 passes copied native from authorized official stock asset.
# Separate post activation ID: do not make six full-screen blur passes always execute. Need source program admission with verified opaque carrier guard covering blur radius.
stockBlur=json.loads(S.read('assets/minecraft/post_effect/blur.json'));assert len(stockBlur['passes'])>=6
# Save actual native stock blur graph as separate independently activated mode. Do not select blur mode for current original gradient programs.
blurSession='assets/c-imagine/post_effect/gui/native_blur.json';assert blurSession not in files;files[blurSession]=json.dumps(stockBlur,separators=(',',':')).encode()
# Separate combined graph extracts and validates raw carrier BEFORE blur. Exact radius5 source
# authority: original 3 horizontal +3 vertical nearest-bilinear box passes, radius5 each.
# The compiler's opaque guard must cover 15px around strip AND the active source program must
# explicitly choose mode blur; current source Inventory/AE2 original gradient never selects it.
# No source screenshot, post-process output or source rendered pixel is transmitted.
base=json.loads(chain);combined=copy.deepcopy(base);assert not(set(base['targets'])&set(stockBlur['targets']))
combined['targets'].update(stockBlur['targets']);passes=copy.deepcopy(stockBlur['passes'])
for p in passes:
 for u in p['uniforms']['BlurConfig']:
  if u['name']=='Radius':assert u['value']==0.0;u['value']=5.0
combined['passes']=base['passes'][:2]+passes+base['passes'][2:]
combinedSession='assets/c-imagine/post_effect/gui/blur_raw_panel.json';files[combinedSession]=json.dumps(combined,separators=(',',':')).encode()
out=D/'CIM-NATIVE-GUI-SHARED-PIPELINE-QA.zip'
with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)as z:
 for n,b in sorted(files.items()):z.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
pattern=re.compile(r'^\s*#include <minecraft:([^>]+)>\s*$',re.M)
def expand(s,l=0):
 assert l<16
 return pattern.sub(lambda m:expand(S.read('assets/minecraft/shaders/include/'+m.group(1)).decode(),l+1),s)
variants=[[],['IS_GUI'],['IS_SEE_THROUGH'],['IS_GRAYSCALE'],['OIT_ALPHA_ONLY'],['IS_GUI','IS_GRAYSCALE'],['IS_SEE_THROUGH','IS_GRAYSCALE'],['RENDERPEARL_DEPTH_IS_ZERO_TO_ONE']]
for i,defs in enumerate(variants):
 a1=D/f'combined-text-{i}.vert';a2=D/f'combined-text-{i}.frag';d=''.join('#define '+x+'\n'for x in defs);a1.write_text(expand(v).replace('#version 330\n','#version 330\n'+d,1));a2.write_text(expand(f).replace('#version 330\n','#version 330\n'+d,1));p=subprocess.run(['glslangValidator','-l',str(a1),str(a2)],capture_output=True,text=True,timeout=60);(D/f'link-{i}.log').write_text(p.stdout+p.stderr);assert p.returncode==0,p.stdout+p.stderr
(D/'shared-gui-receipt.json').write_text(json.dumps({'scope':'Generic CIMG activation on shared actual generic world carrier, original world shader code exact after removing CIMG branches, no new varying components; stock native source-compatible blur graph separate known optional activation, current source geometry programs gradient and no source blur claim. No source pixels/assets embedded in authored source file; actual native combined visual pending.','worldBasePackSHA256':sha(a.world.read_bytes()),'guiSourcePackSHA256':sha(a.gui.read_bytes()),'combinedPackSHA1':hashlib.sha1(out.read_bytes()).hexdigest(),'combinedPackSHA256':sha(out.read_bytes()),'nativeWorldOriginalShadersPreservedByExactRemoval':True,'guiModeSentinel':sent,'additionalVaryingComponents':0,'nativePanelSessionId':'c-imagine:gui/raw_panel','nativeBlurSessionId':'c-imagine:gui/native_blur','optionalCombinedBlurPanelSessionId':'c-imagine:gui/blur_raw_panel','combinedBlurExtractAndValidateBeforeOriginalSixPasses':True,'combinedBlurGuardPixels':15,'combinedBlurAdmittedSourcePrograms':0,'alwaysOnEndOfFrameOverride':False,'nativeStockBlurOriginalPasses':len(stockBlur['passes']),'nativeTextVariantsLinked':variants},indent=2));print('PASS shared original native world+generic CIMG same varying tag, 8 stock variants, session-only panel/blur',hashlib.sha1(out.read_bytes()).hexdigest())
