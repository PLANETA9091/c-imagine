#!/usr/bin/env python3
"""One actual source raw lifetime page, shared by native fixed SOUTH map carriers selected from actual native per-vertex position/UV authority (CPU source native emitter proof separate)."""
import argparse,pathlib,json,hashlib
p=argparse.ArgumentParser();p.add_argument('compact_v2',type=pathlib.Path);p.add_argument('source_pages_receipt',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--carrier-anchor',nargs=3,type=int,default=[5,100,-12]);p.add_argument('--columns',type=int,default=3);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False);base_receipt=json.loads((a.compact_v2/'receipt.json').read_text());source=json.loads(a.source_pages_receipt.read_text());raw=(a.compact_v2/'compact-source-lifetime-map-v2.bin').read_bytes();sha=lambda b:hashlib.sha256(b).hexdigest();assert sha(raw)==base_receipt['compactPageSha256'];palette=source['packetPalette'];inv={b:i for i,b in enumerate(palette)};base=len(palette);assert 1<=a.columns<=8
def get(p,k):return sum(inv[p[5*k+j]]*base**(4-j)for j in range(5))
def setW(p,k,w):
 for j in range(4,-1,-1):p[k*5+j]=palette[w%base];w//=base
 assert not w
page=bytearray(raw);h=[get(page,k)for k in range(19)];assert h[1]==2 and h[2]==72 and h[13]==128;h[1]=4;h += [x&0xffffffff for x in a.carrier_anchor]+[a.columns];assert len(h)==23;hash=0x811c9dc5
for w in h:hash=((hash^w)*0x01000193)&0xffffffff
h.append(hash)
for i,w in enumerate(h):setW(page,i,w)
assert bytes(page[128:])==raw[128:];(a.out/'source-raw-lifetime-pages.bin').write_bytes(page);lanes=(h[2]+7)//8;receipt={**source,'scope':'Single immutable source raw lifetime page, target native actual visible map carrier quad lane selection candidate. Source raw carrier integer anchor recovery directly proved against actual stock native vertex emitter; stock live draw still unverified.', 'originalFullInitialRawMapBytes':base_receipt['originalFullInitialRawMapBytes'],'singleMapInitialRawBytes':len(page),'rawTransportReductionFraction':base_receipt['rawTransportReductionFraction'],'wireSha256':sha(page),'headerWords':24,'carrierLaneCount':lanes,'carrierFirstAnchor':a.carrier_anchor,'carrierColumns':a.columns,'carrierLaneAnchors':[[a.carrier_anchor[0]+i%a.columns,a.carrier_anchor[1]+i//a.columns,a.carrier_anchor[2]]for i in range(lanes)],'pages':[{'page':0,'sourceLifetimeRecords':h[2],'rawMapSHA256':sha(page)}],'targetActualNativeDrawSelectorVerified':False};(a.out/'receipt.json').write_text(json.dumps(receipt,indent=2));print('single map',len(page),'source lifetimes',h[2],'native carrier lanes',lanes,'hash',sha(page))
