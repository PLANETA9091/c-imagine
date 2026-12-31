#!/usr/bin/env python3
"""Stage private-only, native stock depth witness chain; no live deployment.

The witness intentionally marks a tiny readback strip and failed depth checks.
It is not a real source effect, source depth conversion, or production renderer.
"""
import argparse, hashlib, json, pathlib, zipfile

P=pathlib.Path
SHA=lambda b:hashlib.sha256(b).hexdigest()
DIRECT_ID='cim:native_depth_witness_v1'
CHAIN_PATH='assets/cim/post_effect/native_depth_witness_v1.json'
HEAD='''#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
'''
def op(name,inputs,out):
    return {'vertex_shader':'minecraft:core/screenquad','fragment_shader':'cim:post/'+name,
            'inputs':inputs,'output':out}
def inp(name,target,depth=False):
    return {'sampler_name':name,'target':target,'use_depth_buffer':depth,'bilinear':False}
def make_chain():
    # Keep main depth as a sampled input; never a feedback attachment.
    # All internal targets automatically match native framebuffer extent.
    return {'targets':{'cim:depth_bits':{},'cim:depth_probe_swap':{}},
            'passes':[op('native_depth_bits',[inp('MainDepth','minecraft:main',True)],'cim:depth_bits'),
            op('native_depth_witness',[inp('Main','minecraft:main'),inp('MainDepth','minecraft:main',True),
                                      inp('PackedDepth','cim:depth_bits')],'cim:depth_probe_swap'),
            op('native_depth_copy',[inp('In','cim:depth_probe_swap')],'minecraft:main')]}
def main():
    a=argparse.ArgumentParser(description=__doc__)
    a.add_argument('client_jar',type=P);a.add_argument('out',type=P);a=a.parse_args()
    o=a.out;o.mkdir(parents=True,exist_ok=True)
    lib=P(__file__).with_name('native_post_depth.glsl').read_text()
    with zipfile.ZipFile(a.client_jar) as stock:
        native_quad=stock.read('assets/minecraft/shaders/core/screenquad.vsh')
    chain=make_chain()
    assert all(p['output'] not in {i['target'] for i in p['inputs']} for p in chain['passes'])
    shaders={
     'native_depth_bits':HEAD+'''uniform sampler2D MainDepthSampler;
'''+lib+'''void main(){
    float d;
    if (!cimNativeReadDepth(MainDepthSampler,ivec2(gl_FragCoord.xy),d)) {
        fragColor=cimNativePackDepth(uintBitsToFloat(0x7fc00000u)); return;
    }
    fragColor=cimNativePackDepth(d);
}
''',
     'native_depth_witness':HEAD+'''uniform sampler2D MainSampler;
uniform sampler2D MainDepthSampler;
uniform sampler2D PackedDepthSampler;
'''+lib+'''// Private QA only. Verify every pixel against independent direct depth input.
// A bounded strip displays the actual four depth word bytes and an equality bit.
void main(){
    ivec2 p=ivec2(gl_FragCoord.xy);
    ivec2 sz=textureSize(MainSampler,0);
    fragColor=texelFetch(MainSampler,p,0);
    if (textureSize(MainDepthSampler,0)!=sz || textureSize(PackedDepthSampler,0)!=sz){
        fragColor=vec4(1,0,1,1);return;
    }
    float d;
    bool valid=cimNativeReadDepth(MainDepthSampler,p,d);
    uint packedWord=cimNativeUnpackWord(texelFetch(PackedDepthSampler,p,0));
    bool exact=valid&&packedWord==floatBitsToUint(d);
    if(!exact){fragColor=vec4(1,0,0,1);return;}
    // 8 test points across a 192 x 4-pixel strip. No hand, world, or fake ghost.
    // 6 squares per sample: raw bytes 0..3, exactness (green/red), valid (cyan/magenta).
    ivec2 mark=p-ivec2(4,4);
    if(mark.y<0||mark.y>=4||mark.x<0||mark.x>=192||sz.x<200||sz.y<12)return;
    int which=mark.x/24,field=(mark.x%24)/4;
    ivec2 frac=ivec2(1+2*(which&3),1+4*(which/4));
    ivec2 q=(sz*frac)/8;
    float direct;
    bool ok=cimNativeReadDepth(MainDepthSampler,q,direct);
    uint bits=floatBitsToUint(direct);
    uint stored=cimNativeUnpackWord(texelFetch(PackedDepthSampler,q,0));
    if(field<4){float b=float((bits>>uint(field*8))&255u)/255.0;fragColor=vec4(vec3(b),1);return;}
    if(field==4){fragColor=ok&&stored==bits?vec4(0,1,0,1):vec4(1,0,0,1);return;}
    fragColor=ok?vec4(0,1,1,1):vec4(1,0,1,1);
}
''',
     'native_depth_copy':HEAD+'''uniform sampler2D InSampler;
void main(){fragColor=texelFetch(InSampler,ivec2(gl_FragCoord.xy),0);}
'''}
    resources={'pack.mcmeta':json.dumps({'pack':{'description':'CIM isolated stock native depth input witness (QA ONLY)','min_format':[97,1],'max_format':[97,1]}}).encode(),
        CHAIN_PATH:json.dumps(chain,indent=2).encode()}
    resources.update({'assets/cim/shaders/post/'+n+'.fsh':s.encode() for n,s in shaders.items()})
    zip_path=o/'CIM-NATIVE-POST-DEPTH-WITNESS-QA.zip'
    with zipfile.ZipFile(zip_path,'w',zipfile.ZIP_DEFLATED) as z:
        for n,b in sorted(resources.items()):
            z.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
    (o/'native-depth-witness.json').write_bytes(resources[CHAIN_PATH])
    # Native screenquad retained unmodified by the pack; only offline GL portability of ID.
    (o/'stock-screenquad-link.vert').write_bytes(native_quad.replace(b'gl_VertexIndex',b'gl_VertexID'))
    for n,s in shaders.items():(o/(n+'.frag')).write_text(s)
    r={'schema':'cim.native-stock-post-depth-witness.v1','privateOnly':True,
       'nativeActualGPUExecution':False,'originalSourceEffectQualified':False,
       'requestPostEffectId':DIRECT_ID,'postChainExternalTargets':['minecraft:main'],
       'depthInput':{'targetId':'minecraft:main','useDepthBuffer':True,'sampler':'MainDepthSampler','bilinear':False,
         'windowDepthConvention':'target-native reversed-Z normalized window depth; not source camera space',
         'nativeFormat':'D32_FLOAT','snapshotFormat':'RGBA8_UNORM little-endian raw sampled float32 bits'},
       'mainColor':'RGBA8_UNORM, exact texel copy outside QA strip and explicit red/magenta diagnostics',
       'sameFrame':True,'markerGLXYXY':[4,4,196,8],'markerSamples':8,
       'mainDepthNeverOutputWrite':True,'passCount':3,'clientJarSHA256':SHA(a.client_jar.read_bytes()),
       'originalScreenquadSHA256':SHA(native_quad),'resourceFiles':{n:SHA(b) for n,b in resources.items()},
       'packSHA1':hashlib.sha1(zip_path.read_bytes()).hexdigest(),'packSHA256':SHA(zip_path.read_bytes()),
       'limitations':['No original source effect, camera matrices, effect geometry, or original depth-layer equivalence.',
         'Read after level+outline and before GUI; exact original source pass order remains unqualified.',
         'No persistent cross-frame depth substitution; native depth and packed snapshot same frame only.',
         'No shader resource override and no installed pack or owner changes.']}
    (o/'stage-receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(json.dumps(r,indent=2))
if __name__=='__main__':main()
