#!/usr/bin/env python3
"""Compact shared-map source actor forest with actual native carrier selector, mode5 separate."""
import argparse,pathlib,json,hashlib,zipfile,subprocess
p=argparse.ArgumentParser();p.add_argument('base',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
helper=pathlib.Path(__file__).with_name('gik_original_actor_forest_native_selector.glsl').read_text()
def once(s,x,y):assert s.count(x)==1,x[:140];return s.replace(x,y)
def vert(s):
 s=once(s,'bool cimGenericActorTransform(uint foot[40],uint immutableEnd,out mat3 m,out vec3 origin){','bool cimGenericActorTransform(uint foot[40],uint immutableEnd,uint selectedPart,out mat3 m,out vec3 origin){')
 s=once(s,'if(foot[1]!=3u||foot[33]!=3u||foot[34]!=1u','if((!((foot[1]==3u&&foot[33]==3u)||(foot[1]==5u&&foot[33]==5u)))||foot[34]!=1u')
 s=once(s,'||a[2]>=a[3]||','||((foot[33]==3u&&a[2]>=a[3])||(foot[33]==5u&&(a[2]!=0xffffffffu||selectedPart>=a[3])))||')
 s=once(s,'uint j=a[2]*9u;','uint j=(foot[33]==5u?selectedPart:a[2])*9u;')
 s=once(s,'bool cimGenericReadBinding(out uint w[40]){',helper+'\nbool cimGenericReadBinding(out uint w[40]){')
 s=once(s,'(w[1]==3u||w[1]==6u)','(w[1]==3u||w[1]==5u||w[1]==6u)')
 s=once(s,'(w[33]!=1u&&w[33]!=3u&&w[33]!=6u)','(w[33]!=1u&&w[33]!=3u&&w[33]!=5u&&w[33]!=6u)')
 s=once(s,'mat3 m;vec3 origin;\n    if(w[33]==3u){if(!cimGenericActorTransform(w,h.end,m,origin))return;}','mat3 m;vec3 origin;uint selectedPart=0xffffffffu;uvec4 forest=uvec4(0u);\n    if(w[33]==5u&&!cimGikForestSelect(w,h,selectedPart,forest))return;\n    if(w[33]==3u||w[33]==5u){if(!cimGenericActorTransform(w,h.end,selectedPart,m,origin))return;}')
 s=once(s,'gk8=uvec4(floatBitsToUint(m[2]),0u);','gk8=uvec4(floatBitsToUint(m[2]),0u);\n    if(w[33]==5u){gk2.z=forest.x;gk2.w=3u;gk6.w=forest.y;gk7.w=forest.z;gk8.w=forest.w;}')
 return s
def frag(s):
 s=once(s,'CimIndexedMesh h,vec3 ro,vec3 rd,float nt,float ft,bool nativeBackfaceCull','CimIndexedMesh h,uint treeRoot,uint treeCount,uint ordStart,uint ordCount,vec3 ro,vec3 rd,float nt,float ft,bool nativeBackfaceCull')
 s=once(s,'if(!cimIndexedSlab(h.lo,h.hi,ro,rd,nt,ft)||nativeAlphaCutoff','if(treeRoot>=h.nodeCount||treeCount==0u||treeCount>h.nodeCount-treeRoot||ordStart>=h.ordinalCount||ordCount==0u||ordCount>h.ordinalCount-ordStart||!cimIndexedSlab(h.lo,h.hi,ro,rd,nt,ft)||nativeAlphaCutoff')
 s=once(s,'uint stack[16],sp=1u;stack[0]=0u;bool found=false;for(uint step=0u;step<h.nodeCount;step++){','uint treeEnd=treeRoot+treeCount,ordEnd=ordStart+ordCount;uint stack[16],sp=1u;stack[0]=treeRoot;bool found=false;for(uint step=0u;step<treeCount;step++){')
 s=once(s,'if(node>=h.nodeCount)return false;','if(node<treeRoot||node>=treeEnd)return false;')
 s=once(s,'if(off>=h.ordinalCount||count>h.ordinalCount-off)','if(off<ordStart||off>=ordEnd||count>ordEnd-off)')
 s=once(s,'if(node+1u>=h.nodeCount||meta<=node+1u||meta>=h.nodeCount','if(node+1u>=treeEnd||meta<=node+1u||meta>=treeEnd')
 s=once(s,'if(gk2.w!=1u)return false;','if(gk2.w!=1u&&gk2.w!=3u)return false;bool forest=gk2.w==3u;')
 s=once(s,'cimIndexedNearest(Sampler0,ivec2(0),h,o,d,0.,32768.,','cimIndexedNearest(Sampler0,ivec2(0),h,forest?gk2.z:0u,forest?gk6.w:h.nodeCount,forest?gk7.w:0u,forest?gk8.w:h.ordinalCount,o,d,0.,32768.,')
 s=once(s,'if(gk2.w==1u){cimGenericOutput();return;}','if(gk2.w==1u||gk2.w==3u){cimGenericOutput();return;}')
 return s
base=a.base/'CIM-GIK-EXTENDED-ORIGINAL-ACTOR-QA.zip';out=a.out/'CIM-GIK-ORIGINAL-ACTOR-FOREST-QA.zip'
with zipfile.ZipFile(base)as z,zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)as o:
 for n in z.namelist():
  b=z.read(n)
  if n=='assets/minecraft/shaders/core/text.vsh':b=vert(b.decode()).encode()
  if n=='assets/minecraft/shaders/core/text.fsh':b=frag(b.decode()).encode()
  o.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
links=[]
for vv in sorted(a.base.glob('text-*.vert')):
 ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name;ov.write_text(vert(vv.read_text()));of.write_text(frag(ff.read_text()));r=subprocess.run(['glslangValidator','-l',str(ov),str(of)],capture_output=True,text=True);(a.out/(vv.stem+'.link.log')).write_text(r.stdout+r.stderr);assert r.returncode==0,r.stdout+r.stderr;links.append(vv.stem)
(a.out/'receipt.json').write_text(json.dumps({'scope':'Mode5 actual native map carrier selector/independent source local BVH roots, source-only material output, no stock actual game proof yet','packSHA1':hashlib.sha1(out.read_bytes()).hexdigest(),'packSHA256':hashlib.sha256(out.read_bytes()).hexdigest(),'links':links,'sharedNearestSingleCallSite':True},indent=2));print((a.out/'receipt.json').read_text())
