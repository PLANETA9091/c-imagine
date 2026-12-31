#!/usr/bin/env python3
"""Stage private generic screen-space native GUI program; source raw original assets only."""
import pathlib, json, zipfile, re, hashlib, subprocess
import argparse
P=argparse.ArgumentParser();P.add_argument('--stage',type=pathlib.Path,required=True);P.add_argument('--qa-root',type=pathlib.Path,required=True);P.add_argument('--stock',type=pathlib.Path,required=True);a=P.parse_args();D=a.stage;Q=a.qa_root;IR=Q/'client-render-ir-compiler';J=a.stock;Z=zipfile.ZipFile(J);M=json.loads((D/'source-program-manifest.json').read_text());sha=lambda b:hashlib.sha256(b).hexdigest();pal=(IR/'native-map-palette-hash/native-map-palette-hash.glsl').read_text();gen=M['resourceGenerationPrefix24'];num=len(M['programs'])
cond='#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE) && !defined(OIT_ALPHA_ONLY) && !defined(OIT_ACCUMULATE)\n'
raw=pal+f"""
const uint CIMG_GEN={gen}u;
const uint CIMG_PROGRAMS={num}u;
uint rgb24(vec4 c){{uvec3 u=uvec3(round(clamp(c.rgb,0.,1.)*255.));return (u.r<<16u)|(u.g<<8u)|u.b;}}
vec4 rgba24(uint n){{return vec4(vec3((n>>16u)&255u,(n>>8u)&255u,n&255u)/255.,1.);}}
bool rawSymbol(sampler2D t,int i,out uint a){{return cimNativeMapSymbol(rgb24(texelFetch(t,ivec2(i,0),0)),a);}}
bool rawWord(sampler2D t,int k,out uint v){{v=0u;for(int j=0;j<5;j++){{uint a;if(!rawSymbol(t,k*5+j,a)||v>(0xffffffffu-a)/192u)return false;v=v*192u+a;}}return true;}}
bool rawHeader(sampler2D t,out uint w[13]){{for(int k=0;k<13;k++)if(!rawWord(t,k,w[k]))return false;
if(w[0]!=0x43494d47u||w[1]!=1u||w[2]!=CIMG_GEN||w[3]>=CIMG_PROGRAMS||w[4]==0u||w[5]<176u||w[5]>8192u||w[6]<201u||w[6]>8192u||w[7]>=w[5]||w[8]>=w[6]||w[9]!=1u||w[10]!=46u||w[11]!=1u)return false;
uint h=0x811c9dc5u;for(int j=0;j<12;j++)h=(h^w[j])*0x01000193u;for(int j=0;j<int(w[10]);j++){{uint a;if(!rawSymbol(t,65+j,a))return false;h=(h^a)*0x01000193u;}}return h==w[12];}}
"""
vp='assets/minecraft/shaders/core/text.vsh';fp='assets/minecraft/shaders/core/text.fsh';sv=Z.read(vp).decode();sf=Z.read(fp).decode();vertex=cond+'#include <minecraft:globals.glsl>\nuniform sampler2D Sampler0;\nlayout(location=4) flat out uint cimGuiRawActive;\n'+raw+'\n#endif\n'
vmain=cond+"""
cimGuiRawActive=0u;
uint mg;
if(all(equal(textureSize(Sampler0,0),ivec2(128))) && rawWord(Sampler0,0,mg) && mg==0x43494d47u){
uint w[13];if(rawHeader(Sampler0,w)&&ScreenSize.x>=300.&&ScreenSize.y>=240.){
cimGuiRawActive=1u;
vec2 base=vec2((int(ScreenSize.x)-128)/2,int(ScreenSize.y)/2);
vec2 p=base+vec2(UV0.x*128.,1.-UV0.y);
gl_Position=vec4((p/ScreenSize)*2.-1.,1.,1.);
}else gl_Position=vec4(3,3,3,1);
sphericalVertexDistance=0.;cylindricalVertexDistance=0.;vertexColor=vec4(1);texCoord0=UV0;return;}
#endif
"""
sv=sv.replace('void main() {',vertex+'\nvoid main() {\n'+vmain,1)
frag=cond+'#include <minecraft:globals.glsl>\nlayout(location=4) flat in uint cimGuiRawActive;\n#endif\n'
fmain=cond+"""gl_FragDepth=gl_FragCoord.z;
if(cimGuiRawActive==1u){
int x=int(gl_FragCoord.x)-(int(ScreenSize.x)-128)/2;if(x<0||x>=128||int(gl_FragCoord.y)!=int(ScreenSize.y)/2)discard;
fragColor=vec4(texelFetch(Sampler0,ivec2(x,0),0).rgb,1.);gl_FragDepth=1.;return;}
#endif
"""
sf=sf.replace('void main() {',frag+'\nvoid main() {\n'+fmain,1)
head='#version 330\n#extension GL_ARB_separate_shader_objects : require\nlayout(location=0) in vec2 texCoord;\nlayout(location=0) out vec4 fragColor;\n'
prog="""
uint pword(sampler2D t,int n){return rgb24(texelFetch(t,ivec2(n%128,n/128),0));}
ivec2 dirWH(sampler2D t,int d){return ivec2(pword(t,d),pword(t,d+1));}
ivec2 relXY(sampler2D t,int n){return ivec2(pword(t,n),pword(t,n+1))-ivec2(32768);}
bool inside(ivec2 p,ivec2 o,ivec2 s){return all(greaterThanEqual(p,o))&&all(lessThan(p,o+s));}
"""
sh={'ui_extract':head+"""uniform sampler2D MainSampler;
void main(){ivec2 sz=textureSize(MainSampler,0);ivec2 p=ivec2((sz.x-128)/2+int(gl_FragCoord.x),sz.y/2);fragColor=all(greaterThanEqual(p,ivec2(0)))&&all(lessThan(p,sz))?texelFetch(MainSampler,p,0):vec4(0);}
""",'ui_meta':head+'uniform sampler2D StateSampler;uniform sampler2D ProgramSampler;\n'+raw+prog+"""
void main(){fragColor=vec4(0);uint w[13];if(!rawHeader(StateSampler,w)||pword(ProgramSampler,0)!=0x43494du||pword(ProgramSampler,1)!=1u||pword(ProgramSampler,2)!=CIMG_PROGRAMS||pword(ProgramSampler,6)!=CIMG_GEN)return;
int d=int(pword(ProgramSampler,4)+w[3]*12u);ivec2 wh=dirWH(ProgramSampler,d);ivec2 sourceOrigin=(ivec2(w[5],w[6])-wh)/2;ivec2 local=ivec2(w[7],w[8])-sourceOrigin;
int slotN=int(pword(ProgramSampler,d+4));if(slotN!=int(w[10]))return;int base=int(pword(ProgramSampler,d+5));int hit=-1;ivec2 hold=ivec2(0);
for(int j=0;j<46;j++){if(j>=slotN)break;int k=base+j*4;if(pword(ProgramSampler,k+3)==0u)continue;ivec2 o=relXY(ProgramSampler,k+1);if(inside(local,o-ivec2(1),ivec2(18))){hit=j;hold=o;break;}}
int i=int(gl_FragCoord.x);uint value=0u;
if(i==0)value=0x43494du;else if(i==1)value=uint(d);else if(i==2)value=uint(hit+1);else if(i==3)value=uint(hold.x+32768);else if(i==4)value=uint(hold.y+32768);else if(i==5)value=w[4]&0xffffffu;else if(i==6)value=w[3];else if(i==7||i==8){int base=(i-7)*24;for(int j=0;j<24;j++){if(base+j>=46)break;uint rawCount;if(!rawSymbol(StateSampler,65+base+j,rawCount))return;if(rawCount>0u)value|=1u<<uint(j);}}fragColor=rgba24(value);}
""",'ui_composite':head+'uniform sampler2D MainSampler;uniform sampler2D MetaSampler;uniform sampler2D ProgramSampler;uniform sampler2D AssetsSampler;\n'+raw+prog+"""
uint meta(int i){return rgb24(texelFetch(MetaSampler,ivec2(i,0),0));}
vec3 unpackRGB(uint w){return rgba24(w).rgb;}
void main(){ivec2 p=ivec2(gl_FragCoord.xy),sz=textureSize(MainSampler,0);fragColor=texelFetch(MainSampler,p,0);if(meta(0)!=0x43494du)return;
int d=int(meta(1));if(d<8||d>=8+int(CIMG_PROGRAMS)*12||sz.x<300||sz.y<240)return;ivec2 top=ivec2(p.x,sz.y-1-p.y);ivec2 wh=dirWH(ProgramSampler,d);ivec2 local=top-(sz-wh)/2;
uint grA=pword(ProgramSampler,d+9),grB=pword(ProgramSampler,d+10),ga=pword(ProgramSampler,d+11);float t=(float(top.y)+.5)/float(sz.y);float a=mix(float((ga>>8u)&255u),float(ga&255u),t)/255.;
fragColor.rgb=mix(fragColor.rgb,mix(unpackRGB(grA),unpackRGB(grB),t),a);fragColor.a=1.;
int n=int(pword(ProgramSampler,d+2)),start=int(pword(ProgramSampler,d+3)),assetBase=int(pword(ProgramSampler,5));
for(int i=0;i<32;i++){if(i>=n)break;int q=start+6*i;uint slotSelector=pword(ProgramSampler,q+5);if(slotSelector>0u){uint slot=slotSelector-1u;if((meta(7+int(slot/24u))&(1u<<(slot%24u)))!=0u)continue;}ivec2 o=relXY(ProgramSampler,q),s=ivec2(pword(ProgramSampler,q+2),pword(ProgramSampler,q+3));if(!inside(local,o,s))continue;int asset=assetBase+4*int(pword(ProgramSampler,q+4));ivec2 ao=ivec2(pword(ProgramSampler,asset),pword(ProgramSampler,asset+1));ivec2 asz=ivec2(pword(ProgramSampler,asset+2),pword(ProgramSampler,asset+3));ivec2 at=clamp(ivec2(floor((vec2(local-o)+.5)*vec2(asz)/vec2(s))),ivec2(0),asz-1);vec4 c=texelFetch(AssetsSampler,ao+at,0);fragColor.rgb=mix(fragColor.rgb,c.rgb,c.a);}
if(meta(2)==0u)return;ivec2 hold=ivec2(meta(3),meta(4))-ivec2(32768);int hc=int(pword(ProgramSampler,d+7)),hstart=int(pword(ProgramSampler,d+8));for(int i=0;i<8;i++){if(i>=hc)break;int q=hstart+i*6;ivec2 o=hold+relXY(ProgramSampler,q),s=ivec2(pword(ProgramSampler,q+2),pword(ProgramSampler,q+3));if(inside(local,o,s))fragColor.rgb=mix(fragColor.rgb,unpackRGB(pword(ProgramSampler,q+4)),float(pword(ProgramSampler,q+5))/255.);}
}
""",'ui_copy':head+'uniform sampler2D InSampler;void main(){fragColor=texelFetch(InSampler,ivec2(gl_FragCoord.xy),0);}\n'}
def inp(n,t):return {'sampler_name':n,'target':t}
def static(n,t,sz):return {'sampler_name':n,'location':'cim:ui/'+t,'width':sz[0],'height':sz[1],'bilinear':False}
def op(n,i,o):return {'vertex_shader':'minecraft:core/screenquad','fragment_shader':'cim:post/'+n,'inputs':i,'output':o}
P=static('Program','program',M['programTextureSize']);A=static('Assets','assets',M['atlasSize'])
chain={'targets':{'cim:gui_state':{'width':128,'height':1},'cim:gui_meta':{'width':9,'height':1},'cim:gui_out':{}},'passes':[op('ui_extract',[inp('Main','minecraft:main')],'cim:gui_state'),op('ui_meta',[inp('State','cim:gui_state'),P],'cim:gui_meta'),op('ui_composite',[inp('Main','minecraft:main'),inp('Meta','cim:gui_meta'),P,A],'cim:gui_out'),op('ui_copy',[inp('In','cim:gui_out')],'minecraft:main')]}
contents={'pack.mcmeta':json.dumps({'pack':{'description':'CIM isolated generic native GUI original raw resource + pointer program QA','min_format':[97,1],'max_format':[97,1]}}).encode(),vp:sv.encode(),fp:sf.encode(),'assets/minecraft/post_effect/end_of_frame.json':json.dumps(chain,indent=2).encode(),'assets/cim/textures/effect/ui/program.png':(D/'gui-program.png').read_bytes(),'assets/cim/textures/effect/ui/assets.png':(D/'original-gui-assets.png').read_bytes(),**{'assets/cim/shaders/post/'+k+'.fsh':v.encode()for k,v in sh.items()}}
pack=D/'CIM-NATIVE-GUI-PANEL-QA.zip'
with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as out:
 for n,b in sorted(contents.items()):out.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
pattern=re.compile(r'^\s*#include <minecraft:([^>]+)>\s*$',re.M)
def expand(s,l=0):
 assert l<16
 return pattern.sub(lambda m:expand(Z.read('assets/minecraft/shaders/include/'+m.group(1)).decode(),l+1),s)
def link(v,f,name,defs=[]):
 a=D/f'{name}.vert';b=D/f'{name}.frag';headdef=''.join('#define '+x+'\n'for x in defs);a.write_text(expand(v).replace('#version 330\n','#version 330\n'+headdef,1));b.write_text(expand(f).replace('#version 330\n','#version 330\n'+headdef,1));p=subprocess.run(['glslangValidator','-l',str(a),str(b)],capture_output=True,text=True,timeout=60);(D/f'{name}.log').write_text(p.stdout+p.stderr);assert p.returncode==0,p.stdout+p.stderr
variants=[[],['IS_GUI'],['IS_SEE_THROUGH'],['IS_GRAYSCALE'],['OIT_ALPHA_ONLY'],['IS_GUI','IS_GRAYSCALE'],['IS_SEE_THROUGH','IS_GRAYSCALE'],['RENDERPEARL_DEPTH_IS_ZERO_TO_ONE']]
for i,v in enumerate(variants):link(sv,sf,'text-'+str(i),v)
sq=Z.read('assets/minecraft/shaders/core/screenquad.vsh').decode().replace('gl_VertexIndex','gl_VertexID')
for k,s in sh.items():link(sq,s,k)
(D/'native-gui-chain.json').write_text(json.dumps(chain,indent=2));(D/'candidate-receipt.json').write_text(json.dumps({'scope':'Private original raw source program panel renderer; no original screen screenshot texture; client computes pointer/slot hit + original texture and primitive blend. CIMG guarded native state transport into opaque panel, invalid raw page rejected. No unsupported item, text or 3D source menu proof. Native blur separate source authority; current GUI programs use original gradient. Actual native execution pending.','packSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'packSHA256':sha(pack.read_bytes()),'sourceManifestSHA256':sha((D/'source-program-manifest.json').read_bytes()),'rawPagesSHA256':M['rawBankSHA256'],'nativeTextVariantsLinked':variants,'nativePostStagesLinked':list(sh),'resourceFiles':{n:sha(b)for n,b in contents.items()}},indent=2));print('PASS staged native generic GUI 8 stock text variants +4 post stages',hashlib.sha1(pack.read_bytes()).hexdigest())
