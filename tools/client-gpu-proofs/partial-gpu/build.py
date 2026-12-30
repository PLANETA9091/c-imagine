import json, pathlib,struct, subprocess, numpy as np
import argparse
a=argparse.ArgumentParser();a.add_argument('--fixture',type=pathlib.Path,required=True);a.add_argument('--output',type=pathlib.Path,required=True);args=a.parse_args();D=args.output.resolve();P=args.fixture.resolve()
palette=json.loads((D/'stock-map-palette.json').read_text())['rgb']
page=(P/'partial-state-geometry.symbols').read_bytes()
def num(off,n):
    x=0
    for b in page[off:off+n]: x=x*192+b
    return x
h=[num(9+2*i,2) for i in range(11)]
stateoff,programoff,paletteoff,quadoff,ns,np_,nw,nq,row,pdigits,used=h
def numglsl():
 return 'const uint CIM_PARTIAL_RGB[192]=uint[192]('+','.join(str(v)+'u' for v in palette)+');\n'
s=numglsl()+'''uint partialRgb(int p){uvec3 c=uvec3(round(texelFetch(Sampler0,ivec2(p&127,p>>7),0).rgb*255.));return (c.r<<16u)|(c.g<<8u)|c.b;}
int partialSymbol(int p){if(p<0||p>=16384)return -1;uint rgb=partialRgb(p);int a=0,b=191;for(int i=0;i<8;i++){if(a>b)break;int mid=(a+b)/2;uint c=CIM_PARTIAL_RGB[mid];if(c==rgb)return mid;if(c<rgb)a=mid+1;else b=mid-1;}return -1;}
int partialNumber(int p,int n){int v=0;for(int i=0;i<n;i++){int b=partialSymbol(p+i);if(b<0)return -1;v=v*192+b;}return v;}
uint partialWord(int p){uint v=0u;for(int i=0;i<5;i++){int b=partialSymbol(p+i);if(b<0)return 0xffffffffu;v=v*192u+uint(b);}return v;}
'''
# Header pinned to this specific actual source dictionary version; no unbounded reads.
expected=page[:128]
s+='bool partialPageValid(){return textureSize(Sampler0,0)==ivec2(128)&&'+'&&'.join(f'partialRgb({i})=={palette[b]}u' for i,b in enumerate(expected) if i<96)+';}\n'
s+=f'''const int PARTIAL_SIDE=12, PARTIAL_STATE_OFFSET={stateoff},PARTIAL_PROGRAM_OFFSET={programoff},PARTIAL_WORD_OFFSET={paletteoff},PARTIAL_QUAD_OFFSET={quadoff},PARTIAL_NUM_STATES={ns},PARTIAL_NUM_PROGRAMS={np_},PARTIAL_NUM_WORDS={nw},PARTIAL_NUM_QUADS={nq},PARTIAL_ROW={row},PARTIAL_DIGITS={pdigits};
'''
s+='''
bool partialIn(ivec3 cell){return all(greaterThanEqual(cell,ivec3(0)))&&all(lessThan(cell,ivec3(PARTIAL_SIDE)));}
int partialState(ivec3 cell){if(!partialIn(cell))return 1;int idx=partialNumber(128+2*((cell.y*PARTIAL_SIDE+cell.z)*PARTIAL_SIDE+cell.x),2);if(idx<0||idx>=PARTIAL_NUM_STATES)return -1;return partialNumber(PARTIAL_STATE_OFFSET+idx*3,3);}
bool partialProgram(int state,out int start,out int count){for(int i=0;i<PARTIAL_NUM_PROGRAMS;i++){int p=PARTIAL_PROGRAM_OFFSET+8*i;if(partialNumber(p,3)==state){start=partialNumber(p+3,2);count=partialNumber(p+5,2);return start>=0&&count>0&&start+count<=PARTIAL_NUM_QUADS;}}return false;}
float partialAttr(int quad,int v,int k){int idx=partialNumber(PARTIAL_QUAD_OFFSET+quad*PARTIAL_ROW+8+(5*v+k)*PARTIAL_DIGITS,PARTIAL_DIGITS);if(idx<0||idx>=PARTIAL_NUM_WORDS)return uintBitsToFloat(0x7fc00000u);return uintBitsToFloat(partialWord(PARTIAL_WORD_OFFSET+idx*5));}
vec3 partialPosition(int q,int v){return vec3(partialAttr(q,v,0),partialAttr(q,v,1),partialAttr(q,v,2));}
vec2 partialUV(int q,int v){return vec2(partialAttr(q,v,3),partialAttr(q,v,4));}
bool partialTri(vec3 ro,vec3 rd,vec3 a,vec3 b,vec3 c,float lo,float hi,out float t,out vec2 bary){
 vec3 e1=b-a,e2=c-a,p=cross(rd,e2);float det=dot(e1,p);if(abs(det)<1.e-9)return false;
 float inv=1./det;vec3 s=ro-a;float u=dot(s,p)*inv;vec3 q=cross(s,e1);float v=dot(rd,q)*inv;t=dot(e2,q)*inv;bary=vec2(u,v);
 return u>=-1.e-7&&v>=-1.e-7&&u+v<=1.0000001&&t>=lo-2.e-6&&t<=hi+2.e-6&&t>=0.;
}
struct PartialHit {float t;int quad;int state;vec2 uv;};
int partialMin(vec3 p){return p.x<=p.y&&p.x<=p.z?0:(p.y<=p.z?1:2);}
bool partialTrace(vec3 ro,vec3 rd,out PartialHit result){
 result=PartialHit(-1.,-1,-1,vec2(-1));
 if(!partialPageValid())return false;
 vec3 ne,fa;
 for(int k=0;k<3;k++){
  if(abs(rd[k])<1.e-12){if(ro[k]<0.||ro[k]>float(PARTIAL_SIDE))return false;ne[k]=-1.e30;fa[k]=1.e30;}
  else{float a=-ro[k]/rd[k],b=(float(PARTIAL_SIDE)-ro[k])/rd[k];ne[k]=min(a,b);fa[k]=max(a,b);}
 }
 float lo=max(0.,max(ne.x,max(ne.y,ne.z))),hi=min(fa.x,min(fa.y,fa.z));if(hi<lo)return false;
 ivec3 cell=ivec3(floor(clamp(ro+rd*(lo+1.e-6),vec3(0),vec3(float(PARTIAL_SIDE)-1.e-5))));
 ivec3 stepV=ivec3(sign(rd));vec3 nextT,delta;
 for(int k=0;k<3;k++){if(abs(rd[k])<1.e-12){nextT[k]=1.e30;delta[k]=1.e30;}else{nextT[k]=(float(cell[k]+(stepV[k]>0?1:0))-ro[k])/rd[k];delta[k]=abs(1./rd[k]);}}
 for(int it=0;it<3*PARTIAL_SIDE+4;it++){
  if(!partialIn(cell)||lo>hi+2.e-6)return false;
  int k=partialMin(nextT);float end=min(nextT[k],hi),best=1.e30;
  // Conservative one-cell halo: source torches, ladders, levers can extend outside owner cell.
  for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++){
   ivec3 owner=cell+ivec3(dx,dy,dz);int state=partialState(owner),start,count;
   if(state==1)continue;
   if(state<=0||!partialProgram(state,start,count)){result.state=-2;return false;}
   for(int q=start;q<start+count;q++){
    vec3 a=partialPosition(q,0)+vec3(owner),b=partialPosition(q,1)+vec3(owner),c=partialPosition(q,2)+vec3(owner),d=partialPosition(q,3)+vec3(owner);
    float t;vec2 uv;int tri=-1;
    if(partialTri(ro,rd,a,b,c,lo,end,t,uv)&&t<best){best=t;tri=0;}
    float tt;vec2 buv;if(partialTri(ro,rd,c,d,a,lo,end,tt,buv)&&tt<best){best=tt;uv=buv;tri=1;}
    if(tri>=0){vec2 va=partialUV(q,tri==0?0:2),vb=partialUV(q,tri==0?1:3),vc=partialUV(q,tri==0?2:0);result=PartialHit(best,q,state,va*(1.-uv.x-uv.y)+vb*uv.x+vc*uv.y);}
   }
  }
  if(result.quad>=0)return true;
  lo=nextT[k];nextT[k]+=delta[k];cell[k]+=stepV[k];
 }
 return false;
}
'''
(D/'partial-ray.glsl').write_text(s)
(D/'ray.vert').write_text('#version 330 core\nvoid main(){gl_Position=vec4((gl_VertexID==1?3.:-1.),(gl_VertexID==2?3.:-1.),0.,1.);}\n')
(D/'ray.frag').write_text('#version 330 core\nuniform sampler2D Sampler0, Rays;layout(location=0)out vec4 outHit;\n'+s+'''void main(){ivec2 p=ivec2(gl_FragCoord.xy);int i=p.y*64+p.x;vec3 ro=texelFetch(Rays,ivec2(0,i),0).xyz,rd=texelFetch(Rays,ivec2(1,i),0).xyz;PartialHit h;partialTrace(ro,rd,h);outHit=vec4(h.t,float(h.quad),h.uv);}\n''')
subprocess.run(['glslangValidator','-l',str(D/'ray.vert'),str(D/'ray.frag')],check=True)
# Independent geometric oracle with actual compact page decoded back to original quads.
rays=np.asarray(json.loads((P/'ray-fixtures.json').read_text()))
np.column_stack((rays[:,:3],np.ones(len(rays)),rays[:,3:6],np.zeros(len(rays)))).astype('f4').tofile(D/'rays.rgba32f')
states=[num(stateoff+3*i,3)for i in range(ns)]
prog={num(programoff+8*i,3):(num(programoff+8*i+3,2),num(programoff+8*i+5,2))for i in range(np_)}
def fword(off):return struct.unpack('>f',struct.pack('>I',num(off,5)))[0]
verts=np.asarray([[[fword(paletteoff+num(quadoff+q*row+8+(5*v+k)*pdigits,pdigits)*5)for k in range(5)]for v in range(4)]for q in range(nq)])
for name, data in [('before',page),('after',(D/'map-after.symbols').read_bytes())]:
 tris=[];ids=[];uvs=[]
 for cell in range(1728):
  raw=states[data[128+cell*2]*192+data[129+cell*2]]
  if raw<=1:continue
  start,count=prog[raw];origin=np.asarray([cell%12,(cell//144)%12,(cell//12)%12])
  for q in range(start,start+count):
   for ix in ((0,1,2),(2,3,0)):
    tri=verts[q,list(ix)];tris.append(tri[:,:3]+origin);uvs.append(tri[:,3:]);ids.append(q)
 tri=np.asarray(tris);uvs=np.asarray(uvs);a=tri[:,0];e1=tri[:,1]-a;e2=tri[:,2]-a;n=np.cross(e1,e2)
 aa=np.einsum('ij,ij->i',e1,e1);bb=np.einsum('ij,ij->i',e2,e2);ab=np.einsum('ij,ij->i',e1,e2);det=aa*bb-ab*ab
 expected=np.full((len(rays),4),-1.,dtype='f8')
 for j,r in enumerate(rays):
  O,Dv=r[:3],r[3:6];den=n@Dv;valid=np.abs(den)>1e-11
  t=np.divide(np.einsum('ij,ij->i',n,a-O),den,out=np.full(len(n),np.inf),where=valid)
  P=O+t[:,None]*Dv;dv=P-a
  xx=np.einsum('ij,ij->i',dv,e1);yy=np.einsum('ij,ij->i',dv,e2)
  u=np.divide(bb*xx-ab*yy,det,out=np.full(len(n),-1.),where=abs(det)>1e-16);v=np.divide(aa*yy-ab*xx,det,out=np.full(len(n),-1.),where=abs(det)>1e-16)
  hit=valid&(t>=0)&(u>=-1e-9)&(v>=-1e-9)&(u+v<=1+1e-9)
  if hit.any():
   t[~hit]=np.inf;i=int(np.argmin(t));expected[j]=[t[i],ids[i],*(uvs[i,0]*(1-u[i]-v[i])+uvs[i,1]*u[i]+uvs[i,2]*v[i])]
 if name=='before':
  assert np.max(np.abs(expected[:,:2]-rays[:,6:]))<1e-7
 expected.tofile(D/f'expected-{name}.f64')
 print(name,'independent geometry hits',sum(expected[:,1]>=0))
