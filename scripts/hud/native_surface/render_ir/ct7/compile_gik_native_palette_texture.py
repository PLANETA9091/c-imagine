#!/usr/bin/env python3
"""Lossless GIK optical transport palette rank ABI.
Eliminate large dynamically indexed GLSL constant arrays from every raw digit
read. The actual native RGB key/displacement tables live in reserved immutable
raw map texels. No geometry/material/source state words change.
"""
import argparse,json,pathlib,re,hashlib,zipfile,subprocess
import numpy as np
P=pathlib.Path
MASK=0xffffffff
BASE=192
DISP_AT=15800
KEY_AT=15864
LUT_END=16120
def sha(x):return hashlib.sha256(x).hexdigest()
def load(p):return json.loads(p.read_bytes())
def find_table(s,name,n):
 m=re.search(r'const uint '+name+r'\['+str(n)+r'\]=uint\['+str(n)+r'\]\(([^;]+)\);',s);assert m
 vals=[int(x)for x in re.findall(r'(\d+)u',m.group(1))];assert len(vals)==n;return vals
def old_slot(rgb,disp):
 b=((rgb*3299126473)^(rgb>>12))&63;d=disp[b]
 if d>=256:return None
 return ((((rgb*256696997)^(rgb>>18))&255)+d)&255
def code(rgb,m,shift):return ((rgb*m)^(rgb>>shift))&63
def digits(v,n):
 out=[0]*n
 for k in range(n-1,-1,-1):out[k]=v%BASE;v//=BASE
 assert v==0;return out
def make(palette,source):
 rgb=palette['rgb'];packet=palette['packetBytes'];assert len(rgb)==len(packet)==BASE
 disp=find_table(source,'CIM_PAL_DISP',64);table=find_table(source,'CIM_PAL_TABLE',256)
 order=[]
 for slot,e in enumerate(table):
  if e>>24:
   orig=(e>>24)-1;assert rgb[orig]==e&0xffffff and old_slot(rgb[orig],disp)==slot;order.append(orig)
 assert len(order)==BASE and len(set(order))==BASE
 # Native raw RGB displacement is encoded by a tiny arithmetic map with exactly
 # one representative original map packet per six-bit datum. No recursive decode.
 dm=None
 for shift in range(6,24):
  for m in range(1,256,2):
   rep={}
   for i,c in enumerate(rgb):rep.setdefault(code(c,m,shift),i)
   if len(rep)==64:dm=(m,shift,rep);break
  if dm:break
 assert dm is not None
 m,shift,rep=dm
 nativeDisp=[packet[rep[d if d<64 else 0]]for d in disp]
 nativeKeys=[packet[(e>>24)-1]if e>>24 else packet[order[0]]for e in table]
 masks=[];prefix=[];n=0
 for block in range(8):
  prefix.append(n);v=sum(1<<j for j in range(32)if table[block*32+j]>>24);masks.append(v);n+=v.bit_count()
 assert n==BASE
 newRGB=[rgb[i]for i in order];newPacket=[packet[i]for i in order]
 return {'sourceOriginalPaletteSHA256':sha(json.dumps(palette,sort_keys=True,separators=(',',':')).encode()),'symbolBase':BASE,'rgb':newRGB,'packetBytes':newPacket,'displacementAt':DISP_AT,'keyTableAt':KEY_AT,'tableEnd':LUT_END,'displacementMultiplier':m,'displacementShift':shift,'displacementPacketBytes':nativeDisp,'keyTablePacketBytes':nativeKeys,'occupancyMasks':masks,'occupancyPrefixes':prefix,'originalPalettePermutation':order}
def verify(p,original):
 rawToRGB=dict(zip(original['packetBytes'],original['rgb']))
 d=[code(rawToRGB[x],p['displacementMultiplier'],p['displacementShift'])for x in p['displacementPacketBytes']]
 keys=np.array([rawToRGB[x]for x in p['keyTablePacketBytes']],dtype=np.uint32)
 masks=np.array(p['occupancyMasks'],dtype=np.uint32);rank={x:i for i,x in enumerate(p['rgb'])}
 # Exact exhaustive 24-bit native key rejection, chunked small memory.
 passed=0
 for start in range(0,1<<24,1<<18):
  rgb=np.arange(start,min(start+(1<<18),1<<24),dtype=np.uint32)
  bi=((rgb*np.uint32(3299126473))^(rgb>>np.uint32(12)))&np.uint32(63)
  slot=((((rgb*np.uint32(256696997))^(rgb>>np.uint32(18)))&np.uint32(255))+np.asarray(d,dtype=np.uint32)[bi])&np.uint32(255)
  ok=(keys[slot]==rgb)&(((masks[slot>>5]>>(slot&31))&1)!=0)
  for c,s in zip(rgb[ok].tolist(),slot[ok].tolist()):
   block=s>>5;got=p['occupancyPrefixes'][block]+(p['occupancyMasks'][block]&((1<<(s&31))-1)).bit_count()
   assert rank[c]==got;passed+=1
 assert passed==BASE
 return {'exhaustiveNativeRGBControls':1<<24,'exactValidPaletteSymbols':passed,'unknownRGBRejected':(1<<24)-passed,'sourceBase192DigitValuesPreserved':True}
def glsl(p):
 m=p['displacementMultiplier'];sh=p['displacementShift'];mk=p['occupancyMasks'];pre=p['occupancyPrefixes']
 u=lambda xs:','.join(str(x)+'u'for x in xs)
 marker=[p['rgb'][i]for i in digits(0x43494a31,5)+digits(0x4349474b,5)]
 out=f'''// Generic native optical rank ABI: immutable original RGB key table in same map.
uint cimOpticalRGB(sampler2D raw,ivec2 origin,uint index){{
 uvec3 b=uvec3(round(texelFetch(raw,origin+ivec2(int(index&127u),int(index>>7u)),0).rgb*255.));
 return (b.x<<16u)|(b.y<<8u)|b.z;
}}
uint cimOpticalPop(uint x){{x-=((x>>1u)&0x55555555u);x=(x&0x33333333u)+((x>>2u)&0x33333333u);x=(x+(x>>4u))&0x0f0f0f0fu;return (x*0x01010101u)>>24u;}}
bool cimOpticalSymbol(sampler2D raw,ivec2 origin,uint index,out uint s){{
 s=0u;if(index>=15800u)return false;
 uint rgb=cimOpticalRGB(raw,origin,index);
 uint bucket=((rgb*3299126473u)^(rgb>>12u))&63u;
 uint dc=cimOpticalRGB(raw,origin,{DISP_AT}u+bucket);
 uint d=((dc*{m}u)^(dc>>{sh}u))&63u;
 uint slot=((((rgb*256696997u)^(rgb>>18u))&255u)+d)&255u;
 uint b=slot>>5u,k=slot&31u;
 const uvec4 maskLo=uvec4({u(mk[:4])}),maskHi=uvec4({u(mk[4:])});
 const uvec4 prefixLo=uvec4({u(pre[:4])}),prefixHi=uvec4({u(pre[4:])});
 uint occ=b<4u?maskLo[int(b)]:maskHi[int(b-4u)];
 if((occ&(1u<<k))==0u||cimOpticalRGB(raw,origin,{KEY_AT}u+slot)!=rgb)return false;
 s=(b<4u?prefixLo[int(b)]:prefixHi[int(b-4u)])+cimOpticalPop(occ&((1u<<k)-1u));return s<192u;
}}
'''
 out+='bool cimGikRawMarker(sampler2D raw){return '+ '&&\n'.join(f'cimOpticalRGB(raw,ivec2(0),{i if i<5 else 15600+i-5}u)=={v}u'for i,v in enumerate(marker))+';}\n'
 return out
def patch(s,g,vertex):
 a=s.index('const uint CIM_PAL_DISP[64]');b=s.index('bool cimOpticalWord(',a);s=s[:a]+g+s[b:]
 if vertex:
  old='''uint marker,bindingMarker;
    if(textureSize(Sampler0,0)==ivec2(128)&&cimOpticalWord(Sampler0,ivec2(0),0u,5u,marker)&&marker==0x43494a31u&&
       cimOpticalWord(Sampler0,ivec2(0),15600u,5u,bindingMarker)&&bindingMarker==0x4349474bu){'''
  assert s.count(old)==1;s=s.replace(old,'if(textureSize(Sampler0,0)==ivec2(128)&&cimGikRawMarker(Sampler0)){')
 return s
def transcode(b,old,new):
 inv={v:i for i,v in enumerate(old['packetBytes'])};symbols=bytes(inv[x]for x in b);assert len(symbols)==16384 and not any(symbols[15800:])
 q=bytearray(new['packetBytes'][x]for x in symbols)
 q[DISP_AT:KEY_AT]=bytes(new['displacementPacketBytes']);q[KEY_AT:LUT_END]=bytes(new['keyTablePacketBytes'])
 iv={v:i for i,v in enumerate(new['packetBytes'])};assert bytes(iv[x]for x in q[:15800])==symbols[:15800]
 return bytes(q)
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('--parent',type=P,required=True);a.add_argument('--palette',type=P,required=True);a.add_argument('--pages',type=P,required=True);a.add_argument('--out',type=P,required=True);p=a.parse_args()
 p.out.mkdir(exist_ok=False);source=(p.parent/'text.vsh').read_text();old=load(p.palette);new=make(old,source);proof=verify(new,old)
 (p.out/'rank-palette.json').write_text(json.dumps(new,separators=(',',':')));g=glsl(new);(p.out/'native_rank_palette.glsl').write_text(g)
 links=[]
 for v in [p.parent/'text.vsh',*sorted(p.parent.glob('text-*.vert'))]:
  f=p.parent/'text.fsh'if v.suffix=='.vsh'else v.with_suffix('.frag');sv=v.read_text();sf=f.read_text()
  if 'const uint CIM_PAL_DISP[64]'in sv:sv,sf=patch(sv,g,True),patch(sf,g,False)
  (p.out/v.name).write_text(sv);(p.out/f.name).write_text(sf)
  if v.suffix=='.vert':
   rr=subprocess.run(['glslangValidator','-l',str(p.out/v.name),str(p.out/f.name)],capture_output=True,text=True);(p.out/(v.stem+'.link.log')).write_text(rr.stdout+rr.stderr);links.append({'variant':v.stem,'link':rr.returncode,'vertexSHA256':sha(sv.encode()),'fragmentSHA256':sha(sf.encode())})
 pack=p.out/'CIM-GIK4-RANK-PALETTE-QA.zip';srcPack=next(p.parent.glob('*.zip'))
 with zipfile.ZipFile(srcPack)as z,zipfile.ZipFile(pack,'w',compression=zipfile.ZIP_DEFLATED)as o:
  for name in z.namelist():
   if name=='assets/minecraft/shaders/core/text.vsh':data=(p.out/'text.vsh').read_bytes()
   elif name=='assets/minecraft/shaders/core/text.fsh':data=(p.out/'text.fsh').read_bytes()
   else:data=z.read(name)
   o.writestr(name,data)
 pageOut=p.out/'pages';pageOut.mkdir();receipt=load(p.pages/'receipt.json')
 for row in receipt['sourceCandidateRows']:
  name=row['nativeMapFile'];orig=(p.pages/name).read_bytes();assert sha(orig)==row['sha256'];b=transcode(orig,old,new);(pageOut/name).write_bytes(b);row['originalNativeMapSHA256']=row['sha256'];row['sha256']=sha(b);row['sourceOpticalWordsUnchanged']=True
 (pageOut/'receipt.json').write_text(json.dumps(receipt,indent=2))
 proof.update({'exactPackSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'sourceNativeMapPages':len(receipt['sourceCandidateRows']),'sourceOpticalPayloadPrefixExact':15800,'sourceNoCurrentSelectedOutputTransported':True,'actualNativeDriverLinkExecuted':False,'offlineLinks':links})
 (p.out/'proof.json').write_text(json.dumps(proof,indent=2));print({k:v for k,v in proof.items()if k!='offlineLinks'})
 return int(any(x['link']for x in links))
if __name__=='__main__':raise SystemExit(main())
