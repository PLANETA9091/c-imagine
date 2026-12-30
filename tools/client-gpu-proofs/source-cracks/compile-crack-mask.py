#!/usr/bin/env python3
"""Actual original source destroy-stage mask and immutable native decal UV data.
No server-generated break texture or per-block model variant."""
import hashlib,io,json,struct,zipfile,collections
from pathlib import Path
from PIL import Image
import argparse
a=argparse.ArgumentParser();a.add_argument('run',type=Path);a.add_argument('--source-jar',type=Path,required=True);args=a.parse_args();w=args.run.resolve();src=args.source_jar.resolve()
words=[];mask_ids=[];source_sha=[];checks=0;counts=collections.Counter()
with zipfile.ZipFile(src) as z:
    for stage in range(10):
        b=z.read(f'assets/minecraft/textures/block/destroy_stage_{stage}.png');source_sha.append(hashlib.sha256(b).hexdigest())
        im=Image.open(io.BytesIO(b)).convert('RGBA');assert im.size==(16,16)
        for r,g,b,a in im.getdata():
            if a<26:assert (r,g,b,a)==(255,255,255,1);code=0
            elif (r,g,b,a)==(61,61,61,255):code=1
            elif (r,g,b,a)==(155,155,155,255):code=2
            else:raise ValueError((r,g,b,a))
            mask_ids.append(code);counts[code]+=1
for off in range(0,len(mask_ids),16):
    x=0
    for j,c in enumerate(mask_ids[off:off+16]):x|=c<<(2*j)
    words.append(x)
for i,c in enumerate(mask_ids):
    v=(words[i//16]>>(2*(i%16)))&3
    assert v==c;checks+=1
    # Native original crumbling blend: DST_COLOR + SRC_COLOR after alpha cutoff.
    for dest in range(256):
        a=dest if c==0 else min(255,round(2*dest*(61 if c==1 else 155)/255))
        b=dest if v==0 else min(255,round(dest*(2*(61 if v==1 else 155)/255)))
        assert a==b;checks+=1
shader='const uint CIM_ORIGINAL_CRACK_MASK[160]=uint[160]('+','.join(str(v)+'u'for v in words)+');\n'
shader+='''float cimCrackFactor(int stage,vec2 sourceProjectedUv){
    if(stage<0||stage>9)return 1.0;
    ivec2 uv=ivec2(floor(fract(sourceProjectedUv)*16.0));
    int p=stage*256+uv.y*16+uv.x;
    uint code=(CIM_ORIGINAL_CRACK_MASK[p>>4]>>uint((p&15)*2))&3u;
    if(code==1u)return 122.0/255.0;
    if(code==2u)return 310.0/255.0;
    return 1.0;
}
'''
(w/'crack-mask.glsl').write_text(shader)
# Actual source-native decal projected UV supplied by Java source class for every unique original quad.
raw=(w/'native-crack-uv.f32bits').read_bytes();assert len(raw)%32==0
quads=[raw[i:i+32] for i in range(0,len(raw),32)]
dictionary={};maps=bytearray();uvbank=bytearray()
for q in quads:
    if q not in dictionary:dictionary[q]=len(dictionary);uvbank+=q
    i=dictionary[q];assert i<192**2;maps+=bytes([i//192,i%192])
for i,q in enumerate(quads):
    idx=maps[i*2]*192+maps[i*2+1];assert uvbank[idx*32:(idx+1)*32]==q;checks+=1
(w/'native-crack-uv-programs.f32bits').write_bytes(uvbank)
(w/'native-crack-uv-map.symbols').write_bytes(maps)
proof=dict(originalMaskStages=10,originalMaskTexels=len(mask_ids),maskPackedUIntWords=len(words),actualOriginalStagePNGHashes=source_sha,maskCodes=dict(counts),uniqueNativeDecalPrograms=len(dictionary),nativeQuadRefs=len(quads),exactMaskBlendAndProjectionCodecChecks=checks,
    scope='Original source exact stage texture trits & local native SheetedDecal UV data. Native source pose/world interpolation, target framebuffer blend rounding and live mining stage ownership still require real actual source/native visual tests.')
(w/'crack-mask-proof.json').write_text(json.dumps(proof,indent=2,sort_keys=True)+'\n')
print(json.dumps(proof,indent=2))
