#!/usr/bin/env python3
"""Source-only single traversal callsite and source triangle loop convergence.
Retains exact native traversal, cap, order and fail-closed validation.
Input must already have converged static/moving native primitive source.
"""
import argparse,pathlib,re,hashlib,copy,json,zipfile,subprocess
from converge_native_ray_kernels import fn,replace_exact,need,sha,FP
P=pathlib.Path
def patch(s):
 before=s;proof={}
 def edit(name,fnedit):
  nonlocal s
  v=fn(s,name);new=fnedit(v);s=replace_exact(s,v,new);proof[name]={'beforeSHA256':sha(v),'afterSHA256':sha(new)}
 # Exact original two triangles, same winding. Single call site per native
 # lane; source native layer/alpha/tie decisions stay in source-specific code.
 t=fn(s,'cimVisTriangle');s=replace_exact(s,t,t+'''
uvec3 cimNativeQuadTriangleIndices(uint i){return i==0u?uvec3(0u,1u,2u):uvec3(2u,3u,0u);}
''')
 def terrain_quad(t):
  a='''vec3 a,b;bool aa=cimVisTriangle(ro,rd,p[0],p[1],p[2],minT,maxT,false,a),bb=cimVisTriangle(ro,rd,p[2],p[3],p[0],minT,maxT,false,b);
    if(!aa&&!bb)return true;
    uint layer,mat,ord;
    if(!cimTypedQ(slot,27u,layer)||!cimTypedQ(slot,44u,mat)||!cimTypedQ(slot,45u,ord)||ord!=slot||layer>=3u||mat>=h.materials)return false;
    if(aa&&!cimVisCandidateTriangle(h,slot,0u,a,layer,mat,p,found,best))return false;
    if(bb&&!cimVisCandidateTriangle(h,slot,1u,b,layer,mat,p,found,best))return false;'''
  b='''uint layer=0u,mat=0u,ord=0u;bool materialRead=false;
    for(uint triangle=0u;triangle<2u;triangle++){
        uvec3 k=cimNativeQuadTriangleIndices(triangle);vec3 tuv;
        if(!cimVisTriangle(ro,rd,p[int(k.x)],p[int(k.y)],p[int(k.z)],minT,maxT,false,tuv))continue;
        if(!materialRead){if(!cimTypedQ(slot,27u,layer)||!cimTypedQ(slot,44u,mat)||!cimTypedQ(slot,45u,ord)||ord!=slot||layer>=3u||mat>=h.materials)return false;materialRead=true;}
        if(!cimVisCandidateTriangle(h,slot,triangle,tuv,layer,mat,p,found,best))return false;
    }'''
  ct7='    if(cimCtxCT7&&(cimCtxCT7Valid&(1u<<cimCtxCT7Nominal))==0u){uint fallback;if(!cimTypedQ(slot,46u,fallback)||fallback>=h.materials)return false;mat=fallback;}'
  if ct7 in t:
   read='    if(!cimTypedQ(slot,27u,layer)||!cimTypedQ(slot,44u,mat)||!cimTypedQ(slot,45u,ord)||ord!=slot||layer>=3u||mat>=h.materials)return false;'
   a=replace_exact(a,read,read+'\n'+ct7)
   # Indexed CT7 only uses ordinary source branch. Preserve original fallback
   # selection once on material admission, before source texel decode.
   b=replace_exact(b,'return false;materialRead=true;}','return false;'+ct7.strip().replace('if(cimCtxCT7&&','if(!cimNativeCommonMovingRay&&cimCtxCT7&&')+'materialRead=true;}')
  return replace_exact(t,a,b)
 edit('cimVisQuadRay',terrain_quad)
 # Merge direct and BVH leaf geometry callsites. Same original DFS order:
 # right child pushed before left; leaf ordinals consumed in source order;
 # no skip/reorder between source blocks and visible hit updates.
 def terrain_nearest(t):
  old=fn(s,'cimVisNearest')
  # Validate original direct/BVH path before exact replacement.
  for anchor in ('if(h.count>8u)return false;','if(h.root==0xfffffffeu)','cimClosedBoxCandidates(h.ordinalCount,modelLo,modelHi,ro,rd,selectedMask)','uint stack[16]','if(++visits>128)return false;','uint first=meta&0x7ffffu,num=((meta>>19u)&3u)+1u','uint ord=(w>>((at&1u)*9u))&511u','stack[size++]=right;stack[size++]=n+1u;'):
   need(anchor in old,'native traversal source anchor changed '+anchor)
  need(t.count('cimVisQuadRay(')==2,'expected original direct/BVH callsites')
  return '''bool cimVisNearest(CimVisibleRayPage h,vec3 modelLo,vec3 modelHi,vec3 ro,vec3 rd,out CimVisibleHit hit){
    if(!cimVisSlab(modelLo,modelHi,ro,rd,0.00001,1.e20))return false;
    bool found=false;hit=CimVisibleHit(1.e20,0u,0u,vec3(0),vec4(0),vec3(0),vec3(0),vec3(0),vec3(0),uvec3(0));
    bool direct=h.root==0xffffffffu||(!cimNativeCommonMovingRay&&h.root==0xfffffffeu);
    uint mask=0xffu,directNext=0u,pending=0u,pendingCount=0u;
    uint stack[16];int size=0,visits=0;
    if(direct){
        if(h.count>8u)return false;
        if(h.root==0xfffffffeu){
            if(h.count!=6u)return false;
            uint selectedMask;
            if(cimClosedBoxCandidates(h.ordinalCount,modelLo,modelHi,ro,rd,selectedMask))mask=selectedMask;
        }
    }else{stack[0]=h.root;size=1;}
    while(true){
        uint ord;
        if(direct){
            while(directNext<h.count&&(mask&(1u<<directNext))==0u)directNext++;
            if(directNext>=h.count)break;
            ord=directNext++;
        }else{
            while(pendingCount==0u&&size>0){
                if(++visits>128)return false;uint n=stack[--size];vec3 lo,hi;uint meta;if(!cimVisNode(h,n,lo,hi,meta))return false;
                if(!cimVisSlab(lo,hi,ro,rd,0.00001,hit.t))continue;
                if((meta&0x800000u)!=0u){
                    uint first=meta&0x7ffffu,num=((meta>>19u)&3u)+1u;if(first>=h.ordinalCount||num>h.ordinalCount-first)return false;
                    pending=first;pendingCount=num;
                }else{
                    uint right=meta;if(right<=n+1u||right>=h.nodeCount||n+1u>=h.nodeCount||size+2>16)return false;
                    stack[size++]=right;stack[size++]=n+1u;
                }
            }
            if(pendingCount==0u)break;
            uint at=pending++,w;pendingCount--;
            if(!cimTypedB(12u+4u*h.nodeCount+(at>>1u),w)||w>0x3ffffu)return false;
            ord=(w>>((at&1u)*9u))&511u;if(ord>=h.count)return false;
        }
        float cap=hit.t;if(!cimVisQuadRay(h,ord,ro,rd,0.00001,cap,found,hit))return false;
    }
    return found;
}'''
 edit('cimVisNearest',terrain_nearest)
 def item(t):
  old='''vec3 tuv;float cap=best.t;if(cimVisTriangle(r,localRd,v[0].pos,v[1].pos,v[2].pos,.00001,cap,false,tuv)&&!cimItemRayCandidate(raw,h,v,uvec3(0,1,2),tuv,e.light,e.alias,p.layer,basis,best))return false;
   cap=best.t;if(cimVisTriangle(r,localRd,v[2].pos,v[3].pos,v[0].pos,.00001,cap,false,tuv)&&!cimItemRayCandidate(raw,h,v,uvec3(2,3,0),tuv,e.light,e.alias,p.layer,basis,best))return false;'''
  new='''for(uint triangle=0u;triangle<2u;triangle++){
    uvec3 k=cimNativeQuadTriangleIndices(triangle);vec3 tuv;float cap=best.t;
    if(cimVisTriangle(r,localRd,v[int(k.x)].pos,v[int(k.y)].pos,v[int(k.z)].pos,.00001,cap,false,tuv)&&!cimItemRayCandidate(raw,h,v,k,tuv,e.light,e.alias,p.layer,basis,best))return false;
   }'''
  return replace_exact(t,old,new)
 edit('cimItemRayEntity',item)
 def entity(t):
  a='''vec3 hit0,hit1;bool a=cimVisTriangle(localRo,localRd,p[0],p[1],p[2],.00001,best.t,true,hit0),b=cimVisTriangle(localRo,localRd,p[2],p[3],p[0],.00001,best.t,true,hit1);
   if(a&&hit0.x==best.t&&i+1u<best.quad)a=false;if(b&&hit1.x==best.t&&i+1u<best.quad)b=false;if(!a&&!b)continue;'''
  b='''vec3 hits[2];uint accepted=0u;float cap=best.t;uint previousQuad=best.quad;
   for(uint triangle=0u;triangle<2u;triangle++){
    uvec3 k=cimNativeQuadTriangleIndices(triangle);vec3 hit;
    if(!cimVisTriangle(localRo,localRd,p[int(k.x)],p[int(k.y)],p[int(k.z)],.00001,cap,true,hit))continue;
    if(hit.x==cap&&i+1u<previousQuad)continue;
    hits[int(triangle)]=hit;accepted|=1u<<triangle;
   }
   if(accepted==0u)continue;'''
  t=replace_exact(t,a,b)
  a='''if(a&&!cimNativeEntityRayTriangleColor(raw,tex,uv,ivec3(0,1,2),hit0,nativeNormal,diffuse,sourceLight,fogDistances,fogStart,i,best))return false;
   if(b&&hit1.x<=best.t&&!cimNativeEntityRayTriangleColor(raw,tex,uv,ivec3(2,3,0),hit1,nativeNormal,diffuse,sourceLight,fogDistances,fogStart,i,best))return false;'''
  b='''for(uint triangle=0u;triangle<2u;triangle++){
    if((accepted&(1u<<triangle))==0u)continue;
    vec3 hit=hits[int(triangle)];if(triangle!=0u&&hit.x>best.t)continue;
    if(!cimNativeEntityRayTriangleColor(raw,tex,uv,ivec3(cimNativeQuadTriangleIndices(triangle)),hit,nativeNormal,diffuse,sourceLight,fogDistances,fogStart,i,best))return false;
   }'''
  # Original conditional hit1.x<=best.t, preserve NaN acceptance semantics:
  # unknown/NaN is refused by original comparison, so preserve !<= exactly.
  b=b.replace('hit.x>best.t','!(hit.x<=best.t)')
  return replace_exact(t,a,b)
 edit('cimNativeEntityCompactRay',entity)
 counts={n:(before.count(n+'(')-1,s.count(n+'(')-1)for n in ('cimVisQuadRay','cimVisTriangle','cimVisCandidateTriangle','cimItemRayCandidate','cimNativeEntityRayTriangleColor')}
 return s,{'sourceBytesBefore':len(before.encode()),'sourceBytesAfter':len(s.encode()),'sourceFunctionChanges':proof,'callsiteCountsBeforeAfter':counts,'sourceOnly':True}
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('--base',type=P,required=True);a.add_argument('--exact-base-sha1',required=True);a.add_argument('--linked-dir',type=P,required=True);a.add_argument('--out',type=P,required=True);a=a.parse_args()
 need(hashlib.sha1(a.base.read_bytes()).hexdigest()==a.exact_base_sha1,'unexpected source convergence base');a.out.mkdir(parents=True,exist_ok=False)
 with zipfile.ZipFile(a.base)as z:
  sf,proof=patch(z.read(FP).decode());(a.out/'text.fsh').write_text(sf);dest=a.out/'CIM-LIVE-NATIVE-RENDERER-TRAVERSAL-CONVERGED-QA.zip'
  with zipfile.ZipFile(dest,'w',zipfile.ZIP_DEFLATED)as dst:
   for i in z.infolist():dst.writestr(copy.copy(i),sf.encode()if i.filename==FP else z.read(i.filename))
  with zipfile.ZipFile(dest)as zz:
   need(z.namelist()==zz.namelist(),'source exact entry order changed');unchanged=0
   for n in z.namelist():
    if n==FP:continue
    need(z.read(n)==zz.read(n),'unrelated original source resource changed '+n);unchanged+=1
  links=[]
  for vert in sorted(a.linked_dir.glob('text-*.vert')):
   frag=vert.with_suffix('.frag');need(frag.is_file(),'actual native variant absent')
   vv=a.out/vert.name;ff=a.out/frag.name;vv.write_bytes(vert.read_bytes());f,_=patch(frag.read_text());ff.write_text(f)
   r=subprocess.run(['glslangValidator','-l',str(vv),str(ff)],capture_output=True,text=True,timeout=60);(a.out/(vert.stem+'.log')).write_text(r.stdout+r.stderr);links.append({'variant':vert.stem,'exit':r.returncode});need(r.returncode==0,r.stdout+r.stderr)
  need(len(links)==8,'exact eight native variants required')
  proof.update(basePackSHA1=a.exact_base_sha1,candidatePackSHA1=hashlib.sha1(dest.read_bytes()).hexdigest(),candidatePackSHA256=sha(dest.read_bytes()),unchangedResourceEntries=unchanged,allEightNativeLinked=True,actualStockGPUorVisualMeasured=False)
  (a.out/'proof.json').write_text(json.dumps(proof,indent=2)+'\n');print(json.dumps(proof))
if __name__=='__main__':main()
