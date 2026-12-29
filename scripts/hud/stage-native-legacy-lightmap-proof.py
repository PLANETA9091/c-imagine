#!/usr/bin/env python3
"""Private source-era Overworld light transfer candidate for actual 26.3
lightmap UBO. This modifies the real target lightmap GPU pass, not object
brightness or screenshots. No production deployment until dimensions,
weather, status effects, dynamic lamps and native target controls pass.
"""
import argparse,json,hashlib,zipfile,pathlib
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('base',type=pathlib.Path);p.add_argument('target',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--source-terrain-sampling',action='store_true')
 a=p.parse_args();key='assets/minecraft/shaders/core/lightmap.fsh'
 with zipfile.ZipFile(a.target)as native,zipfile.ZipFile(a.base)as base:
  shader=native.read(key).decode()
  assert shader.count('void main() {')==1 and 'uniform LightmapInfo' in shader
  # Preserve target UBO ABI. The stock 26.3 inputs are actual per-frame
  # environment values; the older source-era transfer curve is independently
  # evaluated against source lightmap bytes by audit-native-source-lightmap.
  head=shader[:shader.index('void main() {')]
  body='''void main() {
    float b = floor(texCoord.x * 16.0) / 15.0;
    float s = floor(texCoord.y * 16.0) / 15.0;
    // The target stock block flicker baseline is 1.4; source baseline 1.5.
    float local = get_brightness(b) * (lightmapInfo.BlockFactor + 0.1);
    float sky = get_brightness(s) * lightmapInfo.SkyFactor;
    // Source-era light transfer preserves the naturally warmer local light.
    vec3 localRGB = vec3(local, local*(0.64+0.36*local), local*(0.4+0.6*local*local));
    vec3 c = localRGB + lightmapInfo.SkyLightColor * sky;
    c = c*0.96 + vec3(0.03);
    c *= mix(vec3(1.0), vec3(0.7,0.6,0.6), lightmapInfo.BossOverlayWorldDarkeningFactor);
    float peak = max(c.r,max(c.g,c.b));
    if(peak>0.0 && peak<1.0) c *= mix(1.0,1.0/peak,lightmapInfo.NightVisionFactor);
    c = clamp(c-vec3(lightmapInfo.DarknessScale),0.0,1.0);
    vec3 inv = vec3(1.0)-c;
    vec3 gammaCurve = vec3(1.0)-inv*inv*inv*inv;
    c = mix(c,gammaCurve,lightmapInfo.BrightnessFactor)*0.96+vec3(0.03);
    // Source wrote integer RGBA8 channels by truncating.
    c = floor(clamp(c,0.0,1.0)*255.0)/255.0;
    fragColor=vec4(c,1.0);
}
'''
  replacements={key:(head+body).encode()}
  if a.source_terrain_sampling:
   terrain_key='assets/minecraft/shaders/core/terrain.vsh'
   terrain=(base.read(terrain_key)if terrain_key in base.namelist()else native.read(terrain_key)).decode()
   old='Color * sample_lightmap(Sampler2, UV2)'
   assert terrain.count(old)==1
   # Only world terrain lookup. Leave item/UI/entity pipelines alone.
   replacements[terrain_key]=terrain.replace(old,'Color * texture(Sampler2,clamp(vec2(UV2)/256.0,vec2(0.5/16.0),vec2(15.5/16.0)))').encode()
  with zipfile.ZipFile(a.out,'w',zipfile.ZIP_DEFLATED,compresslevel=1)as out:
   for n in base.namelist():
    if n not in replacements:out.writestr(n,base.read(n))
   for n,data in replacements.items():out.writestr(n,data)
 r={'targetPackSha1':hashlib.sha1(a.out.read_bytes()).hexdigest(),'sourceTransferScope':'ordinary Overworld, native target time/gamma/sky/local light uniforms; dimension-specific effects and ambient remain unverified','actualTargetMeasured':False,'targetLightmapShaderChanged':True,'sourceTerrainSampling':a.source_terrain_sampling}
 a.out.with_suffix('.json').write_text(json.dumps(r,indent=2));print(r)
if __name__=='__main__':main()
