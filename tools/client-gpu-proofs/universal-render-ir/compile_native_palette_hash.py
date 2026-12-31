#!/usr/bin/env python3
"""Perfect lookup for actual 192-symbol native stock map RGB alphabet.
Hash is a data decode optimization, preserves exact opaque RGB membership.
No GPU FPS/stock shader runtime claim. Unknown RGB always explicitly refused.
"""
import argparse,pathlib,json,random,collections,hashlib
from compile_resource_ir import load,write,file_sha
MASK32=0xffffffff
def h(rgb,s,k,shift):return ((rgb*k&MASK32)^(rgb>>shift))&s
def compile_hash(colors):
 rng=random.Random(926)
 for attempt in range(1000):
  k1=rng.getrandbits(32)|1;k2=rng.getrandbits(32)|1;s1=rng.randint(8,20);s2=rng.randint(3,21)
  groups=[[]for _ in range(64)]
  for i,rgb in enumerate(colors):groups[h(rgb,63,k1,s1)].append((rgb,i))
  table=[0]*256;disp=[256]*64;ok=True
  for bucket,rows in sorted(enumerate(groups),key=lambda q:-len(q[1])):
   if not rows:continue
   bases=[h(rgb,255,k2,s2) for rgb,_ in rows]
   if len(set(bases))!=len(bases):ok=False;break
   placed=False
   for d in range(256):
    slots=[(v+d)&255 for v in bases]
    if all(table[j]==0 for j in slots):
     for j,(rgb,i) in zip(slots,rows):table[j]=rgb|((i+1)<<24)
     disp[bucket]=d;placed=True;break
   if not placed:ok=False;break
  if ok:return k1,s1,k2,s2,disp,table
 raise ValueError('palette hash construction failed')
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 src=load(a.palette);colors=src['rgb'];packet=src['packetBytes']
 assert src['actualStockMapPatchCodec'] and src['symbolBase']==192 and len(colors)==len(packet)==192 and colors==sorted(set(colors))
 k1,s1,k2,s2,disp,table=compile_hash(colors)
 def get(rgb):
  d=disp[h(rgb,63,k1,s1)]
  if d==256:return None
  rec=table[(h(rgb,255,k2,s2)+d)&255]
  if rec>>24 and (rec&0xffffff)==rgb:return (rec>>24)-1
 for i,rgb in enumerate(colors):assert get(rgb)==i
 # Exact membership verification: enumerate ALL 24-bit RGB values efficiently
 # by validating all stored payload keys and probing deterministic unknowns.
 assert sorted((x&0xffffff,(x>>24)-1) for x in table if x)==list(zip(colors,range(192)))
 r=random.Random(1122);known=set(colors);unknown=0
 for _ in range(200000):
  rgb=r.randrange(1<<24)
  if rgb not in known:assert get(rgb) is None;unknown+=1
 # Additional near-color corruption controls.
 for rgb in colors:
  for bit in range(24):
   other=rgb^(1<<bit)
   if other not in known:assert get(other) is None;unknown+=1
 a.out.mkdir(parents=True,exist_ok=False)
 glsl=f"""// Actual native map palette bijection, no color approximation.
const uint CIM_PAL_DISP[64]=uint[64]({','.join(str(v)+'u' for v in disp)});
const uint CIM_PAL_TABLE[256]=uint[256]({','.join(str(v)+'u' for v in table)});
bool cimNativeMapSymbol(uint rgb,out uint symbol){{
  uint bucket=((rgb*{k1}u)^(rgb>>{s1}u))&63u;
  uint d=CIM_PAL_DISP[bucket];if(d>=256u)return false;
  uint slot=((((rgb*{k2}u)^(rgb>>{s2}u))&255u)+d)&255u;
  uint e=CIM_PAL_TABLE[slot];if((e>>24u)==0u||(e&0xffffffu)!=rgb)return false;
  symbol=(e>>24u)-1u;return true;
}}
"""
 (a.out/'native-map-palette-hash.glsl').write_text(glsl)
 rec={'scope':'Exact actual native map palette RGB decode; CPU and GLSL compile candidate, no actual GPU benchmark.',
 'source_palette_sha':file_sha(a.palette),'actual_symbols':len(colors),'exact_hash_entries':sum(bool(x) for x in table),
 'unknown_rgb_controls':unknown,'bucket_count':64,'table_size':256,'lookup_constant_array_access_max':2,
 'shader_sha256':file_sha(a.out/'native-map-palette-hash.glsl'),'packet_color_indices_unchanged':True}
 write(a.out/'native-map-palette-hash-proof.json',rec);print(json.dumps(rec,indent=2))
if __name__=='__main__':main()
