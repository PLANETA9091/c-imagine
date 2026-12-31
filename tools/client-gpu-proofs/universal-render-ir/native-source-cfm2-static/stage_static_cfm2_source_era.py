#!/usr/bin/env python3
"""Optional original source-era grayscale lightmap environment row for the
generic static source CFM2 resident page. Raw prior original source recipe
precedent only admitted if every original current lightmap relevant texel is
exact and the actual source geometry uses block light zero. No source pixels
in packet. Does not stage a resource pack or launch a client."""
import argparse,hashlib,json,struct
from pathlib import Path
from PIL import Image
from compile_scene_optical_field import BASE,checksum
from source_lightmap_recipe import LightmapInput,native_lightmap_texel
def sha(x):return hashlib.sha256(x).hexdigest()
def need(x,m):
 if not x:raise ValueError(m)
def L(p):return json.loads(Path(p).read_text())
def main():
 a=argparse.ArgumentParser()
 for k in ('pages','palette','sourceRun','referenceRawEnvPage','out'):a.add_argument(k,type=Path)
 p=a.parse_args();d=L(p.pages/'cluster-page-receipt.json');pal=L(p.palette)['packetBytes'];inv={v:i for i,v in enumerate(pal)}
 ref=p.referenceRawEnvPage.read_bytes();need(len(ref)==16384,'native source raw prior environment page length')
 row=ref[16000:16110];words=[]
 for i in range(22):
  z=0
  for x in row[i*5:i*5+5]:z=z*BASE+inv[x]
  words.append(z)
 need(words[:3]==[0x43494c4d,1,1] and words[-1]==checksum(words[:-1]) and words[19:21]==[0x0ed8fdfd,0xf48c99da],'exact qualified original source raw environment receipt mismatch')
 F=lambda x:struct.unpack('<f',struct.pack('<I',x))[0];w=words
 env=LightmapInput(F(w[3]),int(w[4]),F(w[5]),bool(w[6]),F(w[7]),F(w[8]),F(w[9]),F(w[10]),bool(w[11]),F(w[12]),F(w[13]),bool(w[14]),F(w[15]),F(w[16]),bool(w[17]),bool(w[18]))
 column=[tuple(native_lightmap_texel(0,y,env))for y in range(16)]
 need(all(r[0]==r[1]==r[2]and r[3]==255 for r in column),'qualified source grayscale column mismatch')
 expected=set(tuple(x)for x in d['positions']);need(len(expected)<=4,'source-era shared varying instance limit')
 p.out.mkdir(parents=True,exist_ok=False);receipts=[];static=None;evidence=[]
 for r in d['receipts']:
  phase=r['phase'];lm=p.sourceRun/(phase+'-lightmap.png')
  with Image.open(lm)as img:
   img=img.convert('RGBA');need(img.size==(16,16)and [img.getpixel((0,y))for y in range(16)]==column,'actual original source native lightmap column mismatch')
  ctx=L(p.sourceRun/(phase+'-native-context.json'));rows=ctx['samples']+ctx['vanillaNeighborSamples']
  cells=[q['facts']for s in rows for q in s['sourceOpticalContext']];need(cells and all(q['block']==0 for q in cells),'actual source raw block illumination nonzero')
  corners=0
  for s in rows:
   if tuple(s['sourcePosition'])not in expected:continue
   for l in s['sourceLayers']:
    mesh=(p.sourceRun/l['meshFile']).read_bytes();need(sha(mesh)==l['meshSha256'],'actual native final source mesh checksum')
    for v in struct.iter_unpack('<8I',mesh):
     need(v[6]&65535==0,'actual native source vertex block light nonzero');corners+=1
  old=(p.pages/(phase+'.map')).read_bytes();need(sha(old)==r['sha256'] and d['schema']['used_end']<16000 and all(inv[x]==0 for x in old[16000:16110]),'source neutral page overlaps era row')
  new=old[:16000]+row+old[16110:];sd=sha(new[d['immutable_start']:]);need(static is None or sd==static,'source immutable raw environment row differs across phases');static=sd
  (p.out/(phase+'.map')).write_bytes(new);receipts.append(dict(r,basePageSHA256=r['sha256'],sha256=sha(new),immutable_sha256=sd))
  evidence.append({'phase':phase,'actualNativePaletteSHA256':sha(lm.read_bytes()),'sourceOriginalCol0All16RGBExact':True,'actualSourceRawCellsBlockZero':len(cells),'actualAdmittedSourceNativeCornersBlockZero':corners,'originalRawContextUnchanged':True})
 d=dict(d,receipts=receipts,sourceEraGray={'rowOffset':16000,'rawSourceEnvironmentNativeRowSHA256':sha(row),'originalSourceEnvironmentReceiptBinding':words[19:21],'actualSourcePaletteCol0GrayExactAllPhases':len(evidence),'sourceCurrentBlockLightZeroDomain':True,'actualAdmittedOriginalNativeCornersBlockZero':sum(x['actualAdmittedSourceNativeCornersBlockZero']for x in evidence),'phaseEvidence':evidence})
 (p.out/'cluster-page-receipt.json').write_text(json.dumps(d,indent=2)+'\n')
 (p.out/'cpu-original-context-oracle.json').write_bytes((p.pages/'cpu-original-context-oracle.json').read_bytes())
 print(json.dumps(d['sourceEraGray'],indent=2))
if __name__=='__main__':main()
