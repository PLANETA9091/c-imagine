#!/usr/bin/env python3
"""Independent exact raw binary64-to-f32 limb conversion and native source
render-pose GPU candidate math. Actual original source frame endpoints
captured, synthetic IEEE754 controls explicit; no native GPU/draw claim.
"""
import argparse,json,pathlib,math,random,struct,hashlib,sys
from fractions import Fraction
import numpy as np
P=pathlib.Path
F=lambda v:struct.unpack('<f',struct.pack('<I',int(v)&0xffffffff))[0]
B=lambda v:struct.unpack('<I',struct.pack('<f',v))[0]
D=lambda v:struct.unpack('<d',struct.pack('<Q',v))[0]
W=lambda v:struct.unpack('<Q',struct.pack('<d',v))[0]
def need(x,m):
 if not x:raise ValueError(m)
def parts(w):
 e=(w>>52)&2047
 if e==2047:return None
 sig=w&((1<<52)-1);return sig|((1<<52)if e else 0),e-1023-52 if e else -1074,bool(w>>63)
def rr(sig,k):
 if k==0:return sig
 if k>64:return 0
 top=sig>>k;lo=sig&((1<<k)-1);half=1<<(k-1)
 return top+int(lo>half or lo==half and top&1)
def mag(sig,power):
 if not sig:return 0
 msb=sig.bit_length()-1;e=msb+power
 if e>127:return None
 if e< -150:return 0
 if e< -126:
  k=-149-power;return rr(sig,k)if k>0 else sig<<(-k)
 top=rr(sig,msb-23)if msb>23 else sig<<(23-msb)
 if top==1<<24:top>>=1;e+=1
 if e>127:return None
 return ((e+127)<<23)|(top&((1<<23)-1))
def conv(w):
 p=parts(w)
 if p is None:return None
 sig,ex,neg=p;m=mag(sig,ex)
 return None if m is None else m|(int(neg)<<31)
def split(w):
 p=parts(w)
 if p is None:return None
 sig,power,neg=p
 if not sig:return 0,0
 e=sig.bit_length()-1+power
 if e>24 or power>=0:return None
 n=-power;integer=sig>>n;rem=sig&((1<<n)-1);anchor=-integer if neg else integer
 if integer>30000000:return None
 if not rem:return anchor,0
 if not neg:return anchor,mag(rem,power)
 anchor-=1
 if n<64:return anchor,mag((1<<n)-rem,power)
 if e< -25:return anchor,B(1.)
 k=-power-24;steps=rr(rem,k)if k>0 else rem<<(-k)
 return anchor,B(1.-steps/16777216.)
def exactfrac(w):
 p=parts(w)
 if p is None:return None
 sig,e,neg=p
 r=Fraction(sig*(1<<e),1)if e>=0 else Fraction(sig,1<<(-e))
 return -r if neg else r
def ref_round_even(n,d):
 q,r=divmod(n,d);return q+int(2*r>d or 2*r==d and q&1)
def reference_f32(r,negative_zero=False):
 if not r:return (1<<31)if negative_zero else 0
 sign=int(r<0);x=abs(r);n,d=x.numerator,x.denominator
 e=n.bit_length()-d.bit_length()
 if e>=0:
  if n<d*(1<<e):e-=1
 else:
  if (n<<(-e))<d:e-=1
 if e>127:return None
 if e< -150:return sign<<31
 if e< -126:return (sign<<31)|ref_round_even(n<<149,d)
 k=23-e;top=ref_round_even(n<<k,d)if k>=0 else ref_round_even(n,d<<(-k))
 if top==1<<24:top>>=1;e+=1
 if e>127:return None
 return (sign<<31)|((e+127)<<23)|(top&8388607)
def f(x):return np.float32(x)
def v3(a):return np.asarray(a,dtype=np.float32)
def vlerp(a,b,t):return (a+(b-a)*t).astype(np.float32)
def qdot(a,b):return f(f(a[0]*b[0])+f(f(a[1]*b[1])+f(f(a[2]*b[2])+f(a[3]*b[3]))))
def slerp(a,b,t):
 c=qdot(a,b);ac=f(abs(c));wa=f(1-t);wb=f(t)
 if f(1-ac)>f(1e-6):
  count=f(1-f(ac*ac));inv=f(1/math.sqrt(float(count)));angle=f(math.atan2(float(f(count*inv)),float(ac)))
  wa=f(f(math.sin(float(f(f(1-t)*angle))))*inv);wb=f(f(math.sin(float(f(t*angle))))*inv)
 return (a*wa+b*(f(-wb)if c<0 else wb)).astype(np.float32)
def basis(q,p):
 u=q[:3];w=q[3]
 n=f(f(u[0]*u[0])+f(f(u[1]*u[1])+f(u[2]*u[2])))
 k=f(f(w*w)-n)
 dot=f(f(u[0]*p[0])+f(f(u[1]*p[1])+f(u[2]*p[2])))
 return (k*p+f(2)*u*dot+f(2)*w*np.cross(u,p)).astype(np.float32)
def exact_basis(q,p):
 u=np.asarray(q[:3]);w=q[3];return (w*w-u@u)*p+2*u*(u@p)+2*w*np.cross(u,p)
def endpoint(values,plot,cam,camFrac):
 w=[W(x)for x in values];ps=[];pv=[]
 for j in range(3):
  a,b=split(w[j]);ps.append(f(f(a-int(cam[j]))+f(F(b))))
  a,b=split(w[10+j]);pv.append(f(f(a-int(plot[j]))+f(F(b))))
 return (v3(ps)-v3(camFrac)).astype(np.float32),v3([F(conv(x))for x in w[3:7]]),v3(pv)
def main():
 a=argparse.ArgumentParser(description=__doc__)
 for name in ('pose_proof','source_fixture','raw_wire','gkl_module','palette','out'):a.add_argument(name,type=P)
 a=a.parse_args();rows=json.loads(a.pose_proof.read_bytes())['sourceActualFrameEndpointRows']
 rng=random.Random(775);controls=set([0,1,1<<63,(1<<63)|1,0x7ff0000000000000,0xfff0000000000000,0x7ff8000000000000])
 for i in range(50000):controls.add(rng.getrandbits(64));controls.add(W(rng.uniform(-30000000,30000000)))
 for e in range(-1074,26):
  try:
   x=math.ldexp(1.,e)
   for y in (x,math.nextafter(x,math.inf),math.nextafter(x,-math.inf)):
    controls.add(W(y));controls.add(W(-y))
  except OverflowError:pass
 for r in rows:
  for h in r['sourceExactRawBinary64EndpointWordsHex']:controls.update(struct.unpack('<13Q',bytes.fromhex(h)))
 conv_ok=split_ok=refuse=0
 for w in controls:
  x=exactfrac(w);got=conv(w)
  if x is None:need(got is None,'nonfinite source accepted');refuse+=1;continue
  want=reference_f32(x,w==1<<63)
  need(got==want,('raw double to float incorrect',hex(w),got,want));conv_ok+=1
  if abs(x)<=30000000:
   a0=x.numerator//x.denominator;got=split(w)
   need(got==(a0,reference_f32(x-a0)),('exact source integer fraction split differs',hex(w),got,a0,reference_f32(x-a0)));split_ok+=1
 frames=[json.loads(l)for l in (a.source_fixture/'native-visual-source.jsonl').open()]
 plot=(20481032,128,20481032);cell=v3((2,0,0));exact=[]
 for row in rows:
  fr=next(x for x in frames if x.get('visualEvent')=='actual-source-rendered-frame'and x['frameIndex']==row['sourceFrame'])
  p=np.array(fr['actualCameraXYZ']);cam=np.floor(p).astype(int);camFrac=v3(p-cam)
  raw=[struct.unpack('<13d',bytes.fromhex(h))for h in row['sourceExactRawBinary64EndpointWordsHex']]
  a0,q0,p0=endpoint(raw[0],plot,cam,camFrac);a1,q1,p1=endpoint(raw[1],plot,cam,camFrac)
  t=f(F(row['sourceNativePartialTickF32Bits']));q=slerp(q0,q1,t);trans=vlerp(a0,a1,t);pivot=vlerp(p0,p1,t)
  m=np.column_stack([basis(q,v3([int(i==j)for i in range(3)]))for j in range(3)]).astype(np.float32)
  origin=(trans+m@(cell-pivot)).astype(np.float32)
  draw=next(x for x in fr['nativeSourceDrawReceipts']if x['actualNativeRenderLayer']=='cutout_mipped')
  native=draw['actualNativeCachedRenderPose'];matrix=np.array(list(map(F,draw['actualUploadedModelViewF32Bits']))).reshape(4,4).T[:3,:3]
  # Original raw source local world position oracle from genuine native
  # cached source draw pose; exact source original native q geometry points
  # come from actual original native terrain bulk submissions.
  geometry=[z for z in frames if z.get('visualEvent')=='native-source-vertex-bulk-submission'and z['contextId']==3]
  points=[]
  for z in geometry:
   w=z['actualBakedQuad']['rawVertexWords']
   points.extend([[F(w[i*8+j])for j in range(3)]for i in range(4)])
  pts=np.array(points);oracle=np.array(native['position'])-p
  piv=np.array(native['rotationPoint'])-np.array(plot)
  maxpoint=0.
  for pt in pts:
   actual=oracle+exact_basis(native['quaternionXYZW'],pt+cell-piv)
   got=origin+m@v3(pt)
   maxpoint=max(maxpoint,float(np.max(np.abs(got-actual))))
  exact.append({'sourceActualFrame':row['sourceFrame'],'actualOriginalGeometryPointControls':len(pts),'maxSourceCameraRelativePointError':maxpoint,
   'maxOriginalUploadedNativeMatrixFloatError':float(np.max(np.abs(m-matrix))),'maxSourceQuaternionF32Error':float(np.max(np.abs(q-np.array(native['quaternionXYZW']))))})
  need(maxpoint<1e-4,'client GPU raw pose candidate excess precision error')
 # Exact raw native map word contract and corrupted source rows refuse.
 sys.path.insert(0,str(a.gkl_module.parent));import compile_gkl_context as g
 r=json.loads((a.raw_wire/'receipt.json').read_bytes());p=json.loads(a.palette.read_bytes())['packetBytes'];inv={b:i for i,b in enumerate(p)}
 rawmap=(a.raw_wire/r['sourceGKPPageFile']).read_bytes();need(hashlib.sha256(rawmap).hexdigest()==r['sourceGKPPageSHA256'],'actual source raw pose wire changed')
 raw=bytes(inv[x]for x in rawmap);at=r['rawSourceGKPAt'];w=[g.rd(raw,at+5*i)for i in range(77)];fw=[g.rd(raw,15600+5*i)for i in range(40)]
 def valid(q,b):
  return q[:2]==[0x43494750,1] and q[2:10]==[b[2],b[6],b[37],b[4],*b[7:11]] and q[12]==(q[10]+1)&0xffffffff and q[13]==(q[11]+int(q[12]==0))&0xffffffff and not(q[11]==0xffffffff and q[12]==0) and q[15:17]==[1,1] and q[17]!=0 and q[76]==g.fnv(q[:76]) and all(x==0 for x in b[11:29])
 need(valid(w,fw),'actual raw source GKP row binding')
 bad=0
 for ix in range(77):
  z=list(w);z[ix]^=1
  need(not valid(z,fw),'malformed pose checksum accepted');bad+=1
 for ix in [0,1,2,3,4,5,6,7,8,9,12,13,15,16,17]:
  z=list(w);z[ix]^=1;z[76]=g.fnv(z[:76])
  if ix==17: z[ix]=0;z[76]=g.fnv(z[:76])
  need(not valid(z,fw),'semantic source binding corruption accepted');bad+=1
 r={'scope':__doc__,'exactIEEE754Float32Conversions':conv_ok,'exactSourceIntegerFractionSplits':split_ok,'nonfiniteSourceRefusals':refuse,'rawSourcePoseBindingMutationsRefused':bad,
  'actualSourceFramePoseMath':exact,'maxSourceCameraRelativePointError':max(x['maxSourceCameraRelativePointError']for x in exact),
  'actualSourceNativeRawBinary64EndpointBytesRetained':208,'actualSourceGpuOrStockVisual':False,'targetLiveClockAdmitted':False}
 a.out.write_text(json.dumps(r,indent=2)+'\n');print(r)
if __name__=='__main__':main()
