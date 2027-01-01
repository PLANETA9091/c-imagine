#!/usr/bin/env python3
"""Share one generic geometry/material/optical AO operation between GKL and
source CT/crop. Explicit target native lightmap fallback only if source-era
recipe absent. Same admitted raw map pages, no runtime tests."""
import sys,pathlib,zipfile,subprocess,hashlib,json
from concurrent.futures import ThreadPoolExecutor
P=pathlib.Path;D=P(__file__).parent;base=P(sys.argv[1]);stage=P(sys.argv[2])
def transform(src):
 def rep(a,b):
  nonlocal src
  assert src.count(a)==1,a[:100];src=src.replace(a,b)
 rep('uniform sampler2D Sampler2;','')
 rep('uniform sampler2D Sampler0;','uniform sampler2D Sampler0;\n#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE)\nuniform sampler2D Sampler2;\n#endif\n')
 rep('bool cimGklIlluminate(CimIndexedMesh h,CimIndexedHit hit,vec3 worldHit,out vec4 color){','bool cimGklIlluminate(CimIndexedMesh h,CimIndexedHit hit,vec3 worldHit,inout vec4 color){')
 rep('''    cimGklCurrent=g;
    bool dynamicScene=(gk6.w&128u)!=0u;''','''    bool terrain=(gk2.w==4u||gk2.w==8u);
    uint terrainBits=0u;
    if(terrain){
        const uint START=14500u;
        uint magic,dc;
        if(!cimGklWord(START,5u,magic))return false;
        if(magic==0u)return true; // explicit legacy unlit, not source-lit proof
        if(magic!=0x43494c54u||!cimGklWord(START+5u,5u,terrainBits)||terrainBits>=8u||
           !cimGklWord(START+10u,5u,dc)||dc<2u||dc>75u)return false;
        uint dict=START+15u,cell=dict+dc*12u,sh=cell+125u;
        g=CimGkl(dc,dict,cell,0u,sh,0u);
    }
    cimGklCurrent=g;
    bool dynamicScene=!terrain&&(gk6.w&128u)!=0u;''')
 rep('''    if(!cimGklWord(g.meta+q*15u,5u,face)||face>5u||!cimGklQuadFlags(g.meta,hit.triangle,bits)||
       !cimGklWord(g.meta+q*15u+10u,5u,tint)||tint!=0xffffffu)return false;''','''    if(terrain){
        uint fc;if(!cimGklWord(h.end+80u+q*6u,1u,fc)||(fc&7u)>5u||(fc>>3u)>6u)return false;
        face=fc&7u;bits=(terrainBits&3u)|((terrainBits&4u)<<1u)|((fc>>3u)<<4u)|256u;
    }else if(!cimGklWord(g.meta+q*15u,5u,face)||face>5u||!cimGklQuadFlags(g.meta,hit.triangle,bits)||
       !cimGklWord(g.meta+q*15u+10u,5u,tint)||tint!=0xffffffu)return false;''')
 rep('    cimGklFlatInvariant=(bits&128u)!=0u;','    if(terrain&&!ao)return false; // no inferred contextual flat source semantics\n    cimGklFlatInvariant=(bits&128u)!=0u;')
 rep('    if(!cimGklEnv(g.env,e,fogStart)||length((ModelViewMat*vec4(worldHit,1.)).xyz)>fogStart)return false;','    if(!terrain&&(!cimGklEnv(g.env,e,fogStart)||length((ModelViewMat*vec4(worldHit,1.)).xyz)>fogStart))return false;')
 rep('    for(uint i=0u;i<lightCount;i++)if(!cimGklSample(e,lightKeys[i],sourceLight[i]))return false;','''    for(uint i=0u;i<lightCount;i++){
        if(terrain){
            uint uv2=lightKeys[i];ivec2 uv=ivec2(uv2&65535u,uv2>>16u);
            if(any(greaterThan(uv,ivec2(240))))return false;
            sourceLight[i]=texture(Sampler2,clamp(vec2(uv)/256.+.5/16.,vec2(.5/16.),vec2(15.5/16.)));
        }else if(!cimGklSample(e,lightKeys[i],sourceLight[i]))return false;
    }''')
 rep('    color=vec4(hit.rgba.rgb*c.rgb,hit.rgba.a);return true;','    color.rgb*=c.rgb;return true;')
 rep('''#ifndef OIT_ALPHA_ONLY
        if(!cimGklIlluminate(h,hit,worldHit,color))return false;
#endif
    }
    if(layer==1u''','''    }
#ifndef OIT_ALPHA_ONLY
    if((gk2.w==4u||gk2.w==8u||(gk2.w==1u&&(gk6.w&64u)!=0u))&&!cimGklIlluminate(h,hit,ro+hit.distance*rd,color))return false;
#endif
    if(layer==1u''')
 return src
output=D/'terrain-light-one-call.zip'
with zipfile.ZipFile(base)as zi,zipfile.ZipFile(output,'w',compression=zipfile.ZIP_DEFLATED)as zo:
 for item in zi.infolist():
  d=zi.read(item.filename)
  if item.filename=='assets/minecraft/shaders/core/text.fsh':d=transform(d.decode()).encode()
  zo.writestr(item,d)
links=D/'one-call-links';links.mkdir(exist_ok=True)
def one(n):
 v=links/f'text-{n}.vert';f=links/f'text-{n}.frag';v.write_bytes((stage/v.name).read_bytes());f.write_text(transform((stage/f.name).read_text()))
 r=subprocess.run(['glslangValidator','-l',str(v),str(f)],text=True,capture_output=True)
 (links/f'text-{n}.log').write_text(r.stdout+r.stderr);return n,r.returncode
with ThreadPoolExecutor(max_workers=2)as ex:result=list(ex.map(one,range(13)))
receipt={'offlineLinks':result,'packSHA1':hashlib.sha1(output.read_bytes()).hexdigest(),'packSHA256':hashlib.sha256(output.read_bytes()).hexdigest(),'sourceNativeAOCallsites':1}
(D/'one-call-receipt.json').write_text(json.dumps(receipt,indent=2));print(receipt);assert all(x[1]==0 for x in result)
