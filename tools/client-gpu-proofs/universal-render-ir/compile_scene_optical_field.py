#!/usr/bin/env python3
"""Actual native scene-local raw state+sky/block optical data, stable dictionary.
Transport only raw authoritative context, never source AO or light colors.
One symbol per cell when <=192 distinct retained tuples. Two-symbol fallback
separate generation supports dense source contexts without pack reload.
"""
import argparse,pathlib,json,math,hashlib,collections
from compile_resource_ir import load,write,file_sha
BASE=192;PAGE=128*128;DATA=1152
def optical(state,sky,block):
 # source state+1 (0 reserved unknown); preserve source known light exactly.
 assert 0<state<=77600 and 0<=sky<=15 and 0<=block<=15
 return state|(sky<<17)|(block<<21)
def unpack(v):return (v&0x1ffff,(v>>17)&15,(v>>21)&15)
def digits(v,n):
 out=[0]*n
 for i in range(n-1,-1,-1):out[i]=v%BASE;v//=BASE
 assert v==0;return out
def word(v):return digits(v,5)
def checksum(w):
 h=0x811c9dc5
 for v in w:h=((h^v)*0x1000193)&0xffffffff
 return h
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('native_state',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 registry=load(a.source/'registry-verified.json');meta=load(a.native_state/'state-metadata.json')
 assert registry['originalSourceSessionMatched'] and registry['registrySha256']==meta['registrySha256'] and len(meta['states'])==77600
 states=[r['canonical'] for r in meta['states']]
 palette=load(a.palette);packet=palette['packetBytes'];assert palette['actualStockMapPatchCodec'] and len(set(packet))==BASE
 # Original source capture order, not file-system mtime. All actual native
 # source fields captured with exact original registry and loaded chunks.
 order=['source-main','source-oblique','source-back-vertical','source-material-after','source-material-restore','source-geometry-after','source-geometry-restore']
 dictionaries={0:{0:0},8:{0:0}};pages={};stats=[];total=0
 a.out.mkdir(parents=True,exist_ok=False)
 for name in order:
  rows=load(a.source/(name+'-field.json'));assert len(rows)==3456
  for tx in (0,8):
   d=dictionaries[tx];raw=[]
   for r in rows:
    tile,x,y,z,s,canonical,sky,block=r
    if tile!=tx:continue
    assert (x,y,z)==(len(raw)%12,len(raw)//144,(len(raw)//12)%12) and states[s-1]==canonical
    v=optical(s,sky,block);assert unpack(v)==(s,sky,block)
    raw.append(v)
    if v not in d:d[v]=len(d)
   assert len(raw)==1728 and len(d)<=BASE,'one-symbol page capacity; explicit two-symbol schema required'
   # fixed dictionary start128; reserve <=192*5 words to DATA.
   dictionary=[0]*len(d)
   for key,i in d.items():dictionary[i]=key
   page=[0]*PAGE
   hdr=[0x43494d4c,1,tx,len(d),12,12,12,DATA,128,1,len(raw)];hdr.append(checksum(hdr))
   page[0:len(hdr)*5]=[z for v in hdr for z in word(v)]
   page[128:128+5*len(d)]=[z for v in dictionary for z in word(v)]
   page[DATA:DATA+len(raw)]=[d[v] for v in raw]
   # Exact source optical re-expansion from transmitted dictionary indices.
   assert [dictionary[i] for i in page[DATA:DATA+len(raw)]]==raw;total+=len(raw)
   encoded=bytes(packet[x] for x in page)
   prior=pages.get(tx)
   changed=sum(x!=y for x,y in zip(encoded,prior[0])) if prior else len(encoded)
   raw_changes=sum(x!=y for x,y in zip(raw,prior[1])) if prior else len(raw)
   light_only=sum(x!=y and unpack(x)[0]==unpack(y)[0] for x,y in zip(raw,prior[1])) if prior else 0
   pages[tx]=(encoded,raw);(a.out/f'{name}-tile{tx}.map').write_bytes(encoded)
   stats.append({'source':name,'tile':tx,'retained_palette':len(d),'source_raw_cells':len(raw),'raw_cell_changes':raw_changes,'light_only_changes':light_only,'changed_map_pixels':changed,'page_sha256':hashlib.sha256(encoded).hexdigest()})
 report={'scope':'Actual original loaded-source raw state+sky/block fields, append-only scene optical page dictionary and exact native palette bytes; CPU transport proof, no AO/world draw or source clock inference.',
 'registry_sha256':registry['registrySha256'],'actual_source_fields':len(order),'actual_tiles_per_field':2,'raw_optical_cells_verified':total,
 'maximum_retained_dictionary':max(len(d) for d in dictionaries.values()),'native_map_pages':len(stats),'raw_cell_symbols':1,'data_offset':DATA,
 'palette_sha256':file_sha(a.palette),'source_receipts':{n:file_sha(a.source/(n+'-field.json')) for n in order},'pages':stats}
 write(a.out/'scene-optical-field-receipt.json',report);print(json.dumps({k:v for k,v in report.items()if k not in ('pages','source_receipts')},indent=2))
if __name__=='__main__':main()
