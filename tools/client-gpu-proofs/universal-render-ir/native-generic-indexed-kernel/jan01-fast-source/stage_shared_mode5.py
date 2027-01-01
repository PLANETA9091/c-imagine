#!/usr/bin/env python3
"""Merge original mode5 shared-map actor forest into final exact source shader. Actual original source CIGP/CIGD carrier authority and complete independent BVH roots; material-only original admission, exact ABI1 tree root. Single fragment nearest traversal across all source modes. No per-source extra renderer, no geometry or assets modified, no native framebuffer or cold-link timing claim."""
import argparse,hashlib,json,pathlib,re,subprocess,zipfile
P=pathlib.Path;sha=lambda x:hashlib.sha256(x).hexdigest();sha1=lambda x:hashlib.sha1(x).hexdigest();V='assets/minecraft/shaders/core/text.vsh';F='assets/minecraft/shaders/core/text.fsh'
def need(b,m):
 if not b:raise ValueError(m)
def once(s,a,b):need(s.count(a)==1,'exact source mode5 anchor drift '+a[:120]);return s.replace(a,b)
def vertex(s,helper):
 s=once(s,'bool cimGenericActorTransform(uint foot[40],uint immutableEnd,out mat3 m,out vec3 origin,out mat3 normal,out uvec4 lightRef,out uint fogShape){','bool cimGenericActorTransform(uint foot[40],uint immutableEnd,uint selectedPart,out mat3 m,out vec3 origin,out mat3 normal,out uvec4 lightRef,out uint fogShape){')
 s=once(s,'if(foot[1]!=3u||foot[33]!=3u||(foot[34]!=1u&&foot[34]!=2u)||foot[38]!=10000u||immutableEnd>foot[38])return false;', 'if(!((foot[1]==3u&&foot[33]==3u&&(foot[34]==1u||foot[34]==2u))||(foot[1]==5u&&foot[33]==5u&&foot[34]==1u))||foot[38]!=10000u||immutableEnd>foot[38])return false;')
 s=once(s,'a[3]>8u||a[2]>=a[3]||','a[3]>8u||((foot[33]==3u&&a[2]>=a[3])||(foot[33]==5u&&(a[2]!=0xffffffffu||selectedPart>=a[3])))||')
 s=once(s,'uint j=a[2]*9u;mat4 root,local,combined;','uint j=(foot[33]==5u?selectedPart:a[2])*9u;mat4 root,local,combined;')
 # Original peer's source carrier selector uses array words and signed source cell.
 # Route only uncompressed exact source forest ABI1 (source h.nodeCount has no
 # endpoint flags); original helper's directory node count checks enforce this.
 helper=once(helper,'selectedPart=0xffffffffu;tree=uvec4(0u);','selectedPart=0xffffffffu;tree=uvec4(0u);if((h.nodeCount&49152u)!=0u)return false;')
 helper=once(helper,'pos[int(k)]=v;ch=(ch^v)*0x01000193u;','if(k==0u)pos.x=v;else if(k==1u)pos.y=v;else pos.z=v;ch=(ch^v)*0x01000193u;')
 s=once(s,'bool cimGenericReadBinding(out uint w[40]){',helper+'\nbool cimGenericReadBinding(out uint w[40]){')
 s=once(s,'((w[1]==3u&&w[33]==3u||w[1]==6u&&w[33]==6u)&&w[38]==10000u)', '((w[1]==3u&&w[33]==3u||w[1]==5u&&w[33]==5u||w[1]==6u&&w[33]==6u)&&w[38]==10000u)')
 s=once(s,'bool actor3=w[1]==3u&&w[33]==3u,actor6=w[1]==6u&&w[33]==6u;bool actor=actor3||actor6,actorLit=actor&&w[34]==2u;', 'bool actor3=w[1]==3u&&w[33]==3u,actor6=w[1]==6u&&w[33]==6u,forestMode=w[1]==5u&&w[33]==5u;bool actor=actor3||actor6||forestMode,actorLit=(actor3||actor6)&&w[34]==2u;')
 s=once(s,'mat3 m;vec3 origin;mat3 sourceNormal;uvec4 lightRef;uint fogShape;\n    if(actor3){if(!cimGenericActorTransform(w,h.end,m,origin,sourceNormal,lightRef,fogShape))return;}', 'mat3 m;vec3 origin;mat3 sourceNormal;uvec4 lightRef;uint fogShape;uint selectedPart=0xffffffffu;uvec4 forest=uvec4(0u);\n    if(forestMode&&!cimGikForestSelect(w,h,selectedPart,forest))return;\n    if(actor3||forestMode){if(!cimGenericActorTransform(w,h.end,selectedPart,m,origin,sourceNormal,lightRef,fogShape))return;}')
 s=once(s,'gk8=uvec4(floatBitsToUint(m[2]),0u);','gk8=uvec4(floatBitsToUint(m[2]),0u);\n    if(forestMode){gk2.z=forest.x;gk2.w=3u;gk6.w=forest.y;gk7.w=forest.z;gk8.w=forest.w;}')
 return s
def fragment(s):
 s=once(s,'CimIndexedMesh h,vec3 ro,vec3 rd,float nt,float ft,bool nativeBackfaceCull,float nativeAlphaCutoff,bool preferLaterTriangle,uint cullMeta,uint visibleMask,out CimIndexedHit hit){','CimIndexedMesh h,uint treeRoot,uint treeCount,uint ordStart,uint ordCount,vec3 ro,vec3 rd,float nt,float ft,bool nativeBackfaceCull,float nativeAlphaCutoff,bool preferLaterTriangle,uint cullMeta,uint visibleMask,out CimIndexedHit hit){')
 s=once(s,'if(!cimIndexedSlab(h.lo,h.hi,ro,rd,nt,ft)||nativeAlphaCutoff<0.||nativeAlphaCutoff>1.)return false;\n    bool endpointNodes=(h.nodeCount&32768u)!=0u;uint nativeNodeCount=h.nodeCount&16383u;\n    uint stack[16],sp=1u;stack[0]=0u;bool found=false;for(uint step=0u;step<nativeNodeCount;step++){', 'bool endpointNodes=(h.nodeCount&32768u)!=0u;uint nativeNodeCount=h.nodeCount&16383u;\n    if(treeRoot>=nativeNodeCount||treeCount==0u||treeCount>nativeNodeCount-treeRoot||ordStart>=h.ordinalCount||ordCount==0u||ordCount>h.ordinalCount-ordStart||!cimIndexedSlab(h.lo,h.hi,ro,rd,nt,ft)||nativeAlphaCutoff<0.||nativeAlphaCutoff>1.)return false;\n    uint treeEnd=treeRoot+treeCount,ordEnd=ordStart+ordCount;uint stack[16],sp=1u;stack[0]=treeRoot;bool found=false;for(uint step=0u;step<treeCount;step++){')
 s=once(s,'if(node>=nativeNodeCount)return false;uint w[7];','if(node<treeRoot||node>=treeEnd)return false;uint w[7];')
 s=once(s,'if(off>=h.ordinalCount||count>h.ordinalCount-off)return false;','if(off<ordStart||off>=ordEnd||count>ordEnd-off)return false;')
 s=once(s,'if(node+1u>=nativeNodeCount||meta<=node+1u||meta>=nativeNodeCount||sp+2u>16u)return false;','if(node+1u>=treeEnd||meta<=node+1u||meta>=treeEnd||sp+2u>16u)return false;')
 s=once(s,'if(gk2.w!=1u&&gk2.w!=2u&&gk2.w!=4u&&gk2.w!=8u)return false;bool actorLit=gk2.w==2u;', 'if(gk2.w!=1u&&gk2.w!=2u&&gk2.w!=3u&&gk2.w!=4u&&gk2.w!=8u)return false;bool actorLit=gk2.w==2u,forestMode=gk2.w==3u;')
 s=once(s,'cimIndexedNearest(Sampler0,ivec2(0),h,o,d,0.,32768.,','cimIndexedNearest(Sampler0,ivec2(0),h,forestMode?gk2.z:0u,forestMode?gk6.w:(h.nodeCount&16383u),forestMode?gk7.w:0u,forestMode?gk8.w:h.ordinalCount,o,d,0.,32768.,')
 s=once(s,'if(gk2.w==1u||gk2.w==2u||gk2.w==4u||gk2.w==8u){cimGenericOutput();return;}','if(gk2.w==1u||gk2.w==2u||gk2.w==3u||gk2.w==4u||gk2.w==8u){cimGenericOutput();return;}')
 return s
def main():
 p=argparse.ArgumentParser(description=__doc__);[p.add_argument(n,type=P)for n in ('base','expanded','helper','sourceProof','out')];a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 helper=a.helper.read_text();src=json.loads(a.sourceProof.read_bytes());need(src['sourceActualOriginalPageCount']==12 and src['nativeSourceActorMaps']==2 and src['actualNativeCarrierAnchorReadbackChecks']==168 and src['independentNodeChecks']==636,'exact existing mode5 source carrier/geometry controls')
 pack=a.out/'CIM-GIK-SHARED-FINAL-MODE5-QA.zip'
 with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as o:
  for n in z.namelist():
   x=z.read(n);o.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),vertex(x.decode(),helper).encode() if n==V else fragment(x.decode()).encode() if n==F else x)
 links=[];unchanged=[]
 for vv in sorted(a.expanded.glob('text-*.vert')):
  i=int(vv.stem.split('-')[-1]);ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name;ov.write_text(vertex(vv.read_text(),helper));of.write_text(fragment(ff.read_text()))
  r=subprocess.run(['glslangValidator','-l',str(ov),str(of)],text=True,capture_output=True);(a.out/(vv.stem+'.link.log')).write_text(r.stdout+r.stderr);need(r.returncode==0,'native offline link '+str(i)+': '+r.stdout+r.stderr);links.append(i)
  if i in (1,2,3,4,5,6,11):
   for old,new in ((vv,ov),(ff,of)):
    x=subprocess.check_output(['glslangValidator','-E',str(old)],text=True);y=subprocess.check_output(['glslangValidator','-E',str(new)],text=True);need(re.sub(r'\s+','',x)==re.sub(r'\s+','',y),'unrelated native variant token change')
   unchanged.append(i)
 need(len(links)==13,'expected all native variants')
 with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack)as o:
  need(all(z.read(n)==o.read(n)for n in z.namelist()if n not in(V,F)),'unrelated source resource changed');need(o.read(F).count(b'cimIndexedNearest(')==2,'single shared nearest traversal call site')
 rec={'schema':'cim.shared.final.mode5.source.v1','scope':__doc__,'baseSHA1':sha1(a.base.read_bytes()),'packSHA1':sha1(pack.read_bytes()),'packSHA256':sha(pack.read_bytes()),'originalMode5SourceProofSHA256':sha(a.sourceProof.read_bytes()),'actualOriginalMode5Pages':src['sourceActualOriginalPageCount'],'actualOriginalMode5CarrierChecks':src['actualNativeCarrierAnchorReadbackChecks'],'actualOriginalMode5IndependentNodes':src['independentNodeChecks'],'originalMode5SourceHelperSHA256':sha(a.helper.read_bytes()),'mode5MaterialOnly':True,'mode5OriginalFullGeometryABI1Only':True,'sharedNearestSingleCallSite':True,'existingSourceModesPreserved':True,'offlineNativeLinks':links,'unrelatedNativeVariantsTokenExact':unchanged,'nativeMapWireUnchanged':True,'actualNativeDriverTest':False,'actualNativeFramebuffer':False};(a.out/'receipt.json').write_text(json.dumps(rec,indent=2)+'\n');print(json.dumps(rec,indent=2))
if __name__=='__main__':main()
