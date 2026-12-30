import re,zipfile,subprocess,pathlib
import argparse
a=argparse.ArgumentParser();a.add_argument('--output',type=pathlib.Path,required=True);a.add_argument('--client-jar',type=pathlib.Path,required=True);args=a.parse_args();D=args.output.resolve();J=zipfile.ZipFile(args.client_jar)
s=(D/'partial-ray.glsl').read_text()
# Actual stock text pipeline interface, map frame carrier. Diagnostic UV/quad outputs
# intentionally false-colored geometry; no production material or lighting claim.
guard='#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(OIT) && !defined(OIT_ALPHA_ONLY)\n'
valid=s[s.index('uint partialRgb'):s.index('int partialSymbol')]+s[s.index('bool partialPageValid'):s.index('const int PARTIAL_SIDE')]
v=J.read('assets/minecraft/shaders/core/text.vsh').decode()
v=v.replace('void main() {',guard+'uniform sampler2D Sampler0;\nlayout(location=4)flat out vec3 partialCarrier;layout(location=5)out vec2 partialNdc;layout(location=6)flat out int partialProxy;\n'+valid+'#endif\nvoid main() {\n'+guard+'''partialProxy=0;partialCarrier=vec3(0);partialNdc=vec2(0);
if(partialPageValid()){
 partialProxy=1;partialCarrier=Position-vec3(UV0.x-.5,.5-UV0.y,0.);
 partialNdc=vec2(2.*UV0.x-1.,1.-2.*UV0.y);
 gl_Position=vec4(partialNdc,0.,1.);vertexColor=vec4(1);texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;return;
}
'''+ '#endif\n',1)
f=J.read('assets/minecraft/shaders/core/text.fsh').decode()
f=f.replace('void main() {',guard+'#include <minecraft:projection.glsl>\nlayout(location=4)flat in vec3 partialCarrier;layout(location=5)in vec2 partialNdc;layout(location=6)flat in int partialProxy;\n'+s+'#endif\nvoid main() {\n'+ guard+'''gl_FragDepth=gl_FragCoord.z;
if(partialProxy==1){
 mat4 iv=inverse(ModelViewMat),ip=inverse(ProjMat);
 vec3 ro=(iv*vec4(0,0,0,1)).xyz;
 vec3 rd=normalize((iv*vec4((ip*vec4(partialNdc,0,1)).xyz,0)).xyz);
 vec3 origin=partialCarrier-vec3(6.5,6.5,6.0078125);
 PartialHit hit;if(!partialTrace(ro-origin,rd,hit))discard;
 vec4 clip=ProjMat*ModelViewMat*vec4(ro+rd*hit.t,1.);
 #ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
 gl_FragDepth=clip.z/clip.w;
 #else
 gl_FragDepth=0.5*clip.z/clip.w+0.5;
 #endif
 fragColor=vec4(clamp(hit.uv,0.,1.),float(hit.quad+1)/53.,1.);return;
}
'''+ '#endif\n',1)
(D/'text.vsh').write_text(v);(D/'text.fsh').write_text(f)
def expand(s,seen=()):
 def sub(m):
  n='assets/minecraft/shaders/include/'+m.group(1).split(':',1)[1]
  assert n not in seen
  return expand(J.read(n).decode(),seen+(n,))
 return re.sub(r'^\s*#include\s+<([^>]+)>\s*$',sub,s,flags=re.M)
v,f=expand(v),expand(f)
variants=[(),('IS_GUI',),('IS_SEE_THROUGH',),('IS_GRAYSCALE',),('OIT_ALPHA_ONLY',),('IS_GUI','IS_GRAYSCALE'),('IS_SEE_THROUGH','IS_GRAYSCALE')]
for i,defs in enumerate(variants):
 def define(s):a=s.splitlines(keepends=True);return a[0]+''.join('#define '+d+' 1\n'for d in defs)+''.join(a[1:])
 vp=D/f'variant-{i}.vert';fp=D/f'variant-{i}.frag';vp.write_text(define(v));fp.write_text(define(f));r=subprocess.run(['glslangValidator','-l',str(vp),str(fp)],capture_output=True,text=True);print(defs,r.returncode)
 if r.returncode: print(r.stdout,r.stderr);raise SystemExit(1)
