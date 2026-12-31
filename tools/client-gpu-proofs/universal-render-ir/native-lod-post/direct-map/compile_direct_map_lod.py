#!/usr/bin/env python3
"""Build a no-post raw map LOD diagnostic from an authenticated leaf decoder.
Uses native world map texture directly (one raw map per 16^3 data section).
No server generated hierarchy, per-frame visual output, or runtime shader edits.
The proof camera is fixed; world-space camera/depth routing remains separate.
"""
import argparse,pathlib
P=pathlib.Path
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('leaf',type=P);ap.add_argument('hierarchical_ray',type=P);ap.add_argument('output',type=P);a=ap.parse_args()
 l=a.leaf.read_text();r=a.hierarchical_ray.read_text();assert l.count('void main(){')==1
 header,main=l.split('void main(){');assert 'uniform sampler2D InSampler;' in header
 # Exact leaf ABI, independent of concrete generated palette or source state IDs.
 assert main.startswith('if(!(') and 'int i=int(gl_FragCoord.y)*64+int(gl_FragCoord.x)' in main
 magic=main.split(')){fragColor=vec4(1.,1.,4./255.,0.);return;}')[0][5:]
 assert magic.startswith('symbol(') and len(magic)>20
 leaf=main[main.index('int i=int(gl_FragCoord.y)'):]
 import re
 # Copy exact class/decode body with only coordinate derivation/output adapted.
 leaf=leaf.replace('int i=int(gl_FragCoord.y)*64+int(gl_FragCoord.x),','int i=(cell.y*16+cell.z)*16+cell.x,').replace('fragColor=vec4(1.,1.,4./255.,0.);return;','return uvec4(255u,255u,4u,0u);').replace('fragColor=vec4(float(k&255),float(k>>8),float(f),0.)/255.;','return uvec4(uint(k&255),uint(k>>8),uint(f),0u);')
 assert 'fragColor' not in leaf and leaf.endswith('}\n')
 body=r[r.index('const vec3 ORIGIN'):r.index('uvec4 node(')]
 body+=r[r.index('vec2 box('):r.index('void main(){')]
 tail=r[r.index(' // Encoded hit diagnostic'):]
 shader=header+body+'uvec4 rawCell(ivec3 cell){'+leaf+'''
void main(){
 if(!('''+magic+''')){fragColor=vec4(1.,1.,3./255.,0.);gl_FragDepth=1.;return;}
 vec3 f=normalize(TARGET-ORIGIN),right=normalize(cross(f,vec3(0,1,0))),up=cross(right,f);
 vec2 ndc=texCoord*2.-1.;vec3 dir=normalize(f+TAN_HALF_FOV*(right*ndc.x+up*ndc.y));vec3 inv=1./dir;
 vec2 root=box(ORIGIN,inv,vec3(0),vec3(16));uint status=0u,key=65535u,reads=0u;float hit=FAR;bool finished=false;
 if(root.y>=max(root.x,0.)){
  float t=max(root.x,0.);
  for(int step=0;step<96;step++){
   if(t>root.y+.00001){finished=true;break;}
   ivec3 cell=cellAt(ORIGIN,dir,inv,t);
   if(any(lessThan(cell,ivec3(0)))||any(greaterThanEqual(cell,ivec3(16)))){finished=true;break;}
   uvec4 v=rawCell(cell);reads++;uint coverage=v.b&7u;
   if(coverage==2u||coverage==4u){key=v.r|(v.g<<8u);status=coverage==2u?1u:2u;hit=t;finished=true;break;}
   if(coverage!=1u){status=3u;finished=true;break;}
   vec2 b=box(ORIGIN,inv,vec3(cell),vec3(cell)+1.);
   if(b.y<=t){status=3u;finished=true;break;}
   t=b.y;
  }
  if(!finished)status=3u;
 }
'''+tail
 a.output.write_text(shader)
if __name__=='__main__':main()
