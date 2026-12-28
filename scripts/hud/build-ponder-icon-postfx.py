#!/usr/bin/env python3
"""Move observed native Ponder button sprite art into the same normalized
screen-space compositor as their original primitive backgrounds."""
import argparse,io,json,zipfile
from pathlib import Path
from PIL import Image
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('source',type=Path);p.add_argument('create',type=Path);p.add_argument('base',type=Path);p.add_argument('out',type=Path);p.add_argument('report',type=Path);a=p.parse_args()
with zipfile.ZipFile(a.create)as z:
 nested=[k for k in z.namelist()if 'jarjar/ponder-'in k and k.endswith('.jar')]
 assert len(nested)==1
 with zipfile.ZipFile(io.BytesIO(z.read(nested[0])))as q:png=q.read('assets/ponder/textures/gui/widgets.png')
w,h=Image.open(io.BytesIO(png)).size
frames={}
for l in a.source.read_text().splitlines():
 f=json.loads(l)
 if f.get('type')!='frame':continue
 icons=[]
 for row in f['nativeGuiChrome']['widgets']:
  e=row.get('element',{})
  if not row.get('visible') or e.get('resource')!='ponder:textures/gui/widgets.png' or e.get('alpha',0)<=0:continue
  bx,by,bw,bh=row['bounds'];x,y,iw,ih=e['rect']
  assert 0<=x<x+iw<=w and 0<=y<y+ih<=h
  icons.append(([bx+(bw-iw)/2,by+(bh-ih)/2,iw,ih],[x,y,iw,ih],e['alpha']))
 assert len(icons)<=8
 frames[f['nativePrimitiveEffect'].split(':')[1]]=([f['guiWidth'],f['guiHeight']],icons)
# Uniforms are fixed-layout vec4s from observed source rectangles; no guessed
# target resolution or font alignment. Texture source is the actual mod sprite.
decl='\n'.join(f'    vec4 Rect{i}; vec4 UV{i};'for i in range(8))
calls='\n'.join(f'    paint(outColor,gui,Rect{i},UV{i},Alpha[{i//4}][{i%4}]);' for i in range(8))
shader=f'''#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D RawSampler;
uniform sampler2D IconSampler;
layout(std140) uniform SamplerInfo {{vec2 OutSize; vec2 RawSize; vec2 IconSize;}};
layout(std140) uniform NativeIcons {{
    vec4 Gui;
{decl}
    vec4 Alpha[2];
}};
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
void paint(inout vec4 c,vec2 g,vec4 rect,vec4 uv,float alpha){{
    if(alpha<=0.0||rect.z<=0.0||rect.w<=0.0)return;
    vec2 p=g-rect.xy;
    if(any(lessThan(p,vec2(0)))||any(greaterThanEqual(p,rect.zw)))return;
    ivec2 xy=ivec2(floor(uv.xy+p/rect.zw*uv.zw));
    vec4 v=texelFetch(IconSampler,xy,0);v.a*=alpha;
    c.rgb=mix(c.rgb,v.rgb,v.a);c.a=v.a+c.a*(1.0-v.a);
}}
void main(){{
    vec2 gui=vec2(texCoord.x,1.0-texCoord.y)*Gui.xy;
    ivec2 sz=textureSize(RawSampler,0);
    vec4 outColor=texelFetch(RawSampler,clamp(ivec2(texCoord*vec2(sz)),ivec2(0),sz-1),0);
{calls}
    fragColor=outColor;
}}
'''
# std140 array requires json array uniform syntax; instead use separate vec4s.
shader=shader.replace('vec4 Alpha[2];','vec4 Alpha0; vec4 Alpha1;').replace('Alpha[0]','Alpha0').replace('Alpha[1]','Alpha1')
def uni(name,values):return {'name':name,'type':'vec4','value':[float(x)for x in values]}
count=0
with zipfile.ZipFile(a.base)as base,zipfile.ZipFile(a.out,'w',zipfile.ZIP_DEFLATED)as out:
 for info in base.infolist():
  data=base.read(info.filename)
  prefix='assets/c-imagine/post_effect/'
  if info.filename.startswith(prefix) and info.filename.endswith('.json'):
   key=info.filename.removeprefix(prefix).removesuffix('.json')
   if key in frames:
    dims,icons=frames[key]
    body=json.loads(data);last=body['passes'][-1];previous=last['inputs'][0]['target']
    body['targets']['native_icons']={}
    uniforms=[uni('Gui',[*dims,0,0])];alpha=[]
    for j in range(8):
     rect,uv,op=icons[j]if j<len(icons)else ([0]*4,[0]*4,0)
     uniforms.extend([uni(f'Rect{j}',rect),uni(f'UV{j}',uv)]);alpha.append(op)
    uniforms.extend([uni('Alpha0',alpha[:4]),uni('Alpha1',alpha[4:])])
    body['passes'].insert(-1,{'vertex_shader':'minecraft:core/screenquad','fragment_shader':'c-imagine:post/ponder_native_icons','inputs':[{'sampler_name':'Raw','target':previous},{'sampler_name':'Icon','location':'c-imagine:ponder_native_icons','width':w,'height':h}],'output':'native_icons','uniforms':{'NativeIcons':uniforms}})
    last['inputs'][0]['target']='native_icons'
    data=json.dumps(body,separators=(',',':')).encode();count+=1
  out.writestr(info,data)
 out.writestr('assets/c-imagine/textures/effect/ponder_native_icons.png',png)
 out.writestr('assets/c-imagine/shaders/post/ponder_native_icons.fsh',shader)
a.report.write_text(json.dumps({'actual_source_frames':count,'actual_texture_dimensions':[w,h],'icon_observations':sum(len(v[1])for v in frames.values()),'native_render_verified':False},indent=2))
(a.report.parent/'ponder-native-icons.fsh').write_text(shader)
print(a.report.read_text())
