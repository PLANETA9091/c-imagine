#!/usr/bin/env python3
"""Compile a base-N native map palette decoder for a raw 16^3 section.
The caller supplies actual native palette symbols and independently qualified
per-state capabilities (0=air, 1=known opaque full-cell, 2=unknown).
No game or mod resource is embedded. A failed symbol/key decodes as unknown.
"""
import argparse,json,pathlib
P=pathlib.Path
def compile_leaf(palette,classes,magic,offset,base):
 assert len(palette)==base and 2<=base<=256 and sorted(set(palette))==palette and all(0<=v<=0xffffff for v in palette)
 assert classes and all(i in (0,1,2)for i in classes) and len(classes)*289<=base**2
 assert len(magic)>0 and all(0<=i<base for i in magic) and len(magic)<=offset and offset+8192<=16384
 pal=', '.join(str(v)+'u'for v in palette);cl=', '.join(map(str,classes));check='&&'.join(f'symbol({i})=={v}'for i,v in enumerate(magic))
 return f'''#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D InSampler;
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
uvec4 bytesAt(ivec2 p){{return uvec4(round(texelFetch(InSampler,p,0)*255.));}}
const uint NativePalette[{base}]=uint[]({pal});
const int StateClass[{len(classes)}]=int[]({cl});
int symbol(int i){{uvec3 rgb=bytesAt(ivec2(i&127,i>>7)).rgb;uint k=(rgb.r<<16u)|(rgb.g<<8u)|rgb.b;int lo=0,hi={base};for(int j=0;j<{base.bit_length()};j++){{if(lo>=hi)break;int m=(lo+hi)>>1;if(NativePalette[m]<k)lo=m+1;else hi=m;}}return lo<{base}&&NativePalette[lo]==k?lo:-1;}}
void main(){{if(!({check})){{fragColor=vec4(1.,1.,4./255.,0.);return;}}int i=int(gl_FragCoord.y)*64+int(gl_FragCoord.x),a=symbol({offset}+2*i),b=symbol({offset}+2*i+1);int k=a<0||b<0?-1:a*{base}+b;int st=k/289;if(k<0||st>={len(classes)}){{fragColor=vec4(1.,1.,4./255.,0.);return;}}int f=(1<<StateClass[st])|8;fragColor=vec4(float(k&255),float(k>>8),float(f),0.)/255.;}}
'''
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('section',type=P);ap.add_argument('native_map_palette',type=P);ap.add_argument('output',type=P);a=ap.parse_args();s=json.loads(a.section.read_text());m=json.loads(a.native_map_palette.read_text());a.output.write_text(compile_leaf(m['rgb'],s['classification'],s['magicSymbols'],m['dataOffset'],m['symbolBase']))
if __name__=='__main__':main()
