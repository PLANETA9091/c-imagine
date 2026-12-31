#!/usr/bin/env python3
"""Use the existing exact native palette perfect-hash authority and compact
footer RGB witness. Body raw bytes unchanged; one extra native texel per symbol.
No fixture source palette or packet is bundled by this tool.
"""
import argparse,pathlib,json,re,hashlib
P=pathlib.Path
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('leaf',type=P);ap.add_argument('hash_glsl',type=P);ap.add_argument('palette',type=P);ap.add_argument('body_rgba',type=P);ap.add_argument('out',type=P);a=ap.parse_args();a.out.mkdir(parents=True,exist_ok=True)
 s=a.leaf.read_text();h=a.hash_glsl.read_text();m=json.loads(a.palette.read_text());rgb=m['rgb'];assert len(rgb)==192
 disp=list(map(int,re.search(r'CIM_PAL_DISP\[64\]=uint\[64\]\(([^)]*)\)',h)[1].replace('u','').split(',')));tab=list(map(int,re.search(r'CIM_PAL_TABLE\[256\]=uint\[256\]\(([^)]*)\)',h)[1].replace('u','').split(',')))
 assert len(disp)==64 and len(tab)==256 and all(x<255 or x==256 for x in disp)
 foot=[e&0xffffff if e else rgb[0]for e in tab];raw=a.body_rgba.read_bytes();assert len(raw)==65536
 def decode(c):
  b=(((c*3299126473)&0xffffffff)^(c>>12))&63;d=disp[b]
  if d==256:return -1
  slot=(((((c*256696997)&0xffffffff)^(c>>18))&255)+d)&255;e=tab[slot]
  return (e>>24)-1 if e>>24 and foot[slot]==c else -1
 assert all(decode(c)==i for i,c in enumerate(rgb))
 assert all(foot[i]==rgb[e>>24 and (e>>24)-1] for i,e in enumerate(tab)if e)
 native_footer=b''.join(bytes(((c>>16)&255,(c>>8)&255,c&255,255))for c in foot)
 body=raw[:16128*4]+native_footer;assert body[:16128*4]==raw[:16128*4]
 (a.out/'native-section-state.rgba').write_bytes(body)
 def pack(x):return [sum(x[i+k]<<(k*8)for k in range(4))for i in range(0,len(x),4)]
 fmt=lambda x:','.join(f'0x{v:08x}u'for v in x)
 d=fmt(pack([255 if x==256 else x for x in disp]));t=fmt(pack([e>>24 for e in tab]))
 new=f'''const uint NativeDisp[16]=uint[16]({d});
const uint NativeSlot[64]=uint[64]({t});
int symbol(int i){{
 uvec3 p=bytesAt(ivec2(i&127,i>>7)).rgb;uint rgb=(p.r<<16u)|(p.g<<8u)|p.b;
 uint bucket=((rgb*3299126473u)^(rgb>>12u))&63u;
 uint d=(NativeDisp[bucket>>2u]>>((bucket&3u)*8u))&255u;if(d==255u)return -1;
 uint slot=(((((rgb*256696997u)^(rgb>>18u))&255u)+d))&255u;
 uint e=(NativeSlot[slot>>2u]>>((slot&3u)*8u))&255u;if(e==0u)return -1;
 uint at=16128u+slot;uvec3 q=bytesAt(ivec2(at&127u,at>>7u)).rgb;
 return all(equal(p,q))?int(e)-1:-1;
}}
'''
 s=re.sub(r'const uint NativePalette\[[0-9]+\]=uint\[\]\([^\n]*\);\n','',s);s=re.sub(r'int symbol\(int i\)\{[^\n]*\}\n',lambda _:new,s,count=1)
 assert 'NativePalette' not in s and 'NativeDisp' in s
 (a.out/'lod0.fsh').write_text(s)
 print('PASS 192 exact native RGB values, 80 packed constant words, unchanged raw body and immutable RGB footer SHA',hashlib.sha256(native_footer).hexdigest())
if __name__=='__main__':main()
