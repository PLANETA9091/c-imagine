#!/usr/bin/env python3
"""CPU-only raw lifetime compact resident-map transport. Rendering lane selector authority is separate; v2 format deliberately rejected by current native particle shader. No final pose/frame transport."""
import argparse,pathlib,json,hashlib
p=argparse.ArgumentParser();p.add_argument('source_pages',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False);r=json.loads((a.source_pages/'receipt.json').read_text());raw=(a.source_pages/'source-raw-lifetime-pages.bin').read_bytes();sha=lambda b:hashlib.sha256(b).hexdigest();assert sha(raw)==r['wireSha256'];palette=r['packetPalette'];inv={b:i for i,b in enumerate(palette)};base=len(palette)
def get(page,off):
 w=0
 for b in page[off:off+5]:w=w*base+inv[b]
 assert w<=0xffffffff;return w
def set_word(page,off,w):
 assert 0<=w<=0xffffffff
 for k in range(4,-1,-1):page[off+k]=palette[w%base];w//=base
 assert not w
records=[];headers=[];materials=None;pixels=None
for i in range(len(r['pages'])):
 page=raw[16384*i:16384*(i+1)];h=[get(page,5*k)for k in range(20)];headers.append(h);recs=page[h[13]:h[13]+5*h[14]*h[2]];records+=list(recs)
 mt=page[h[15]:h[15]+15*h[16]];px=page[h[17]:h[18]]
 if materials is None:materials=mt;pixels=px
 else:assert mt==materials and px==pixels
h=headers[0].copy();h[1]=2;h[2]=r['admittedRawSourceLifetimes'];h[15]=(h[13]+len(records)+127)//128*128;h[17]=(h[15]+len(materials)+127)//128*128;h[18]=h[17]+len(pixels);assert h[18]<=16384;page=bytearray([palette[0]]*16384);page[h[13]:h[13]+len(records)]=bytes(records)
for i in range(h[16]):
 w,ht,off=[get(materials,15*i+5*k)for k in range(3)];set_word(page,h[15]+15*i,w);set_word(page,h[15]+15*i+5,ht);set_word(page,h[15]+15*i+10,h[17]+off-headers[0][17])
page[h[17]:h[18]]=pixels;cs=0x811c9dc5
for w in h[:19]:cs=((cs^w)*0x1000193)&0xffffffff
h[19]=cs
for i,w in enumerate(h):set_word(page,5*i,w)
assert bytes(page[h[13]:h[13]+len(records)])==bytes(records) and bytes(page[h[17]:h[18]])==pixels
# Original material descriptors are independently exact after offset relocation.
for i in range(h[16]):
 w,ht,off=[get(materials,15*i+5*k)for k in range(3)];w2,ht2,off2=[get(page,h[15]+15*i+5*k)for k in range(3)];assert (w,ht)==(w2,ht2) and page[off2:off2+5*w*ht]==pixels[off-headers[0][17]:off-headers[0][17]+5*w*ht]
(a.out/'compact-source-lifetime-map-v2.bin').write_bytes(page);result={'scope':'CPU-only compact raw resident source lifetime + original immutable material page. Exact source records & materials preserved. Current target stock renderer rejects v2 until per-draw selector/carrier lane native proof; not performance or visible claim.','originalExactRawLifetimeRecords':h[2],'sourceMaterialCount':h[16],'originalNativeMapPages':len(r['pages']),'compactNativeMapPages':1,'originalFullInitialRawMapBytes':len(raw),'compactFullInitialRawMapBytes':len(page),'rawTransportReductionFraction':1-len(page)/len(raw),'usedSymbols':h[18],'remainingSymbols':16384-h[18],'sourceRecordRegionSha256':sha(bytes(records)),'originalStaticSourceMaterialSha256':sha(pixels),'compactPageSha256':sha(page),'renderLaneSelectorAuthorityVerified':False};(a.out/'receipt.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
