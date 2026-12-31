#!/usr/bin/env python3
"""Density-independent raw scene optical map pages, exact original native IDs.
Each cell four base192 symbols, no dictionary cap. 18^3 halo requires two
native maps; stable cell index and map cohort authority, no pack update.
Unknown sentinel 0 is explicit. Actual source/target scene binding separate.
"""
import argparse,json,pathlib,math,hashlib
from compile_resource_ir import load,write,file_sha
from compile_scene_optical_field import optical,unpack,digits,word,checksum,BASE,PAGE
OFFSET=128;CELLS=(PAGE-OFFSET)//4;MAGIC=0x43494d44
def encode(cells,shape,identity,packet):
 assert math.prod(shape)==len(cells)>0 and 0<=identity<2**32
 pages=[];count=math.ceil(len(cells)/CELLS)
 for k in range(count):
  start=k*CELLS;part=cells[start:start+CELLS]
  header=[MAGIC,1,identity,k,count,*shape,len(cells),start,len(part),OFFSET,4];header.append(checksum(header))
  prefix=[s for v in header for s in word(v)];assert len(prefix)<=OFFSET
  data=[x for v in part for x in digits(v,4)]
  assert all(v==0 or (0<unpack(v)[0]<=77600 and v<1<<25) for v in part)
  page=prefix+[0]*(OFFSET-len(prefix))+data+[0]*(PAGE-OFFSET-len(data))
  pages.append(bytes(packet[s] for s in page))
 return pages
def decode(pages,shape,identity,packet):
 inv={x:i for i,x in enumerate(packet)};result=[]
 for k,raw in enumerate(pages):
  assert len(raw)==PAGE
  data=[inv[v] for v in raw];h=[]
  for i in range(0,14*5,5):
   x=0
   for v in data[i:i+5]:x=x*BASE+v
   h.append(x)
  assert h[:5]==[MAGIC,1,identity,k,len(pages)] and h[5:8]==list(shape) and h[8]==math.prod(shape) and h[9]==len(result) and h[11:13]==[OFFSET,4] and h[13]==checksum(h[:13])
  assert 0<h[10]<=CELLS
  for i in range(OFFSET,OFFSET+h[10]*4,4):
   x=0
   for v in data[i:i+4]:x=x*BASE+v
   assert x==0 or (0<unpack(x)[0]<=77600 and x<1<<25)
   result.append(x)
 assert len(result)==math.prod(shape);return result
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 pal=load(a.palette);packet=pal['packetBytes'];assert pal['actualStockMapPatchCodec'] and len(set(packet))==BASE
 a.out.mkdir(parents=True,exist_ok=False);verified=0;native_pages=0
 for n,f in enumerate(sorted(a.source.glob('source-*-field.json'))):
  rows=load(f)
  for tx in (0,8):
   cells=[optical(r[4],r[6],r[7]) for r in rows if r[0]==tx];identity=n*2+(tx//8)
   pages=encode(cells,(12,12,12),identity,packet);assert decode(pages,(12,12,12),identity,packet)==cells
   verified+=len(cells);native_pages+=len(pages)
   for i,page in enumerate(pages):(a.out/f'{f.stem}-{tx}-{i}.map').write_bytes(page)
 dense=[optical((i*97)%77600+1,i%16,(i//16)%16) for i in range(18**3)]
 dense[0]=0
 pages=encode(dense,(18,18,18),500,packet);assert len(pages)==2 and decode(pages,(18,18,18),500,packet)==dense
 after=dense.copy();after[100]=optical(1,15,7)
 p2=encode(after,(18,18,18),500,packet);assert decode(p2,(18,18,18),500,packet)==after
 changed=sum(x!=y for p,q in zip(pages,p2) for x,y in zip(p,q));assert changed<=4
 assert pages[1]==p2[1]
 for i,page in enumerate(pages):(a.out/f'synthetic-dense-{i}.map').write_bytes(page)
 rec={'scope':'Exact actual source optical cells; synthetic 18³ dense maximum diversity known-source IDs and lights for capacity only, not a native scene.',
 'actual_source_cells_verified':verified,'actual_source_pages':native_pages,'dense_synthetic_cells':len(dense),'dense_synthetic_distinct':len(set(dense)),
 'dense_native_maps':len(pages),'single_raw_cell_change_map_symbols':changed,'stable_other_page':True,'raw_symbols_per_cell':4,'map_cell_capacity':CELLS,'palette_sha256':file_sha(a.palette)}
 write(a.out/'dense-optical-receipt.json',rec);print(json.dumps(rec,indent=2))
if __name__=='__main__':main()
