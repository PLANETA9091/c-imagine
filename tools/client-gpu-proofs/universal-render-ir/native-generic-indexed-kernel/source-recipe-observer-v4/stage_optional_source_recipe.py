#!/usr/bin/env python3
"""Generic optional source LightTexture recipe lane. Same raw optical page
and generic AO operation; dynamic 16-word native recipe only when actual
source frame authority has independently reproduced all 256 palette texels.
Missing marker retains explicit target native LightTexture fallback.
No emitted color/UV2/palette, no fake fog or RGB. Shader links offline only."""
import sys,pathlib,zipfile,subprocess,hashlib,json
from concurrent.futures import ThreadPoolExecutor
P=pathlib.Path
def transform(src):
 def rep(a,b):
  nonlocal src
  assert src.count(a)==1,a[:100];src=src.replace(a,b)
 rep('''bool cimGklEnv(uint at,out CimSourceLightmapInput e,out float fogStart){
    uint w[17];
    for(uint i=0u;i<17u;i++)if(!cimGklWord(at+5u*i,5u,w[i]))return false;''','''bool cimGklReadRecipe(uint at,out CimSourceLightmapInput e){
    uint w[16];
    for(uint i=0u;i<16u;i++)if(!cimGklWord(at+5u*i,5u,w[i]))return false;''')
 rep('''    fogStart=uintBitsToFloat(w[16]);return cimSourceLightmapInputKnown(e)&&fogStart>=0.&&!isinf(fogStart);
}''','''    return cimSourceLightmapInputKnown(e);
}
bool cimGklEnv(uint at,out CimSourceLightmapInput e,out float fogStart){
    uint w;if(!cimGklReadRecipe(at,e)||!cimGklWord(at+80u,5u,w))return false;
    fogStart=uintBitsToFloat(w);return fogStart>=0.&&!isinf(fogStart);
}''')
 rep('''    CimSourceLightmapInput e;float fogStart;
    if(!terrain&&(!cimGklEnv(g.env,e,fogStart)||length((ModelViewMat*vec4(worldHit,1.)).xyz)>fogStart))return false;''','''    CimSourceLightmapInput e;float fogStart;
    bool targetLightmap=terrain;
    if(terrain){
        uint at=g.shade+35u,magic;
        if(at+5u>15600u||!cimGklWord(at,5u,magic))return false;
        if(magic!=0u){
            if(magic!=0x43494c4du||at+85u>15600u||!cimGklReadRecipe(at+5u,e))return false;
            targetLightmap=false; // independently admitted actual source recipe
        }
    }else if(!cimGklEnv(g.env,e,fogStart)||length((ModelViewMat*vec4(worldHit,1.)).xyz)>fogStart)return false;''')
 rep('''        if(terrain){
            uint uv2=lightKeys[i];ivec2 uv=ivec2(uv2&65535u,uv2>>16u);''','''        if(targetLightmap){
            uint uv2=lightKeys[i];ivec2 uv=ivec2(uv2&65535u,uv2>>16u);''')
 return src
def main():
 base=P(sys.argv[1]);stage=P(sys.argv[2]);out=P(sys.argv[3]);out.mkdir(exist_ok=True,parents=True)
 output=out/'terrain-light-optional-source-recipe.zip'
 with zipfile.ZipFile(base)as zi,zipfile.ZipFile(output,'w',compression=zipfile.ZIP_DEFLATED)as zo:
  for item in zi.infolist():
   d=zi.read(item.filename)
   if item.filename=='assets/minecraft/shaders/core/text.fsh':d=transform(d.decode()).encode()
   zo.writestr(item,d)
 def one(n):
  v=out/f'text-{n}.vert';f=out/f'text-{n}.frag';v.write_bytes((stage/v.name).read_bytes());f.write_text(transform((stage/f.name).read_text()))
  r=subprocess.run(['glslangValidator','-l',str(v),str(f)],text=True,capture_output=True)
  (out/f'text-{n}.log').write_text(r.stdout+r.stderr);return n,r.returncode
 with ThreadPoolExecutor(max_workers=2)as ex:result=list(ex.map(one,range(13)))
 receipt={'offlineLinks':result,'baseSHA1':hashlib.sha1(base.read_bytes()).hexdigest(),'packSHA1':hashlib.sha1(output.read_bytes()).hexdigest(),'packSHA256':hashlib.sha256(output.read_bytes()).hexdigest(),'sourceNativeAOCallsites':1,'sourceRecipeWireWords':17,'fallbackWhenNoSourceRecipeMarker':True,'nativeActualTargetTest':False}
 (out/'receipt.json').write_text(json.dumps(receipt,indent=2));print(receipt);assert all(x[1]==0 for x in result)
if __name__=='__main__':main()
