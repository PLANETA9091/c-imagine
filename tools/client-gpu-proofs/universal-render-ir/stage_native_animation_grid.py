#!/usr/bin/env python3
"""Private stock native text-map texture animation grid diagnostic. Uses exact
native source texture table helper; original ordinary native text untouched
outside explicit source map marker. All source/target visuals retained.
"""
import argparse,pathlib,zipfile,json,hashlib,re,subprocess
sha=lambda x:hashlib.sha256(x).hexdigest()
GUARD='#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE) && !defined(OIT) && !defined(OIT_ALPHA_ONLY) && !defined(OIT_ACCUMULATE)'
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('jar',type=pathlib.Path);p.add_argument('source',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 with zipfile.ZipFile(a.jar)as z:
  v=z.read('assets/minecraft/shaders/core/text.vsh').decode();f=z.read('assets/minecraft/shaders/core/text.fsh').decode()
  palette=(a.source/'native-map-palette-hash/native-map-palette-hash.glsl').read_text();opt=(a.source/'scene_optical_decode.glsl').read_text();reads=opt[opt.index('bool cimOpticalSymbol'):opt.index('bool cimOpticalPage')];header='''
bool cimAnimationGridHeader(out uint w[16]){
 if(any(notEqual(textureSize(Sampler0,0),ivec2(128))))return false;
 uint hash=0x811c9dc5u;for(uint i=0u;i<16u;i++){if(!cimOpticalWord(Sampler0,ivec2(0),i*5u,5u,w[i]))return false;if(i<15u)hash=(hash^w[i])*0x01000193u;}
 return w[0]==0x43494d41u&&w[1]==1u&&w[2]>0u&&w[3]>0u&&w[3]<=24u&&w[4]==1u&&w[8]==128u&&w[9]==128u+5u*w[3]&&w[10]==w[9]+30u*w[3]&&w[11]>0u&&w[12]==w[10]+4u*w[11]&&w[13]>=w[12]&&w[14]>=w[13]&&w[14]<=16384u&&w[15]==hash;
}
''';common=palette+'\n'+reads+'\n'+header
  vcode=GUARD+'\n#include <minecraft:globals.glsl>\nuniform sampler2D Sampler0;\nlayout(location=4) flat out uint cimAnimGrid;\n'+common+'\n#endif\n'
  vmain=GUARD+'''\n    cimAnimGrid=0u;uint tag;
    if(textureSize(Sampler0,0)==ivec2(128)&&cimOpticalWord(Sampler0,ivec2(0),0u,5u,tag)&&tag==0x43494d41u){
        uint h[16];cimAnimGrid=1u;vertexColor=vec4(1);texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;gl_Position=vec4(2.,2.,2.,1.);
        if(!cimAnimationGridHeader(h))return;
        vec2 size=vec2(288.,48.*float((h[3]+5u)/6u));vec2 xy=vec2(80.,120.)+vec2(UV0.x,1.-UV0.y)*size;
        gl_Position=vec4(xy/ScreenSize*2.-1.,.1,1.);return;
    }\n#endif\n'''
  fhelpers='\n'.join((a.source/x).read_text()for x in ('native_compressed_material.glsl','native_animation_schedule.glsl','native_animation_interpolation.glsl','native_animated_material_pixel.glsl'))
  fcode=GUARD+'\nlayout(location=4) flat in uint cimAnimGrid;\n'+common+'\n'+fhelpers+'\n#endif\n'
  fmain=GUARD+'''\n    gl_FragDepth=gl_FragCoord.z;
    if(cimAnimGrid!=0u){
        uint h[16];if(!cimAnimationGridHeader(h))discard;
        ivec2 pixel=ivec2(gl_FragCoord.xy)-ivec2(80,120);int height=48*int((h[3]+5u)/6u);
        if(pixel.x<0||pixel.x>=288||pixel.y<0||pixel.y>=height)discard;pixel.y=height-1-pixel.y;
        uint instance=uint(pixel.y/48*6+pixel.x/48);if(instance>=h[3])discard;
        uvec2 local=uvec2(pixel%48)/3u;uint phase;if(!cimOpticalWord(Sampler0,ivec2(0),128u+5u*instance,5u,phase))discard;
        uint fields[6];uint at=h[9]+30u*instance;
        for(uint i=0u;i<6u;i++)if(!cimOpticalWord(Sampler0,ivec2(0),at+5u*i,5u,fields[i]))discard;
        if(fields[1]<h[13]||fields[1]>=h[14]||fields[2]!=16u||fields[3]!=16u||fields[4]==0u||fields[5]==0u)discard;
        CimCompressedMaterial m;uint rgba;
        if(!cimCompressedMaterialHeader(Sampler0,ivec2(0),fields[1],m)||m.end>h[14]-fields[1]||!cimNativeAnimatedMaterialPixel(Sampler0,ivec2(0),m,uvec2(fields[2],fields[3]),h[10],h[11],fields[4],h[12],h[13],phase,local,rgba))discard;
        vec4 c=cimCompressedRGBA(rgba);if(c.a<.1)discard;fragColor=c;gl_FragDepth=0.;return;
    }\n#endif\n'''
  assert v.count('void main() {')==1 and f.count('void main() {')==1;v=v.replace('void main() {',vcode+'\nvoid main() {\n'+vmain);f=f.replace('void main() {',fcode+'\nvoid main() {\n'+fmain)
  pack=a.out/'CIM-NATIVE-ANIMATION-GRID-QA.zip';
  with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as dst:
   dst.writestr('pack.mcmeta',json.dumps({'pack':{'description':'CIM native original animation grid private QA','min_format':[97,1],'max_format':[97,1]}}));dst.writestr('assets/minecraft/shaders/core/text.vsh',v);dst.writestr('assets/minecraft/shaders/core/text.fsh',f)
  def expand(s,seen=None):
   if seen is None:seen=set()
   def load(m):
    n=m.group(1);assert n.startswith('minecraft:');return expand(z.read('assets/minecraft/shaders/include/'+n.split(':',1)[1]).decode(),seen)
   return re.sub(r'#include\s+<([^>]+)>',load,s)
  variants=[[],['IS_GUI'],['IS_SEE_THROUGH'],['IS_GRAYSCALE'],['OIT_ALPHA_ONLY'],['IS_GUI','IS_GRAYSCALE'],['IS_SEE_THROUGH','IS_GRAYSCALE'],['RENDERPEARL_DEPTH_IS_ZERO_TO_ONE']]
  for i,defs in enumerate(variants):
   for suf,s in (('vert',v),('frag',f)):
    body=expand(s);body=body.replace('#version 330\n','#version 330\n'+''.join('#define '+x+'\n'for x in defs),1);(a.out/f'text-{i}.{suf}').write_text(body)
   subprocess.check_call(['glslangValidator','-l',str(a.out/f'text-{i}.vert'),str(a.out/f'text-{i}.frag')],stdout=subprocess.DEVNULL)
  print({'packSha1':hashlib.sha1(pack.read_bytes()).hexdigest(),'scope':'Actual stock native texture-map grid, source raw phase held, direct original decoded texture pixels; actual source target test unverified; not a world render.','linkedVariants':8})
if __name__=='__main__':main()
