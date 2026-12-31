#!/usr/bin/env python3
"""Compact GIK v2 source moving transport-mirror logical endpoint render pose,
using original source native phase input and GPU local interpolation.
No interpolated matrix, no posed vertices, no guessed live clock. Original
lit and material-only branches unaffected; exact fragment shaders unchanged.
"""
import argparse,hashlib,json,pathlib,re,subprocess,zipfile
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
VP='assets/minecraft/shaders/core/text.vsh';FP='assets/minecraft/shaders/core/text.fsh'
def need(b,m):
 if not b:raise ValueError(m)
def once(s,a,b):
 need(s.count(a)==1,'source anchor drift: '+a[:120]);return s.replace(a,b)
def main():
 a=argparse.ArgumentParser(description=__doc__)
 for name in ['stock','base','out']:a.add_argument(name,type=P)
 a=a.parse_args();o=a.out;o.mkdir(parents=True,exist_ok=True)
 pose=P(__file__).with_name('generic_native_scene_pose_mirror.glsl').read_text()
 with zipfile.ZipFile(a.stock)as stock,zipfile.ZipFile(a.base)as base:
  resources={n:base.read(n)for n in base.namelist()};v=resources[VP].decode();f=resources[FP].decode();old=v
  v=once(v,'bool cimGklBind(uint source[40],CimIndexedMesh mesh,out CimGkl g,out uint mask,out bool dynamicScene){',
    pose+'\nbool cimGklBind(uint source[40],CimIndexedMesh mesh,out CimGkl g,out uint mask,out bool dynamicScene,out uint rawPoseAt){')
  v=once(v,'(w[14]!=3u&&w[14]!=7u)||w[15]!=hash','(w[14]!=3u&&w[14]!=7u&&w[14]!=15u)||w[15]!=hash')
  v=once(v,'g=CimGkl(w[7],w[8],w[9],w[10],w[11],w[12]);mask=0u;dynamicScene=w[14]==7u;',
    'g=CimGkl(w[7],w[8],w[9],w[10],w[11],w[12]);mask=0u;dynamicScene=(w[14]&4u)!=0u;rawPoseAt=0u;')
  v=once(v,'if(!cimGklWord(rel,5u,n)||n>192u||w[13]!=rel+5u+10u*n)return false;',
    '''if(!cimGklWord(rel,5u,n)||n>192u)return false;
    uint end=rel+5u+10u*n;
    if((w[14]&8u)!=0u){rawPoseAt=end;end+=285u;}
    if(w[13]!=end)return false;''')
  v=once(v,'bool dynamicScene=false;float sourceFogStart=0.;','bool dynamicScene=false;uint rawPoseAt=0u;float sourceFogStart=0.;')
  v=once(v,'cimGklBind(w,h,lighting,visibleMask,dynamicScene)','cimGklBind(w,h,lighting,visibleMask,dynamicScene,rawPoseAt)')
  start=v.index('    ivec3 cell=ivec3(w[11]');end=v.index('    vec2 lo=vec2(1.e20)',start)
  rawAffine=v[start:end]
  need('mat3 m=mat3('in rawAffine and 'vec3 origin=vec3(cell)+sub+CameraOffset+translation;'in rawAffine,'original raw affine source branch')
  rawAffine=rawAffine.replace('mat3 m=mat3(','m=mat3(').replace('vec3 origin=vec3(cell)','origin=vec3(cell)')
  v=v[:start]+'''    vec3 origin;mat3 m;
    if(rawPoseAt!=0u){
        if(!cimGkpReadOriginalPose(rawPoseAt,w,origin,m))return;
    }else{
'''+rawAffine+'''    }
'''+v[end:]
  resources[VP]=v.encode()
  def expand(t,stack=()):
   def inc(m):
    n='assets/'+m[1]+'/shaders/include/'+m[2];need(n not in stack,'native include recursion')
    return expand((resources[n]if n in resources else stock.read(n)).decode(),stack+(n,))
   return re.sub(r'^\s*#include\s+<([^:>]+):([^>]+)>\s*$',inc,t,flags=re.M)
  ve,fe=expand(v),expand(f);oldve=expand(old)
  standard=[(),('IS_GUI',),('IS_SEE_THROUGH',),('IS_GRAYSCALE',),('OIT_ALPHA_ONLY',),('IS_GUI','IS_GRAYSCALE'),('IS_SEE_THROUGH','IS_GRAYSCALE'),('RENDERPEARL_DEPTH_IS_ZERO_TO_ONE',)]
  common=('OIT','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2','RENDERPEARL_DEPTH_IS_ZERO_TO_ONE','RENDERPEARL_EXPLICIT_DEPTH_INVARIANCE')
  variants=standard+[common+('OIT_ALPHA_ONLY','OIT_DEPTH_BOUNDS'),common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE'),common+('OIT_ACCUMULATE',),
                           common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE','OIT_ADDITIVE'),common+('OIT_ACCUMULATE','OIT_ADDITIVE')]
  def inject(t,defs):return t.replace('#version 330\n','#version 330\n'+''.join('#define '+d+(''if ' 'in d else ' 1')+'\n'for d in defs),1)
  preserved=[]
  for i,defs in enumerate(variants):
   vv=o/f'text-{i}.vert';ff=o/f'text-{i}.frag';vv.write_text(inject(ve,defs));ff.write_text(inject(fe,defs))
   p=subprocess.run(['glslangValidator','-l',str(vv),str(ff)],capture_output=True,text=True)
   (o/f'text-{i}.link.log').write_text(p.stdout+p.stderr);need(p.returncode==0,'native offline link '+str(i))
   if any(d in defs for d in ('IS_GUI','IS_SEE_THROUGH','IS_GRAYSCALE')):
    oldf=o/f'before-text-{i}.vert';oldf.write_text(inject(oldve,defs))
    a0=subprocess.check_output(['glslangValidator','-E',str(oldf)],text=True);a1=subprocess.check_output(['glslangValidator','-E',str(vv)],text=True)
    need(re.sub(r'\s+','',a0)==re.sub(r'\s+','',a1),'unrelated original shader pipeline changed');preserved.append(i)
  pack=o/'CIM-GENERIC-NATIVE-SCENE-POSE-MIRROR-QA.zip'
  with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as z:
   for n,b in sorted(resources.items()):z.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
  (o/'text.vsh').write_text(v);(o/'text.fsh').write_text(f)
  need(all(resources[n]==base.read(n)for n in resources if n!=VP),'source unrelated resources')
  r={'scope':__doc__,'packSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'packSHA256':sha(pack.read_bytes()),'basePackSHA256':sha(a.base.read_bytes()),
   'rawBinary64EndpointReceiptRequired':True,'exactGPUInputWordsPerEndpoint':16,'GKPSourcePoseWordCount':57,'GKLRawPoseFlag':15,
   'sameGeometryKernel':True,'exactOriginalFragmentShadersAndAllOtherResources':True,'identicalNonWorldVertexVariants':preserved,
   'offlineVariants':len(variants),'actualDriverOrStockVisual':False,'targetLiveClockAdmitted':False}
  (o/'stage-receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(r)
if __name__=='__main__':main()
