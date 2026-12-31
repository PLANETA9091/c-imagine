#!/usr/bin/env python3
"""Immutable original bitmap font provider and raw codepoint runs -> shared generic GPU GUI compositor.
No source string is supplied as rendered glyph mesh or screenshot. Unknown original style/provider remains absent."""
import argparse,pathlib,json,zipfile,hashlib,copy,math,io,subprocess
from PIL import Image
P=argparse.ArgumentParser();P.add_argument('--gui',type=pathlib.Path,required=True);P.add_argument('--source-font',type=pathlib.Path,required=True);P.add_argument('--panel-manifest',type=pathlib.Path,required=True);P.add_argument('--stock',type=pathlib.Path,required=True);P.add_argument('--out',type=pathlib.Path,required=True);a=P.parse_args();D=a.out;D.mkdir(parents=True,exist_ok=True);Z=zipfile.ZipFile(a.gui);F=json.loads((a.source_font/'actual-original-font-provider-proof.json').read_text());M=json.loads(a.panel_manifest.read_text());S=zipfile.ZipFile(a.stock);sha=lambda b:hashlib.sha256(b).hexdigest();g=M['resourceGenerationPrefix24'];font=a.source_font/'original-font-provider-ascii.png';orig=Image.open(font).convert('RGBA');assert orig.size==(128,128)
# 24bit words, direct ASCII provider lookup table; source codepoint raw strings and anchor/style only.
ml={x['codepoint']:x for x in F['originalGlyphMetrics']};W=[0]*(8+128*4+len(M['programs'])*2);runD=8+128*4;W[:8]=[0x434946,1,g,8,runD,len(M['programs']),0,0]
for k in range(128):
 m=ml.get(k)
 if m:
  x,y=m.get('sourceBitmapOrigin',[0,0]);W[8+k*4:8+k*4+4]=[m['advance'],x,y,1 if m['render'] else 2]
for j,p in enumerate(M['programs']):
 r=[x for x in F['sourceRuns'] if (j==0)==(x['sourceScreen']=='InventoryScreen')];assert len(r)<=4;start=len(W);W.extend([0]*(len(r)*6))
 for i,x in enumerate(r):
  assert x['sourceFont']=='minecraft:default'and x['sourceStyle']=='normal'and not x['sourceShadow'];cps=x['rawSourceCodepoints'];assert 0<len(cps)<=32 and all(cp<128 and cp in ml for cp in cps);a0,b0=map(int,x['sourceLocalAnchor']);assert [a0,b0]==x['sourceLocalAnchor'];color=x['sourceColorARGB'];codes=len(W);W.extend(cps);W[start+i*6:start+i*6+6]=[a0+32768,b0+32768,len(cps),codes,color&0xffffff,color>>24]
 W[runD+j*2:runD+j*2+2]=[start,len(r)]
W[6]=len(W);assert all(0<=x<1<<24 for x in W);im=Image.new('RGBA',(128,math.ceil(len(W)/128)));im.putdata([((x>>16)&255,(x>>8)&255,x&255,255)for x in W]+[(0,0,0,255)]*(im.width*im.height-len(W)));b=io.BytesIO();im.save(b,format='PNG');rawFont=b.getvalue()
files={n:Z.read(n)for n in Z.namelist()};key='assets/cim/shaders/post/ui_composite.fsh';shader=files[key].decode()
start=shader.index('if(meta(2)==0u)return;');assert shader.count('if(meta(2)==0u)return;')==1
shader=shader.replace('if(meta(2)==0u)return;','if(meta(2)!=0u){',1);end=shader.rfind('}');assert end>=0
# Add bound original font provider and raw strings. Geometry, spacing and glyph selection all run on native client.
extra='''
}
if(pword(FontProgramSampler,0)!=0x434946u||pword(FontProgramSampler,1)!=1u||pword(FontProgramSampler,2)!=CIMG_GEN)return;
int gp=int(meta(6));int rd=int(pword(FontProgramSampler,4))+gp*2;int rr=int(pword(FontProgramSampler,rd));int rn=int(pword(FontProgramSampler,rd+1));
for(int run=0;run<4;run++){
 if(run>=rn)break;int j=rr+run*6;ivec2 o=relXY(FontProgramSampler,j);
 if(local.y<o.y||local.y>=o.y+8||local.x<o.x)continue;
 int n=int(pword(FontProgramSampler,j+2)),cp0=int(pword(FontProgramSampler,j+3)),gx=o.x;vec3 color=unpackRGB(pword(FontProgramSampler,j+4));float opacity=float(pword(FontProgramSampler,j+5))/255.;
 for(int i=0;i<32;i++){
  if(i>=n||gx>local.x)break;int cp=int(pword(FontProgramSampler,cp0+i));if(cp<0||cp>=128)break;int m=8+cp*4;int advance=int(pword(FontProgramSampler,m));uint mode=pword(FontProgramSampler,m+3);if(mode==0u||advance<=0)break;
  if(mode==1u&&local.x<gx+8){ivec2 uv=ivec2(pword(FontProgramSampler,m+1),pword(FontProgramSampler,m+2))+ivec2(local.x-gx,local.y-o.y);vec4 glyph=texelFetch(FontBitmapSampler,uv,0);fragColor.rgb=mix(fragColor.rgb,glyph.rgb*color,glyph.a*opacity);}
  gx+=advance;
 }
}
'''
shader=shader[:end]+extra+shader[end:];shader=shader.replace('uniform sampler2D AssetsSampler;','uniform sampler2D AssetsSampler;uniform sampler2D FontProgramSampler;uniform sampler2D FontBitmapSampler;',1);files[key]=shader.encode()
files['assets/cim/textures/effect/ui/font_program.png']=rawFont;files['assets/cim/textures/effect/ui/font_bitmap.png']=font.read_bytes()
def static(n,location,w,h):return {'sampler_name':n,'location':location,'width':w,'height':h,'bilinear':False}
changes=0
for k in list(files):
 if not k.endswith('.json')or not ('/post_effect/'in k):continue
 c=json.loads(files[k]);added=False
 for p in c.get('passes',[]):
  if p.get('fragment_shader')=='cim:post/ui_composite':
   p['inputs'] += [static('FontProgram','cim:ui/font_program',im.width,im.height),static('FontBitmap','cim:ui/font_bitmap',128,128)];added=True;changes+=1
 if added:files[k]=json.dumps(c,indent=2).encode()
assert changes>=1
out=D/'CIM-NATIVE-GUI-FONT-QA.zip'
with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)as z:
 for k,b in sorted(files.items()):z.writestr(zipfile.ZipInfo(k,date_time=(1980,1,1,0,0,0)),b)
v=S.read('assets/minecraft/shaders/core/screenquad.vsh').decode().replace('gl_VertexIndex','gl_VertexID');vp=D/'font-composite.vert';fp=D/'font-composite.frag';vp.write_text(v);fp.write_text(shader);p=subprocess.run(['glslangValidator','-l',str(vp),str(fp)],capture_output=True,text=True,timeout=60);assert p.returncode==0,p.stdout+p.stderr
(D/'font-client-receipt.json').write_text(json.dumps({'scope':'Original qualified default font ASCII normal fully bright source provider. Client computes source original glyph selector + per-codepoint integer advances + raster and blends; no string screen mesh, no per-menu shader, no source screenshots. Source original lighting residual max1; other provider/styles/shadow/tooltip explicit gaps. Actual native stock target pending.','baseGuiPackSHA256':sha(a.gui.read_bytes()),'combinedPackSHA1':hashlib.sha1(out.read_bytes()).hexdigest(),'combinedPackSHA256':sha(out.read_bytes()),'fontProgramTextureSize':im.size,'fontOriginalBitmapSHA256':F['originalASCIIBitmapSHA256'],'fontOriginalSourceRuns':len(F['sourceRuns']),'nativePostChainsExtended':changes,'nativeCompositeLinked':True},indent=2));print('PASS source generic native glyph compositor staged',hashlib.sha1(out.read_bytes()).hexdigest(),'source raw run count',len(F['sourceRuns']))
