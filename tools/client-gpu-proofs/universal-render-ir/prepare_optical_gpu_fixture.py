#!/usr/bin/env python3
"""Actual native raw field map pages plus synthetic dense fallback GPU vectors."""
import argparse,pathlib,json,math,hashlib,array
from compile_resource_ir import load,write,file_sha
from compile_scene_optical_field import optical,unpack
from scene_optical_dense import decode,CELLS
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('dict',type=pathlib.Path);p.add_argument('dense',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 pal=load(a.palette);rgb={v:c.to_bytes(3,'big') for v,c in zip(pal['packetBytes'],pal['rgb'])};packet=pal['packetBytes'];raw=bytearray();queries=array.array('f');expected=array.array('f')
 pages=0;actual=0;synthetic=0
 def add(page,identity,cells,start):
  nonlocal pages
  assert len(page)==16384
  raw.extend(b''.join(rgb[b] for b in page));pidx=pages;pages+=1
  for i,v in enumerate(cells):
   queries.extend((pidx,identity,start+i,0))
   s,sky,block=unpack(v);expected.extend((s,sky,block,int(s!=0)))
 # Verify both stable dictionary and dense native direct layout on the same
 # actual original source loaded world fields.
 order=['source-main','source-oblique','source-back-vertical','source-material-after','source-material-restore','source-geometry-after','source-geometry-restore']
 sorted_names=sorted((a.source.glob('source-*-field.json')));index={f.stem:i for i,f in enumerate(sorted_names)}
 for name in order:
  f=a.source/(name+'-field.json');rows=load(f)
  for tx in (0,8):
   cells=[optical(r[4],r[6],r[7]) for r in rows if r[0]==tx];identity=index[f.stem]*2+tx//8
   add((a.dict/f'{name}-tile{tx}.map').read_bytes(),tx,cells,0)
   add((a.dense/f'{f.stem}-{tx}-0.map').read_bytes(),identity,cells,0)
   actual+=2*len(cells)
 synthetic_cells=[optical((i*97)%77600+1,i%16,(i//16)%16) for i in range(18**3)];synthetic_cells[0]=0
 dense=[(a.dense/f'synthetic-dense-{i}.map').read_bytes() for i in range(2)]
 assert decode(dense,(18,18,18),500,packet)==synthetic_cells
 for i,page in enumerate(dense):
  start=i*CELLS;part=synthetic_cells[start:start+CELLS];add(page,500,part,start);synthetic+=len(part)
 n=actual+synthetic;assert len(queries)==n*4 and len(expected)==n*4 and len(raw)==pages*128*128*3
 a.out.mkdir(parents=True,exist_ok=False);(a.out/'pages.rgb').write_bytes(raw);(a.out/'queries.f32').write_bytes(queries.tobytes());(a.out/'expected.f32').write_bytes(expected.tobytes())
 (a.out/'count.txt').write_text(str(n));(a.out/'pages.txt').write_text(str(pages))
 write(a.out/'optical-gpu-fixture-receipt.json',{'scope':'Actual original loaded source optical fields in both native map data encodings; synthetic high-diversity dense capacity separately.',
 'actual_source_cell_decodes':actual,'synthetic_dense_cell_decodes':synthetic,'pages':pages,'query_count':n,'raw_pages_sha':hashlib.sha256(raw).hexdigest(),'palette_sha':file_sha(a.palette)})
if __name__=='__main__':main()
