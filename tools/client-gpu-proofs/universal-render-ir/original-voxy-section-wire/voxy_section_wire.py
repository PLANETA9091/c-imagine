#!/usr/bin/env python3
"""Lossless transport for original Voxy WorldSection.copyData() words.
No LOD generation, downsampling, geometry selection or renderer simulation.
Each tile carries exact raw 64-bit words using a deterministic local palette.
Native map base192 digits use a 16128-symbol body, reserved footer untouched.
The original Voxy producer supplies level/position/key and immutable raw bytes.
"""
import argparse,json,struct,pathlib,hashlib,random,math
P=pathlib.Path
BASE=192; CAP=16128; HEADER=55; N=32768; MAGIC=bytes([181,73,20,119,38,172,54,93])
def pack_u32(x,n=5):
 assert 0<=x<2**32
 b=bytearray(n)
 for i in range(n-1,-1,-1):x,b[i]=divmod(x,BASE)
 assert x==0
 return bytes(b)
def unpack(b):
 x=0
 for n in b:assert n<BASE;x=x*BASE+n
 return x
def word(v):return pack_u32(v&0xffffffff)+pack_u32(v>>32)
def deword(b):return unpack(b[:5])|(unpack(b[5:])<<32)
def grouping(k):
 if k==1:return (1,0)
 best=None
 for d in range(1,5):
  for g in range(1,32):
   power=k**g
   if power>BASE**d or power>2**32:break
   metric=(d/g,d,-g)
   if best is None or metric<best[0]:best=(metric,g,d)
 assert best is not None
 return best[1:]
def digits(x,n):
 assert 0<=x<BASE**n
 b=bytearray(n)
 for i in range(n-1,-1,-1):x,b[i]=divmod(x,BASE)
 assert x==0
 return bytes(b)
# 8 magic + 6 u32(start,count,level,x,y,z) + 10 key + 5 count + 2 grouping =55.
HEADER=55
def tile(words,start,level,xyz,key):
 values=sorted(set(words));k=len(values);idx={v:i for i,v in enumerate(values)};g,d=grouping(k);data=bytearray()
 if d:
  for i in range(0,len(words),g):
   x=0
   for j in range(g):x=x*k+(idx[words[i+j]] if i+j<len(words)else 0)
   data+=digits(x,d)
 h=MAGIC+pack_u32(start)+pack_u32(len(words))+pack_u32(level)+b''.join(pack_u32(v&0xffffffff)for v in xyz)+word(key)+pack_u32(k)+bytes([g,d])
 assert len(h)==HEADER
 return h+b''.join(word(v)for v in values)+data
def encode(words,level,xyz,key):
 assert len(words)==N and 0<=level<=255 and len(xyz)==3 and all(-2**31<=v<2**31 for v in xyz) and 0<=key<2**64
 pages=[];start=0
 while start<N:
  # bounded variable length tile: try the remaining section; split until its exact local palette fits.
  size=N-start
  while True:
   p=tile(words[start:start+size],start,level,xyz,key)
   if len(p)<=CAP:break
   size//=2
   assert size>0
  pages.append(p);start+=size
 return pages
def decode(p):
 assert p[:8]==MAGIC and HEADER<=len(p)<=CAP and all(x<BASE for x in p)
 start,count,level,x,y,z=[unpack(p[8+i*5:13+i*5])for i in range(6)];key=deword(p[38:48]);k=unpack(p[48:53]);g,d=p[53:55];assert count>0 and start+count<=N and k>0 and (g,d)==grouping(k)
 vals=[deword(p[HEADER+i*10:HEADER+(i+1)*10])for i in range(k)];assert len(vals)==len(set(vals));off=HEADER+10*k
 signed=lambda i:i-2**32 if i>=2**31 else i
 if k==1:assert len(p)==off;return start,[vals[0]]*count,level,(signed(x),signed(y),signed(z)),key
 assert len(p)==off+math.ceil(count/g)*d
 words=[]
 for i in range(math.ceil(count/g)):
  v=unpack(p[off+i*d:off+(i+1)*d]);idx=[0]*g
  for j in range(g-1,-1,-1):v,idx[j]=divmod(v,k)
  assert v==0
  words.extend(vals[j]for j in idx)
 return start,words[:count],level,(signed(x),signed(y),signed(z)),key
def receipt(words,level,xyz,key,pages):
 reconstructed=[]
 for p in pages:
  start,vals,l,pos,k=decode(p);assert start==len(reconstructed) and l==level and pos==xyz and k==key;reconstructed+=vals
 assert reconstructed==list(words)
 b=lambda v:struct.pack('<%dQ'%len(v),*v)
 return {'cellsExact':len(words),'sourceRawSHA256':hashlib.sha256(b(words)).hexdigest(),'level':level,'sectionPosition':xyz,'sectionKey':key,'uniqueRawWords':len(set(words)),'mapPages':len(pages),'logicalSymbols':sum(map(len,pages)),'actualVoxyLodGeneratedByCim':False,'originalVoxelWordsPreserved':True,'scope':'Lossless original raw section information transport only; no Voxy rendering or runtime admission implied.'}
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('--raw-u64le',type=P);ap.add_argument('--level',type=int);ap.add_argument('--xyz',type=int,nargs=3);ap.add_argument('--key',type=lambda x:int(x,0));ap.add_argument('--out',type=P);ap.add_argument('--self-test',action='store_true');a=ap.parse_args()
 if a.self_test:
  rng=random.Random(741801);cases=[(0,)*N,tuple(i%2 for i in range(N)),tuple((i%193)<<47 for i in range(N)),tuple(rng.getrandbits(64)for i in range(N))]
  for v in cases:
   p=encode(v,3,(-5,2,7),0xfedcba9876543210);print(json.dumps(receipt(v,3,(-5,2,7),0xfedcba9876543210,p)))
  print('Synthetic codec controls only. Actual original Voxy data runtime proof pending.');return
 assert a.raw_u64le and a.level is not None and a.xyz is not None and a.key is not None and a.out
 data=a.raw_u64le.read_bytes();assert len(data)==N*8;v=struct.unpack('<%dQ'%N,data);pages=encode(v,a.level,tuple(a.xyz),a.key);a.out.mkdir(parents=True,exist_ok=False)
 for i,p in enumerate(pages):(a.out/f'tile-{i:03}.symbols').write_bytes(p)
 rec=receipt(v,a.level,tuple(a.xyz),a.key,pages);(a.out/'receipt.json').write_text(json.dumps(rec,indent=2));print(json.dumps(rec))
if __name__=='__main__':main()
