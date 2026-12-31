#!/usr/bin/env python3
"""Compose generic source crop/material root mode8 into existing shared GIK
source. Preserve original direct CT source path, other actor/lit modes and
single geometric intersection. No selected source crop geometry/material sent.
"""
import argparse,hashlib,json,re,subprocess,zipfile
from pathlib import Path
P=Path;HERE=P(__file__).parent
sha=lambda x:hashlib.sha256(x).hexdigest()
def patch(s,old,new):
 if s.count(old)!=1:raise ValueError('incompatible source anchor '+old[:100])
 return s.replace(old,new,1)
def vertex(s):
 s=patch(s,' ivec3 cellOrigin;\n};\nstruct CimCtlFact',' uvec4 cropFilter;ivec3 cellOrigin;\n};\nstruct CimCtlFact')
 s=patch(s,'end,0u,0u,0u,center-ivec3(2));','end,0u,0u,0u,uvec4(0u),center-ivec3(2));')
 s=patch(s,'uint cimCtlKey(CimCtl p,ivec3 cell){',(HERE/'gik_ct_crop_filter.glsl').read_text()+'\nuint cimCtlKey(CimCtl p,ivec3 cell){')
 s=patch(s,'if(!cimCtlFactIndex(t,o,p,i,q))return false;fetch=false;', 'if(!cimCtlFactIndex(t,o,p,i,q))return false;if(!directIndex&&p.cropFilter.x!=0u&&!cimCropFilterAllow(p,requested,q)){matIndex=p.cropFilter.w;directIndex=true;continue;}fetch=false;')
 s=patch(s,'b=q;if(!cimCtlAppearanceGate(pos,b,center,a,face,material))return false;', 'b=q;CimCtlFact gate=a;if(p.cropFilter.x!=0u){gate.blockType=p.cropFilter.y;gate.copycat=p.cropFilter.x;}if(!cimCtlAppearanceGate(pos,b,center,gate,face,material))return false;')
 s=patch(s,'uint rootBase,ivec3 center,uint state,uint visibility,out uvec2 tokens){','uint rootBase,ivec3 center,CimCtlFact a,uint state,uint visibility,out uvec2 tokens){')
 s=patch(s,'CimCtlFact a;if(!cimCtlAt(t,o,p,center,a)||a.state!=state)return false;','if(a.state!=state)return false;')
 start=s.index('bool cimGikCTBind(');end=s.index('\n}',start)+2;s=s[:start]+(HERE/'gik_crop_shared_vertex_bind.glsl').read_text()+s[end:]
 s=patch(s,'(w[1]==4u&&w[33]==4u&&w[38]>0u)', '((w[1]==4u&&w[33]==4u||w[1]==8u&&w[33]==8u)&&w[38]>0u)')
 s=patch(s,'bool ct=w[1]==4u&&w[33]==4u;', 'bool ct=(w[1]==4u&&w[33]==4u)||(w[1]==8u&&w[33]==8u);')
 s=patch(s,'uvec2 ctVisible=uvec2(0u);if(ct&&!cimGikCTBind(w,h,ctTokens,ctMeta,ctVisible))return;', 'uvec2 ctVisible=uvec2(0u);uint cropDrawMode=4u;if(ct&&!cimGikCTBind(w,h,ctTokens,ctMeta,ctVisible,cropDrawMode))return;')
 s=patch(s,'if(ct){gk2.w=4u;gk6.w=ctTokens.x;','if(ct){gk2.w=cropDrawMode;if(w[1]==8u)gk3.w=cropDrawMode==4u?1u:2u;gk6.w=ctTokens.x;')
 return s

def fragment(s):
 s=patch(s,'(gk2.w==4u&&!cimGikCTTriangleVisible(raw,o,h,t))','((gk2.w==4u||gk2.w==8u)&&!cimGikCTTriangleVisible(raw,o,h,t))')
 if 'gk2.w!=1u&&gk2.w!=2u&&gk2.w!=4u' in s:s=patch(s,'gk2.w!=1u&&gk2.w!=2u&&gk2.w!=4u','gk2.w!=1u&&gk2.w!=2u&&gk2.w!=4u&&gk2.w!=8u')
 else:s=patch(s,'gk2.w!=1u&&gk2.w!=4u','gk2.w!=1u&&gk2.w!=4u&&gk2.w!=8u')
 if 'float cutoff=gk2.w==4u?0.:(actorLit?.1:uintBitsToFloat(gk4.w));' in s:s=patch(s,'float cutoff=gk2.w==4u?0.:(actorLit?.1:uintBitsToFloat(gk4.w));','float cutoff=gk2.w==4u?0.:(gk2.w==8u?.5:(actorLit?.1:uintBitsToFloat(gk4.w)));')
 else:s=patch(s,'float cutoff=gk2.w==4u?0.:uintBitsToFloat(gk4.w);','float cutoff=gk2.w==4u?0.:(gk2.w==8u?.5:uintBitsToFloat(gk4.w));')
 if 'if(gk2.w==1u||gk2.w==2u||gk2.w==4u){cimGenericOutput();return;}' in s:s=patch(s,'if(gk2.w==1u||gk2.w==2u||gk2.w==4u){cimGenericOutput();return;}','if(gk2.w==1u||gk2.w==2u||gk2.w==4u||gk2.w==8u){cimGenericOutput();return;}')
 else:s=patch(s,'if(gk2.w==1u||gk2.w==4u){cimGenericOutput();return;}','if(gk2.w==1u||gk2.w==4u||gk2.w==8u){cimGenericOutput();return;}')
 return s

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--parent',type=P,required=True);p.add_argument('--out',type=P,required=True);p.add_argument('--parent-pack',type=P);a=p.parse_args();a.out.mkdir(exist_ok=False);result=[];base=a.parent_pack or (a.parent/'CIM-GIK-SHARED-SCALAR-VM-QA.zip')
 for v in [a.parent/'text.vsh',*sorted(a.parent.glob('text-*.vert'))]:
  f=(a.parent/'text.fsh')if v.suffix=='.vsh'else v.with_suffix('.frag')
  if v.suffix=='.vsh' and not v.exists():
   with zipfile.ZipFile(base)as z:sv,sf=z.read('assets/minecraft/shaders/core/text.vsh').decode(),z.read('assets/minecraft/shaders/core/text.fsh').decode()
  else:sv,sf=v.read_text(),f.read_text()
  if 'bool cimGenericReadBinding(' in sv:sv,sf=vertex(sv),fragment(sf)
  (a.out/v.name).write_text(sv);(a.out/f.name).write_text(sf)
  if v.suffix=='.vert':
   r=subprocess.run(['glslangValidator','-l',str(a.out/v.name),str(a.out/f.name)],capture_output=True,text=True);(a.out/(v.stem+'.log')).write_text(r.stdout+r.stderr);result.append({'variant':v.stem,'link':r.returncode,'vertexSHA256':sha(sv.encode()),'fragmentSHA256':sha(sf.encode())})
 pack=a.out/'CIM-GIK-SHARED-CROP8-QA.zip'
 with zipfile.ZipFile(base)as z,zipfile.ZipFile(pack,'w',compression=zipfile.ZIP_DEFLATED)as o:
  for name in z.namelist():
   data=(a.out/'text.vsh').read_bytes()if name=='assets/minecraft/shaders/core/text.vsh'else (a.out/'text.fsh').read_bytes()if name=='assets/minecraft/shaders/core/text.fsh'else z.read(name);o.writestr(name,data)
 receipt={'sourceCropMode8':True,'exactPackSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'parentPackSHA1':hashlib.sha1(base.read_bytes()).hexdigest(),'sourceSingleSharedCTInterpreter':True,'sourceSingleSharedGeometryKernel':True,'sourceCropMaterialSelectionClientSide':True,'nativeExecution':False,'offlineLinks':result};(a.out/'receipt.json').write_text(json.dumps(receipt,indent=2));print(json.dumps(receipt,indent=2));return int(any(x['link']for x in result))
if __name__=='__main__':raise SystemExit(main())
