#!/usr/bin/env python3
"""Exact original native 65,536 sine-bit simplification for the combined source shader. Q46 three limbs, static four source-word corrections derived from the genuine original native table, no approximate final outputs. Original source terms, modes/geometry/maps and fallback unchanged. Only authenticated 128x128 raw map actor source can invoke this code. Native cold-link timing and framebuffer require actual stock testing."""
import argparse,decimal,hashlib,json,math,pathlib,re,struct,subprocess,zipfile
P=pathlib.Path;sha=lambda b:hashlib.sha256(b).hexdigest();sha1=lambda b:hashlib.sha1(b).hexdigest();V='assets/minecraft/shaders/core/text.vsh'
Q=1<<46;ORIGINAL_SHA='cdfaec6870788e193dff3f1ddfa3ca7d3f1a897042d78365a1fe3a433be3627d';CORR=(1355,2723,5182,5218)
B=65535
UNIT=6746518852
COEFF=[[43691,43690,2730],[34953,34952,136],[832,16436,3],[61907,2958,0],[58949,26,0],[11301,0,0],[54,0,0]]
def need(b,m):
 if not b:raise ValueError(m)
def limbs(v):return [(v>>(16*i))&B for i in range(3)]
def word(a):return sum(v<<(16*i)for i,v in enumerate(a))
stats={'maxColumnLow':0,'maxColumnCarry':0,'multiplicationControls':0,'minimumResultShift':32,'maximumResultShift':0}
def carry(terms,c):
 low=c+sum(t&B for t in terms);hi=sum(t>>16 for t in terms)
 out=(low&B,hi+(low>>16));stats['maxColumnLow']=max(stats['maxColumnLow'],low);stats['maxColumnCarry']=max(stats['maxColumnCarry'],out[1]);need(low<=0xffffffff and out[1]<=0xffffffff,'native u32 carry domain');return out
def mul(a,b):
 _,c=carry([a[0]*b[0]],0)
 _,c=carry([a[0]*b[1],a[1]*b[0]],c)
 l2,c=carry([a[0]*b[2],a[1]*b[1],a[2]*b[0]],c)
 l3,c=carry([a[1]*b[2],a[2]*b[1]],c)
 l4,l5=carry([a[2]*b[2]],c)
 r=[((l2>>14)|(l3<<2))&B,((l3>>14)|(l4<<2))&B,((l4>>14)|(l5<<2))&B]
 need(word(r)==word(a)*word(b)>>46,'exact Q46 convolution product or extent');stats['multiplicationControls']+=1;return r
def sub(a,b):
 x=(a[0]-b[0])&B;c=int(a[0]<b[0]);by=b[1]+c;y=(a[1]-by)&B;bz=b[2]+int(a[1]<by);z=(a[2]-bz)&B;r=[x,y,z];need(word(r)==word(a)-word(b),'exact Q46 subtraction');return r
def angle(i):
 a=46404*i;b=37407*i+(a>>16);c=i+(b>>16);r=[a&B,b&B,c&B];need(word(r)==UNIT*i,'exact source Q46 angle');return r
def floatbits(v):
 lo=v[0]|(v[1]<<16);hi=v[2];n=hi;k=32;need(hi>0,'non-axis exact source Q46 hi')
 for threshold,add in [(256,8),(16,4),(4,2),(2,1)]:
  if n>=threshold:n>>=add;k+=add
 shift=k-23;need(1<=shift<32,'safe Q46 float rounding shift');stats['minimumResultShift']=min(stats['minimumResultShift'],shift);stats['maximumResultShift']=max(stats['maximumResultShift'],shift)
 sig=((hi<<(32-shift))&0xffffffff)|(lo>>shift);rem=lo&((1<<shift)-1);half=1<<(shift-1)
 if rem>half or(rem==half and sig&1):sig+=1
 if sig==0x1000000:sig>>=1;k+=1
 raw=((k+81)<<23)|(sig&0x7fffff);expected=struct.unpack('<I',struct.pack('<f',word(v)/Q))[0];need(raw==expected,'exact Q46 independent rounding');return raw
def quarter(i):
 if i==0:return 0
 if i==16384:return 0x3f800000
 x=angle(i);xx=mul(x,x);p=COEFF[-1]
 for c in COEFF[-2::-1]:p=sub(c,mul(p,xx))
 return floatbits(mul(x,sub([0,0,16384],mul(p,xx))))
def proof(native):
 raw=native.read_bytes();need(len(raw)==65536*4 and sha(raw)==ORIGINAL_SHA,'exact actual original native Mth sine full table')
 orig=struct.unpack('<65536I',raw)
 decimal.getcontext().prec=100;pi=decimal.Decimal('3.141592653589793238462643383279502884197169399375105820974944592307816406286')
 need(UNIT==int(round(pi*decimal.Decimal(Q)/32768)),'source angle coefficient');need([word(c)for c in COEFF]==[int(round(decimal.Decimal(Q)/math.factorial(i)))for i in range(3,16,2)],'source polynomial coefficients')
 q=[quarter(i)for i in range(16385)];errors=tuple(i for i in range(len(q))if q[i]!=orig[i]);need(errors==CORR and all(q[i]+1==orig[i]for i in CORR),'exact original sparse quarter exception set')
 for i in CORR:q[i]+=1
 allbits=[]
 for i in range(65536):
  h=i>>14;t=i&16383;allbits.append(0x250d3132 if i==32768 else q[t if not(h&1)else 16384-t]^(0x80000000 if h&2 else 0))
 need(allbits==list(orig),'exact full original source sine bits after correction');return {'actualOriginalFullBits':len(orig),'candidateFullBitsSHA256':sha(struct.pack('<65536I',*allbits)),'originalNativeTableSHA256':sha(raw),'exactQuarterCorrectionIndices':list(CORR),'eachCorrectionULP':1,'originalLimbProductsPerQMultiply':16,'newLimbProductsPerQMultiply':9,'sourceArithmeticProof':stats}
GLSL='''// Exact original source full 65536-entry Mth sine via 3-limb Q46.
// Four genuine source quarter exceptions corrected below. No final approximations.
uint cimItemColumnQ46(uvec3 terms,uint carry,out uint digit){
    uvec3 low=terms&uvec3(65535u),high=terms>>uvec3(16u);
    uint sum=carry+low.x+low.y+low.z;
    digit=sum&65535u;return (sum>>16u)+high.x+high.y+high.z;
}
uvec3 cimItemFixedMulQ46(uvec3 a,uvec3 b){
    uint ignored,l2,l3,l4;
    uint c=cimItemColumnQ46(uvec3(a.x*b.x,0u,0u),0u,ignored);
    c=cimItemColumnQ46(uvec3(a.xy*b.yx,0u),c,ignored);
    c=cimItemColumnQ46(a*b.zyx,c,l2);
    c=cimItemColumnQ46(uvec3(a.yz*b.zy,0u),c,l3);
    uint l5=cimItemColumnQ46(uvec3(a.z*b.z,0u,0u),c,l4);
    return ((uvec3(l2,l3,l4)>>uvec3(14u))|(uvec3(l3,l4,l5)<<uvec3(2u)))&uvec3(65535u);
}
uvec3 cimItemFixedSubQ46(uvec3 a,uvec3 b){
    uint x=(a.x-b.x)&65535u,by=b.y+uint(a.x<b.x);
    uint y=(a.y-by)&65535u,bz=b.z+uint(a.y<by);
    return uvec3(x,y,(a.z-bz)&65535u);
}
uvec3 cimItemFixedSineAngle(uint index){
    uint a=46404u*index,b=37407u*index+(a>>16u),c=index+(b>>16u);
    return uvec3(a,b,c)&uvec3(65535u);
}
uint cimItemFixedFloatBitsQ46(uvec3 value){
    uint lo=value.x|(value.y<<16u),hi=value.z,n=hi,k=32u;
    if(n>=256u){n>>=8u;k+=8u;}
    if(n>=16u){n>>=4u;k+=4u;}
    if(n>=4u){n>>=2u;k+=2u;}
    if(n>=2u){k++;}
    uint shift=k-23u;
    uint sig=(hi<<(32u-shift))|(lo>>shift);
    uint remainder=lo&((1u<<shift)-1u),halfway=1u<<(shift-1u);
    if(remainder>halfway||(remainder==halfway&&(sig&1u)!=0u))sig++;
    if(sig==0x01000000u){sig>>=1u;k++;}
    return ((k+81u)<<23u)|(sig&0x007fffffu);
}
uint cimStockItemQuarterBits(uint i){
    if(i==0u)return 0u;
    if(i==16384u)return 0x3f800000u;
    const uvec3 c[7]=uvec3[7](
        uvec3(43691u,43690u,2730u),uvec3(34953u,34952u,136u),uvec3(832u,16436u,3u),
        uvec3(61907u,2958u,0u),uvec3(58949u,26u,0u),uvec3(11301u,0u,0u),uvec3(54u,0u,0u));
    uvec3 x=cimItemFixedSineAngle(i),xx=cimItemFixedMulQ46(x,x),p=c[6];
    // Main recognizes exactly 128x128 source map; runtime loop bound retains
    // exact six source terms without a statically replicated Horner call graph.
    int last=textureSize(Sampler0,0).x/16-3;if(last<0||last>5)return 0u;
    for(int k=last;k>=0;k--)p=cimItemFixedSubQ46(c[k],cimItemFixedMulQ46(p,xx));
    uvec3 y=cimItemFixedMulQ46(x,cimItemFixedSubQ46(uvec3(0u,0u,16384u),cimItemFixedMulQ46(p,xx)));
    uint r=cimItemFixedFloatBitsQ46(y);
    return r+uint(i==1355u||i==2723u||i==5182u||i==5218u);
}

'''
def transform(s):
 a=s.index('uvec4 cimItemFixedMulQ48(');b=s.index('uint cimStockItemSineBits(',a)
 need('for(int i=0;i<4;i++)'in s[a:b] and 'for(int k=5;k>=0;k--)'in s[a:b], 'exact original Q48 source code anchors')
 need('textureSize(Sampler0,0)==ivec2(128)&&cimGikRawMarker(Sampler0)'in s,'exact raw 128 width source admission')
 return s[:a]+GLSL+s[b:]
def main():
 p=argparse.ArgumentParser(description=__doc__);[p.add_argument(n,type=P)for n in ('base','expanded','native','out')];a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 facts=proof(a.native);pack=a.out/'CIM-GIK-SHARED-EXACT-Q46-QA.zip'
 with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as o:
  for n in z.namelist():
   x=z.read(n);o.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),transform(x.decode()).encode() if n==V else x)
 links=[];unchanged=[]
 for vv in sorted(a.expanded.glob('text-*.vert')):
  i=int(vv.stem.split('-')[-1]);ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name;ov.write_text(transform(vv.read_text()));of.write_bytes(ff.read_bytes())
  r=subprocess.run(['glslangValidator','-l',str(ov),str(of)],text=True,capture_output=True);(a.out/(vv.stem+'.link.log')).write_text(r.stdout+r.stderr);need(r.returncode==0,'native offline link '+str(i)+': '+r.stdout+r.stderr);links.append(i)
  if i in (1,2,3,4,5,6,11):
   x=subprocess.check_output(['glslangValidator','-E',str(vv)],text=True);y=subprocess.check_output(['glslangValidator','-E',str(ov)],text=True);need(re.sub(r'\s+','',x)==re.sub(r'\s+','',y),'unrelated native variant token change');unchanged.append(i)
 need(len(links)==13,'expected all native variants')
 with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack)as o:need(all(z.read(n)==o.read(n)for n in z.namelist()if n!=V),'unrelated source resource changed')
 r={'schema':'cim.shared.source.exact.q46.v1','scope':__doc__,**facts,'baseSHA1':sha1(a.base.read_bytes()),'packSHA1':sha1(pack.read_bytes()),'packSHA256':sha(pack.read_bytes()),'offlineNativeLinks':links,'unrelatedNativeVariantsTokenExact':unchanged,'nativeMapWireUnchanged':True,'nativeActualDriverTest':False,'nativeActualStockVisualTest':False};(a.out/'receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(json.dumps(r,indent=2))
if __name__=='__main__':main()
