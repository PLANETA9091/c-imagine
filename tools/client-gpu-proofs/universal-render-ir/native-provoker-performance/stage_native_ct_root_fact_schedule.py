#!/usr/bin/env python3
"""One native source CT root fact decoder + exact relation read schedule.
Source phase order remains center, optional crop material/air, six neighbors,
and original face/tile programs. No floating-point changes."""
import argparse,pathlib,re,hashlib,zipfile,subprocess,json
P=pathlib.Path;V='assets/minecraft/shaders/core/text.vsh'
def need(x,m):
    if not x:raise ValueError(m)
def once(s,old,new):
    need(s.count(old)==1,'source anchor '+old[:60]);return s.replace(old,new)
def rewrite(s):
    start=s.index('bool cimCtlAt(');end=s.index('ivec3 cimCtlDir(',start)
    need(s.count('cimCtlAt(')==3,'original CT root and neighbor fact sites')
    s=s[:start]+s[end:]
    start=s.index(' ivec3 center=ivec3(w[11],w[12],w[13]);CimCtl ctx;CimCtlFact rawCenter,material;')
    end=s.index('\n if(crop){uint f=(rawCenter.copycat',start)
    old=s[start:end]
    need(old.count('cimCtlAt(')==2 and old.count('cimCtlFactIndex(')==2 and old.count('cimOpticalWord(')==3,'original raw CT fact sites')
    new=''' ivec3 center=ivec3(w[11],w[12],w[13]);CimCtl ctx;
 CimCtlFact rawCenter=CimCtlFact(0u,0u,0u,0u,0u,0u,0u,0u,0u),material=rawCenter;
 if(!cimCtlOpen(Sampler0,ivec2(0),factBase,factSymbols,halo,lut,end,center,rootState,ctx))return false;
 bool shifted=true;uint materialIndex=0u,airIndex=0u,n=0u,visible=0u;
 // Exact original raw source fetch phases. The variable sequence length
 // preserves one source fact decoder site instead of cloning it for center,
 // native copycat material/air references, and raw adjacent cells.
 uint limit=crop?9u:7u;
 for(uint step=0u;step<limit;step++){
  uint phase=step==0u?0u:crop?step:step+2u;
  uint index;
  if(phase==1u){if(!cimCtlMaterialIndex(Sampler0,ivec2(0),ctx,center,materialIndex))return false;index=materialIndex;}
  else if(phase==2u){airIndex=a[18]>>8u;index=airIndex;}
  else{
   if(phase==3u){if(!cimOpticalWord(Sampler0,ivec2(0),faceRelation,5u,n)||n==0u||n>125u||lut!=faceRelation+5u+10u*n)return false;}
   ivec3 pos=phase==0u?center:center+cimCtlDir(phase-3u),q=pos-ctx.cellOrigin;
   if(any(lessThan(q,ivec3(0)))||any(greaterThan(q,ivec3(4)))||!cimOpticalWord(Sampler0,ivec2(0),ctx.halo+uint(q.x+5*q.z+25*q.y),1u,index)||index==191u)return false;
  }
  CimCtlFact fact;if(!cimCtlFactIndex(Sampler0,ivec2(0),ctx,index,fact))return false;
  if(phase==0u){
   rawCenter=fact;if(rawCenter.state!=w[36])return false;material=rawCenter;
   if(!crop){uvec2 seed;bool chosen;uint ordinal;if(!cimGikCTPositionSeedAdjusted(center,a[7],seed)||!cimGikCTSourceCandidate(Sampler0,ivec2(0),a[8],a[9],w[36],a[5],a[6],seed,chosen,ordinal)||!chosen)return false;}
  }else if(phase==1u){
   material=fact;if(material.state!=a[5]&&material.state!=a[6])return false;shifted=material.state==a[5];drawMode=shifted?4u:8u;
   if((rawCenter.copycat&3u)!=(a[18]&255u)||((rawCenter.copycat>>2u)&7u)>5u)return false;
  }else if(phase==2u){if(fact.state!=a[7])return false;}
  else{
   uint d=phase-3u,s=fact.state,flags=0u,foundAt=0u;bool found=false;
   // Same first matching raw relation key, then its immediately following
   // flags; unknown or malformed source rows still refuse.
   for(uint j=0u;j<=n;j++){
    if(!found&&j==n)break;
    uint at=found?foundAt+5u:faceRelation+5u+10u*j,v;
    if(!cimOpticalWord(Sampler0,ivec2(0),at,5u,v))return false;
    if(found){flags=v;if(flags>=4096u)return false;break;}
    if(v==s){found=true;foundAt=at;}
   }
   if(!found||(flags&(1u<<(d+6u)))==0u)return false;visible|=flags&(1u<<d);
  }
 }'''
    s=s[:start]+new+s[end:]
    s=once(s,''' tile=0u;if(type>=8u)return false;uint at=p.typeBase+5u*type,r,g,off;
 if(!cimCtlWord(t,o,at,p.end,0u,2u,r)||r!=req||!cimCtlWord(t,o,at,p.end,2u,1u,g)||g==0u||g>8u||!cimCtlWord(t,o,at,p.end,3u,2u,off))return false;''',''' tile=0u;if(type>=8u)return false;uint at=p.typeBase+5u*type,raw;
 // Original req <=255, so every potentially admitted 5-symbol row fits
 // a uint32. Larger malformed grouped values refuse before source lookup.
 if(req>255u||!cimCtlWord(t,o,at,p.end,0u,5u,raw))return false;
 uint r=raw/7077888u,g=(raw/36864u)%192u,off=raw%36864u;
 if(r!=req||g==0u||g>8u)return false;''')
    return s
def tokens(s):
    return re.sub(r'\s+','',re.sub(r'//[^\n]*','',re.sub(r'/\*.*?\*/','',s,flags=re.S)))
def main():
    p=argparse.ArgumentParser(description=__doc__)
    for n in ('base','expanded','out'):p.add_argument(n,type=P)
    a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False);pack=a.out/'CIM-GIK-RANK-ORIGINAL-VOXY-QA.zip'
    with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack,'w')as w:
        for i in z.infolist():
            b=z.read(i);w.writestr(i,rewrite(b.decode()).encode() if i.filename==V else b)
    links=[];unchanged=[]
    for vv in sorted(a.expanded.glob('text-*.vert')):
        ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name;i=int(vv.stem.split('-')[-1])
        ov.write_text(rewrite(vv.read_text()));of.write_bytes(ff.read_bytes())
        x=subprocess.run(['glslangValidator','-l',str(ov),str(of)],text=True,capture_output=True)
        (a.out/(vv.stem+'.link.log')).write_text(x.stdout+x.stderr);need(x.returncode==0,'native offline link '+str(i));links.append(i)
        if i in (1,2,3,4,5,6,11,12):
            need(tokens(subprocess.check_output(['glslangValidator','-E',str(vv)],text=True))==tokens(subprocess.check_output(['glslangValidator','-E',str(ov)],text=True)),'unaffected variant changed');unchanged.append(i)
    with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack)as w:
        need([n for n in z.namelist()if z.read(n)!=w.read(n)]==[V],'unrelated entry change')
    report={'schema':'cim.native-source-ct-root-fact-schedule.v1','baseSHA1':hashlib.sha1(a.base.read_bytes()).hexdigest(),'packSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'packSHA256':hashlib.sha256(pack.read_bytes()).hexdigest(),'offlineNativeLinks':sorted(links),'unrelatedNativeVariantsTokenExact':sorted(unchanged),'nativeRootFactDecoderCallsitesBefore':4,'nativeRootFactDecoderCallsitesAfter':1,'originalF32ArithmeticUnchanged':True,'actualNativeDriverVisualAndLinkTimingQualified':False}
    (a.out/'receipt.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report))
if __name__=='__main__':main()
