#!/usr/bin/env python3
"""Lossless random-access compression of original native source RGBA sheets.
Generic choice between direct RGBA, palette indexes, or deduplicated spatial
pixel blocks. Exact source pixel values, no approximation and no mod names.
Symbols use admitted base192 native map alphabet (packet palette applied by
actual page transport). Animation sheet phase remains separate source metadata.
"""
import argparse,json,pathlib,hashlib,collections,math
from PIL import Image
import numpy as np
from compile_scene_optical_field import BASE,checksum
def sha(x):return hashlib.sha256(x).hexdigest()
def digits_width(count):
 if count<=BASE:return 1
 if count<=BASE**2:return 2
 if count<=BASE**3:return 3
 raise AssertionError('dictionary exceeds raw material domain')
def enc(values,n):
 a=np.asarray(values,dtype=np.uint64).reshape(-1).copy();out=np.empty((len(a),n),dtype=np.uint8)
 for j in range(n-1,-1,-1):out[:,j]=a%BASE;a//=BASE
 assert not np.any(a)
 return out.reshape(-1).tobytes()
def dec(data,n):
 a=np.frombuffer(data,dtype=np.uint8).reshape(-1,n).astype(np.uint64);assert np.all(a<BASE)
 out=a[:,0]
 for j in range(1,n):out=out*BASE+a[:,j]
 return out
def compress(img):
 h,w=img.shape[:2];raw=img.reshape(-1,4).copy().view('<u4').reshape(-1).astype(np.uint32)
 palette,ids=np.unique(raw,return_inverse=True);ids=ids.reshape(h,w).astype(np.uint32)
 cw=digits_width(len(palette));direct=w*h*5
 best=(direct,0,None)
 psize=len(palette)*5+w*h*cw
 if psize<best[0]:best=(psize,1,None)
 for bw,bh in ((2,2),(4,4),(8,8),(16,16),(8,1),(16,1),(1,8),(1,16),(4,2),(2,4)):
  if bw>w or bh>h:continue
  gw,gh=(w+bw-1)//bw,(h+bh-1)//bh
  p=np.pad(ids,((0,gh*bh-h),(0,gw*bw-w)),constant_values=0)
  blocks=p.reshape(gh,bh,gw,bw).transpose(0,2,1,3).reshape(gw*gh,bw*bh)
  unique,refs=np.unique(blocks,axis=0,return_inverse=True);rw=digits_width(len(unique))
  cost=len(palette)*5+len(unique)*bw*bh*cw+len(refs)*rw
  if cost<best[0]:best=(cost,2,(bw,bh,gw,gh,unique,refs,rw))
 _,mode,extra=best;headerlen=16*5;cursor=headerlen;pieces=[]
 def put(b):
  nonlocal cursor
  off=cursor;pieces.append(b);cursor+=len(b);return off
 po=0;di=0;io=0;bw=bh=bc=rw=0
 if mode==0:io=put(enc(raw,5));restored=dec(pieces[0],5)
 elif mode==1:
  po=put(enc(palette,5));io=put(enc(ids,cw))
  restored=dec(pieces[0],5)[dec(pieces[1],cw)]
 else:
  bw,bh,gw,gh,unique,refs,rw=extra;bc=len(unique)
  po=put(enc(palette,5));di=put(enc(unique,cw));io=put(enc(refs,rw))
  colors=dec(pieces[0],5);blocks=dec(pieces[1],cw).reshape(bc,bw*bh);r=dec(pieces[2],rw)
  recovered=blocks[r].reshape(gh,gw,bh,bw).transpose(0,2,1,3).reshape(gh*bh,gw*bw)
  restored=colors[recovered[:h,:w].reshape(-1)]
 assert np.array_equal(restored,raw)
 hdr=[0x43494d54,1,w,h,mode,len(palette)if mode else 0,cw if mode else 0,po,bw,bh,bc,rw,di,io,cursor];hdr.append(checksum(hdr))
 data=enc(hdr,5)+b''.join(pieces);assert len(data)==cursor and bytes(dec(data[:headerlen],5).astype('<u4'))==bytes(np.array(hdr,dtype='<u4'))
 return data,{'width':w,'height':h,'codec':mode,'colors':len(palette) if mode else 0,'unique_pixel_blocks':bc,'block_shape':[bw,bh]if mode==2 else None,'rawSymbols':direct,'compressedSymbols':len(data),'payloadSha256':sha(data)}
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('atlas',type=pathlib.Path);ap.add_argument('out',type=pathlib.Path);ap.add_argument('--only-sheet',action='append');a=ap.parse_args()
 rows=[r for l in (a.atlas/'atlas.jsonl').open()if(r:=json.loads(l)).get('type')=='sprite' and r.get('atlas')=='minecraft:textures/atlas/blocks.png']
 unique={}
 for r in rows:unique.setdefault(r['sheetSha256'],r)
 if a.only_sheet:unique={k:v for k,v in unique.items()if k in a.only_sheet};assert len(unique)==len(set(a.only_sheet))
 a.out.mkdir(parents=True,exist_ok=False);receipts=[];off=0;rawTotal=0;counts=collections.Counter()
 with (a.out/'material-symbol-bank.bin').open('wb')as out:
  for i,(h,r)in enumerate(sorted(unique.items())):
   path=a.atlas/'sprites'/(h+'.png');assert sha(path.read_bytes())==h
   with Image.open(path)as im:img=np.asarray(im.convert('RGBA'))
   assert img.shape==(r['sheetHeight'],r['sheetWidth'],4)
   data,rec=compress(img);out.write(data);rec.update({'sourceSheetSha':h,'sourceSprite':r['id'],'offset':off,'sourceDecodedRGBAHash':sha(img.tobytes())})
   off+=len(data);rawTotal+=rec['rawSymbols'];counts[rec['codec']]+=1;receipts.append(rec)
 result={'scope':'Exact original native source material RGBA compression, all decoded source pixels verified. Native target shader random-access integration/performance separate.','source_sheets':len(receipts),'all_source_atlas_sprites':len(rows),'codec_counts':dict(counts),'rawSymbols':rawTotal,'compressedSymbols':off,'symbol_reduction':1-off/rawTotal,'bankSha256':sha((a.out/'material-symbol-bank.bin').read_bytes()),'sheets':receipts}
 (a.out/'receipt.json').write_text(json.dumps(result,indent=2));print({k:v for k,v in result.items()if k!='sheets'})
if __name__=='__main__':main()
