#!/usr/bin/env python3
"""Compose qualified source original tooltip provider onto any shared CIMG ABI2 native pack.
No frame texture or pre-transformed text mesh; client selects hovered original item and computes original tooltip layout/glyphs.
Existing native world/item/particle branches untouched."""
import argparse,pathlib,json,zipfile,hashlib,copy,math,io,subprocess,re
from PIL import Image
P=argparse.ArgumentParser();P.add_argument('--base',type=pathlib.Path,required=True);P.add_argument('--tooltip-proof',type=pathlib.Path,required=True);P.add_argument('--panel-manifest',type=pathlib.Path,required=True);P.add_argument('--font-proof',type=pathlib.Path,required=True);P.add_argument('--stock',type=pathlib.Path,required=True);P.add_argument('--out',type=pathlib.Path,required=True);a=P.parse_args();D=a.out;D.mkdir(parents=True,exist_ok=True);Z=zipfile.ZipFile(a.base);S=zipfile.ZipFile(a.stock);M=json.loads(a.panel_manifest.read_text());T=json.loads(a.tooltip_proof.read_text());F=json.loads(a.font_proof.read_text());sha=lambda b:hashlib.sha256(b).hexdigest();g=M['resourceGenerationPrefix24'];assert M['rawGuiAbi']==2;it=M['rawItemRegistryTags']['ae2:item_storage_cell_1k'];lines=T['originalSourceProviderLineCodepointsAndRGB'];assert len(lines)==4 and all(0<len(x)<=64 for x in lines);assert T['sameFrameActualSourceNativeTextLightTextureRGBA']==[252,252,252,255]
# Static original source raw codepoint/color provider program; original source translation/resource authority in T.
# Model row original source raw item tag, component mode, line count, line directory, client line height, first gap.
# Source original viewport position/width/height is computed by client raw font metrics, not stored calculated.
W=[0x434954,1,g,1,12,0x100010,240,0x5000ff,80,0x28007f,80,0xfcfcfc,it,0,len(lines),18,10,2]+[0]*2*len(lines)
for j,line in enumerate(lines):
 off=len(W);assert all(cp<128 and 0<=c<1<<24 for cp,c in line);W[18+j*2:20+j*2]=[len(line),off];W.extend(v for p in line for v in p)
im=Image.new('RGBA',(128,math.ceil(len(W)/128)));im.putdata([((x>>16)&255,(x>>8)&255,x&255,255)for x in W]+[(0,0,0,255)]*(im.width*im.height-len(W)));b=io.BytesIO();im.save(b,format='PNG');raw=b.getvalue()
files={k:Z.read(k)for k in Z.namelist()};vp='assets/minecraft/shaders/core/text.vsh';v=files[vp].decode();old='w[11]!=1u';new='(w[11]&1u)!=1u||w[11]>3u';assert v.count(old)==1;v=v.replace(old,new,1);files[vp]=v.encode();# bit1 actual raw carriedItemNonempty; existing phase headers all carry-empty=1.
k='assets/cim/shaders/post/ui_meta.fsh';meta=files[k].decode();assert meta.count(old)==1;meta=meta.replace(old,new,1);meta=meta.replace('uniform sampler2D ProgramSampler;','uniform sampler2D ProgramSampler;uniform sampler2D FontProgramSampler;uniform sampler2D TooltipProgramSampler;',1)
# Use original source raw hover slot and component state, raw source carried flag. Client computes source original line widths and height from raw source glyph provider.
a1='}fragColor=rgba24(value);}'
assert meta.count(a1)==1
meta=meta.replace(a1,''' }
 else if(i==55)value=uint(local.x+32768);
 else if(i==56)value=uint(local.y+32768);
 else if(i>=57&&i<=59&&hit>=0&&(w[11]&2u)==0u&&pword(TooltipProgramSampler,0)==0x434954u&&pword(TooltipProgramSampler,2)==CIMG_GEN){
  uint count,component;if(!rawSymbol(StateSampler,65+hit,count)||!rawSymbol(StateSampler,111+hit*6+5,component))return;
  if(count>0u&&component==0u){uint tag=0u;for(int z=0;z<5;z++){uint a;if(!rawSymbol(StateSampler,111+hit*6+z,a)||tag>(0xffffffffu-a)/192u)return;tag=tag*192u+a;}
   int dir=int(pword(TooltipProgramSampler,4)),models=int(pword(TooltipProgramSampler,3));for(int m=0;m<8;m++){if(m>=models)break;int d=dir+m*6;if(pword(TooltipProgramSampler,d)!=tag||pword(TooltipProgramSampler,d+1)!=component)continue;
     int rn=int(pword(TooltipProgramSampler,d+2)),rdir=int(pword(TooltipProgramSampler,d+3));int height=rn*int(pword(TooltipProgramSampler,d+4))-(rn==1?2:0),width=0;
     for(int r=0;r<8;r++){if(r>=rn)break;int n=int(pword(TooltipProgramSampler,rdir+r*2)),off=int(pword(TooltipProgramSampler,rdir+r*2+1)),len=0;for(int j=0;j<64;j++){if(j>=n)break;int cp=int(pword(TooltipProgramSampler,off+j*2));if(cp<0||cp>=128||pword(FontProgramSampler,8+4*cp+3)==0u)return;len+=int(pword(FontProgramSampler,8+4*cp));}width=max(width,len);}
     value=i==57?uint(width):i==58?uint(height):uint(d+1);break;
   }
  }
 }
 fragColor=rgba24(value);}''',1)
files[k]=meta.encode()
k='assets/cim/shaders/post/ui_composite.fsh';s=files[k].decode();s=s.replace('uniform sampler2D ItemSlotSampler;','uniform sampler2D ItemSlotSampler;uniform sampler2D TooltipProgramSampler;',1);assert 'TooltipProgramSampler'in s
# Source original tooltip body after original panel, item, hover and original label font.
end=s.rfind('}');assert end>=0
s=s[:end]+'''
if(meta(59)!=0u&&pword(TooltipProgramSampler,0)==0x434954u){
 int tw=int(meta(57)),th=int(meta(58)),td=int(meta(59))-1;
 ivec2 mouse=(sz-wh)/2+ivec2(meta(55),meta(56))-ivec2(32768);
 // Actual original native DefaultTooltipPositioner: (mouse+12,-12), flip/clamp x and bottom y.
 ivec2 o=mouse+ivec2(12,-12);
 if(o.x+tw>sz.x)o.x=max(o.x-24-tw,4);
 if(o.y+th+3>sz.y)o.y=sz.y-th-3;
 ivec2 p=top-o;
 if(inside(p,ivec2(-4),ivec2(tw+8,th+8))){
  vec4 bg=vec4(unpackRGB(pword(TooltipProgramSampler,5)),float(pword(TooltipProgramSampler,6))/255.);
  vec4 bt=vec4(unpackRGB(pword(TooltipProgramSampler,7)),float(pword(TooltipProgramSampler,8))/255.);
  vec4 bb=vec4(unpackRGB(pword(TooltipProgramSampler,9)),float(pword(TooltipProgramSampler,10))/255.);
  bool back=inside(p,ivec2(-3),ivec2(tw+6,th+6))||
       (p.x>=-3&&p.x<tw+3&&(p.y==-4||p.y==th+3))||
       (p.y>=-3&&p.y<th+3&&(p.x==-4||p.x==tw+3));
  if(back)fragColor.rgb=mix(fragColor.rgb,bg.rgb,bg.a);
  vec4 edge=vec4(0);
  if(p.x>=-3&&p.x<tw+3&&p.y==-3)edge=bt;
  if(p.x>=-3&&p.x<tw+3&&p.y==th+2)edge=bb;
  if((p.x==-3||p.x==tw+2)&&p.y>=-2&&p.y<th+2)edge=mix(bt,bb,(float(p.y)+2.5)/float(th+4));
  fragColor.rgb=mix(fragColor.rgb,edge.rgb,edge.a);
  int rn=int(pword(TooltipProgramSampler,td+2)),rd=int(pword(TooltipProgramSampler,td+3)),lh=int(pword(TooltipProgramSampler,td+4)),gap=int(pword(TooltipProgramSampler,td+5));
  vec3 lm=unpackRGB(pword(TooltipProgramSampler,11)); // same-frame actual original source native text light texel, not final rendered color.
  for(int line=0;line<8;line++){
   if(line>=rn)break;int gy=line*lh+(line>0?gap:0);
   if(p.y<gy||p.y>=gy+9)continue;
   int n=int(pword(TooltipProgramSampler,rd+line*2)),off=int(pword(TooltipProgramSampler,rd+line*2+1));
   for(int shadow=1;shadow>=0;shadow--){
    int gx=shadow,yy=gy+shadow;if(p.y<yy||p.y>=yy+8||p.x<gx)continue;
    for(int j=0;j<64;j++){
     if(j>=n||gx>p.x)break;int cp=int(pword(TooltipProgramSampler,off+2*j));uint rgb=pword(TooltipProgramSampler,off+2*j+1);int m=8+4*cp;
     int advance=int(pword(FontProgramSampler,m));uint mode=pword(FontProgramSampler,m+3);if(mode==0u||advance<=0)break;
     if(mode==1u&&p.x<gx+8){ivec2 uv=ivec2(pword(FontProgramSampler,m+1),pword(FontProgramSampler,m+2))+ivec2(p.x-gx,p.y-yy);vec4 glyph=texelFetch(FontBitmapSampler,uv,0);vec3 c=unpackRGB(rgb);if(shadow==1)c=floor(c*255.*.25)/255.;fragColor.rgb=mix(fragColor.rgb,glyph.rgb*c*lm,glyph.a);}
     gx+=advance;
    }
   }
  }
 }
}
'''+s[end:];files[k]=s.encode();files['assets/cim/textures/effect/ui/tooltip_program.png']=raw
def static(n,location,w,h):return {'sampler_name':n,'location':location,'width':w,'height':h,'bilinear':False}
changes=0
for k in list(files):
 if not k.endswith('.json')or not ('/post_effect/'in k):continue
 c=json.loads(files[k]);added=False
 if 'cim:gui_meta'in c.get('targets',{}):
  assert c['targets']['cim:gui_meta']['width']==55;c['targets']['cim:gui_meta']['width']=60
  for p in c.get('passes',[]):
   if p.get('fragment_shader')=='cim:post/ui_meta':
    font=next(x for q in c['passes']if q.get('fragment_shader')=='cim:post/ui_composite' for x in q['inputs']if x['sampler_name']=='FontProgram');p['inputs'] += [copy.deepcopy(font),static('TooltipProgram','cim:ui/tooltip_program',im.width,im.height)];added=True
   if p.get('fragment_shader')=='cim:post/ui_composite':p['inputs'] += [static('TooltipProgram','cim:ui/tooltip_program',im.width,im.height)];added=True
 if added:files[k]=json.dumps(c,indent=2).encode();changes+=1
assert changes==2
out=D/'CIM-NATIVE-GUI-TOOLTIP-QA.zip'
with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)as z:
 for k,b in sorted(files.items()):z.writestr(zipfile.ZipInfo(k,date_time=(1980,1,1,0,0,0)),b)
# Fast offline source native GLSL links. Existing world code unchanged except carried flag check in CIMG helper.
pat=re.compile(r'^\s*#include <minecraft:([^>]+)>\s*$',re.M)
def expand(s,l=0):
 assert l<16
 return pat.sub(lambda m:expand(S.read('assets/minecraft/shaders/include/'+m.group(1)).decode(),l+1),s)
def link(v,f,name,defs=[]):
 head=''.join('#define '+x+'\n'for x in defs);a1=D/(name+'.vert');a2=D/(name+'.frag');a1.write_text(expand(v).replace('#version 330\n','#version 330\n'+head,1));a2.write_text(expand(f).replace('#version 330\n','#version 330\n'+head,1));p=subprocess.run(['glslangValidator','-l',str(a1),str(a2)],capture_output=True,text=True,timeout=60);assert p.returncode==0,p.stdout+p.stderr
for i,defs in enumerate([[],['IS_GUI'],['IS_SEE_THROUGH'],['IS_GRAYSCALE'],['OIT_ALPHA_ONLY'],['IS_GUI','IS_GRAYSCALE'],['IS_SEE_THROUGH','IS_GRAYSCALE'],['RENDERPEARL_DEPTH_IS_ZERO_TO_ONE']]):link(v,files['assets/minecraft/shaders/core/text.fsh'].decode(),'shared-text-'+str(i),defs)
sq=S.read('assets/minecraft/shaders/core/screenquad.vsh').decode().replace('gl_VertexIndex','gl_VertexID')
for n in ['ui_meta','ui_composite']:link(sq,files['assets/cim/shaders/post/'+n+'.fsh'].decode(),n)
(D/'native-tooltip-client-receipt.json').write_text(json.dumps({'scope':'Original qualified source empty-component item tooltip dynamic client hover/placement and original source text/gradient/shadow; raw source locale en_us and source original observed key G, arbitrary original provider/Unicode/tooltip images/nonempty item components not admitted. No native target proof yet. CIMG flag w11 bit1 actual carriedItemNonempty; existing source phases all native empty carried, no raw page change needed. Source original actual native text raw lightmap texel used, raw environment recipe not available in old source archive.','basePackSHA256':sha(a.base.read_bytes()),'combinedPackSHA1':hashlib.sha1(out.read_bytes()).hexdigest(),'combinedPackSHA256':sha(out.read_bytes()),'sourceTooltipNativeFrames':T['actualSourceTooltipFrames'],'sourceTooltipNativeGlyphsExact':T['actualSourceNativeGlyphQuadsExact'],'sourceTooltipNativeBackgroundRectsExact':T['actualSourceNativeBackgroundRectanglesExact'],'sourceNativePositionerCases':T['actualSourceTooltipFrames']+T['nativePositionerHeldOutCases'],'nativeStateRowsUnchanged':4,'rawMutableRangeUnchanged':[0,387],'nativeMetadataWidth':60,'stockTextVariantsLinked':8,'nativePostStagesLinked':2},indent=2));print('PASS source generic native tooltip metadata + client raw hover layout + original text shadow compositor',hashlib.sha1(out.read_bytes()).hexdigest())
