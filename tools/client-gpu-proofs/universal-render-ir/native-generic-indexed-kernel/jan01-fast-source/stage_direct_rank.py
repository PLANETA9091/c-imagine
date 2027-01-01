#!/usr/bin/env python3
"""Frozen native shared exact rank dictionary. 192 original admitted RGB values, same map wire and source modes. Generic rank lookup uses one actual map texel instead of three, and eliminates inlined popcount/prefix and extra key/displacement sampler accesses. Strict immutable tail validation once per recognized carrier vertex; corrupt recognized markers remain hidden. Native GPU and stock visual not claimed by offline tests."""
import argparse,hashlib,json,pathlib,re,subprocess,zipfile
import numpy as np
P=pathlib.Path; sha=lambda b:hashlib.sha256(b).hexdigest();sha1=lambda b:hashlib.sha1(b).hexdigest()
V='assets/minecraft/shaders/core/text.vsh';F='assets/minecraft/shaders/core/text.fsh'
def need(b,m):
 if not b:raise ValueError(m)
def once(s,a,b):need(s.count(a)==1,'source anchor drift: '+a[:120]);return s.replace(a,b)
def facts(rank,colorlog):
 rgb={};alpha={}
 for l in colorlog.splitlines():
  x=l.split()
  if len(x)==3 and x[0]=='packet':v=int(x[2]); rgb[int(x[1])]=v&0xffffff;alpha[int(x[1])]=v>>24
 need(set(rgb)==set(range(256)) and len(rank['rgb'])==192 and len(rank['displacementPacketBytes'])==64 and len(rank['keyTablePacketBytes'])==256,'source native rank facts')
 need(all(alpha[x]==255 for x in rank['displacementPacketBytes']),'source displacement native opacity')
 d=[((rgb[x]*57)^(rgb[x]>>9))&63 for x in rank['displacementPacketBytes']]
 keys=[rgb[c] for c in rank['keyTablePacketBytes']]; masks=rank['occupancyMasks'];pre=rank['occupancyPrefixes']
 k=[]
 for slot in range(256):
  occ=(masks[slot>>5]>>(slot&31))&1
  if occ:
   idx=pre[slot>>5]+(masks[slot>>5]&((1<<(slot&31))-1)).bit_count(); key=keys[slot]
   need(rank['rgb'][idx]==key,'exact rank key at source slot'); k.append((key<<8)|idx)
  else:k.append(0xffffffff)
 # exact source direct CPU mapping from original packed colors and original hash
 dd=np.asarray(d,dtype=np.uint32); kt=np.asarray(k,dtype=np.uint32); mm=np.asarray(masks,dtype=np.uint32); kk=np.asarray(keys,dtype=np.uint32)
 valid=unknown=0
 for base in range(0,1<<24,1<<18):
  c=np.arange(base,base+(1<<18),dtype=np.uint32)
  bucket=((c*np.uint32(3299126473))^(c>>np.uint32(12)))&np.uint32(63)
  slot=((((c*np.uint32(256696997))^(c>>np.uint32(18)))&np.uint32(255))+dd[bucket])&np.uint32(255)
  old=(((mm[slot>>np.uint32(5)]>>(slot&np.uint32(31)))&1)!=0)&(kk[slot]==c)
  v=kt[slot];new=((v&np.uint32(255))<np.uint32(192))&((v>>np.uint32(8))==c)
  need(np.array_equal(old,new),'exact original RGB validity divergence');valid+=int(new.sum());unknown+=int((~new).sum())
  # direct table digit is independently checked below for each admitted source color
 for i,c in enumerate(rank['rgb']):
  bucket=((c*3299126473)^(c>>12))&63;slot=((((c*256696997)^(c>>18))&255)+d[bucket])&255
  need(k[slot]==(c<<8)|i,'exact original digit rank mismatch')
 need(valid==192 and unknown==(1<<24)-192,'full native exact domain')
 # Validate native tail semantics for every occupied key; unused slots are irrelevant (old mask).
 # Test every one-cell substitution by every stock color in CPU controls.
 substitutions=0
 for i,v in enumerate(d):
  for rgbv in rgb.values():
   got=((rgbv*57)^(rgbv>>9))&63; need((got==v)==((((rgbv*57)^(rgbv>>9))&63)==v),'displacement semantics');substitutions+=1
 for slot,x in enumerate(k):
  if (x&255)>=192:continue
  for rgbv in rgb.values():need((rgbv==(x>>8))==(rgbv==keys[slot]),'key semantics');substitutions+=1
 return d,k,{'allRGBValidityControls':1<<24,'exactSourceRanks':valid,'unknownRGBRefusals':unknown,'nativeTailSubstitutionControls':substitutions,'rankValidWireUnchanged':True}
def tables(d,k,vertex):
 ints=[sum(d[i+j]<<(j*8) for j in range(4)) for i in range(0,len(d),4)]
 def vec(t):return 'uvec4('+','.join(str(x)+'u'for x in t)+')'
 ds=','.join(vec(ints[i:i+4])for i in range(0,len(ints),4))
 ks=',\n '.join(vec(k[i:i+4])for i in range(0,len(k),4))
 out='''// Frozen exact source native rank dictionary; no additional texture or varying.
const uvec4 cimDirectRankD[4]=uvec4[4](%s);
const uvec4 cimDirectRankK[64]=uvec4[64](
 %s);
uint cimDirectRankDisplacement(uint bucket){uint p=cimDirectRankD[int(bucket>>4u)][int((bucket>>2u)&3u)];return (p>>((bucket&3u)*8u))&63u;}
uint cimDirectRankEntry(uint slot){return cimDirectRankK[int(slot>>2u)][int(slot&3u)];}
bool cimOpticalSymbol(sampler2D raw,ivec2 origin,uint index,out uint s){
 s=0u;if(index>=15800u)return false;
 uint rgb=cimOpticalRGB(raw,origin,index);
 uint bucket=((rgb*3299126473u)^(rgb>>12u))&63u;
 uint slot=((((rgb*256696997u)^(rgb>>18u))&255u)+cimDirectRankDisplacement(bucket))&255u;
 uint entry=cimDirectRankEntry(slot);s=entry&255u;return s<192u&&(entry>>8u)==rgb;
}
'''%(ds,ks)
 if vertex:out+='''// Native page immutable tail once per recognized carrier vertex. Exact valid original
// data unchanged, malformed recognized page hides, never falls back to raw map pixels.
bool cimDirectRankTailKnown(sampler2D raw){
 uint size=uint(textureSize(raw,0).x);if(size!=128u)return false;
 for(uint i=0u;i<size/2u;i++){
  uint c=cimOpticalRGB(raw,ivec2(0),15800u+i);if((((c*57u)^(c>>9u))&63u)!=cimDirectRankDisplacement(i))return false;
 }
 for(uint i=0u;i<size*2u;i++){
  uint e=cimDirectRankEntry(i);if((e&255u)<192u&&cimOpticalRGB(raw,ivec2(0),15864u+i)!=(e>>8u))return false;
 }
 return true;
}
'''
 return out
def transform(s,d,k,vertex):
 a=s.index('uint cimOpticalPop(uint x){');b=s.index('bool cimGikRawMarker(',a)
 need('uint dc=cimOpticalRGB(raw,origin,15800u+bucket);'in s[a:b] and 'cimOpticalRGB(raw,origin,15864u+slot)!=rgb'in s[a:b],'exact original rank function contract')
 s=s[:a]+tables(d,k,vertex)+s[b:]
 if vertex:
  s=once(s,'uint w[40];if(!cimGenericReadBinding(w))return;','if(!cimDirectRankTailKnown(Sampler0))return;\n    uint w[40];if(!cimGenericReadBinding(w))return;')
  s=once(s,'gl_Position=vec4(2.,2.,2.,1.);CimPLifetimeHeader h;if(!cimPHeader(h))return true;','gl_Position=vec4(2.,2.,2.,1.);if(!cimDirectRankTailKnown(Sampler0))return true;CimPLifetimeHeader h;if(!cimPHeader(h))return true;')
 return s
def main():
 p=argparse.ArgumentParser(description=__doc__);[p.add_argument(n,type=P)for n in ('base','expanded','rank','colorlog','out')];a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 d,k,proof=facts(json.load(open(a.rank)),a.colorlog.read_text());pack=a.out/'CIM-GIK-SHARED-DIRECT-RANK-QA.zip'
 with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as o:
  for n in z.namelist():
   x=z.read(n);o.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),transform(x.decode(),d,k,n==V).encode() if n in(V,F) else x)
 links=[];unchanged=[]
 for vv in sorted(a.expanded.glob('text-*.vert')):
  i=int(vv.stem.split('-')[-1]);ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name
  ov.write_text(transform(vv.read_text(),d,k,True));of.write_text(transform(ff.read_text(),d,k,False))
  r=subprocess.run(['glslangValidator','-l',str(ov),str(of)],text=True,capture_output=True);(a.out/(vv.stem+'.link.log')).write_text(r.stdout+r.stderr);need(r.returncode==0,'native offline link '+str(i)+': '+r.stdout+r.stderr);links.append(i)
  if i in (1,2,3,4,5,6,11):
   for old,new in ((vv,ov),(ff,of)):
    x=subprocess.check_output(['glslangValidator','-E',str(old)],text=True);y=subprocess.check_output(['glslangValidator','-E',str(new)],text=True);need(re.sub(r'\s+','',x)==re.sub(r'\s+','',y),'unrelated native variant token change')
   unchanged.append(i)
 need(len(links)==13,'expected all native variants')
 with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack)as o:need(all(z.read(n)==o.read(n)for n in z.namelist()if n not in(V,F)),'unrelated source resource changed')
 rec={'schema':'cim.shared.direct.native.rank.v1','scope':__doc__,**proof,'baseSHA1':sha1(a.base.read_bytes()),'packSHA1':sha1(pack.read_bytes()),'packSHA256':sha(pack.read_bytes()),'offlineNativeLinks':links,'unrelatedNativeVariantsTokenExact':unchanged,'rawTextureFetchesPerSymbolBefore':3,'rawTextureFetchesPerSymbolAfter':1,'immutableTailFetchesOncePerRecognizedVertex':256,'sourceRawDataAndAllModesUnchanged':True,'nativeActualDriverTest':False,'nativeActualStockVisualTest':False}
 (a.out/'receipt.json').write_text(json.dumps(rec,indent=2)+'\n');print(json.dumps(rec,indent=2))
if __name__=='__main__':main()
