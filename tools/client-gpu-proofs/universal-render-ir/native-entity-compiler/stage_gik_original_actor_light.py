#!/usr/bin/env python3
"""Compact actor original light operation, same shared GIK nearest primitive.
All raw original mode3/6 source light rows remain unchanged; explicit footer
source lighting capability2. Original material-only mode remains unchanged.
"""
import argparse,pathlib,zipfile,hashlib,json,subprocess
p=argparse.ArgumentParser();p.add_argument('basePack',type=pathlib.Path);p.add_argument('expandedBase',type=pathlib.Path);p.add_argument('sourceLightGLSL',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
def sha(b):return hashlib.sha256(b).hexdigest()
def once(s,x,y):assert s.count(x)==1,x[:140];return s.replace(x,y)
V=pathlib.Path(__file__).with_name('gik_original_actor_light_vertex.glsl').read_text();F=pathlib.Path(__file__).with_name('gik_original_actor_light_fragment.glsl').read_text();source=a.sourceLightGLSL.read_text()
def vertex(v):
 for name in ('cimGenericActorTransform','cimGenericExtendedActorTransform'):
  v=once(v,f'bool {name}(uint foot[40],uint immutableEnd,out mat3 m,out vec3 origin){{',f'bool {name}(uint foot[40],uint immutableEnd,out mat3 m,out vec3 origin,out mat3 normal,out uvec4 lightRef,out uint fogShape){{')
 v=v.replace('m=mat3(1.);origin=vec3(0.);','m=mat3(1.);origin=vec3(0.);normal=mat3(1.);lightRef=uvec4(0u);fogShape=0u;')
 assert v.count('foot[34]!=1u')==2;v=v.replace('foot[34]!=1u','(foot[34]!=1u&&foot[34]!=2u)')
 v=once(v,'m=mat3(combined);origin=combined[3].xyz;','m=mat3(combined);origin=combined[3].xyz;normal=nn;lightRef=uvec4(a[13],a[14],rawState[6],rawState[78]);fogShape=rawState[79];')
 v=once(v,'m=mat3(p);origin=p[3].xyz;return','m=mat3(p);origin=p[3].xyz;normal=n;lightRef=uvec4(h[10],h[11],st[4],st[30]);fogShape=st[31];return')
 v=once(v,'origin=cimEntityNativeMulDirection(z,mat3(p),local[3].xyz)+(pos+vec3(0,.375,0));','origin=cimEntityNativeMulDirection(z,mat3(p),local[3].xyz)+(pos+vec3(0,.375,0));normal=nn;lightRef=uvec4(h[10],h[11],st[4],st[30]);fogShape=st[31];')
 v=once(v,'bool cimGenericReadBinding(out uint w[40]){',source+'\n'+V+'\nbool cimGenericReadBinding(out uint w[40]){')
 v=once(v,'||w[34]!=1u||','||(w[34]!=1u&&!(w[34]==2u&&(w[33]==3u||w[33]==6u)))||')
 v=once(v,'mat3 m;vec3 origin;','mat3 m;vec3 origin;mat3 sourceNormal;uvec4 lightRef;uint fogShape;bool actorLit=w[34]==2u;')
 v=once(v,'cimGenericActorTransform(w,h.end,m,origin)','cimGenericActorTransform(w,h.end,m,origin,sourceNormal,lightRef,fogShape)');v=once(v,'cimGenericExtendedActorTransform(w,h.end,m,origin)','cimGenericExtendedActorTransform(w,h.end,m,origin,sourceNormal,lightRef,fogShape)')
 v=once(v,'vec2 lo=vec2(1.e20),hi=vec2(-1.e20);bool near=false;','uint actorRGB=0u;float actorDiffuse[6];if(actorLit&&!cimGikOriginalActorLight(lightRef,sourceNormal,actorRGB,actorDiffuse))return;\n    vec2 lo=vec2(1.e20),hi=vec2(-1.e20);bool near=false;')
 v=once(v,'vec4 v=ProjMat*ModelViewMat*vec4(p,1.);','if(actorLit){float distance=fogShape==1u?max(length(p.xz),abs(p.y)):length(p);if(fogShape>1u||distance>uintBitsToFloat(lightRef.w))return;}\n        vec4 v=ProjMat*ModelViewMat*vec4(p,1.);')
 v=once(v,'gk8=uvec4(floatBitsToUint(m[2]),0u);','gk8=uvec4(floatBitsToUint(m[2]),0u);\n    if(actorLit){uint d5=floatBitsToUint(actorDiffuse[5]);gk6.w=floatBitsToUint(actorDiffuse[0]);gk7.w=floatBitsToUint(actorDiffuse[1]);gk8.w=floatBitsToUint(actorDiffuse[2]);gk2.z=floatBitsToUint(actorDiffuse[3]);gk4.w=floatBitsToUint(actorDiffuse[4]);gk5.w=(gk5.w&3u)|(d5<<2u);gk3.w=(gk3.w&3u)|((d5>>30u)<<2u)|(actorRGB<<8u);gk2.w=2u;}')
 return v
def fragment(f):
 f=once(f,'bool cimGenericFragment(out vec4 color,out float sourceDepth){',F+'\nbool cimGenericFragment(out vec4 color,out float sourceDepth){')
 f=once(f,'if(gk2.w!=1u)return false;','if(gk2.w!=1u&&gk2.w!=2u)return false;bool actorLit=gk2.w==2u;')
 f=once(f,'float cutoff=uintBitsToFloat(gk4.w);uint layer=gk3.w;','float cutoff=actorLit?.1:uintBitsToFloat(gk4.w);uint layer=actorLit?gk3.w&3u:gk3.w;')
 f=once(f,'color=hit.rgba;','color=hit.rgba;if(actorLit&&!cimGikOriginalActorLightHit(h,hit,color))return false;')
 f=once(f,'if(gk2.w==1u){cimGenericOutput();return;}','if(gk2.w==1u||gk2.w==2u){cimGenericOutput();return;}')
 return f
VP='assets/minecraft/shaders/core/text.vsh';FP='assets/minecraft/shaders/core/text.fsh';out=a.out/'CIM-GIK-ORIGINAL-ACTOR-LIT-QA.zip';
with zipfile.ZipFile(a.basePack)as z,zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)as o:
 for n in z.namelist():
  b=z.read(n);o.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),vertex(b.decode()).encode()if n==VP else fragment(b.decode()).encode()if n==FP else b)
links=[]
for vv in sorted(a.expandedBase.glob('text-*.vert')):
 ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name;ov.write_text(vertex(vv.read_text()));of.write_text(fragment(ff.read_text()));r=subprocess.run(['glslangValidator','-l',str(ov),str(of)],capture_output=True,text=True);(a.out/(vv.stem+'.link.log')).write_text(r.stdout+r.stderr);assert r.returncode==0,(vv,r.stdout,r.stderr);links.append(vv.stem)
receipt={'schema':'cim.gik-original-actor-native-light-source.v1','packSHA1':hashlib.sha1(out.read_bytes()).hexdigest(),'packSHA256':sha(out.read_bytes()),'basePackSHA256':sha(a.basePack.read_bytes()),'originalLightRecipeSHA256':sha(source.encode()),'allLinked':links,'sharedGenericNearestSingleCallsitePreserved':True,'nativeMode3And6MaterialOnlyUnchanged':True,'originalSourceActorLightingMode2Capability':True,'sourceOriginalTintProviderPending':True,'originalSourceFogNearIdentityOnly':True,'targetNativeGraphics':False};(a.out/'receipt.json').write_text(json.dumps(receipt,indent=2));print(json.dumps(receipt,indent=2))
