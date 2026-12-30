#!/usr/bin/env python3
"""Lossless native-safe text shader optimizer, pinned to two verified source revisions."""
import argparse
import hashlib
import re
from pathlib import Path

DIGESTS={'base': ('ba87943d188341d4f265a153154c08f330457e6baa6ba645026e9dbe01db64a4', 'c27cd0b2577ecf0fe235eb87e9fd145d987b961619f94d87345426ae0519011a'), 'resident': ('babda92ecdd070ae3ed11d65f542713ca912992d2c62276eb523172e909e42c3', 'd8b053a1e7ab09deb015d58a5e1e323e59a1c38db0caed302f9bfa92c2b681b2'), 'cold': ('bebbabcb09593db97652535272f3ba8e307f9d6f0b4f8cc5b40537c750b123d4', '7d26041c4d45987d77bf189aa6596b0c754cc86580d9a1910003e05f97b9f446'), 'native-safe': ('dbff1166a9207d3b5bfba235ea724a771308cd82f73f38339609b5ac441cefef', 'bc8a5790653e628d4d6760d344dac08dd021179cfdf4a88b2e0a21805d6820c1')}

def once(s,old,new):
 assert s.count(old)==1,old
 return s.replace(old,new)
varyings="""
layout(location=14) flat INTERFACE uvec4 omegaResidentLo;
layout(location=15) flat INTERFACE uvec4 omegaResidentHi;
"""
def vertex(s):
 rgb={}
 for v in map(int,re.search(r"CimRgbSymbol\[256\].*?\((.*?)\);",s).group(1).replace("u","").split(",")):
  if v!=4294967295: rgb[v&255]=v>>8
 if len(rgb)!=192: raise ValueError("unexpected palette")
 s=once(s,'float cimAlphaFloat(int n){',varyings.replace('INTERFACE','out')+'float cimAlphaFloat(int n){')
 s=once(s,'bool cvOpen(out ivec4 tile,out ivec4 page){',"""
// Decode common dictionary entries once per quad vertex. The packed form is
// lossless; anything not representable uses the original complete fragment path.
uint omegaResident(int id) {
 int at=3600+10*id; int x=cvRead(at,3), w=cvRead(at+3,2), y=cvRead(at+5,3), z=cvRead(at+8,2);
 if(x<1||x>65535||y!=0||w<0||w>16383||(z!=0&&z!=24575))return 0x80000000u;
 return uint(x)|(uint(w)<<16u)|(uint(z!=0)<<30u);
}
bool cvOpen(out ivec4 tile,out ivec4 page){""")
 s=once(s,'cimProxy=0;cimCarrier=', 'omegaResidentLo=uvec4(0x80000000u);omegaResidentHi=uvec4(0x80000000u);cimProxy=0;cimCarrier=')
 s=once(s,'      ivec3 tile=ivec3(cimCoordinate(12)', '''      for(int i=1;i<min(cimVarTile.x,9);i++){uint r=omegaResident(i);if(i<=4)omegaResidentLo[i-1]=r;else omegaResidentHi[i-5]=r;}
      ivec3 tile=ivec3(cimCoordinate(12)''')
 # Compile contiguous fixed protocol checks into direct palette RGB comparisons.
 # Canonical base-192 symbol pairs have a single representation.
 groups=[]
 # Digests have discontiguous fields. Process each uninterrupted run individually.
 def optimize(m):
  expr=m[1]; terms=re.findall(r'cvRead\(([^,]+),(\d+)\)==(\d+)',expr)
  if len(terms)<8 or '&&'.join(f'cvRead({p},{w})=={v}' for p,w,v in terms)!=expr:return m[0]
  checks=[]; part=[]; previous=None
  for term in terms:
   p,w,v=term; mo=re.fullmatch(r'([a-z]+\+)?(\d+)',p); pre=mo[1] or ''; idx=int(mo[2])
   if previous is not None and (pre,idx)!=previous: checks.append(part);part=[]
   part.append(term);previous=(pre,idx+int(w))
  checks.append(part); out=[]
  for run in checks:
   digits=[]
   for p,w,v in run:
    digits.extend(int(v)//(192**k)%192 for k in reversed(range(int(w))))
   i=len(groups); groups.append(digits);out.append(f'omegaSignature{i}({run[0][0]})')
  return 'if(!('+'&&'.join(out)+'))return false;'
 s=re.sub(r'if\(!\((cvRead\([^\n;]+?)\)\)return false;',optimize,s)
 gen=''
 for i,ds in enumerate(groups):
  n=len(ds); gen+=f'const uint OmegaSignature{i}[{n}]=uint[{n}]('+','.join(str(rgb[d])+'u' for d in ds)+');\n'
  gen+=f'bool omegaSignature{i}(int at){{for(int j=0;j<{n};j++){{int p=at+j;if(cimMapRgb(ivec2(p&127,p>>7))!=OmegaSignature{i}[j])return false;}}return true;}}\n'
 s=once(s,'bool cvOpen(out ivec4 tile,out ivec4 page){',gen+'bool cvOpen(out ivec4 tile,out ivec4 page){')
 assert sum(map(len,groups))>160
 return s
def fragment(s):
 s=once(s,'layout(location=7) flat in int cimProxy;',varyings.replace('INTERFACE','in')+'layout(location=7) flat in int cimProxy;')
 s=once(s,'int at=3600+ccDictWidth*idx;ivec4 data=ivec4(0);','''if(idx<=8){uint rw=idx<=4?omegaResidentLo[idx-1]:omegaResidentHi[idx-5];if((rw&0x80000000u)==0u)return ivec4(int(rw&65535u),0,(rw&0x40000000u)!=0u?24575:0,int((rw>>16u)&16383u));}
 int at=3600+ccDictWidth*idx;ivec4 data=ivec4(0);''')
 return s

def pack_constants(s):
 names={}
 def pack(m):
  ty,name,n,vals=m.groups(); vals=vals.split(',')
  if not (name.startswith(('Cim','CIM_CT_','OmegaSignature')) and len(vals)==int(n)):return m[0]
  names[name]=1; typ='uvec4' if ty=='uint' else 'ivec4'; padding='0u' if ty=='uint' else '0';vals+=([padding]*(-len(vals)%4));width=len(vals)//4
  arr=','.join(typ+'('+','.join(vals[k:k+4])+')' for k in range(0,len(vals),4))
  return f'const {typ} omegaP{name}[{width}]={typ}[{width}]({arr});\n{ty} omegaL{name}(int i){{return omegaP{name}[i>>2][i&3];}}'
 s=re.sub(r'const (uint|int) (\w+)\[(\d+)\]\s*=\s*(?:uint|int)\[\d*\]\(([^;]+?)\);',pack,s)
 def repl(s):
  if not names:return s
  rx=re.compile(r'\b('+'|'.join(names)+r')\[')
  def parse(s):
   m=rx.search(s)
   if not m:return s
   depth=1;j=m.end()
   while depth:
    if s[j]=='[':depth+=1
    if s[j]==']':depth-=1
    j+=1
   return s[:m.start()]+f'omegaL{m[1]}(int('+parse(s[m.end():j-1])+'))'+parse(s[j:])
  return parse(s)
 s=repl(s)
 return s

def main():
 parser=argparse.ArgumentParser(description=__doc__)
 parser.add_argument('vertex',type=Path)
 parser.add_argument('fragment',type=Path)
 parser.add_argument('output',type=Path)
 parser.add_argument('--target',choices=('resident','cold','native-safe'),default='native-safe')
 args=parser.parse_args()
 if args.output.exists(): parser.error("output already exists, choose a new directory")
 inputs=(args.vertex.read_bytes(),args.fragment.read_bytes())
 sha=lambda data:tuple(hashlib.sha256(x).hexdigest() for x in data)
 if sha(inputs)!=DIGESTS['base']: parser.error("input bytes do not match verified baseline")
 generated=[vertex(inputs[0].decode('utf-8')),fragment(inputs[1].decode('utf-8'))]
 if args.target!='resident':
  guard='!defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(OIT) && !defined(OIT_ALPHA_ONLY)'
  if min(text.count(guard) for text in generated)<2: raise ValueError("unexpected world-only guard")
  generated=[text.replace(guard,guard+' && !defined(IS_GRAYSCALE)') for text in generated]
 if args.target=='native-safe':
  generated=[pack_constants(text) for text in generated]
 artifacts=tuple(text.encode('utf-8') for text in generated)
 if sha(artifacts)!=DIGESTS[args.target]: parser.error("generated bytes do not match verified output")
 args.output.mkdir(parents=True,exist_ok=False)
 for name,blob,digest in zip(('text.vsh','text.fsh'),artifacts,sha(artifacts)):
  (args.output/name).write_bytes(blob)
  print(digest,name)
if __name__=='__main__': main()
