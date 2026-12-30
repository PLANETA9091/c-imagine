#!/usr/bin/env python3
"""Build the exact dual elected/explicit-face shader from verified prior pairs.
Usage: python3 build_dual_face.py ELECTED_DIR SHARED_FACE_DIR OUTPUT_DIR
No generated asset bytes are included; helper/source texture constants are copied only from the verified authorized prior shader input.
"""
from pathlib import Path
from hashlib import sha256
import argparse
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("elected",type=Path);parser.add_argument("shared",type=Path);parser.add_argument("output",type=Path)
a=parser.parse_args();base=a.shared;prior=a.elected;O=a.output
if O.resolve() in (base.resolve(),prior.resolve()):raise SystemExit("Refusing in-place transform")
expected_elected={"text.vsh":"12db5b659774eee8cbfd73de64073b2a87918d2955b0ec222a18aa8170e3434a","text.fsh":"df24e7cac9e3d8f6171b5155c4afdf83d93b278c73f82479c8f5d590aabd46f9"}
expected_shared={"text.vsh":"12db5b659774eee8cbfd73de64073b2a87918d2955b0ec222a18aa8170e3434a","text.fsh":"00d3d80b7ae721cded5d5f1267bcaca92fab0ccca790f44cf15086602b1f2206"}
for folder,expected in ((prior,expected_elected),(base,expected_shared)):
 for name,h in expected.items():
  if sha256((folder/name).read_bytes()).hexdigest()!=h:raise SystemExit("Unverified input: "+str(folder/name))
V=(base/'text.vsh').read_text();F=(base/'text.fsh').read_text();E=(prior/'text.fsh').read_text()
def replace(s,a,b):
 assert s.count(a)==1,(a,s.count(a));return s.replace(a,b)
def section(a,b):return E[E.index(a):E.index(b,E.index(a))]
helper=section('const int CC_CASING=','int ccDictUsed,ccDictWidth,ccDirections;')+'''int ccDirections=8;
ivec4 ccRaw(ivec3 p){
 if(any(lessThan(p,ivec3(0)))||any(greaterThanEqual(p,ivec3(12))))return ivec4(-1);
 int id=cvRead(144+2*((p.y*12+p.z)*12+p.x),2);if(id<1||id>=cimVarTile.x)return ivec4(-1);
 int a=3600+10*id;int x=cvRead(a,3),w=cvRead(a+3,2),y=cvRead(a+5,3),z=cvRead(a+8,2);
 if(x<1||w<0||y<0||z<0)return ivec4(-1);return ivec4(x,y,z,w);
}
'''+section('bool ccPanelOccluded(','int cvProgram(')+section('float ccAOBrightness(','layout(location=5) flat in vec3 cimCarrier;')+section('int majorMin(','vec3 ccInterpolatedLight(')+'''
// Compute one whole face's exact contextual mask and vertex AO on the
// client vertex path. 4x24-bit source receipts, losslessly packed in 3 uints.
// A different cell/face/piece always falls back to original fragment logic.
bool omegaEmitFace(out vec4 clip){
 vec3 p=Position-cimCarrier,nearest=round(p),d=p-nearest;vec3 ad=abs(d);int ax=majorMax(ad);
 if(abs(ad[ax]-.007890625)>.0015)return false;
 ivec3 n=ivec3(0);n[ax]=d[ax]<0.?1:-1;
 float u=UV0.x,v=UV0.y;vec3 stock;
 if(n.x>0)stock=vec3(.992109375,1.-v,u);
 else if(n.x<0)stock=vec3(.007890625,1.-v,1.-u);
 else if(n.y>0)stock=vec3(u,.992109375,1.-v);
 else if(n.y<0)stock=vec3(u,.007890625,v);
 else if(n.z>0)stock=vec3(1.-u,1.-v,.992109375);
 else stock=vec3(u,1.-v,.007890625);
 vec3 at=p-stock;ivec3 cell=ivec3(round(at));
 if(any(greaterThan(abs(at-vec3(cell)),vec3(.0015)))||any(lessThan(cell,ivec3(2)))||any(greaterThan(cell,ivec3(9))))return false;
 ivec4 raw=ccRaw(cell);if(raw.x<1||!ccKnownAO(raw))return false;
 int s=raw.x,aux=raw.w%18,mask=0,piece=cvRead(16122,1);bool partial=aux==5;
 if(aux!=1&&!partial)return false;if(piece<0||piece>=4||(!partial&&piece!=0))return false;
 if(partial&&(ccKind(s)==0||(raw.y!=CC_CASING&&raw.y!=CC_BASE)||ccVisible(cell,s,n)!=1))return false;
 vec3 lo=vec3(0),hi=vec3(1),move=vec3(0);
 if(partial&&!ccCrop(s,piece,n,lo,hi,move))return false;
 if(partial){vec3 boxLo,boxHi;ccBox(s,boxLo,boxHi);float surface=ccCorner(lo,hi,n,0)[ax]+move[ax];if(surface!=(n[ax]>0?boxHi[ax]:boxLo[ax]))return false;}
 if((partial&&raw.y!=CC_BASE)||s==CC_CASING){mask=ccMask(cell,s,n);if(mask<0||mask>255)return false;}
 vec3 origin=cimCarrier+vec3(cell);vec3 face=origin+ccCorner(lo,hi,n,0)+move;
 vec3 ro=(inverse(ModelViewMat)*vec4(0.,0.,0.,1.)).xyz;
 if(dot(vec3(n),ro-face)<-.001)return false;
 float values[4];int lights[4];if(!ccSourceAOFace(cell,n,ccCorner(lo,hi,n,0)+move,!partial,values,lights))return false;
 uvec4 packed=uvec4(0u);
 for(int i=0;i<4;i++){ivec3 l=ccEvaluateAO(n,ccCorner(lo,hi,n,i)+move,values,lights);if(any(lessThan(l,ivec3(0)))||any(greaterThan(l,ivec3(255))))return false;packed[i]=uint(l.x)|(uint(l.y)<<8u)|(uint(l.z)<<16u);}
 ivec3 c=cell-ivec3(2);int faceIndex=ccFace(n);uint key=uint(c.x|(c.y<<3)|(c.z<<6)|(faceIndex<<9)|(piece<<12)|(mask<<14));
 omegaProxy.yzw=ivec3(packed.x|((packed.y&255u)<<24u),(packed.y>>8u)|((packed.z&65535u)<<16u),(packed.z>>16u)|(packed.w<<8u));
 cimPage.y=int(key);cimPage.x=2;
 int start=max(1,cimVarTile.x-8);
 for(int i=start;i<cimVarTile.x;i++){int j=i-start;uint r=omegaResident(i);if(j<4)omegaResidentLo[j]=r;else omegaResidentHi[j-4]=r;}
 // Conservative screen cover of this one source face. The original DDA
 // is retained solely for exact visibility and depth; CT/AO are cached.
 vec2 mn=vec2(1.e20),mx=vec2(-1.e20);bool nearCross=false;
 for(int k=0;k<4;k++){vec4 q=ProjMat*ModelViewMat*vec4(origin+ccCorner(lo,hi,n,k)+move,1.);if(q.w<=.01){nearCross=true;continue;}vec2 p=q.xy/q.w;mn=min(mn,p);mx=max(mx,p);}
 if(nearCross){mn=vec2(-1.);mx=vec2(1.);}else{mn=clamp(mn-vec2(.0003),vec2(-1.),vec2(1.));mx=clamp(mx+vec2(.0003),vec2(-1.),vec2(1.));}
 vec4 pageBounds=cimTileScreenBounds(cimCarrier);mn=max(mn,pageBounds.xy);mx=min(mx,pageBounds.zw);if(any(greaterThan(mn,mx)))return false;
 cimNdc=mix(mn,mx,vec2(u,1.-v));clip=vec4(cimNdc,0.,1.);return true;
}
'''
helper+='''
// Optional explicit transport-only direct-piece certificate in the six
// reserved bytes after the existing election center footer. The complete
// canonical owner page remains immutable. Ordinary legacy maps remain raw.
bool omegaFaceTransport(){
 int piece=cvRead(16122,1);
 return piece>=0&&piece<4&&cvRead(124,2)+cvRead(138,2)<=16104&&cvRead(126,2)==16128&&cvRead(132,2)==256&&cvRead(16123,3)=='''+str(173*192*192+61*192+147)+'''&&cvRead(16126,2)=='''+str(29*192+111)+''';
}
'''
V=replace(V,'\n#endif\nvoid main() {','\n'+helper+'\n#endif\nvoid main() {')
V=replace(V,'      cimProxy=2;vec3 rawAnchorView=','''      if(omegaFaceTransport()){
       cimProxy=3;cimSourceParams();if(!cvOpen(cimVarTile,cimVarPage)||cvRead(143,1)!=1||cimSourceLight2.y!=1.){gl_Position=vec4(2.,2.,2.,1.);return;}
       ivec3 tile=ivec3(cimCoordinate(12),cimCoordinate(16),cimCoordinate(20));
       if(any(equal(tile,ivec3(-2147483647)))){gl_Position=vec4(2.,2.,2.,1.);return;}
       cimCarrier=vec3(tile-ivec3(2)-CameraBlockPos)+CameraOffset;vec4 clip;
       if(!omegaEmitFace(clip)){gl_Position=vec4(2.,2.,2.,1.);return;}
       gl_Position=clip;vertexColor=vec4(1.);texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;return;
      }
      cimProxy=2;vec3 rawAnchorView=''')
F=replace(F,'int slot=idx-max(1,cimVarTile.x-12);','int limit=(cimPage.x&2)!=0?8:12;int slot=idx-max(1,cimVarTile.x-limit);')
F=replace(F,'if(slot>=0&&slot<12)','if(slot>=0&&slot<limit)')
F=replace(F,'if(cimPage.x==1)discard;','if((cimPage.x&1)==1)discard;')
F=replace(F,'vec3 ccInterpolatedLight(ivec3 cell,ivec3 n,vec3 lo,vec3 hi,vec3 move,vec2 uv,bool fullCollision,ivec4 center,ivec4 forward){','''bool omegaCachedFace(ivec3 cell,ivec3 n,int piece){ivec3 c=cell-ivec3(2);int key=c.x|(c.y<<3)|(c.z<<6)|(ccFace(n)<<9)|(piece<<12);return (cimPage.x&2)!=0&&(cimPage.y&16383)==key;}
ivec3 omegaCachedLight(int i){uvec3 w=uvec3(omegaProxy.yzw);uint p=i==0?w.x:i==1?((w.x>>24u)|(w.y<<8u)):i==2?((w.y>>16u)|(w.z<<16u)):w.z>>8u;return ivec3(p&255u,(p>>8u)&255u,(p>>16u)&255u);}
vec3 ccInterpolatedLight(ivec3 cell,ivec3 n,vec3 lo,vec3 hi,vec3 move,vec2 uv,bool fullCollision,ivec4 center,ivec4 forward,bool cached){''')
F=replace(F,'if(!ccSourceAOFace(cell,n,ccCorner(lo,hi,n,0)+move,fullCollision,center,forward,faceValues,faceLights))discard;', 'if(!cached&&!ccSourceAOFace(cell,n,ccCorner(lo,hi,n,0)+move,fullCollision,center,forward,faceValues,faceLights))discard;')
F=replace(F,'ivec3 l=ccEvaluateAO(n,p,faceValues,faceLights);','ivec3 l=cached?omegaCachedLight(corner):ccEvaluateAO(n,p,faceValues,faceLights);')
F=replace(F,'vec4 surface;ivec4 forward=ccRaw(cell+n);','vec4 surface;bool cached=omegaCachedFace(cell,n,piece);if(cimProxy==3&&!cached)discard;ivec4 forward=cached?ivec4(0):ccRaw(cell+n);')
F=replace(F,'int mask=ccMask(cell,s,n,raw,forward);','int mask=cached?((cimPage.y>>14)&255):ccMask(cell,s,n,raw,forward);')
F=replace(F,'weight,!partial,raw,forward),1.);','weight,!partial,raw,forward,cached),1.);')
F=replace(F,'if(cimProxy==2){','if(cimProxy==2||cimProxy==3){')
expected={"text.vsh":"7bbc37d166c85a1facb40ff3c410d5ec82690de056517377cd7d1a70fc172d89","text.fsh":"c6863f9e491b509a79f932a694d0e39b2ab11cd1e8a34b9a85fa48c33d69118c"}
for name,source in (("text.vsh",V),("text.fsh",F)):
 if sha256(source.encode("utf-8")).hexdigest()!=expected[name]:raise SystemExit("Unexpected output hash: "+name)
O.mkdir(parents=True,exist_ok=True);(O/'text.vsh').write_text(V);(O/'text.fsh').write_text(F)
print("Verified exact dual shader",expected)
