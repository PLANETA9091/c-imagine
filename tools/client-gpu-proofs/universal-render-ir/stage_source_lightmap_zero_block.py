#!/usr/bin/env python3
"""Source-era lightmap raw environment lane, strict actual block-light-zero QA.
Use earlier actual original source same default day environment receipt only
when every consumed source baseline UV2 has block coordinate zero and all
relevant native source palette texels match exactly. No final palette upload.
Other source environment values/clock and arbitrary mod dimension hooks need
same-update source authority for broader admission.
"""
import argparse,json,pathlib,hashlib,struct,collections
from PIL import Image
from compile_scene_optical_field import BASE,word,checksum
def sha(x):return hashlib.sha256(x).hexdigest()
FIELDS=('skyDarken','skyFlashTicks','dimensionAmbient','forceBrightMap','blockFlicker','darknessOption','darknessGammaRaw','darknessPulseBeforeOption','hasNightVision','nightVisionScale','waterVision','conduitPower','worldDarken','gamma','nativeJomlFma','nativeDimensionHookNoop')
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('page',type=pathlib.Path);ap.add_argument('palette',type=pathlib.Path);ap.add_argument('source_capture',type=pathlib.Path);ap.add_argument('native_recipe',type=pathlib.Path);ap.add_argument('out',type=pathlib.Path);a=ap.parse_args()
 raw=a.page.read_bytes();assert len(raw)==16384
 p=json.loads(a.palette.read_text());packet=p['packetBytes'];inv={v:i for i,v in enumerate(packet)}
 def read(off,n):
  v=0
  for x in raw[off:off+n]:v=v*BASE+inv[x]
  return v
 h=[read(5*j,5)for j in range(25)];assert h[0]==0x43494d43 and h[1]==4 and h[23]<=16000 and h[-1]==checksum(h[:-1]);assert all(inv[x]==0 for x in raw[16000:])
 capture=json.loads((a.source_capture/'baseline-native-context.json').read_text());count=0;skies=collections.Counter()
 for s in capture['samples']+capture.get('vanillaNeighborSamples',[]):
  for l in s['sourceLayers']:
   f=a.source_capture/l['meshFile'];b=f.read_bytes();assert sha(b)==l['meshSha256']
   for row in struct.iter_unpack('<8I',b):
    uv=row[6];assert uv&65535==0,'source block light nonzero, cannot use this witness';skies[uv>>16]+=1;count+=1
 env=json.loads((a.native_recipe/'flat-native-lightmap-recipe-input.json').read_text())
 assert env['dimensionAmbient']==0 and env['nativeDimensionHookNoop'] and not env['nativeJomlFma']
 source=Image.open(a.source_capture/'baseline-lightmap.png').convert('RGBA')
 orig=Image.open(a.native_recipe/env['sourcePaletteFile']).convert('RGBA')
 assert source.size==orig.size==(16,16) and all(source.getpixel((0,y))==orig.getpixel((0,y))for y in range(16))
 # Header fields magic,ABI,flags=1 (block-zero-only), 16 exact source raw env
 # words, source environment receipt hash prefixes, FNV. No RGBA palette.
 fields=[int(env[k])&0xffffffff for k in FIELDS];sourcehash=sha((a.native_recipe/'flat-native-lightmap-recipe-input.json').read_bytes())
 w=[0x43494c4d,1,1,*fields,int(sourcehash[:8],16),int(sourcehash[8:16],16)];w.append(checksum(w));assert len(w)==22
 out=bytearray(raw);wire=bytes(packet[v]for x in w for v in word(x));out[16000:16000+len(wire)]=wire
 assert out[:16000]==raw[:16000] and out[16000+len(wire):]==raw[16000+len(wire):]
 a.out.mkdir(parents=True,exist_ok=False);name=a.out/'baseline-source-era-light.map';name.write_bytes(out)
 result={'scope':'Actual original source baseline all consumed native corners block-light 0; exact original default recipe precedent and exact relevant original source lightmap column, raw prior source environment inputs only. Not a full palette or matched visual claim.','original_source_mesh_corners':count,'source_block_uv2_zero':True,'actual_source_sky_uv2_counts':dict(skies),'relevant_palette_texels_exact':16,'source_environment_input_sha256':sourcehash,'actual_baseline_palette_sha256':sha((a.source_capture/'baseline-lightmap.png').read_bytes()),'row_offset':16000,'row_words':len(w),'block_zero_only':True,'raw_environment_fields':FIELDS,'base_scene_sha256':sha(raw),'page_sha256':sha(out),'raw_environment_packet_symbols':len(wire)}
 (a.out/'receipt.json').write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(result,indent=2))
if __name__=='__main__':main()
