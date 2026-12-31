#!/usr/bin/env python3
"""Composable GIK mode6 source-only vertex extension on exact earlier actor pack.
Original shared generic ray fragment byte identity. No owner changes.
"""
import argparse,pathlib,zipfile,hashlib,json,subprocess
p=argparse.ArgumentParser();p.add_argument('basePack',type=pathlib.Path);p.add_argument('expandedBase',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
def sha(b):return hashlib.sha256(b).hexdigest()
def once(s,x,y):assert s.count(x)==1,x[:140];return s.replace(x,y)
helper=pathlib.Path(__file__).with_name('gik_extended_original_actor_operands.glsl').read_text()
def transform(v):
 v=once(v,'bool cimGenericReadBinding(out uint w[40]){',helper+'\nbool cimGenericReadBinding(out uint w[40]){')
 v=once(v,'(w[1]==3u&&w[38]==10000u))','((w[1]==3u||w[1]==6u)&&w[38]==10000u))')
 v=once(v,'(w[33]!=1u&&w[33]!=3u)','(w[33]!=1u&&w[33]!=3u&&w[33]!=6u)')
 v=once(v,'if(w[33]==3u){if(!cimGenericActorTransform(w,h.end,m,origin))return;}','if(w[33]==3u){if(!cimGenericActorTransform(w,h.end,m,origin))return;}\n    else if(w[33]==6u){if(!cimGenericExtendedActorTransform(w,h.end,m,origin))return;}')
 return v
VP='assets/minecraft/shaders/core/text.vsh';out=a.out/'CIM-GIK-EXTENDED-ORIGINAL-ACTOR-QA.zip';
with zipfile.ZipFile(a.basePack)as z,zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)as o:
 for n in z.namelist():
  b=z.read(n);o.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),transform(b.decode()).encode()if n==VP else b)
links=[]
for vv in sorted(a.expandedBase.glob('text-*.vert')):
 ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name;ov.write_text(transform(vv.read_text()));of.write_bytes(ff.read_bytes());r=subprocess.run(['glslangValidator','-l',str(ov),str(of)],capture_output=True,text=True);(a.out/(vv.stem+'.link.log')).write_text(r.stdout+r.stderr);assert r.returncode==0,(vv,r.stdout,r.stderr);links.append(vv.stem)
receipt={'schema':'cim.gik-extended-original-actor-stock-source.v1','packSHA1':hashlib.sha1(out.read_bytes()).hexdigest(),'packSHA256':sha(out.read_bytes()),'basePackSHA256':sha(a.basePack.read_bytes()),'allLinked':links,'sharedFragmentByteIdentical':True,'nativeMode3OriginalActorPreserved':True,'rawExtendedNativeSourceOperandsMode6':True,'targetNativeGraphics':False,'originalSourceLightingAndTintProviderNotAdmitted':True};(a.out/'receipt.json').write_text(json.dumps(receipt,indent=2));print(json.dumps(receipt,indent=2))
