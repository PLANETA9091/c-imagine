#!/usr/bin/env python3
"""Source-only exact common primitive/terrain geometry convergence.
Pinned a900 native shader, source resource/page ABI preserved. Device compile
cost and stock visuals are NOT measured here. No source-specific lighting,
wrapper bucket/layer/tie, moving source transforms or particle alpha checks
removed. A failed anchor refuses the candidate as source drift.
"""
import argparse,pathlib,re,hashlib,copy,json,zipfile,subprocess
P=pathlib.Path
EXPECTED='a900a4401bb58dd7d77dc9cd0aa89459ca4ea1d4'
APPROVED_BASES={EXPECTED,'50ab1d8e05ad775bd31b78aad762f0123d6244d5','fd532f5f6e1965219728f55dacf8a9a6411814aa'}
FP='assets/minecraft/shaders/core/text.fsh'
def need(x,reason):
 if not x:raise ValueError(reason)
def sha(x):return hashlib.sha256(x if isinstance(x,bytes) else x.encode()).hexdigest()
def replace_exact(s,a,b,n=1):
 need(s.count(a)==n,'source anchor count '+str(s.count(a))+' != '+str(n)+' '+a[:120])
 return s.replace(a,b)
def fn(s,name):
 # Named non-overloaded source functions; ignores call sites.
 pat=r'(?m)^\w+\s+'+re.escape(name)+r'\s*\([^;{}]*\)\s*\{'
 matches=list(re.finditer(pat,s));need(len(matches)==1,'native source function not unique '+name)
 m=matches[0];d=1;i=m.end()
 while d and i<len(s):
  if s[i]=='{':d+=1
  if s[i]=='}':d-=1
  i+=1
 need(d==0,'source function brace mismatch')
 return s[m.start():i]
def body_hash(s,name):return sha(fn(s,name))
def body(s,name):return fn(s,name).split('{',1)[1][:-1]
def patch(s,unify=True):
 before=s; removed={}; proof={}
 def drop(name):
  nonlocal s
  v=fn(s,name);removed[name]=sha(v);s=replace_exact(s,v,'')
 def edit(name,fnedit):
  nonlocal s
  v=fn(s,name);s=replace_exact(s,v,fnedit(v))
 # Shared slab exact expansion, including invariant eps and cap/min.
 for n in ('cimItemSlab','cimVoxyCommonSlab','cimNativeEntityPartSlab'):
  drop(n)
 for aa,bb,n in (
  ('cimItemSlab(p.lo,p.hi,r,localRd,best.t)','cimVisSlab(p.lo,p.hi,r,localRd,.00001,best.t)',1),
  ('cimVoxyCommonSlab(p-vec3(.000051),p+ext,ro,rd,best.t)','cimVisSlab(p-vec3(.000051),p+ext,ro,rd,.00001,best.t)',1),
  ('cimVoxyCommonSlab(lo,hi,ro,rd,hit.t)','cimVisSlab(lo,hi,ro,rd,.00001,hit.t)',1),
  ('cimNativeEntityPartSlab(d.lo,d.hi,localRo,localRd,best.t)','cimVisSlab(d.lo,d.hi,localRo,localRd,.00001,best.t)',1)):
  s=replace_exact(s,aa,bb,n)
 # Common original triangle kernel with explicit source cull mode, unchanged
 # determinant epsilon, barycentric arithmetic, cap and output.
 drop('cimItemTriangle');drop('cimNativeEntityRayTriangle')
 edit('cimVisTriangle',lambda t:replace_exact(replace_exact(t,'float minT,float maxT,out vec3 tuv','float minT,float maxT,bool sourceNoCull,out vec3 tuv'),'if(det<=1.e-12)return false;','if((sourceNoCull?abs(det):det)<=1.e-12)return false;'))
 s=replace_exact(s,'minT,maxT,a),bb=cimVisTriangle(ro,rd,p[2],p[3],p[0],minT,maxT,b)','minT,maxT,false,a),bb=cimVisTriangle(ro,rd,p[2],p[3],p[0],minT,maxT,false,b)',2)
 s=replace_exact(s,'cimItemTriangle(r,localRd,v[0].pos,v[1].pos,v[2].pos,cap,tuv)','cimVisTriangle(r,localRd,v[0].pos,v[1].pos,v[2].pos,.00001,cap,false,tuv)')
 s=replace_exact(s,'cimItemTriangle(r,localRd,v[2].pos,v[3].pos,v[0].pos,cap,tuv)','cimVisTriangle(r,localRd,v[2].pos,v[3].pos,v[0].pos,.00001,cap,false,tuv)')
 s=replace_exact(s,'cimNativeEntityRayTriangle(localRo,localRd,p[0],p[1],p[2],best.t,hit0)','cimVisTriangle(localRo,localRd,p[0],p[1],p[2],.00001,best.t,true,hit0)')
 s=replace_exact(s,'cimNativeEntityRayTriangle(localRo,localRd,p[2],p[3],p[0],best.t,hit1)','cimVisTriangle(localRo,localRd,p[2],p[3],p[0],.00001,best.t,true,hit1)')
 # Same original nearest-texel coordinate computation; material decoder and
 # source alpha admission remain distinct.
 uv_helper='''uvec2 cimNativeCommonNearestUV(vec2 uv,uvec2 size){return uvec2(clamp(floor(uv*vec2(size)),vec2(0),vec2(size-uvec2(1u))));}\n'''
 t=fn(s,'cimVisTriangle');s=replace_exact(s,t,t+'\n'+uv_helper)
 for expr,args,n in (
 ('uvec2(clamp(floor(uvSheet*vec2(w,hh)),vec2(0),vec2(w-1u,hh-1u)))','uvSheet,uvec2(w,hh)',2),
 ('uvec2(clamp(floor(uv*vec2(w,hh)),vec2(0),vec2(w-1u,hh-1u)))','uv,uvec2(w,hh)',2),
 ('uvec2(clamp(floor(uv*vec2(t.width,t.height)),vec2(0),vec2(t.width-1u,t.height-1u)))','uv,uvec2(t.width,t.height)',1),
 ('uvec2(clamp(floor(uv0*vec2(tex.width,tex.height)),vec2(0),vec2(tex.width-1u,tex.height-1u)))','uv0,uvec2(tex.width,tex.height)',1),
 ('uvec2(clamp(floor(uv*vec2(w,ht)),vec2(0),vec2(w-1u,ht-1u)))','uv,uvec2(w,ht)',1)):
  s=replace_exact(s,expr,'cimNativeCommonNearestUV('+args+')',n)
 # Source geometry convergence: retain native distinction as a runtime mode,
 # shared raw material/quad/traversal code. No duplicate wrapper bodies.
 if unify:
  moving_names=('cimSable_cimVisQuadPositions','cimSable_cimVisMaterial','cimSable_cimVisCandidateTriangle','cimSable_cimVisQuadRay','cimSable_cimVisNearest')
  for n in moving_names:drop(n)
  t=fn(s,'cimVisSlab');s=replace_exact(s,t,'bool cimNativeCommonMovingRay;\nvec3 cimNativeCommonRO,cimNativeCommonRD;\n'+t)
  def mat(t):
   t=replace_exact(t,'||cimCtxCullOnly()||grid==0u','||(!cimNativeCommonMovingRay&&cimCtxCullOnly())||grid==0u')
   t=replace_exact(t,'if(cimCtxFaceActive()&&!cimCtxCullOnly()&&(cimCtxFaceWords.x&0x20000000u)==0u)return false;','if(cimCtxFaceActive()&&(cimNativeCommonMovingRay||(!cimCtxCullOnly()&&(cimCtxFaceWords.x&0x20000000u)==0u)))return false;')
   t=replace_exact(t,'opaque=tex.a==1.;\n    return a[4]!=1u||opaque;','opaque=cimNativeCommonMovingRay?(a[4]==1u):(tex.a==1.);\n    return cimNativeCommonMovingRay?(!opaque||tex.a==1.):(a[4]!=1u||opaque);')
   return t
  edit('cimVisMaterial',mat)
  edit('cimVisCandidateTriangle',lambda t:replace_exact(t,'if(!opaque||any(notEqual(a,vec3(1.))))','if((cimNativeCommonMovingRay?(tex.a!=1.):!opaque)||any(notEqual(a,vec3(1.))))'))
  def quad(t):
   t=replace_exact(t,'uint rectFlags;if(!cimTypedQ(slot,3u,rectFlags))return false;','''uint rectFlags=0u;
    if(cimNativeCommonMovingRay){
      if(cimCtxFaceActive()){uint f;if(!cimTypedQ(slot,1u,f)||f>=6u)return false;
       cimCtxFaceTile=cimCtxFaceValue(f);if(cimCtxFaceTile==64u)return true;if(cimCtxFaceTile>63u)return false;}
    }else{
    if(!cimTypedQ(slot,3u,rectFlags))return false;''')
   t=replace_exact(t,'vec3 p[4];if(!cimVisQuadPositions','}\n    vec3 p[4];if(!cimVisQuadPositions')
   return t
  edit('cimVisQuadRay',quad)
  edit('cimVisNearest',lambda t:replace_exact(t,'if(h.root==0xffffffffu||h.root==0xfffffffeu)','if(h.root==0xffffffffu||(!cimNativeCommonMovingRay&&h.root==0xfffffffeu))'))
  s=replace_exact(s,'cimSable_cimVisNearest(h,a.lo,a.hi,sceneRo-origin,sceneRd,hit)','cimVisNearest(h,a.lo,a.hi,sceneRo-origin,sceneRd,hit)')
  # Shared camera reconstruction computed only for native CIME, CIMI,
  # ordinary/moving/fly geometry marker. Voxy derivatives remain in their
  # original branch, particle and normal text unaffected.
  common='''cimNativeCommonMovingRay=(cimClusterMeta2.w&0x08000001u)==0x08000001u;
    if((cimClusterMeta2.w&1u)!=0u||cimClusterMeta2.w==0xfffffff4u||cimClusterMeta2.w==0xfffffff6u||cimClusterMeta2.w==0xfffffffcu){
        mat4 invView=inverse(ModelViewMat),invProj=inverse(ProjMat);
        cimNativeCommonRO=(invView*vec4(0,0,0,1)).xyz;
        vec4 farP=invProj*vec4(cimClusterNdc,0,1);cimNativeCommonRD=normalize((invView*vec4(farP.xyz,0)).xyz);
    }
    '''
  marker='gl_FragDepth=gl_FragCoord.z;\n    if(cimClusterMeta2.w==CIM_VOXY_MODE)'
  indexed='gl_FragDepth=gl_FragCoord.z;\n    if(cimClusterMeta2.w==0xfffffff2u){cimIndexedCommonFragment();return;}\n    if(cimClusterMeta2.w==CIM_VOXY_MODE)'
  anchor=marker if marker in s else indexed
  s=replace_exact(s,anchor,anchor.replace('gl_FragDepth=gl_FragCoord.z;\n    ','gl_FragDepth=gl_FragCoord.z;\n    '+common,1))
  # Move camera expressions out only of exact target geometry branches.
  ray_pattern=r'mat4 invView=inverse\(ModelViewMat\),invProj=inverse\(ProjMat\);\s*vec3 ro=\(invView\*vec4\(0,0,0,1\)\)\.xyz;\s*vec4 farP=invProj\*vec4\(cimClusterNdc,0,1\);vec3 rd=normalize\(\(invView\*vec4\(farP.xyz,0\)\)\.xyz\);'
  m=list(re.finditer(ray_pattern,s));need(len(m)==6,'native exact camera reconstruction count')
  # Voxy branch uses derivative rx/ry and must remain originally scoped.
  skip=[v for v in m if 'vec3 origin=vec3(cimOriginalVoxySectionBlockOrigin' in s[v.end():v.end()+120]]
  need(len(skip)==1,'native Voxy derivative ray identity')
  for v in reversed(m):
   if v==skip[0]:continue
   s=s[:v.start()]+'vec3 ro=cimNativeCommonRO,rd=cimNativeCommonRD;'+s[v.end():]
  proof['cameraRayReconstructionSitesBefore']=6;proof['cameraRayReconstructionSitesAfter']=2
 # Exact source distinctions flags, no cull and original tie order preserved.
 for n in removed:need(n+'(' not in s,'stale source helper '+n)
 proof.update(sourceBytesBefore=len(before.encode()),sourceBytesAfter=len(s.encode()),removedOriginalFunctionSHA256=removed,sourceOnly=True)
 return s,proof
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('--base',type=P,required=True);a.add_argument('--linked-dir',type=P,required=True);a.add_argument('--out',type=P,required=True);a.add_argument('--primitive-only',action='store_true');a.add_argument('--exact-base-sha1',default=EXPECTED);a=a.parse_args()
 need(a.exact_base_sha1 in APPROVED_BASES and hashlib.sha1(a.base.read_bytes()).hexdigest()==a.exact_base_sha1,'unrecognized frozen candidate');a.out.mkdir(parents=True,exist_ok=False)
 with zipfile.ZipFile(a.base) as z:
  sf,proof=patch(z.read(FP).decode(),not a.primitive_only);(a.out/'text.fsh').write_text(sf)
  dest=a.out/'CIM-LIVE-NATIVE-RENDERER-GEOMETRY-CONVERGED-QA.zip'
  with zipfile.ZipFile(dest,'w',zipfile.ZIP_DEFLATED)as dst:
   for i in z.infolist():dst.writestr(copy.copy(i),sf.encode()if i.filename==FP else z.read(i.filename))
  with zipfile.ZipFile(dest)as zz:
   need(z.namelist()==zz.namelist(),'source exact entry order changed');unchanged=0
   for n in z.namelist():
    if n==FP:continue
    need(z.read(n)==zz.read(n),'unrelated native resource changed '+n);unchanged+=1
  links=[]
  for vert in sorted(a.linked_dir.glob('text-*.vert')):
   frag=vert.with_suffix('.frag');need(frag.is_file(),'actual native variant absent')
   vv=a.out/vert.name;ff=a.out/frag.name;vv.write_bytes(vert.read_bytes());f,_=patch(frag.read_text(),not a.primitive_only);ff.write_text(f)
   r=subprocess.run(['glslangValidator','-l',str(vv),str(ff)],capture_output=True,text=True,timeout=60);(a.out/(vert.stem+'.log')).write_text(r.stdout+r.stderr);links.append({'variant':vert.stem,'exit':r.returncode});need(r.returncode==0,r.stdout+r.stderr)
  need(len(links)==8,'exact eight native variants required')
  proof.update(basePackSHA1=a.exact_base_sha1,candidatePackSHA1=hashlib.sha1(dest.read_bytes()).hexdigest(),candidatePackSHA256=sha(dest.read_bytes()),unchangedResourceEntries=unchanged,allEightNativeLinked=True,actualStockGPUorVisualMeasured=False)
  (a.out/'proof.json').write_text(json.dumps(proof,indent=2)+'\n');print(json.dumps(proof))
if __name__=='__main__':main()
