#!/usr/bin/env python3
"""Native stock post-only reversible marker relay *after* unbiased snapshots.

Actual original raw native Map palette data via static TextureInput, never a
direct dynamic MapTextureManager binding. Demonstrates the exact contract only
for a post-owned producer after snapshot, not arbitrary pre-post world marker.
"""
import argparse,hashlib,io,json,pathlib,random,struct,zipfile
from PIL import Image
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
HEAD='''#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
'''
def inp(n,t,depth=False):return {'sampler_name':n,'target':t,'use_depth_buffer':depth,'bilinear':False}
SRC={'sampler_name':'Source','location':'cim:raw-native-marker','width':128,'height':128,'bilinear':False}
def op(n,inputs,output):return {'vertex_shader':'minecraft:core/screenquad','fragment_shader':'cim:post/'+n,'inputs':inputs,'output':output}
def main():
    a=argparse.ArgumentParser(description=__doc__);a.add_argument('stock',type=P);a.add_argument('native_map',type=P);a.add_argument('palette',type=P);a.add_argument('out',type=P);a=a.parse_args()
    o=a.out;o.mkdir(parents=True,exist_ok=True)
    data=a.native_map.read_bytes();p=json.loads(a.palette.read_text())
    assert len(data)==16384 and p['actualStockMapPatchCodec'] and len(p['packetBytes'])==192
    inv=dict(zip(p['packetBytes'],p['rgb']));assert all(v in inv for v in data)
    source=b''.join(bytes(((inv[v]>>16)&255,(inv[v]>>8)&255,inv[v]&255,255))for v in data)
    assert len(source)==16384*4
    bio=io.BytesIO();Image.frombytes('RGBA',(128,128),source).save(bio,format='PNG');png=bio.getvalue()
    assert Image.open(io.BytesIO(png)).convert('RGBA').tobytes()==source
    chain={'targets':{'cim:original_color':{},'cim:original_depth_bits':{},'cim:marked':{},
                     'cim:readback':{'width':128,'height':128},'cim:restored':{}},
           'passes':[op('relay_copy',[inp('In','minecraft:main')],'cim:original_color'),
                     op('relay_depth',[inp('MainDepth','minecraft:main',True)],'cim:original_depth_bits'),
                     op('relay_mark',[inp('Original','cim:original_color'),SRC],'cim:marked'),
                     op('relay_copy',[inp('In','cim:marked')],'minecraft:main'),
                     op('relay_read',[inp('Marked','minecraft:main')],'cim:readback'),
                     op('relay_restore',[inp('Marked','minecraft:main'),inp('Original','cim:original_color'),
                        inp('MainDepth','minecraft:main',True),inp('OriginalDepth','cim:original_depth_bits'),
                        inp('Readback','cim:readback'),SRC],'cim:restored'),
                     op('relay_copy',[inp('In','cim:restored')],'minecraft:main')]}
    assert all(v['output']not in {i.get('target')for i in v['inputs']}for v in chain['passes'])
    shaders={
     'relay_copy':HEAD+'''uniform sampler2D InSampler;
void main(){fragColor=texelFetch(InSampler,ivec2(gl_FragCoord.xy),0);}
''',
     'relay_depth':HEAD+'''uniform sampler2D MainDepthSampler;
void main(){uint w=floatBitsToUint(texelFetch(MainDepthSampler,ivec2(gl_FragCoord.xy),0).r);
fragColor=vec4(uvec4(w&255u,(w>>8u)&255u,(w>>16u)&255u,w>>24u))/255.;}
''',
     'relay_mark':HEAD+'''uniform sampler2D OriginalSampler;uniform sampler2D SourceSampler;
void main(){ivec2 p=ivec2(gl_FragCoord.xy);fragColor=texelFetch(OriginalSampler,p,0);
if(all(greaterThanEqual(textureSize(OriginalSampler,0),ivec2(128)))&&all(lessThan(p,ivec2(128))))fragColor=texelFetch(SourceSampler,p,0);}
''',
     'relay_read':HEAD+'''uniform sampler2D MarkedSampler;
void main(){ivec2 p=ivec2(gl_FragCoord.xy);if(any(lessThan(textureSize(MarkedSampler,0),ivec2(128)))){fragColor=vec4(0.);return;}
fragColor=texelFetch(MarkedSampler,p,0);}
''',
     'relay_restore':HEAD+'''uniform sampler2D MarkedSampler;uniform sampler2D OriginalSampler;
uniform sampler2D MainDepthSampler;uniform sampler2D OriginalDepthSampler;
uniform sampler2D ReadbackSampler;uniform sampler2D SourceSampler;
uvec4 bytes(vec4 v){return uvec4(round(clamp(v,0.,1.)*255.));}
void main(){ivec2 p=ivec2(gl_FragCoord.xy),sz=textureSize(OriginalSampler,0);
fragColor=texelFetch(OriginalSampler,p,0);
if(any(lessThan(sz,ivec2(128)))||textureSize(MainDepthSampler,0)!=sz||
textureSize(OriginalDepthSampler,0)!=sz||textureSize(MarkedSampler,0)!=sz||
textureSize(ReadbackSampler,0)!=ivec2(128)||textureSize(SourceSampler,0)!=ivec2(128)){fragColor=vec4(1,0,1,1);return;}
uvec4 b=bytes(texelFetch(OriginalDepthSampler,p,0));uint d=b.x|(b.y<<8u)|(b.z<<16u)|(b.w<<24u);
if(d!=floatBitsToUint(texelFetch(MainDepthSampler,p,0).r)){fragColor=vec4(1,0,0,1);return;}
uvec4 actual=bytes(texelFetch(MarkedSampler,p,0));
if(all(lessThan(p,ivec2(128)))){uvec4 expected=bytes(texelFetch(SourceSampler,p,0));
  if(actual!=expected||bytes(texelFetch(ReadbackSampler,p,0))!=expected){fragColor=vec4(1,0,0,1);return;}
}else if(actual!=bytes(fragColor)){fragColor=vec4(1,0,0,1);return;}
}
'''}
    resources={'pack.mcmeta':json.dumps({'pack':{'description':'CIM isolated reversible native post raw marker QA only','min_format':[97,1],'max_format':[97,1]}}).encode(),
      'assets/cim/post_effect/reversible_native_marker_v1.json':json.dumps(chain,indent=2).encode(),
      'assets/cim/textures/effect/raw-native-marker.png':png}
    resources.update({'assets/cim/shaders/post/'+n+'.fsh':s.encode()for n,s in shaders.items()})
    pack=o/'CIM-NATIVE-REVERSIBLE-RAW-MARKER-QA.zip'
    with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as z:
        for n,b in sorted(resources.items()):z.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
    with zipfile.ZipFile(a.stock)as z:
        native=z.read('assets/minecraft/shaders/core/screenquad.vsh')
    (o/'reversible-native-marker.json').write_bytes(resources['assets/cim/post_effect/reversible_native_marker_v1.json'])
    (o/'stock-screenquad-link.vert').write_bytes(native.replace(b'gl_VertexIndex',b'gl_VertexID'))
    for n,s in shaders.items():(o/(n+'.frag')).write_text(s)
    # Independent byte-level model: actual native map payload and synthetic
    # main-frame colors/depth, no fabricated game screenshot or device claim.
    rng=random.Random(310192);w,h=256,192;original=bytes(rng.randrange(256)for _ in range(w*h*4))
    depth=struct.pack('<'+str(w*h)+'I',*(rng.randrange(0x3f800001)for _ in range(w*h)))
    marked=bytearray(original)
    for y in range(128):marked[4*y*w:4*y*w+512]=source[512*y:512*y+512]
    readback=b''.join(marked[4*y*w:4*y*w+512]for y in range(128))
    assert readback==source
    restored=bytearray(marked)
    for y in range(128):restored[4*y*w:4*y*w+512]=original[4*y*w:4*y*w+512]
    assert restored==original
    rec={'scope':'Actual source raw native Map bytes, static post TextureInput only. Synthetic CPU original frame restoration, no original live dynamic map binding and no actual GPU.',
        'packSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'packSHA256':sha(pack.read_bytes()),'sourceNativeMapSHA256':sha(data),
        'exactNativeSourceMarkerRGBABytes':len(source),'originalColorRestoredCPUBytes':len(original),'originalDepthUnchangedCPUBytes':len(depth),
        'nativeDepthWriteNone':True,'nativePostExactMainSnapshotRequired':True,'nativeDynamicMapBinding':False,
        'actualStockGpuOrFrameExecution':False,'markerRectGLXYXY':[0,0,128,128],
        'noInputOutputAlias':True,'passCount':7,'requestPostEffectId':'cim:reversible_native_marker_v1'}
    (o/'stage-receipt.json').write_text(json.dumps(rec,indent=2)+'\n');print(json.dumps(rec,indent=2))
if __name__=='__main__':main()
