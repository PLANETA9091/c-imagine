#!/usr/bin/env python3
"""Source-native extended optical context dictionary; no final AO/shade.
Consumes actual NativeOpticalContextFacts.Cell records when source authority
supplies them. Stable append-only dictionaries and density-independent direct
fallback. Synthetic controls not claimed as actual original world captures.
"""
import math,struct,hashlib
from compile_scene_optical_field import optical,digits,word,checksum,BASE,PAGE
MAGIC=0x43494d58;DICT_MAX=192;DICT_OFFSET=128;DICT_STRIDE=12;CELL_OFFSET=2560
DIRECT_OFFSET=128;DIRECT_STRIDE=12;DIRECT_CAPACITY=(PAGE-DIRECT_OFFSET)//DIRECT_STRIDE
def bitsf(v):return struct.unpack('<f',struct.pack('<I',v))[0]
def source_cell(state,sky,block,shade_bits,light_block,emission,flags):
 # Exact raw native facts, source variant identity/context authority external.
 # A zero state is an explicit unknown, never stand-in for air.
 if state==0:
  assert sky==block==shade_bits==light_block==emission==flags==0;return (0,0,0)
 assert 0<state<=77600 and 0<=sky<=15 and 0<=block<=15 and 0<=light_block<=15 and 0<=emission<=15 and 0<=flags<=255
 assert 0<=shade_bits<=0xffffffff and math.isfinite(bitsf(shade_bits))
 return optical(state,sky,block),light_block|(emission<<4)|(flags<<8),shade_bits
def tuple_symbols(t):return digits(t[0],4)+digits(t[1],3)+word(t[2])
def untuple(d):
 assert len(d)==12
 vals=[]
 for s,e in ((0,4),(4,7),(7,12)):
  n=0
  for x in d[s:e]:n=n*BASE+x
  vals.append(n)
 a,b,c=vals
 assert a<1<<25 and b<1<<16 and c<1<<32
 if a==0:assert b==c==0
 else:assert 0<(a&0x1ffff)<=77600 and math.isfinite(bitsf(c))
 return tuple(vals)
def stable_dict(cells,previous=None):
 d=dict(previous or {(0,0,0):0});assert d.get((0,0,0))==0 and set(d.values())==set(range(len(d)))
 for cell in cells:
  if cell not in d:d[cell]=len(d)
 return d
def header(identity,shape,page_index,page_count,start,n,mode,dict_count,data_offset):
 total=math.prod(shape)
 assert 0<=identity<2**32 and all(0<x<=18 for x in shape)
 h=[MAGIC,1,identity,page_index,page_count,*shape,total,start,n,mode,dict_count,data_offset]
 return h+[checksum(h)]
def encode_cells(cells,shape,identity,packet,previous_dict=None,force_direct=False):
 assert len(cells)==math.prod(shape)>0 and len(set(packet))==BASE
 d=stable_dict(cells,previous_dict)
 if len(d)<=DICT_MAX and not force_direct:
  rows=[None]*len(d)
  for cell,i in d.items():rows[i]=cell
  h=header(identity,shape,0,1,0,len(cells),1,len(d),CELL_OFFSET)
  prefix=[s for v in h for s in word(v)];assert len(prefix)<=DICT_OFFSET
  dictionary=[s for t in rows for s in tuple_symbols(t)]
  assert DICT_OFFSET+len(dictionary)<=CELL_OFFSET and CELL_OFFSET+len(cells)<=PAGE
  page=prefix+[0]*(DICT_OFFSET-len(prefix))+dictionary+[0]*(CELL_OFFSET-DICT_OFFSET-len(dictionary))+[d[t] for t in cells]
  return [bytes(packet[v]for v in page+[0]*(PAGE-len(page)))],d
 pages=[];count=math.ceil(len(cells)/DIRECT_CAPACITY)
 for i in range(count):
  start=i*DIRECT_CAPACITY;part=cells[start:start+DIRECT_CAPACITY]
  h=header(identity,shape,i,count,start,len(part),2,0,DIRECT_OFFSET)
  prefix=[s for v in h for s in word(v)];assert len(prefix)<=DIRECT_OFFSET
  payload=[s for cell in part for s in tuple_symbols(cell)]
  page=prefix+[0]*(DIRECT_OFFSET-len(prefix))+payload
  pages.append(bytes(packet[v] for v in page+[0]*(PAGE-len(page))))
 return pages,None
def decode_pages(pages,shape,identity,packet):
 inverse={v:i for i,v in enumerate(packet)};result=[]
 for i,p in enumerate(pages):
  assert len(p)==PAGE;syms=[inverse[v]for v in p];h=[]
  for j in range(0,15*5,5):
   q=0
   for v in syms[j:j+5]:q=q*BASE+v
   h.append(q)
  assert h[:5]==[MAGIC,1,identity,i,len(pages)] and h[5:8]==list(shape) and h[8]==math.prod(shape) and h[9]==len(result) and h[14]==checksum(h[:14])
  n,mode,dc,off=h[10:14]
  if mode==1:
   assert i==0 and len(pages)==1 and 0<dc<=DICT_MAX and off==CELL_OFFSET and n==math.prod(shape)
   dictionary=[untuple(syms[DICT_OFFSET+j*12:DICT_OFFSET+(j+1)*12])for j in range(dc)]
   assert dictionary[0]==(0,0,0);rows=[dictionary[x]for x in syms[off:off+n]]
  else:
   assert mode==2 and dc==0 and off==DIRECT_OFFSET and 0<n<=DIRECT_CAPACITY
   rows=[untuple(syms[off+j*12:off+(j+1)*12])for j in range(n)]
  result.extend(rows)
 assert len(result)==math.prod(shape)
 return result
