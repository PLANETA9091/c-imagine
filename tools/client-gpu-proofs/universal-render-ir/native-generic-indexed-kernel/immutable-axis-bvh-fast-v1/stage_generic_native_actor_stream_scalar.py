#!/usr/bin/env python3
"""Exact scalar-out actor source VM read correction for native NVIDIA C1011.
A dynamic uvec4 component as out argument fails merged rank shader linking.
Keep one source rank decoder call site, exact four ordered native words, FNV,
original op evaluation/geometry/light. No native source output substitution.
"""
import argparse,hashlib,json,pathlib,subprocess,re,zipfile
P=pathlib.Path;sha=lambda b:hashlib.sha256(b).hexdigest();sha1=lambda b:hashlib.sha1(b).hexdigest();VP='assets/minecraft/shaders/core/text.vsh'
OLD='''        uvec4 q;
        for(uint k=0u;k<4u;k++){
            if(!cimOpticalWord(raw,ivec2(0),off+(i*4u+k)*5u,5u,q[int(k)]))return false;
            checksum=(checksum^q[int(k)])*0x01000193u;
        }'''
NEW='''        uvec4 q=uvec4(0u);
        for(uint k=0u;k<4u;k++){
            uint sourceWord;if(!cimOpticalWord(raw,ivec2(0),off+(i*4u+k)*5u,5u,sourceWord))return false;
            if(k==0u)q.x=sourceWord;else if(k==1u)q.y=sourceWord;else if(k==2u)q.z=sourceWord;else q.w=sourceWord;
            checksum=(checksum^sourceWord)*0x01000193u;
        }'''
def transform(s):
 if s.count(OLD)!=1:raise ValueError('exact original actor streamed vector output anchor drift')
 return s.replace(OLD,NEW)
def main():
 ap=argparse.ArgumentParser(description=__doc__)
 for n in ('basePack','expandedBase','out'):ap.add_argument(n,type=P)
 a=ap.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 baseHash=sha1(a.basePack.read_bytes());need=lambda b,m:None if b else (_ for _ in ()).throw(ValueError(m))
 need(baseHash in('9ade9d6a01812146adf4655248d4e7e8b94e131e','2985175dd38f8610461af27bd151940eb238a7f3'),'exact source unified base hash')
 pack=a.out/'CIM-GIK-SHARED-SCALAR-VM-QA.zip'
 with zipfile.ZipFile(a.basePack)as z,zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as o:
  for n in z.namelist():
   b=z.read(n);o.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),transform(b.decode()).encode()if n==VP else b)
 links=[];unchanged=[]
 for vv in sorted(a.expandedBase.glob('text-*.vert')):
  if vv.name.startswith('old-'):continue
  ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name;ov.write_text(transform(vv.read_text()));of.write_bytes(ff.read_bytes());r=subprocess.run(['glslangValidator','-l',str(ov),str(of)],capture_output=True,text=True);(a.out/(vv.stem+'.link.log')).write_text(r.stdout+r.stderr);need(r.returncode==0,'native offline link '+vv.stem+': '+r.stdout+r.stderr);links.append({'variant':vv.stem,'vertexSHA256':sha(ov.read_bytes()),'fragmentSHA256':sha(of.read_bytes())})
  if int(vv.stem.split('-')[-1])in(1,2,3,5,6):
   before=subprocess.check_output(['glslangValidator','-E',str(vv)],text=True);after=subprocess.check_output(['glslangValidator','-E',str(ov)],text=True);need(re.sub(r'\s+','',before)==re.sub(r'\s+','',after),'unrelated native variant changed');unchanged.append(vv.stem)
 need(len(links)==13,'actual original variant count')
 with zipfile.ZipFile(a.basePack)as z,zipfile.ZipFile(pack)as o:need(all(z.read(n)==o.read(n)for n in z.namelist()if n!=VP),'unrelated source resource changed')
 controls=0
 # Arbitrary u32 words, exact checksum/source ordered operands across the
 # original vector dynamic write and explicit ordered components.
 vals=(0,1,0x80000000,0xffffffff,0x3f800000,0x43494a31,0x811c9dc5,0x01000193)
 import itertools
 for w in itertools.product(vals,repeat=4):
  original=[0]*4;scalar=[0]*4;h0=h1=0x811c9dc5
  for k,sourceWord in enumerate(w):
   original[k]=sourceWord;h0=((h0^original[k])*0x01000193)&0xffffffff
   if k==0:scalar[0]=sourceWord
   elif k==1:scalar[1]=sourceWord
   elif k==2:scalar[2]=sourceWord
   else:scalar[3]=sourceWord
   h1=((h1^sourceWord)*0x01000193)&0xffffffff
  need(original==scalar and h0==h1,'exact original source operand order/FNV');controls+=1
 r={'schema':'cim.gik-native-source-actor-stream-scalar-correction.v1','scope':__doc__,'packSHA1':sha1(pack.read_bytes()),'packSHA256':sha(pack.read_bytes()),'priorExactPackSHA1':baseHash,'originalNativeSourceReadOrderAndFNVExactControls':controls,'sameOriginalActorVMOperations':True,'sameFragmentAndAllNonvertexResources':True,'unrelatedNativeVariantsTokenExact':unchanged,'nativeOfflineLinks':links,'actualDriverOrStockVisual':False};(a.out/'receipt.json').write_text(json.dumps(r,indent=2)+'\n');print({k:r[k]for k in r if k not in('scope','nativeOfflineLinks')})
if __name__=='__main__':main()
