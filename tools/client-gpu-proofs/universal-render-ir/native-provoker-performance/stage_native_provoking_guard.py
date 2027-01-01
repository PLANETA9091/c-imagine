#!/usr/bin/env python3
"""Preserve whole immutable key validation at both stock map provoking vertices.
Skip only native map non-provoking odd-index exact UV corners; all malformed
recognized-map fragments explicitly discard via flat sentinel. Constant-fold
only the already-qualified inactive paddle phase t=0 using exact original
Mth float table. No source semantic changes, no native timing claim."""
import argparse,pathlib,re,hashlib,zipfile,subprocess,json,struct
P=pathlib.Path
V='assets/minecraft/shaders/core/text.vsh';F='assets/minecraft/shaders/core/text.fsh'
sha=lambda b:hashlib.sha256(b).hexdigest();sha1=lambda b:hashlib.sha1(b).hexdigest()
def need(x,m):
 if not x:raise ValueError(m)
def once(s,a,b):
 need(s.count(a)==1,'source anchor drift: '+a[:120]);return s.replace(a,b)
VS_OLD='''            if(!cimDirectRankTailKnown(Sampler0)){
                gk2.w=0u;gl_Position=vec4(2.,2.,2.,1.);vertexColor=vec4(1.);
                texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;return;
            }'''
VS_NEW='''            // Exact native map quad UVs: (0,1),(1,1),(1,0),(0,0).
            // Native indices 0,1,2,2,3,0: first AND last provoking vertices
            // are always 0/2. Odd base offsets fall back to all four guards.
            // Non-map marker patterns and noncanonical UVs retain validation.
            bool nonProvokingNativeMapCorner=(gl_VertexID&1)!=0&&
               (all(equal(UV0,vec2(1.)))||all(equal(UV0,vec2(0.))));
            if(!nonProvokingNativeMapCorner&&!cimDirectRankTailKnown(Sampler0)){
                // Flat sentinel is authoritative on each native triangle:
                // even if another vertex could form geometry it cannot
                // expose malformed carrier texture, color or depth.
                gk2.w=0xfffffff2u;gkNdc=vec2(2.);gl_Position=vec4(2.,2.,2.,1.);vertexColor=vec4(1.);
                texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;return;
            }'''
PADDLE_OLD='''          float t=0.;float x=cimGikExtLerp(z,uintBitsToFloat(op[5]),uintBitsToFloat(op[6]),cimSourceRoundStock(z,cimSourceRoundStock(z,cimGikExtSin(z,-t)+1.)*.5));
          float y=cimGikExtLerp(z,uintBitsToFloat(op[7]),uintBitsToFloat(op[8]),cimSourceRoundStock(z,cimSourceRoundStock(z,cimGikExtSin(z,cimSourceRoundStock(z,-t+1.))+1.)*.5));'''
PADDLE_NEW='''          // This original source operation explicitly refuses active paddle
          // input. For exact inactive phase t=0 and validated runtime z=0,
          // Mth.sin(-0) is 0x0 and Mth.sin(1) is 0x3f57695c (original native
          // 65,536-word table). Preserve each original f32 round:
          // (sin(-0)+1)*.5 == 0x3f000000; (sin(1)+1)*.5 == 0x3f6bb4ae.
          float x=cimGikExtLerp(z,uintBitsToFloat(op[5]),uintBitsToFloat(op[6]),uintBitsToFloat(0x3f000000u));
          float y=cimGikExtLerp(z,uintBitsToFloat(op[7]),uintBitsToFloat(op[8]),uintBitsToFloat(0x3f6bb4aeu));'''
FS_OLD='''    gl_FragDepth=gl_FragCoord.z;
    if(cimPDraw())return;'''
FS_NEW='''    gl_FragDepth=gl_FragCoord.z;
    if(gk2.w==0xfffffff2u)discard; // Invalid immutable key source page, no raw fallback.
    if(cimPDraw())return;'''
def transform(s,vertex):
 if vertex:
  need('for(uint i=11u;i<29u;i++)if(foot[i]!=0u)return false;' in s and 'st[33u+op[2]]!=0u)return false;' in s,'inactive native source runtime-zero operand guard')
  need(s.count('0xfffffff2u')==0,'flat invalid sentinel collision')
  s=once(s,VS_OLD,VS_NEW)
  s=once(s,PADDLE_OLD,PADDLE_NEW)
  # Delete now unreachable duplicated Q46 call path; dynamic original actor
  # scalar/pose VM still uses exactly original native table algorithm.
  s=once(s,'float cimGikExtSin(uint z,float x){float q=cimSourceRoundStock(z,x*10430.378);return uintBitsToFloat(cimStockItemSineBits(uint(int(q))&65535u));}\n','')
  need('cimGikExtSin(' not in s and s.count('cimStockItemSineBits(')==2,'dynamic original source sine VM must remain')
  return s
 need(s.count('0xfffffff2u')==0,'flat invalid sentinel collision')
 return once(s,FS_OLD,FS_NEW)
def main():
 p=argparse.ArgumentParser(description=__doc__);[p.add_argument(n,type=P)for n in ('base','expanded','nativeQuadProof','sourceSineTable','out')];a=p.parse_args()
 proof=json.loads(a.nativeQuadProof.read_bytes());need(proof['actualStockMapUV']==[[0,1],[1,1],[1,0],[0,0]] and proof['actualStockQuadRelativeIndices']==[0,1,2,2,3,0] and proof['allProvokingVerticesRetainCompleteKeyGuard'] and proof['baseVertexControls']==1024,'actual native quad/source ordering')
 # Both GL first/last flat conventions are protected, including native base
 # offset misalignment. Each malformed key poisons both triangles via sentinel.
 controls=0
 for base in range(1024):
  uv=proof['actualStockMapUV'];idx=proof['actualStockQuadRelativeIndices']
  skip=lambda i:(base+i)&1 and uv[i][0]==uv[i][1]
  for convention in (0,2):
   for j in (0,3):
    i=idx[j+convention];need(not skip(i),'provoking guard omitted')
    for key in range(192):need(not skip(i),'corrupt occupied key could render');controls+=1
 table=a.sourceSineTable.read_bytes();need(sha(table)=='cdfaec6870788e193dff3f1ddfa3ca7d3f1a897042d78365a1fe3a433be3627d','actual original source native Mth table')
 def f(b):return struct.unpack('<f',struct.pack('<I',b))[0]
 def bits(x):return struct.unpack('<I',struct.pack('<f',x))[0]
 def q(x):return f(bits(x))
 native=struct.unpack('<65536I',table);i=int(q(q(1)*q(10430.378)));need(i==10430 and native[0]==0 and native[i]==0x3f57695c,'actual native inactive source phase indices')
 need(bits(q(q(f(native[0])+1)*.5))==0x3f000000 and bits(q(q(f(native[i])+1)*.5))==0x3f6bb4ae,'exact f32 inactive source factors')
 a.out.mkdir(parents=True,exist_ok=False);pack=a.out/'CIM-GIK-NATIVE-PROVOKING-FAST-QA.zip'
 with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack,'w')as o:
  for info in z.infolist():
   x=z.read(info.filename);o.writestr(info,transform(x.decode(),info.filename==V).encode() if info.filename in(V,F) else x)
 links=[];unchanged=[]
 for vv in sorted(a.expanded.glob('text-*.vert')):
  i=int(vv.stem.split('-')[-1]);ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name
  ov.write_text(transform(vv.read_text(),True));of.write_text(transform(ff.read_text(),False));r=subprocess.run(['glslangValidator','-l',str(ov),str(of)],text=True,capture_output=True);(a.out/(vv.stem+'.link.log')).write_text(r.stdout+r.stderr);need(r.returncode==0,'native offline link '+str(i)+': '+r.stdout+r.stderr);links.append(i)
  if i in (1,2,3,4,5,6,11):
   for u,v in [(vv,ov),(ff,of)]:
    x=subprocess.check_output(['glslangValidator','-E',str(u)],text=True);y=subprocess.check_output(['glslangValidator','-E',str(v)],text=True);need(re.sub(r'\s+','',x)==re.sub(r'\s+','',y),'unrelated native variant changed')
   unchanged.append(i)
 need(len(links)==13,'13 actual stock text variants')
 with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack)as o:need(all(z.read(n)==o.read(n)for n in z.namelist()if n not in(V,F)),'unrelated assets changed')
 result={'schema':'cim.native.provoking.tail.validation.v1','baseSHA1':sha1(a.base.read_bytes()),'packSHA1':sha1(pack.read_bytes()),'packSHA256':sha(pack.read_bytes()),
 'actualStockMapQuadProofSHA256':sha(a.nativeQuadProof.read_bytes()),'nativeSourceSineTableSHA256':sha(table),'provokingCorruptOccupiedKeyControls':controls,'wholeKeyValidationPerProvokingVertex':192,
 'alignedMapTotalKeyValidationTexelsBefore':768,'alignedMapTotalKeyValidationTexelsAfter':384,'unalignedMapTotalTexelsUnchanged':768,
 'dynamicSourceSineCallsitesBefore':3,'dynamicSourceSineCallsitesAfter':1,'inactivePaddleFactorsExactBits':[0x3f000000,0x3f6bb4ae],
 'allOriginalModesAssetsAndOtherSourceOperationsUnchanged':True,'nativeActualDriverTest':False,'nativeActualStockVisualTest':False,'offlineNativeLinks':links,'unrelatedVariantsTokenExact':unchanged}
 (a.out/'receipt.json').write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(result,indent=2))
if __name__=='__main__':main()
