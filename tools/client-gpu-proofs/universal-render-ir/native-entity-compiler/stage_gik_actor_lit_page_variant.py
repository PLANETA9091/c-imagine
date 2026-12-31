#!/usr/bin/env python3
"""Change only validated GIK actor source-light capability and footer FNV, preserving original raw bytes."""
import pathlib,argparse,json,hashlib
p=argparse.ArgumentParser();p.add_argument('source',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);a=p.parse_args()
a.out.mkdir(parents=True,exist_ok=True)
pal=json.loads(a.palette.read_bytes())['packetBytes']; inv={b:i for i,b in enumerate(pal)}
def sha(x):return hashlib.sha256(x).hexdigest()
def decode(b):
 v=0
 for c in b:v=v*192+inv[c]
 assert v<2**32
 return v
def encode(v):
 out=[]
 for _ in range(5):v,r=divmod(v,192);out.append(pal[r])
 assert not v
 return bytes(out[::-1])
def fnv(ws):
 h=0x811c9dc5
 for x in ws:h=((h^x)*0x1000193)&0xffffffff
 return h
r=json.loads((a.source/'receipt.json').read_bytes()); rows=r.get('receipts',r.get('rows')); changed=0
for row in rows:
 name=row['nativeMapFile']; old=(a.source/name).read_bytes(); assert sha(old)==row['nativeMapSHA256'] and len(old)==16384
 foot=[decode(old[15600+i*5:15605+i*5]) for i in range(40)]
 assert foot[33] in (3,6) and foot[34]==1 and foot[39]==fnv(foot[:39])
 foot[34]=2;foot[39]=fnv(foot[:39])
 new=old[:15770]+encode(foot[34])+old[15775:15795]+encode(foot[39])+old[15800:]
 assert len(new)==16384 and new[:15770]==old[:15770] and new[15775:15795]==old[15775:15795] and new[15800:]==old[15800:]
 changed+=sum(x!=y for x,y in zip(old,new));(a.out/name).write_bytes(new);row['nativeMapSHA256']=sha(new);row['sourceActorLightCapability']=2
r['sourceRawActorLightCapability']=2;r['sourceOriginalMaterialOnlyReceiptSHA256']=sha((a.source/'receipt.json').read_bytes());r['sourceRawOriginalStateAndGeometryUnchanged']=True;r['footerOnlyChangedSymbols']=changed
(a.out/'receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(len(rows),changed)
