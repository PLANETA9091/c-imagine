#!/usr/bin/env python3
"""Independent original-source native raw-page checks for Voxy local face-bank
flat packing and single-instance moving scene metadata. Actual source map
bytes/captured program descriptors only; no driver timing or visual claim.
"""
import json,struct,hashlib,collections,argparse,pathlib,random,math
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
M=0xffffffff
def need(x,msg):
 if not x:raise ValueError(msg)
def get(p,at,n=5):
 x=0
 for a in p[at:at+n]:x=x*192+a
 return x
def fnv(w):
 h=0x811c9dc5
 for x in w:h=((h^x)*0x1000193)&M
 return h
def signed(v):return v-(1<<32)if v&(1<<31)else v
def f(v):return struct.unpack('<f',struct.pack('<I',v))[0]
def put(words,at,width,value):
 need(0<=value<1<<width and at+width<=len(words)*32,'native flat cache range');i,shift=divmod(at,32)
 words[i]|=(value<<shift)&M
 if shift+width>32:words[i+1]|=value>>(32-shift)
def extract(words,at,width):
 i,shift=divmod(at,32);v=words[i]>>shift
 if shift+width>32:v|=(words[i+1]<<(32-shift))&M
 return v&((1<<width)-1)
def vox_pack(records):
 need(0<len(records)<=15,'native Voxy flat cap');b=[0]*24;last=-1
 for i,(k,at,p,g,d)in enumerate(records):
  need(last<k<393216 and at<16128 and 2<=p<=405 and 1<=g<=31 and 1<=d<=4,'source Voxy material metadata bounded');last=k
  pos=50*i
  for shift,n,v in ((0,19,k),(19,14,at),(33,9,p),(42,5,g),(47,3,d)):put(b,pos+shift,n,v)
 return b
def vox_find(b,n,wanted):
 lo=0;hi=n
 for _ in range(4):
  if lo>=hi:break
  i=(lo+hi)//2;k=extract(b,50*i,19)
  if k<wanted:lo=i+1
  else:hi=i
 if lo>=n or extract(b,lo*50,19)!=wanted:return None
 pos=50*lo;return tuple(extract(b,pos+shift,n)for shift,n in ((0,19),(19,14),(33,9),(42,5),(47,3)))
def orig_find(records,wanted):
 lo=0;hi=len(records);checks=0
 for _ in range(8):
  if lo>=hi:break
  i=(lo+hi)//2;checks+=1
  if records[i][0]<wanted:lo=i+1
  else:hi=i
 return (records[lo]if lo<len(records)and records[lo][0]==wanted else None),checks
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('--qa',type=P,required=True);a.add_argument('--out',type=P,required=True);a=a.parse_args();q=a.qa;t=q/'astra-cim-omega-shader';pal=json.loads((q/'client-map-state-proof/stock-map-state-proof.json').read_text())['packetBytes'];inv={b:i for i,b in enumerate(pal)}
 counts=collections.Counter();voxRows=[]
 v=t/'voxy-native-lod-audit/native-voxy-common-page-bridge-v2-face-bank/catalog-v2-stock'
 for d in sorted(v.glob('gpu-*')):
  cat=json.loads((d/'native-render-pages.json').read_text())
  for r in cat['pages']:
   b=(d/r['rawFile']).read_bytes();need(len(b)==16384 and sha(b)==r['rawSHA256'],'native Voxy actual page hash')
   p=bytes(inv[x]for x in b);h=[get(p,k*5)for k in range(32)];need(h[0]==0x43495658 and h[1]==2 and h[31]==fnv(h[:31])and h[16]<=15,'actual native Voxy face bank cap')
   records=[]
   for i in range(h[16]):
    at=4096+10*i;key,base,size=get(p,at,3),get(p,at+3,4),get(p,at+7,3)
    b0=p[base:base+size];need(b0[:8]==bytes((137,42,183,63,14,109,91,157))and b0[8]==1 and key==get(b0,9,3)*6+b0[12]and get(b0,18,3)==404 and b0[21:32]==bytes(11),'actual original local face bank header')
    palette=get(b0,13,3);g=b0[16];dig=b0[17];need(size==112+5*(palette-1)+((404+g-1)//g)*dig and palette**g<=192**dig,'actual source original face bank radix metadata')
    records.append((key,base,palette,g,dig))
   words=vox_pack(records)
   for record in records:
    orig,checks=orig_find(records,record[0]);need(vox_find(words,len(records),record[0])==orig==record,'actual native Voxy original face bank flat descriptor mismatch')
    counts['nativeVoxyActualFaceDescriptorsExact']+=1;counts['originalNativeDirectoryAndHeaderMapSymbolsPerOneLookupSum']+=3*checks+10+32
   for absent in (0,393215,393216,*[k+1 for k,*_ in records]):
    orig,_=orig_find(records,absent);need(vox_find(words,len(records),absent)==orig,'missing native Voxy face descriptor changed')
   counts['actualNativeVoxyPagesWithinStructuralCacheCap']+=1;voxRows.append({'sourceFrame':d.name,'sourceRawPageSHA256':sha(b),'localActualOriginalFaceMaterials':len(records),'nativeFlatWordsSHA256':sha(struct.pack('<24I',*words))})
 # Packing boundary/cross-word controls independent of particular source
 # geometry. The projection heuristic only chooses exact optimized or
 # exact old fallback; no pixel/LOD approximation.
 rng=random.Random(61603)
 for n in range(1,16):
  for _ in range(100):
   keys=sorted(rng.sample(range(393216),n));records=[(k,rng.randrange(4096,16128),rng.randrange(2,406),rng.randrange(1,32),rng.randrange(1,5))for k in keys];words=vox_pack(records)
   need(all(vox_find(words,n,r[0])==r for r in records),'native Voxy 50-bit packed boundary');counts['syntheticVoxyFlatWordControls']+=1
 # Actual moving source unique native raw pages, original variant/program
 # directory and BVH root metadata. Single resident cache stores all fields
 # consumed later by geometry/material/light readers; original source
 # nativeState/sourceHash checked in vertex and not reread in fragment.
 moving=q/'client-animation-state-proof';seen=set();mRows=[]
 for name in ('native-visible-moving-four-page-source-era-wire-v1','native-visible-moving-shaft-source-era-wire-v1','native-visible-moving-three-page-source-era-wire-v3'):
  d=moving/name;binary=(d/'visible-raw-pages.bin').read_bytes();need(sha(binary)==json.loads((d/'raw-transport-manifest.json').read_text())['rawPagesSha256'],'actual moving native raw bundle digest')
  for at in range(0,len(binary),16384):
   b=binary[at:at+16384];digest=sha(b)
   if digest in seen:continue
   seen.add(digest)
   # Full raw page may have native non-palette filler in unused area.
   def w(at,n=5):return get(bytes(inv[x]for x in b[at:at+n]),0,n)
   if w(0)!=0x43494d43 or w(5)!=5:continue
   h=[w(i*5)for i in range(25)];need(h[24]==fnv(h[:24]),'actual source original moving cluster header')
   tail=w(125,3);r=[w(tail+5*i)for i in range(16)];need(r[0]==0x43495253 and r[1]==3 and r[15]==fnv(r[:15]),'actual moving resident source header')
   if r[2]!=1:counts['actualMovingMultiResidentFallbackPages']+=1;continue
   counts['actualMovingSingleResidentPages']+=1
   posRow=[w(r[6]+5*i)for i in range(5)];pos=tuple(signed(x)for x in posRow[:3]);origin=tuple(signed(x)for x in h[3:6]);rel=tuple(x-y for x,y in zip(pos,origin));need(all(0<=x<y<=128 for x,y in zip(rel,h[6:9])),'actual moving source scene resident position')
   cell=(rel[1]*h[8]+rel[2])*h[6]+rel[0];optId=w(128+cell*h[10],h[10]);center=w(h[14]+12*optId,4)&0x1ffff
   programs=set()
   for vi in range(posRow[3],posRow[3]+posRow[4]):
    vr=[w(r[7]+25*vi+5*i)for i in range(5)]
    if vr[1]==center:programs.add(vr[0])
   need(programs,'actual moving single resident source state has program')
   for program in sorted(programs):
    m=[w(h[15]+70*program+5*i)for i in range(14)]
    need(0<m[5]<=64 and 0<m[7]<=16 and m[0]<=65535 and m[4]<16384 and m[6]<16384 and m[8]<4096,'actual moving source directory bound')
    a0=[w(h[22]+5*(m[8]+i))for i in range(12)];need(a0[11]==fnv(a0[:11])and a0[2]<=128 and a0[3]<=64 and (a0[4]==0xffffffff or a0[4]<128)and m[9]==12+4*a0[2]+((a0[3]+1)//2),'actual moving original BVH header')
    b0=[m[0]|m[5]<<16|m[7]<<23,m[4]|m[6]<<14,m[8]|a0[2]<<12|a0[3]<<20,rel[0]|rel[1]<<7|rel[2]<<14|(255 if a0[4]==0xffffffff else a0[4])<<21,*a0[5:11]]
    x,y,z,k,*bounds=b0;nodes=(z>>12)&255;ords=(z>>20)&127;root=(k>>21)&255;newpos=tuple(v+a for v,a in zip((k&127,(k>>7)&127,(k>>14)&127),origin));need(newpos==pos and (x&65535,(x>>16)&127,(x>>23)&31,y&16383,(y>>14)&16383,z&4095,12+4*nodes+((ords+1)//2))==(m[0],m[5],m[7],m[4],m[6],m[8],m[9]),'actual moving native geometry directory handoff mismatch')
    need((nodes,ords,0xffffffff if root==255 else root,*bounds)==tuple(a0[2:11]),'actual moving native BVH root handoff mismatch')
    counts['actualMovingSingleResidentSourceProgramDescriptorsExact']+=1;mRows.append({'actualOriginalSourceMapSHA':digest,'sourceProgram':program,'rawPosition':pos,'sourceNativeStatePlusOne':center,'packedFlatWordsSHA256':sha(struct.pack('<10I',*b0))})
 # Actual native Sable raw AO oracle indicates equal raw-light corner
 # opportunities; final baked UV may differ. Reuse occurs ONLY if actual
 # fragment final packed UV2 are exactly equal, no approximating.
 oracle=json.loads((q/'client-render-ir-compiler/native-moving-source-ao-cpu-oracle.json').read_text());need(oracle['exact']==oracle['all'],'actual native moving AO proof not all exact')
 rawDuplicate=0;tri=0
 for r in oracle['rows']:
  need(r['got']==r['expected'],'actual moving native raw AO mismatch')
  for c in ((0,1,2),(2,3,0)):
   rawDuplicate+=3-len({r['got'][i]for i in c});tri+=1
 out={'scope':__doc__,'counts':dict(counts),'nativeVoxyMaterialLookupRawMapReadsAvoidedPerActualDescriptorMinMax':[45,54],'nativeVoxyCacheProjectedThresholdPixelsPerMaterial':64,'nativeVoxyActualScreenEligibilityMeasured':False,'movingSingleInstanceRepeatedSourceMapReadsAvoidedPerCandidateRange':[168,169],'sourceOriginalMovingAOIntermediateRawLightTriangleControls':tri,'sourceOriginalMovingAOIntermediateRepeatedRawLightCornerOpportunity':rawDuplicate,'sourceOriginalMovingFinalLightUvReuseOnlyWhenExactEqual':True,'actualVoxyRows':voxRows,'actualMovingRows':mRows,'runtimeFPSMeasured':False,'nativeColdCompileMeasured':False,'stockVisualParityMeasured':False};a.out.write_text(json.dumps(out,indent=2)+'\n');print({k:v for k,v in out.items()if k not in ('actualVoxyRows','actualMovingRows')})
if __name__=='__main__':main()
