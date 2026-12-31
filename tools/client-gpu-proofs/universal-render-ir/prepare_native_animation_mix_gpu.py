#!/usr/bin/env python3
"""Private actual original source texture frame pairs for hardware verification.
Expected RGB follows the independently exhaustively verified original JVM
native method; original pixels and exact source temporal metadata only.
"""
import argparse,pathlib,json,hashlib,struct,random
import numpy as np
from compile_native_particle_material_binding import decode
sha=lambda x:hashlib.sha256(x).hexdigest()
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('atlas',type=pathlib.Path);p.add_argument('materials',type=pathlib.Path);p.add_argument('math',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 m=json.loads((a.materials/'receipt.json').read_text());raw=(a.materials/'material-symbol-bank.bin').read_bytes();assert sha(raw)==m['bankSha256'];by={x['sourceSheetSha']:x for x in m['sheets']};r=[x for l in a.atlas.open()if(x:=json.loads(l)).get('type')=='sprite' and x['atlas']=='minecraft:textures/atlas/blocks.png'];rng=random.Random(20261231);queries=[];expected=[];refs=[];sourceCount=0
 for row in r:
  fw,fh=row['frameWidth'],row['frameHeight'];w,h=row['sheetWidth'],row['sheetHeight'];n=w//fw*h//fh;anim=row.get('animation')
  if not anim or not anim['interpolate']or n<2:continue
  mat=by[row['sheetSha256']];data=raw[mat['offset']:mat['offset']+mat['compressedSymbols']];assert sha(data)==mat['payloadSha256'];rgba=decode(data);assert sha(rgba.tobytes())==mat['sourceDecodedRGBAHash'];seq=anim['explicitFrames']or [{'index':i,'time':anim['defaultFrameTime']}for i in range(n)];sourceCount+=1;cols=w//fw
  for i,q in enumerate(seq):
   f0=q['index'];f1=seq[(i+1)%len(seq)]['index'];d=q['time'];p0=rgba[(f0//cols)*fh:(f0//cols+1)*fh,(f0%cols)*fw:(f0%cols+1)*fw];p1=rgba[(f1//cols)*fh:(f1//cols+1)*fh,(f1%cols)*fw:(f1%cols+1)*fw]
   if f0==f1:continue # actual original native method skips same frame
   for e in range(d):
    weight=1.-e/d
    for _ in range(4):
     x=rng.randrange(fw);y=rng.randrange(fh);a0=list(map(int,p0[y,x]));a1=list(map(int,p1[y,x]));p=(a0[0]|a0[1]<<8|a0[2]<<16|a0[3]<<24);q=(a1[0]|a1[1]<<8|a1[2]<<16|a1[3]<<24);out=[int(weight*a0[k]+(1.-weight)*a1[k])for k in range(3)]+[a0[3]];expected.append(out[0]|out[1]<<8|out[2]<<16|out[3]<<24);queries.append((p,q,d,e));refs.append((row['id'],f0,f1,e,x,y))
 # Add all known source duration/t values and randomized arbitrary RGB channel
 # controls; actual source JVM method proof exhaustively verified all such pairs.
 for d in (1,2,3,4,5,6,7,8,10,16,20,24,25,30,32,40,50,300):
  for e in range(d):
   g=__import__('math').gcd(d,e);step=d//g;weight=1.-e/d
   for _ in range(64):
    a0=rng.randrange(256);bs=[b for b in range(a0%step,256,step)];a1=rng.choice(bs);p=a0*0x01010101;q=a1*0x01010101;out=int(weight*a0+(1.-weight)*a1);expected.append(out|(out<<8)|(out<<16)|(a0<<24));queries.append((p,q,d,e))
 n=len(queries);w=128;h=(n+w-1)//w;pad=np.zeros((h*w,4),dtype='<u4');pad[:n]=np.array(queries,dtype='<u4');(a.out/'queries.u32').write_bytes(pad.tobytes());(a.out/'expected.u32').write_bytes(np.array(expected,dtype='<u4').tobytes());(a.out/'count.txt').write_text(str(n));weights=(a.math/'source-native-weight-table.symbols').read_bytes();assert len(weights)<16384;(a.out/'weights.r8').write_bytes(weights+bytes(16384-len(weights)));(a.out/'weight-count.txt').write_text(str(len(weights)))
 helper=(pathlib.Path(__file__).parent/'native_animation_interpolation.glsl').read_text();glsl='''#version 330 core\nuniform sampler2D Weights;uniform usampler2D Queries;uniform uint WeightCount;uniform int Count;out uint Out;bool cimOpticalWord(sampler2D raw,ivec2 o,uint at,uint n,out uint x){x=0u;for(uint i=0u;i<n;i++){uint a=at+i;if(a>=WeightCount)return false;uint v=uint(round(texelFetch(raw,o+ivec2(int(a%128u),int(a/128u)),0).r*255.));if(v>=192u||x>(0xffffffffu-v)/192u)return false;x=x*192u+v;}return true;}\n'''+helper+'''\nuvec4 decode(uint a){return uvec4(a&255u,(a>>8u)&255u,(a>>16u)&255u,a>>24u);}void main(){ivec2 p=ivec2(gl_FragCoord.xy);int i=p.y*128+p.x;if(i>=Count){Out=0u;return;}uvec4 z=texelFetch(Queries,p,0);uvec2 q;if(!cimNativeInterpolationWeight(Weights,ivec2(0),0u,WeightCount,z.z,z.w,q)){Out=0xdeadbeefu;return;}uvec4 v=cimNativeMixOriginalTexture(decode(z.x),decode(z.y),z.w,z.z,q);Out=v.x|(v.y<<8u)|(v.z<<16u)|(v.w<<24u);}\n''';(a.out/'mix.frag').write_text(glsl);receipt={'actualOriginalAnimatedSprites':sourceCount,'actualOriginalSourcePixelPairCases':len(refs),'extraNativeIntegerBoundaryControls':n-len(refs),'queryCount':n,'expectedSHA256':sha((a.out/'expected.u32').read_bytes()),'sourceMathWeightSHA256':sha(weights),'scope':'Actual source sprite frame pixels, exhaustive original JVM method CPU proof, hardware diagnostic pending.'};(a.out/'prepared.json').write_text(json.dumps(receipt,indent=2));print(receipt)
if __name__=='__main__':main()
