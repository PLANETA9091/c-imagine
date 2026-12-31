#!/usr/bin/env python3
"""Compact native palette perfect hash using exact native MapColor factor
authority. No extra texture reads or raw page modifications. Preserve exact
RGB witness for every source symbol; no approximate color/classification.
Potential shader-link optimization, NOT measured runtime performance.
"""
import argparse,pathlib,json,re,zipfile,hashlib,subprocess
P=pathlib.Path
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('pack',type=P);ap.add_argument('palette',type=P);ap.add_argument('native_map_color_log',type=P);ap.add_argument('stock',type=P);ap.add_argument('out',type=P);a=ap.parse_args();a.out.mkdir(parents=True,exist_ok=True)
 m=json.loads(a.palette.read_text());rgb=m['rgb'];packet=m['packetBytes'];assert len(rgb)==len(packet)==192
 base={};actual={}
 for line in a.native_map_color_log.read_text().splitlines():
  fields=line.split()
  if len(fields)!=3:continue
  if fields[0]=='base':base[int(fields[1])]=int(fields[2])
  elif fields[0]=='packet':actual[int(fields[1])]=int(fields[2])
 assert set(base)==set(range(64)) and set(actual)==set(range(256))
 shade=[180,220,255,135]
 def expect(code):
  c=base[code>>2];factor=shade[code&3];return (((c>>16)&255)*factor//255<<16)|(((c>>8)&255)*factor//255<<8)|((c&255)*factor//255)
 assert all(actual[v]>>24==255 and (actual[v]&0xffffff)==rgb[i]==expect(v) for i,v in enumerate(packet))
 def packed(values):
  assert len(values)%4==0 and all(0<=v<=255 for v in values)
  return [sum(values[j+k]<<(k*8)for k in range(4))for j in range(0,len(values),4)]
 def fmt(v):return ','.join(f'0x{x:08x}u'for x in v)
 def patch(s):
  dr=re.search(r'const uint CIM_PAL_DISP\[64\]=uint\[64\]\(([^)]*)\);',s);tb=re.search(r'const uint CIM_PAL_TABLE\[256\]=uint\[256\]\(([^)]*)\);',s);assert dr and tb
  d=list(map(int,dr[1].replace('u','').split(',')));t=list(map(int,tb[1].replace('u','').split(',')))
  assert all(x<255 or x==256 for x in d)
  for i,key in enumerate(rgb):
   b=(((key*3299126473)&0xffffffff)^(key>>12))&63;slot=(((((key*256696997)&0xffffffff)^(key>>18))&255)+d[b])&255
   assert t[slot]==((i+1)<<24)|key
  assert sum(x!=0 for x in t)==192
  # The exact expected RGB comes from native base color and shade ID. A
  # returned symbol is impossible for any other RGB, including invalid map
  # pixels or ordinary font textures. No empirical fingerprint acceptance.
  new=f'''const uint CIM_PAL_PACKED_DISP[16]=uint[16]({fmt(packed([255 if x==256 else x for x in d]))});
const uint CIM_PAL_PACKED_SLOT[64]=uint[64]({fmt(packed([x>>24 for x in t]))});
const uint CIM_PAL_PACKED_PACKET[48]=uint[48]({fmt(packed(packet))});
const uint CIM_PAL_BASE_COLOR[64]=uint[64]({fmt([base[i]for i in range(64)])});
bool cimNativeMapSymbol(uint rgb,out uint symbol){{
  uint bucket=((rgb*3299126473u)^(rgb>>12u))&63u;
  uint d=(CIM_PAL_PACKED_DISP[bucket>>2u]>>((bucket&3u)*8u))&255u;if(d==255u)return false;
  uint slot=((((rgb*256696997u)^(rgb>>18u))&255u)+d)&255u;
  uint e=(CIM_PAL_PACKED_SLOT[slot>>2u]>>((slot&3u)*8u))&255u;if(e==0u)return false;
  uint digit=e-1u,code=(CIM_PAL_PACKED_PACKET[digit>>2u]>>((digit&3u)*8u))&255u;
  uint c=CIM_PAL_BASE_COLOR[code>>2u], shade=code&3u;
  uint factor=shade==0u?180u:(shade==1u?220u:(shade==2u?255u:135u));
  uvec3 p=(uvec3(c>>16u,c>>8u,c)&255u)*factor/255u;
  if(((p.r<<16u)|(p.g<<8u)|p.b)!=rgb)return false;
  symbol=digit;return true;
}}'''
  start=dr.start();end=s.index('}',s.index('bool cimNativeMapSymbol(',tb.end()))+1
  assert s[dr.end():tb.start()].strip()=='' and s[tb.end():s.index('bool cimNativeMapSymbol(',tb.end())].strip()==''
  out=s[:start]+new+s[end:];assert 'CIM_PAL_TABLE[' not in out and 'CIM_PAL_DISP[' not in out
  return out
 with zipfile.ZipFile(a.pack)as z,zipfile.ZipFile(a.stock)as stock:
  entries={n:z.read(n)for n in z.namelist()};names=['assets/minecraft/shaders/core/text.vsh','assets/minecraft/shaders/core/text.fsh']
  old=[entries[n].decode()for n in names];new=[patch(s)for s in old]
  for n,s in zip(names,new):entries[n]=s.encode()
  def expand(t,seen=()):
   def sub(match):
    ns,f=match[1].split(':',1);p='assets/'+ns+'/shaders/include/'+f;assert p not in seen;return expand((entries[p]if p in entries else stock.read(p)).decode(),seen+(p,))
   return re.sub(r'^\s*#include\s+<([^>]+)>\s*$',sub,t,flags=re.M)
  v,f=map(expand,new)
  for i,defs in enumerate([(),('IS_GUI',),('IS_SEE_THROUGH',),('IS_GRAYSCALE',),('OIT_ALPHA_ONLY',),('IS_GUI','IS_GRAYSCALE'),('IS_SEE_THROUGH','IS_GRAYSCALE'),('RENDERPEARL_DEPTH_IS_ZERO_TO_ONE',)]):
   def variant(s):l=s.splitlines(keepends=True);return l[0]+''.join('#define '+d+' 1\n'for d in defs)+''.join(l[1:])
   vv=a.out/f'text-{i}.vert';ff=a.out/f'text-{i}.frag';vv.write_text(variant(v));ff.write_text(variant(f));p=subprocess.run(['glslangValidator','-l',str(vv),str(ff)],capture_output=True,text=True);assert p.returncode==0,(i,p.stdout,p.stderr)
  out=a.out/'CIM-LIVE-NATIVE-COMPACT-PALETTE-QA.zip'
  with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)as w:
   for n,b in sorted(entries.items()):w.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b,compress_type=zipfile.ZIP_DEFLATED)
 r={'originalExactNativeSymbols':192,'unknownRGBAlwaysRefusedByNativeFactorIdentity':True,'oldConstantWords':320,'newConstantWords':192,'additionalTextureReads':0,'rawPageChange':False,'all8NativeVariantsLinked':True,'actualHardwareSpeedClaim':False,'packSha1':hashlib.sha1(out.read_bytes()).hexdigest(),'baseSha1':hashlib.sha1(a.pack.read_bytes()).hexdigest(),'shaderSourceSizeBefore':list(map(len,old)),'shaderSourceSizeAfter':list(map(len,new))}
 (a.out/'receipt.json').write_text(json.dumps(r,indent=2));print(json.dumps(r))
if __name__=='__main__':main()
