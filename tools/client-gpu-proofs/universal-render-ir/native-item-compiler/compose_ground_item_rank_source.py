#!/usr/bin/env python3
"""Source-only native filled-map ground item presentation on common current GIK.
Reuse original authored CIMI renderer, current shared source-era light recipe,
Q46 sine and stock map rank/provoking validation. Core item.vsh/fsh and all
unrelated assets stay exact; only isolated item-marker dispatch is appended
to text carrier shaders. Held original source capture only; not hand/GUI,
live item clock or actual target visual proof.
"""
import argparse,hashlib,json,pathlib,re,struct,subprocess,zipfile
P=pathlib.Path;sha=lambda b:hashlib.sha256(b).hexdigest();H=lambda p:sha(p.read_bytes());J=lambda p:json.loads(p.read_bytes())
V='assets/minecraft/shaders/core/text.vsh';F='assets/minecraft/shaders/core/text.fsh'
FOOT_LIGHT=15480;FOOT_ENV=15555;PAYLOAD_LIMIT=15480
def need(b,m):
 if not b:raise ValueError(m)
def once(s,a,b):
 need(s.count(a)==1,'native source anchor drift '+a[:120]);return s.replace(a,b)
def extract(s,fn):
 m=re.search(r'(?:^|\n)(?:bool|void|uint|vec[234]|uvec[234]|float|int) '+fn+r'\(',s);need(m is not None,fn);start=m.start();j=s.index('{',start);n=1;k=j+1
 while n:
  n+=int(s[k]=='{')-int(s[k]=='}');k+=1
 return s[start:k]
def strip(s,fn):return s.replace(extract(s,fn),'\n')
def fnv(ws):
 h=0x811c9dc5
 for x in ws:h=((h^x)*0x1000193)&0xffffffff
 return h
def enc(ws):
 r=[]
 for x in ws:
  v=[0]*5
  for i in range(4,-1,-1):x,v[i]=divmod(x,192)
  need(x==0,'native symbol width');r+=v
 return bytes(r)
def words(s,st,n):
 out=[]
 for p in range(st,st+5*n,5):
  k=0
  for x in s[p:p+5]:need(x<192,'invalid native rank symbol');k=k*192+x
  need(k<=0xffffffff,'native u32 overflow');out.append(k)
 return out
def main():
 ap=argparse.ArgumentParser(description=__doc__)
 for name in ('base','expanded','rank','itemBank','randomManifest','out'):ap.add_argument(name,type=P)
 ap.add_argument('--base-sha1',required=True);a=ap.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 need(hashlib.sha1(a.base.read_bytes()).hexdigest()==a.base_sha1,'exact new aggregate pack')
 R=P(__file__).parent;src=lambda n:(R/n).read_text()
 guard='!defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE) && !defined(OIT) && !defined(OIT_ALPHA_ONLY)'
 # Reuse actual old page parser, restrict to native single default group and new
 # recipe address below current direct shared rank tail.
 page=src('native_stock_item_page.glsl').replace('CIM_ITEM_MAX_ROWS=8u','CIM_ITEM_MAX_ROWS=4u').replace('w[3]>8u','w[3]>4u').replace('w[16]>CIM_ITEM_PAGE_CAP',f'w[16]>{PAYLOAD_LIMIT}u')
 pose=src('native_stock_item_pose.glsl');light=src('native_stock_item_source_light.glsl')
 recipe,tail=light.split('// Actual source raw shader light vectors',1);tail='// Actual source raw shader light vectors'+tail
 tail=tail.replace('15872u',str(FOOT_LIGHT)+'u').replace('16000u',str(FOOT_ENV)+'u')
 ray=src('native_stock_item_ray.glsl');material=(R.parent/'native_compressed_material.glsl').read_text()
 vp=page
 for fn in ('cimItemReadTexture','cimItemColorBits','cimItemSampleTexture','cimItemPageMarker'):vp=strip(vp,fn)
 fp=strip(strip(page,'cimItemHeldPose'),'cimItemPageMarker')
 # Existing current original Q46 source sine and native item basis stay exact.
 poseV=strip(strip(pose,'cimSourceRoundStock'),'cimStockItemNativeBasis')
 ev='\n'.join([poseV,vp,tail,extract(ray,'cimItemPackScreen'),src('native_stock_item_screen.glsl')])
 ef='\n'.join([material,extract(pose,'cimStockItemApplyBasis'),extract(pose,'cimStockItemInverseBasis'),fp,tail,ray])
 vitem=r'''
void cimRankGroundItemVertex(){
    vertexColor=vec4(1);texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;
    gl_Position=vec4(2.,2.,2.,1.);gkNdc=vec2(2.);gk2.w=0xfffffff2u;
    CimItemPage h;vec3 light0,light1;uint gray;
    if(!cimItemHeader(Sampler0,h)||!cimItemSourceLight(Sampler0,h,light0,light1,gray))return;
    vec4 total=vec4(2.,2.,-2.,-2.);uint priorAlias=0u;
    uvec4 poses[4],rects[4];for(int i=0;i<4;i++){poses[i]=uvec4(0);rects[i]=uvec4(0xffffffffu);}
    for(uint i=0u;i<h.count;i++){
        CimItemEntity e;CimItemProgram p;CimItemCopy c;CimRawItemPose pose;
        if(!cimItemReadEntity(Sampler0,h,i,e)||e.alias<=priorAlias||e.light!=0x00f00000u||!cimItemReadProgram(Sampler0,h,e.program,p)||!cimItemReadCopy(Sampler0,h,e.copyProfile,c)||c.count!=e.copies||!cimItemHeldPose(e,p,CameraBlockPos,CameraOffset,pose))return;priorAlias=e.alias;
        for(uint j=0u;j<p.count;j++){CimItemVertex q;if(!cimItemReadVertex(Sampler0,h,p,j,q))return;}
        vec3 basis=cimStockItemNativeBasis(pose.spin,e.runtimeZero);vec4 r;
        if(!cimItemProjectBounds(Sampler0,h,p,c,pose,basis,ProjMat*ModelViewMat,r))return;
        poses[int(i)]=floatBitsToUint(vec4(pose.worldPosition+vec3(0,pose.y,0),basis.x));
        rects[int(i)]=uvec4(cimItemPackScreen(r),floatBitsToUint(basis.yz));
        if(rects[int(i)].x!=0xffffffffu){total.xy=min(total.xy,r.xy);total.zw=max(total.zw,r.zw);}
    }
    if(any(greaterThan(total.xy,total.zw)))return;
    gk0=poses[0];gk1=poses[1];gk3=poses[2];gk4=poses[3];
    gk5=rects[0];gk6=rects[1];gk7=rects[2];gk8=rects[3];
    gk2=uvec4(h.count,h.epoch,gray,0xfffffffcu);
    // Exact same source carrier screen-space interpolation basis as prior CIMI.
    gkNdc=mix(total.xy,total.zw,vec2(UV0.x,1.-UV0.y));gl_Position=vec4(gkNdc,0.,1.);
}
'''
 fitem=r'''
void cimRankGroundItemFragment(){
    CimItemPage h;if(!cimItemHeader(Sampler0,h)||h.count!=gk2.x||h.epoch!=gk2.y)discard;
    mat4 invView=inverse(ModelViewMat),invProj=inverse(ProjMat);vec3 ro=(invView*vec4(0,0,0,1)).xyz;
    vec4 farP=invProj*vec4(gkNdc,0,1);vec3 rd=normalize((invView*vec4(farP.xyz,0)).xyz);
    uint gray;if(!cimItemSourceLight(Sampler0,h,cimItemLightDir0,cimItemLightDir1,gray)||gray!=gk2.z)discard;
    cimItemSourceGray=float(gray)/255.;CimItemRayHit best=CimItemRayHit(1.e20,vec4(0),0u,0u,0u);
    uvec4 poses[4]=uvec4[4](gk0,gk1,gk3,gk4);
    uvec4 rects[4]=uvec4[4](gk5,gk6,gk7,gk8);
    for(uint i=0u;i<h.count;i++){
        if(!cimItemInScreen(gkNdc,rects[int(i)].xy))continue;
        CimItemEntity e;CimItemProgram p;CimItemCopy c;vec4 pose=uintBitsToFloat(poses[int(i)]);
        if(!cimItemReadEntity(Sampler0,h,i,e)||!cimItemReadProgram(Sampler0,h,e.program,p)||!cimItemReadCopy(Sampler0,h,e.copyProfile,c)||!cimItemRayEntity(Sampler0,h,e,p,c,pose,vec3(pose.w,uintBitsToFloat(rects[int(i)].zw)),ro,rd,best))discard;
    }
    if(best.alias==0u||best.light!=0x00f00000u)discard;
    vec3 hitPos=ro+rd*best.t;vec4 clip=ProjMat*ModelViewMat*vec4(hitPos,1.);if(clip.w<=0.)discard;
    #ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    float depth=clip.z/clip.w;
    #else
    float depth=.5*clip.z/clip.w+.5;
    #endif
    if(depth<0.||depth>1.)discard;gl_FragDepth=depth;
    if(fog_spherical_distance(hitPos)>12.||fog_cylindrical_distance(hitPos)>12.)discard;
    fragColor=best.rgba;
}
'''
 def v(s):
  # Before adding anything, certify current same source math used verbatim.
  for fn in ('cimSourceRoundStock','cimStockItemNativeBasis'):need(extract(pose,fn).strip()==extract(s,fn).strip(),'existing source pose helper changed')
  for fn in ('cimSourceLightmapTexel','cimSourceLightmapInputKnown'):need(extract(recipe,fn).strip()==extract(s,fn).strip(),'existing original light recipe changed')
  s=once(s,'uint mark;return cimDepthWord(0u,mark)&&mark==0x43494d5au;','uint mark;return cimDepthWord(0u,mark)&&(mark==0x43494d5au||mark==0x43494d49u);')
  s=once(s,'void main() {',f'#if {guard}\n{ev}\n{vitem}\n#endif\nvoid main() {{')
  s=once(s,'bool particle=cimPMarker(),generic=cimGikRawMarker(Sampler0);\n        if(particle||generic){','bool particle=cimPMarker(),generic=cimGikRawMarker(Sampler0);\n        uint itemMagic;bool groundItem=cimOpticalWord(Sampler0,ivec2(0),0u,5u,itemMagic)&&itemMagic==0x43494d49u;\n        if(particle||generic||groundItem){')
  s=once(s,'if(particle){cimPRender();return;}','''if(groundItem){
#if !defined(OIT) && !defined(OIT_ALPHA_ONLY)
                cimRankGroundItemVertex();
#else
                // Original CIMI binary-alpha material uses opaque/cutout carrier;
                // do not display its raw map texture on a foreign native pass.
                gk2.w=0xfffffff2u;gkNdc=vec2(2.);gl_Position=vec4(2.,2.,2.,1.);vertexColor=vec4(1.);
                texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;
#endif
                return;
            }
            if(particle){cimPRender();return;}''')
  return s
 def f(s):
  for fn in ('cimSourceLightmapTexel','cimSourceLightmapInputKnown'):need(extract(recipe,fn).strip()==extract(s,fn).strip(),'existing original light recipe changed')
  s=once(s,'void main() {',f'#if {guard}\n{ef}\n{fitem}\n#endif\nvoid main() {{')
  s=once(s,'if(cimPDraw())return;','''#if !defined(OIT) && !defined(OIT_ALPHA_ONLY)
    if(gk2.w==0xfffffffcu){cimRankGroundItemFragment();return;}
#endif
    if(cimPDraw())return;''')
  return s
 with zipfile.ZipFile(a.base)as base,zipfile.ZipFile(a.out/'CIM-GIK-RANK-GROUND-ITEM-QA.zip','w',zipfile.ZIP_DEFLATED)as out:
  for n in base.namelist():
   b=base.read(n);out.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),v(b.decode()).encode() if n==V else f(b.decode()).encode() if n==F else b)
 pack=a.out/'CIM-GIK-RANK-GROUND-ITEM-QA.zip';p1=hashlib.sha1(pack.read_bytes()).hexdigest()
 with zipfile.ZipFile(a.base)as base,zipfile.ZipFile(pack)as new:
  need(base.namelist()==new.namelist() and all(base.read(n)==new.read(n)for n in base.namelist()if n not in(V,F)),'unrelated entries changed')
 # Exact existing 13 native expanded stock variants (including OIT).
 links=[];unchanged=[]
 for vv in sorted(a.expanded.glob('text-*.vert')):
  i=int(vv.stem.split('-')[-1]);ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name;ov.write_text(v(vv.read_text()));of.write_text(f(ff.read_text()))
  r=subprocess.run(['glslangValidator','-l',str(ov),str(of)],text=True,capture_output=True);(a.out/(vv.stem+'.link.log')).write_text(r.stdout+r.stderr);need(r.returncode==0,'offline native shader link '+str(i)+': '+r.stdout+r.stderr);links.append(i)
  if i in (1,2,3,5,6):
   for old,new in ((vv,ov),(ff,of)):
    x=subprocess.check_output(['glslangValidator','-E',str(old)],text=True);y=subprocess.check_output(['glslangValidator','-E',str(new)],text=True);need(re.sub(r'\s+','',x)==re.sub(r'\s+','',y),'unrelated original native variant changed')
   unchanged.append(i)
 need(len(links)==13,'expected current native variants')
 rank=J(a.rank);palette=bytes(rank['packetBytes']);per=rank['originalPalettePermutation'];old=bytes(palette[per.index(i)]for i in range(192));inv={k:i for i,k in enumerate(old)};tailBytes=bytes(rank['displacementPacketBytes']+rank['keyTablePacketBytes']);need(len(tailBytes)==320 and rank['tableEnd']==16120,'current exact native rank tail')
 manifest=J(a.randomManifest);prior=J(a.itemBank/'random-item-page-receipt.json');need(prior['sourceManifestSHA256']==H(a.randomManifest) and len(prior['items'])==len(manifest['items'])==20,'fixed audit manifest')
 items=[];pages=a.out/'private-held-ground-pages';pages.mkdir()
 for i,r in enumerate(prior['items']):
  need(r['index']==i and r['sourceItemId']==manifest['items'][i],'fixed original source item')
  source=(a.itemBank/r['file']).read_bytes();need(len(source)==16384 and sha(source)==r['sha256'],'exact immutable original CIMI source receipt')
  raw=bytes(inv[k]for k in source);h=words(raw,0,25)
  need(h[0]==0x43494d49,'original item marker')
  rec={**r,'originalRawSHA256':r['sha256'],'heldSourceCandidate':False,'targetVisibleAdmission':False}
  if not r['admitted']:need(h[1]!=1 and r['refusal'],'source refused placeholder');items.append(rec);continue
  need(h[1]==1 and h[24]==fnv(h[:24]) and h[16]<=PAYLOAD_LIMIT and h[3]==1,'original qualified default held page extent')
  light=words(raw,15872,15);env=words(raw,16000,22)
  need(light[0]==0x43494c44 and light[14]==fnv(light[:14]) and light[2:6]==h[18:22] and env[0]==0x43494c4d and env[21]==fnv(env[:21]),'original native same-frame source light receipt')
  need(all(x==0 for x in raw[h[16]:15872]) and all(x==0 for x in raw[15947:16000]) and all(x==0 for x in raw[16110:]),'original source unrepresented old footer')
  n=bytearray(16384);n[:h[16]]=raw[:h[16]];n[FOOT_LIGHT:FOOT_LIGHT+75]=raw[15872:15947];n[FOOT_ENV:FOOT_ENV+110]=raw[16000:16110]
  # Retain exact original body/pose and source-era recipe, only new bank digest.
  staticSHA=sha(bytes(n[2048:15800]));h[17]=int(staticSHA[:8],16);h[24]=fnv(h[:24]);n[:125]=enc(h)
  wire=bytearray(palette[x]for x in n);wire[15800:16120]=tailBytes
  ni={k:i for i,k in enumerate(palette)};check=bytes(ni[x]for x in wire[:15800]);need(check[125:h[16]]==raw[125:h[16]] and words(check,FOOT_LIGHT,15)==light and words(check,FOOT_ENV,22)==env,'exact preserved original pose and immutable program/light symbols')
  path=pages/f'item-{i:02}.map';path.write_bytes(wire);rec.update({'rawSHA256':H(path),'rawFile':str(path.relative_to(a.out)),'heldSourceCandidate':True,'exactOriginalBodySymbols':h[16]-125,'nativeSameFrameLightWordChecks':37,'newStaticBankSymbolsSHA256':staticSHA});items.append(rec)
 receipt={'schema':'cim.native-ground-item-rank-source.v1','scope':__doc__,'exactBaseSHA1':a.base_sha1,'exactCandidateSHA1':p1,'candidateSHA256':H(pack),'sourceManifestSHA256':H(a.randomManifest),'sourceItemCount':20,'sourceHeldGroundPresentationCandidates':sum(x['heldSourceCandidate']for x in items),'sourceRefusals':sum(not x['heldSourceCandidate']for x in items),'allOtherAssetsByteExact':True,'nativeHandGUIAdmitted':False,'actualStockVisualAdmitted':False,'nativeRuntimeClockAdmitted':False,'offlineNativeLinks':links,'unrelatedStockVariantTokensExact':unchanged,'items':items}
 (a.out/'receipt.json').write_text(json.dumps(receipt,indent=2)+'\n');print({k:v for k,v in receipt.items()if k!='items'})
if __name__=='__main__':main()
