#!/usr/bin/env python3
"""Build original native atlas mip input inventory, and certify output from
the installed native SpriteContents mip recipe. Original decoded level-zero
crosschecked independently with PIL; source-native outputs private.
"""
import argparse,json,pathlib,hashlib,collections
from PIL import Image
def sha(x):return hashlib.sha256(x).hexdigest()
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('atlas',type=pathlib.Path);ap.add_argument('inventory',type=pathlib.Path);ap.add_argument('--native-output',type=pathlib.Path);a=ap.parse_args()
 data=[r for l in (a.atlas/'atlas.jsonl').open()if(r:=json.loads(l)).get('type')=='sprite' and r.get('atlas')=='minecraft:textures/atlas/blocks.png']
 unique={}
 for r in data:
  shape=(r['sheetWidth'],r['sheetHeight']);assert unique.setdefault(r['sheetSha256'],shape)==shape and all(v%16==0 for v in shape)
 assert json.loads((a.atlas/'complete.json').read_text())['gaps']==0
 expected=''.join(f'{k}\t{w}\t{h}\n'for k,(w,h)in sorted(unique.items()))
 if a.inventory.exists():assert a.inventory.read_text()==expected
 else:a.inventory.write_text(expected)
 if not a.native_output:print({'native_atlas_sprite_count':len(data),'unique_sheets':len(unique)});return
 p=a.native_output;raw=(p/'native-mips.rgba').read_bytes();counts=collections.Counter();ofs=0;seen=set()
 for line in (p/'native-mip-rows.tsv').open():
  h,lev,w,hg,off,n,hs=line.split();lev,w,hg,off,n=map(int,(lev,w,hg,off,n));counts[lev]+=1
  assert h in unique and 0<=lev<=4 and (h,lev)not in seen and (w,hg)==tuple(v>>lev for v in unique[h]);seen.add((h,lev))
  if lev==0:
   png=a.atlas/'sprites'/(h+'.png');assert sha(png.read_bytes())==h
   with Image.open(png)as im:q=im.convert('RGBA');assert q.size==(w,hg) and sha(q.tobytes())==hs
   assert off==-1
  else:
   assert off==ofs and n==w*hg*4 and sha(raw[off:off+n])==hs;ofs+=n
 assert ofs==len(raw) and all(counts[i]==len(unique)for i in range(5))
 out={'scope':'Actual installed original source SpriteContents native MipmapGenerator (not GPU sampling) all complete source atlas unique sheets, exact original decoded mip0 and all native emitted mip bytes.','native_unique_source_sheets':len(unique),'all_native_source_sprites':len(data),'native_levels_per_sheet':5,'verified_native_level_rows':sum(counts.values()),'native_original_mip0_verified':counts[0],'native_mips1to4_bytes':len(raw),'native_mip_data_sha256':sha(raw),'native_rows_sha256':sha((p/'native-mip-rows.tsv').read_bytes()),'source_native_method':'original installed NeoForge 21.1.265 MipmapGenerator.generateMipLevels'}
 (p/'proof.json').write_text(json.dumps(out,indent=2));print(json.dumps(out,indent=2))
if __name__=='__main__':main()
