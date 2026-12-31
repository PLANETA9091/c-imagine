#!/usr/bin/env python3
"""Lossless original native entity shadow texture and source render-state audit.
This emits immutable original material only, never per-frame source shadow colors.
"""
import argparse,zipfile,io,hashlib,pathlib,json,subprocess,re
from PIL import Image
import struct
SHA=lambda b:hashlib.sha256(b).hexdigest()
def audit(a):
 with zipfile.ZipFile(a.source_resources) as z,zipfile.ZipFile(a.native_classes) as n:
  path='assets/minecraft/textures/misc/shadow.png';raw=z.read(path);im=Image.open(io.BytesIO(raw)).convert('RGBA')
  assert im.size==(64,64)
  for mod in a.source_mods.glob('*.jar'):
   with zipfile.ZipFile(mod) as other:assert path not in other.namelist(),'source native shadow override unsupported'
  rows=[];offset=[0];alpha=[]
  for y in range(64):
   vals=[]
   for x in range(64):
    r,g,b,v=im.getpixel((x,y));assert (r,g,b)==(0,0,0);vals.append(v)
   alpha+=vals;lo=0
   for x in range(1,65):
    if x==64 or vals[x]!=vals[lo]:rows.append((x<<8)|vals[lo]);lo=x
   offset.append(len(rows))
  def sample(x,y):
   for j in range(offset[y],offset[y+1]):
    if x<rows[j]>>8:return rows[j]&255
   raise AssertionError
  assert [sample(x,y) for y in range(64) for x in range(64)]==alpha
  render=subprocess.check_output(['javap','-p','-c','-classpath',str(a.native_classes),'net.minecraft.client.renderer.RenderType'],text=True)
  match=re.search(r'(?ms)^  private static .*? lambda\$static\$\d+\(net\.minecraft\.resources\.ResourceLocation\);\n    Code:\n(.*?String entity_shadow.*?)\n  \w',render)
  # isolate from nearest preceding method signature, not unrelated source lambdas
  i=render.index('// String entity_shadow');start=render.rfind('\n  private static ',0,i);end=render.index('\n  private static ',i);block=render[start:end]
  state=('RENDERTYPE_ENTITY_SHADOW_SHADER','TRANSLUCENT_TRANSPARENCY','Field CULL:','LIGHTMAP','OVERLAY','COLOR_WRITE','LEQUAL_DEPTH_TEST','VIEW_OFFSET_Z_LAYERING')
  assert all(k in block for k in state)
  shard=subprocess.check_output(['javap','-p','-c','-classpath',str(a.native_classes),'net.minecraft.client.renderer.RenderStateShard'],text=True)
  assert 'float 0.99975586f' in shard and 'SourceFactor.SRC_ALPHA' in shard and 'DestFactor.ONE_MINUS_SRC_ALPHA' in shard
  v=z.read('assets/minecraft/shaders/core/rendertype_entity_shadow.vsh');f=z.read('assets/minecraft/shaders/core/rendertype_entity_shadow.fsh');fog=z.read('assets/minecraft/shaders/include/fog.glsl')
  assert b'texture(Sampler0, clamp(texCoord0, 0.0, 1.0))' in f and b'linear_fog' in f and b'fog_distance(Position, FogShape)' in v
  a.out.mkdir(parents=True,exist_ok=True)
  g='// Lossless original source native immutable shadow alpha RLE, actual original resource SHA256 '+SHA(raw)+'\n'
  g+='const uint CIM_NATIVE_SHADOW_ROW[65]=uint[65]('+','.join(str(v)+'u' for v in offset)+');\n'
  g+=f'const uint CIM_NATIVE_SHADOW_RUN[{len(rows)}]=uint[{len(rows)}]('+','.join(str(v)+'u' for v in rows)+');\n'
  g+='''bool cimNativeSourceShadowAlpha(vec2 uv,out float alpha){
 if(any(isnan(uv))||any(isinf(uv)))return false;
 ivec2 p=min(ivec2(floor(clamp(uv,vec2(0),vec2(1))*64.)),ivec2(63));
 uint lo=CIM_NATIVE_SHADOW_ROW[p.y],hi=CIM_NATIVE_SHADOW_ROW[p.y+1];
 for(uint i=lo;i<hi;i++){uint r=CIM_NATIVE_SHADOW_RUN[i];if(uint(p.x)<(r>>8u)){alpha=float(r&255u)/255.;return true;}}
 return false;
}
'''
  (a.out/'native_shadow_material.glsl').write_text(g)
  (a.out/'native-shadow-alpha-rle.bin').write_bytes(struct.pack('<65H',*offset)+struct.pack('<%dH'%len(rows),*rows))
  rep={'scope':'Exact original source static shadow material and source native render type source-code audit only. Not a source or target runtime shadow draw.',
       'originalSourceShadowPNG_SHA256':SHA(raw),'sourceAlphaTexelsExact':len(alpha),'sourceRGBABytes':len(alpha)*4,'uniqueAlphaValues':len(set(alpha)),'rleRuns':len(rows),'rleBytes':2*(len(rows)+65),'originalNativeRenderTypeSHA256':SHA(n.read('net/minecraft/client/renderer/RenderType.class')),'originalNativeRenderStateShardSHA256':SHA(n.read('net/minecraft/client/renderer/RenderStateShard.class')),
       'nativeState':state,'sourceViewOffsetScale':0.999755859375,'sourceBlendRGB':'SRC_ALPHA, ONE_MINUS_SRC_ALPHA','sourceBlendAlpha':'ONE, ONE_MINUS_SRC_ALPHA','sourceVertexSHA256':SHA(v),'sourceFragmentSHA256':SHA(f),'sourceFogIncludeSHA256':SHA(fog),'sourceNativeSampling':'nearest, no mipmap, clamp original UV; fog preserves source alpha'}
  (a.out/'proof.json').write_text(json.dumps(rep,indent=2)+'\n');print(json.dumps(rep))
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source_resources',type=pathlib.Path);p.add_argument('native_classes',type=pathlib.Path);p.add_argument('source_mods',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);audit(p.parse_args())
if __name__=='__main__':main()
