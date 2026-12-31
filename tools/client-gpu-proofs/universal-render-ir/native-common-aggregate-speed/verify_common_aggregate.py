#!/usr/bin/env python3
"""Independent source arithmetic/packed-flat handoff/marker controls for the
exact shared aggregate optimization. Actual captured CIME data pages and
actual source palette/LightTexture recipe, not fabricated runtime FPS.
"""
import argparse,json,math,random,struct,hashlib,collections,pathlib,sys
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
def need(x,msg):
 if not x:raise ValueError(msg)
def f(x):return struct.unpack('<f',struct.pack('<f',x))[0]
def bits(x):return struct.unpack('<I',struct.pack('<f',x))[0]
def floatval(x):return struct.unpack('<f',struct.pack('<I',x))[0]
def fnv(words):
 h=0x811c9dc5
 for v in words:h=((h^v)*0x1000193)&0xffffffff
 return h
def digits(x,n):
 out=[]
 for _ in range(n):x,r=divmod(x,192);out.append(r)
 need(x==0,'native symbol width');return list(reversed(out))
def rd(data):
 x=0
 for n in data:need(0<=n<192,'invalid source symbol');x=x*192+n
 return x
def old(ds):
 x=0
 for d in ds:
  if d<0 or d>=192 or x>(0xffffffff-d)//192:return None
  x=x*192+d
 return x
def fast(ds):
 x=0
 for j,d in enumerate(ds):
  if d<0 or d>=192 or (j>=4 and (x>22369621 or (x==22369621 and d>63))):return None
  x=x*192+d
 return x
def original_marker(px,size,abi,palette):
 if size!=(128,128):return 'fallback'
 def word(gui=False,particle=False):
  out=[]
  for rgb,a in px:
   if particle and a<.99:return None
   rgb=tuple(max(0,min(255,x))for x in rgb)if gui else rgb
   if rgb not in palette:return None
   out.append(palette[rgb])
  return old(out)
 v=word()
 if v==0x43495658:return 'CIVX'
 if v==0x43494d45:return 'CIME'
 if v==0x43494d49:return 'CIMI'
 if word(gui=True)==0x43494d47:return 'CIMG'
 if word(particle=True)==0x43494d50:return 'CIMP'
 if v==0x43494d46:return 'CIMF'
 if v==0x43494d43:return 'CIMC5'if abi==5 else 'CIMC'
 return 'fallback'
def shared_marker(px,size,abi,palette):
 if size!=(128,128):return 'fallback'
 nv=gv=0;nativeOK=guiOK=opaque=True
 for i,(rgb,a)in enumerate(px):
  ds=palette.get(rgb);ok=ds is not None
  if not ok or i==4 and (nv>22369621 or nv==22369621 and ds>63):nativeOK=False
  if nativeOK:nv=nv*192+ds
  gc=tuple(max(0,min(255,x))for x in rgb);gd=ds if gc==rgb else palette.get(gc);go=gd is not None
  if not go or i==4 and (gv>22369621 or gv==22369621 and gd>63):guiOK=False
  if guiOK:gv=gv*192+gd
  if a<.99:opaque=False
  if not nativeOK and not guiOK:break
 nv=nv if nativeOK else 0;gv=gv if guiOK else 0
 if nv==0x43495658:return 'CIVX'
 if nv==0x43494d45:return 'CIME'
 if nv==0x43494d49:return 'CIMI'
 if gv==0x43494d47:return 'CIMG'
 if nv==0x43494d50 and nativeOK and opaque:return 'CIMP'
 if nv==0x43494d46:return 'CIMF'
 if nv==0x43494d43:return 'CIMC5'if abi==5 else 'CIMC'
 return 'fallback'
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('--qa',type=P,required=True);a.add_argument('--out',type=P,required=True);a.add_argument('--light-recipe-dir',type=P);a.add_argument('--light-ops-dir',type=P);a=a.parse_args();q=a.qa;t=q/'astra-cim-omega-shader';sys.path.insert(0,str(a.light_ops_dir or t/'universal-native-light-lowering/source-only'));sys.path.insert(0,str(a.light_recipe_dir or t/'universal-native-light-lowering/scene-source-only'));from source_lightmap_recipe import LightmapInput,native_lightmap_texel
 palette=json.loads((q/'client-map-state-proof/stock-map-state-proof.json').read_text());inv={v:i for i,v in enumerate(palette['packetBytes'])};rgb=[((v>>16)&255,(v>>8)&255,v&255)for v in palette['rgb']];rgbMap={v:i for i,v in enumerate(rgb)};need(len(rgbMap)==192,'actual native palette symbol mapping')
 # Exhaustive threshold neighbors and exact all first-four digit bounds.
 need(192**4-1<2**32 and divmod(2**32-1,192)==(22369621,63),'native radix overflow proof')
 rng=random.Random(74101);radix=0
 for x in range(22369621-1024,22369621+1025):
  for d in range(192):v=digits(x,4)+[d];need(old(v)==fast(v),'radix threshold discrepancy');radix+=1
 for n in range(1,7):
  for _ in range(3000):
   v=[rng.randrange(194)for i in range(n)];need(old(v)==fast(v),'native radix discrepancy');radix+=1
 # Exact float32 byte reconstruction of the native source LightTexture
 # RGB integer payload and float bit handoff, all 256 possible channels.
 for c in range(256):
  oldv=f(c/255.);newc=round(f(oldv*255.));need(c==newc and bits(f(newc/255.))==bits(oldv),'source native RGB handoff bit difference')
 markers=0
 allm=[0x43495658,0x43494d45,0x43494d49,0x43494d47,0x43494d50,0x43494d46,0x43494d43,0,0xffffffff]
 for m in allm:
  for abi in (0,1,2,5,6):
   for mask in range(32):
    px=[(rgb[d],1. if mask&(1<<i)else .5)for i,d in enumerate(digits(m,5))]
    for size in ((128,128),(256,256)):
     need(original_marker(px,size,abi,rgbMap)==shared_marker(px,size,abi,rgbMap),'source marker changed');markers+=1
 for _ in range(20000):
  px=[((rgb[rng.randrange(192)]if rng.randrange(3)else tuple(rng.randrange(-2,258)for j in range(3))),rng.choice((0.,.5,.98,.99,1.)))for i in range(5)]
  abi=rng.choice((0,1,2,5,6));need(original_marker(px,(128,128),abi,rgbMap)==shared_marker(px,(128,128),abi,rgbMap),'random marker mismatch');markers+=1
 # Actual 12 source CIME actor native map pages, exact original page header,
 # raw state, source light recipe and compact metadata roundtrip.
 cime=q/'client-animation-state-proof/native-entity-v4-cpu-lowering/native-page-ingress-cime-aggregate-v1';rows=[]
 for path in sorted(cime.glob('actor-*.map')):
  raw=path.read_bytes();need(len(raw)==16384,'actual CIME native map bytes');sym=lambda at,n:rd([inv[x]for x in raw[at:at+n]])
  h=[sym(i*5,5)for i in range(32)];st=[sym(160+i*5,5)for i in range(81)];ld=[sym(15872+i*5,5)for i in range(15)];e=[sym(16000+i*5,5)for i in range(22)]
  need(h[0]==0x43494d45 and h[1]==2 and h[31]==fnv(h[:31]) and h[2]!=0 and 1<=h[4]<=8 and 1<=h[5]<=128 and h[8:10]==[2048,2048] and h[30]==2048+45*h[4] and h[10]==h[30]+45*h[4] and h[18]<h[21]<=15872 and 1<=h[19]<=256 and 1<=h[20]<=256 and h[29]==1,'source actual CIME native original header')
  need(st[80]==fnv(st[:80])and st[13:17]==h[23:27]and st[5]!=1 and st[79]<=1 and math.isfinite(floatval(st[78]))and sym(530,5)==0,'source actual CIME raw state')
  need(ld[0]==0x43494c44 and ld[14]==fnv(ld[:14])and ld[2:6]==h[23:27] and e[0]==0x43494c4d and e[21]==fnv(e[:21])and ld[13]==e[19],'source actual CIME light source provenance')
  env=LightmapInput(floatval(e[3]),e[4],floatval(e[5]),bool(e[6]),floatval(e[7]),floatval(e[8]),floatval(e[9]),floatval(e[10]),bool(e[11]),floatval(e[12]),floatval(e[13]),bool(e[14]),floatval(e[15]),floatval(e[16]),bool(e[17]),bool(e[18]))
  c=native_lightmap_texel((st[6]>>4)&15,(st[6]>>20)&15,env);need(c[3]==255,'actual source native opacity');r=tuple(f(x/255.)for x in c[:3]);packed=[round(f(x*255.))for x in r]
  m2=[h[4]|h[5]<<4|(h[19]-1)<<12|(h[20]-1)<<20,h[18]|h[21]<<14,st[78],0xfffffff6]
  rect2=ld[6:9]+[packed[0]|packed[1]<<8|packed[2]<<16|st[79]<<24];resident=ld[9:12]+[h[2]]
  size,off,fogBits,_=m2;parts=size&15;quads=(size>>4)&255;width=1+((size>>12)&255);height=1+((size>>20)&255);texOff=off&16383;end=(off>>14)&16383;directory=2048+45*parts;quad=directory+45*parts;epoch=resident[3]
  need((parts,quads,width,height,texOff,end,directory,quad,epoch)==(h[4],h[5],h[19],h[20],h[18],h[21],h[30],h[10],h[2]),'CIME exact validated header transfer')
  need(rect2[:3]==ld[6:9] and resident[:3]==ld[9:12] and fogBits==st[78] and rect2[3]>>24==st[79],'CIME raw direction/fog bits transfer')
  rr=tuple(f(((rect2[3]>>(8*i))&255)/255.)for i in range(3));need([bits(x)for x in rr]==[bits(x)for x in r],'actual CIME source light RGB bits transfer')
  rows.append({'sourceActualMap':path.name,'sourceNativeMapSHA256':sha(raw),'sourceEpoch':epoch,'sourceLightRGBA':list(c),'sourceHeaderFieldsExact':9,'sourceDirectionFloatBitsExact':6,'sourceFogFieldsExact':2,'sourceLightFloatBitsExact':3})
 need(len(rows)==12,'actual source CIME page count')
 # Actual unrelated source native capabilities: only five original packet
 # bytes are inspected. Preserve RGB and particle alpha semantics.
 actual_paths=list(cime.glob('actor-*.map'))
 actual_paths+=list((t/'voxy-native-lod-audit/native-voxy-common-page-bridge-v2-face-bank/catalog-v2-stock').glob('gpu-*/*.map'))
 actual_paths+=list((q/'client-render-ir-compiler/native-common-root-queue-gallery-catalogs-v1').glob('*/*.map'))
 actual_paths+=list((q/'client-universal-gui-ir-v1/final-live-cimg-catalogs-90ba8f5a').glob('*/*.map'))
 actual_paths+=list((q/'cim-particle-programs/stock-native-particle-v1/shared-common-particle-v1/native-page-ingress').glob('*.map'))
 actual_paths+=list((q/'client-animation-state-proof/native-item-raw-session-final-v2-page-ingress').glob('*.map'))
 actual=collections.Counter()
 for p in actual_paths:
  b=p.read_bytes()
  if len(b)!=16384 or any(x not in inv for x in b[:10]):continue
  px=[(rgb[inv[x]],1.)for x in b[:5]];abi=rd([inv[x]for x in b[5:10]])
  v=original_marker(px,(128,128),abi,rgbMap);need(v==shared_marker(px,(128,128),abi,rgbMap),'actual source native capability dispatch differs '+str(p));actual[v]+=1
 # Actual original moving/rotating source transport pages are in bounded
 # concatenated native-map packets, with an independent manifest hash.
 moving=q/'client-animation-state-proof'
 movingSeen=set()
 for name in ('native-visible-moving-four-page-source-era-wire-v1','native-visible-moving-shaft-source-era-wire-v1','native-visible-moving-three-page-source-era-wire-v3'):
  directory=moving/name;binary=directory/'visible-raw-pages.bin';manifest=directory/'raw-transport-manifest.json'
  buf=binary.read_bytes();m=json.loads(manifest.read_text());need(sha(buf)==m['rawPagesSha256'] and len(buf)%16384==0,'actual source moving packet bundle SHA')
  for at in range(0,len(buf),16384):
   b=buf[at:at+16384];digest=sha(b)
   if digest in movingSeen:continue
   movingSeen.add(digest);need(all(x in inv for x in b[:10]),'actual native moving source marker unknown')
   px=[(rgb[inv[x]],1.)for x in b[:5]];abi=rd([inv[x]for x in b[5:10]])
   v=original_marker(px,(128,128),abi,rgbMap);need(v==shared_marker(px,(128,128),abi,rgbMap),'actual moving source native capability changed');actual[v]+=1
 out={'scope':__doc__,'sourceArithmeticProof':{'allFirstFourRadixValuesFitU32':True,'exactU32QuotientRemainder':[22369621,63],'boundaryAndRandomControls':radix},'sourceMarkerControls':markers,'actualNativeSourceCapabilityPrefixesExact':dict(actual),'actualCIMENativePages':len(rows),'CIMEActualSourceHeaderAndLightingFieldsExact':len(rows)*20,'CIMEActualSourceLightByteRoundtripsAll256':True,'rows':rows,'nativeStockVisualEquivalentMeasured':False,'nativeColdCompileMeasured':False,'nativeRuntimeFPSMeasured':False};a.out.write_text(json.dumps(out,indent=2)+'\n');print({k:v for k,v in out.items()if k!='rows'})
if __name__=='__main__':main()
