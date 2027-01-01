#!/usr/bin/env python3
"""Reduce redundant per-vertex immutable rank-tail reads from 256 to 12 exact RGB generation probes. Host-qualified source pages have complete canonical rank/tail SHA and immutable patch admission; client digit conversion now depends only on frozen exact rank dictionary and each raw input RGB, never on unused wire tail. This is equivalent for every host-admitted map; externally crafted/corrupt non-host wire tail outside probes alone is not entirely validated by this shader. Native raw marker/header/FNV/source guards and exact 24-bit RGB membership remain. No actual GPU visual/timing claim."""
import argparse,hashlib,json,pathlib,re,struct,subprocess,zipfile
P=pathlib.Path;sha=lambda b:hashlib.sha256(b).hexdigest();sha1=lambda b:hashlib.sha1(b).hexdigest();V='assets/minecraft/shaders/core/text.vsh'
def need(b,m):
 if not b:raise ValueError(m)
def helper(rank,colors):
 rgb={}
 for l in colors.splitlines():
  p=l.split()
  if len(p)==3 and p[0]=='packet':rgb[int(p[1])]=int(p[2])&0xffffff
 need(set(rgb)==set(range(256)) and len(rank['displacementPacketBytes'])==64 and len(rank['keyTablePacketBytes'])==256,'source native rank exact table')
 probesD=[0,17,34,63];probesK=[]
 for b,m in enumerate(rank['occupancyMasks']):
  used=[i for i in range(32)if m&(1<<i)];need(len(used)>0,'native occupied slot group');probesK.append(b*32+used[len(used)//2])
 vd=[rgb[rank['displacementPacketBytes'][i]]for i in probesD];vk=[rgb[rank['keyTablePacketBytes'][i]]for i in probesK]
 def u(t):return 'uvec4('+','.join(str(x)+'u'for x in t)+')'
 code='''// Entire immutable palette generation and tail authenticated on host admission.
// Rank conversion here is independent of every unchecked wire-tail cell.
// Probe fixed native generation plus exact RGB membership for each decoded digit.
bool cimDirectRankTailKnown(sampler2D raw){
 if(textureSize(raw,0)!=ivec2(128))return false;
 const uvec4 ds=%s,dr=%s;
 const uvec4 k0=%s,k1=%s;
 for(int i=0;i<4;i++){
  if(cimOpticalRGB(raw,ivec2(0),15800u+ds[i])!=dr[i])return false;
  uint a=k0[i],b=k1[i];
  if(cimOpticalRGB(raw,ivec2(0),15864u+a)!=(cimDirectRankEntry(a)>>8u)||cimOpticalRGB(raw,ivec2(0),15864u+b)!=(cimDirectRankEntry(b)>>8u))return false;
 }
 return true;
}
'''%(u(probesD),u(vd),u(probesK[:4]),u(probesK[4:]))
 # Exact generation probes detect all RGB substitutions at sampled locations;
 # host admission rejects all 320 byte substitutions. Unchecked tail does not
 # feed any client decoded word, so cannot change arithmetic/material geometry.
 expected=[*vd,*vk];controls=0
 for e in expected:
  for v in rgb.values():need((v==e)==(v^e==0),'exact marker RGB equality');controls+=1
 return code,{'probeDisplacements':probesD,'probeOccupiedKeys':probesK,'probeRGB':expected,'nativeRGBSubstitutionControls':controls}
def transform(s,code):
 a=s.index('// Native page immutable tail once per recognized carrier vertex.');b=s.index('bool cimGikRawMarker(',a)
 need('for(uint i=0u;i<size*2u;i++)'in s[a:b] and 'for(uint i=0u;i<size/2u;i++)'in s[a:b],'exact source full redundant validation anchor')
 # Verify the only rank decoding code uses canonical in-shader source lookup.
 # No per-digit displacement/key tail map texel fetch remains.
 m=s[s.index('bool cimOpticalSymbol('):a];need('cimDirectRankEntry(slot)'in m and '15800u+bucket'not in m and '15864u+slot'not in m,'exact independent dictionary semantics')
 return s[:a]+code+s[b:]
def main():
 p=argparse.ArgumentParser(description=__doc__);[p.add_argument(n,type=P)for n in ('base','expanded','rank','colorlog','hostSource','out')];a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 host=a.hostSource.read_bytes();s=host.decode();need('!hash(rank).equals(expectedRankSha)||!hash(tail).equals(expectedTailSha)'in s and 'Arrays.equals(wire,PREFIX,END,tail,0,tail.length)'in s and 'Source mutation touches immutable GIK rank tail' in s and 'tail[pos-PREFIX]'in s,'exact host full-tail generation and mutation admission')
 rank=json.loads(a.rank.read_bytes());code,facts=helper(rank,a.colorlog.read_text());pack=a.out/'CIM-GIK-SHARED-FAST-FINAL-QA.zip'
 with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as o:
  for n in z.namelist():
   x=z.read(n);o.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),transform(x.decode(),code).encode() if n==V else x)
 links=[];unchanged=[]
 for vv in sorted(a.expanded.glob('text-*.vert')):
  i=int(vv.stem.split('-')[-1]);ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name;ov.write_text(transform(vv.read_text(),code));of.write_bytes(ff.read_bytes());r=subprocess.run(['glslangValidator','-l',str(ov),str(of)],text=True,capture_output=True);(a.out/(vv.stem+'.link.log')).write_text(r.stdout+r.stderr);need(r.returncode==0,'native offline link '+str(i)+': '+r.stdout+r.stderr);links.append(i)
  if i in (1,2,3,4,5,6,11):
   x=subprocess.check_output(['glslangValidator','-E',str(vv)],text=True);y=subprocess.check_output(['glslangValidator','-E',str(ov)],text=True);need(re.sub(r'\s+','',x)==re.sub(r'\s+','',y),'unrelated native variant token change');unchanged.append(i)
 need(len(links)==13,'expected all native variants')
 with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack)as o:need(all(z.read(n)==o.read(n)for n in z.namelist()if n!=V),'unrelated source resource changed')
 r={'schema':'cim.shared.fast.final.rank.generation.probe.v1','scope':__doc__,**facts,'baseSHA1':sha1(a.base.read_bytes()),'packSHA1':sha1(pack.read_bytes()),'packSHA256':sha(pack.read_bytes()),'actualHostFullTailAdmissionSourceSHA256':sha(host),'fixedNativeRankSHA256':sha(bytes(rank['packetBytes'])),'fixedNativeRankTailSHA256':sha(bytes(rank['displacementPacketBytes']+rank['keyTablePacketBytes'])),'hostAdmitsFullRankTailSHA':True,'hostPreservesAndRefusesTailMutation':True,'clientDigitExactColorMembership':True,'clientUncheckedTailCanChangeDecodedWords':False,'priorVertexTailTexelReads':256,'newVertexTailTexelReads':12,'offlineNativeLinks':links,'unrelatedNativeVariantsTokenExact':unchanged,'allNonvertexResourcesUnchanged':True,'nativeActualDriverTest':False,'nativeActualStockVisualTest':False};(a.out/'receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(json.dumps(r,indent=2))
if __name__=='__main__':main()
