#!/usr/bin/env python3
"""Apply compact source actor VM to exact existing GIK kernel. Source-only."""
import argparse,pathlib,re,hashlib,zipfile,json,subprocess
p=argparse.ArgumentParser();p.add_argument('base',type=pathlib.Path);p.add_argument('original_streamed',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
def sha(b):return hashlib.sha256(b).hexdigest()
def once(s,x,y):assert s.count(x)==1,x[:100];return s.replace(x,y)
s=a.original_streamed.read_text();f={};pat=re.compile(r'(?m)^\s*(?:bool|float|uint|int|void|[biu]?vec[234]|mat[234])\s+(cim\w+)\s*\([^;{}]*?\)\s*\{')
for m in pat.finditer(s):
 i=m.end(); n=1
 while n:n+=int(s[i]=='{')-int(s[i]=='}');i+=1
 f[m.group(1)]=(m.start(),s[m.start():i])
seen=set();todo=['cimNativeEntityEvaluateRawPose','cimNativeEntityRawState','cimEntityNativeLocalTransform','cimEntityNativeWrapperPose','cimEntityNativeConcatPart']
while todo:
 x=todo.pop()
 if x in seen or x=='cimOpticalWord':continue
 seen.add(x);assert x in f,x;todo += [n for n in re.findall(r'\b(cim\w+)\s*\(',f[x][1]) if n not in seen]
# Only exact original reached helper bodies; no previous giant per-feature shader branches.
parts=[]
for x in sorted(seen,key=lambda k:f[k][0]):
 t=f[x][1]
 if x=='cimNativeEntityRawState':t=once(t,'raw,160u+i*5u','raw,h.state+i*5u')
 parts.append(t)
# Minimal exact source data reader structure used by reached original VM functions.
struct='struct CimNativeEntityPage {uint parts,rest,pose,poseCount,poseFNV,scalar,scalarCount,scalarFNV,scalarResult,state;uvec4 life;};\n'
idx=next(i for i,t in enumerate(parts)if 'bool cimNativeEntityWord(' in t);parts.insert(idx,struct)
helper='\n'.join(parts)+'\n'+pathlib.Path(__file__).with_name('gik_original_actor_binding.glsl').read_text()
# Keep old mode1 exact and source ordinary fallback unchanged. No fragment change.
def transform(v):
 v=once(v,'bool cimGenericReadBinding(out uint w[40]){',helper+'\nbool cimGenericReadBinding(out uint w[40]){')
 v=once(v,'return w[0]==0x4349474bu&&w[1]==1u&&w[39]==hash&&w[38]==0u;','return w[0]==0x4349474bu&&w[39]==hash&&((w[1]==1u&&w[38]==0u)||(w[1]==3u&&w[38]==10000u));')
 v=once(v,'if(w[33]!=1u||w[34]!=1u','if((w[33]!=1u&&w[33]!=3u)||w[34]!=1u')
 x='    ivec3 cell=ivec3(w[11],w[12],w[13])-CameraBlockPos;';y='    vec3 origin=vec3(cell)+sub+CameraOffset+translation;';i=v.index(x);j=v.index(y,i)+len(y);old=v[i:j];old=old.replace('mat3 m=mat3(','m=mat3(').replace('vec3 origin=vec3(cell)','origin=vec3(cell)')
 v=v[:i]+'''    mat3 m;vec3 origin;
    if(w[33]==3u){if(!cimGenericActorTransform(w,h.end,m,origin))return;}
    else{if(w[1]!=1u)return;
'''+old+'\n    }'+v[j:]
 return v
VP='assets/minecraft/shaders/core/text.vsh';base=a.base/'CIM-GENERIC-NATIVE-INDEXED-KERNEL-QA.zip';out=a.out/'CIM-GIK-ORIGINAL-ACTOR-QA.zip'
with zipfile.ZipFile(base)as z,zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)as o:
 for n in z.namelist():
  b=z.read(n);o.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),transform(b.decode()).encode()if n==VP else b)
links=[]
for vv in sorted(a.base.glob('text-*.vert')):
 ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name;ov.write_text(transform(vv.read_text()));of.write_bytes(ff.read_bytes());r=subprocess.run(['glslangValidator','-l',str(ov),str(of)],capture_output=True,text=True);(a.out/(vv.stem+'.link.log')).write_text(r.stdout+r.stderr);assert r.returncode==0,(vv,r.stdout,r.stderr);links.append(vv.stem)
receipt={'schema':'cim.gik-original-actor-kernel-source.v1','packSHA1':hashlib.sha1(out.read_bytes()).hexdigest(),'packSHA256':sha(out.read_bytes()),'basePackSHA256':sha(base.read_bytes()),'originalStreamedSourceSHA256':sha(s.encode()),'exactReachedNativeHelpers':sorted(seen),'allLinked':links,'fragmentByteIdentical':True,'targetNativeGraphics':False,'runtimeVisualAdmission':False,'sourceLightingAdmission':False,'sourcePolicy':'CIGA actual source held partial and original raw SSA evaluated on client, mode3 material only'};(a.out/'receipt.json').write_text(json.dumps(receipt,indent=2));print(json.dumps(receipt,indent=2))
