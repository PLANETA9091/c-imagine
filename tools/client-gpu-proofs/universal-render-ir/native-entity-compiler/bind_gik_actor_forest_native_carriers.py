#!/usr/bin/env python3
"""Bind one original actor map to multiple actual native carrier cells, no per-part state copies."""
import argparse,pathlib,json,hashlib
p=argparse.ArgumentParser();p.add_argument('source',type=pathlib.Path);p.add_argument('fixtureManifest',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
pal=json.loads(a.palette.read_bytes())['packetBytes'];inv={b:i for i,b in enumerate(pal)}
def word(b,o):return sum(inv[x]*192**(4-j)for j,x in enumerate(b[o:o+5]))
def words(b,o,n):return [word(b,o+5*i)for i in range(n)]
def enc(ws):
 out=[]
 for x in ws:
  d=[]
  for _ in range(5):x,t=divmod(x&0xffffffff,192);d.append(pal[t])
  assert not x;out.extend(d[::-1])
 return bytes(out)
def fnv(ws):
 h=0x811c9dc5
 for x in ws:h=((h^(x&0xffffffff))*0x1000193)&0xffffffff
 return h
def sha(x):return hashlib.sha256(x).hexdigest()
r=json.loads((a.source/'receipt.json').read_text());m=json.loads(a.fixtureManifest.read_text());by={}
for row in r['rows']:
 old=(a.source/row['nativeMapFile']).read_bytes();assert sha(old)==row['nativeMapSHA256'];h=words(old,10000,32);foot=words(old,15600,40)
 assert h[0]==0x43494741 and h[2]==0xffffffff and foot[1]==5 and foot[33]==5 and h[15]<=15000
 groups=sorted((g for g in m['groups']if g['sourceUUID']==row['sourceUUID']),key=lambda g:g['sourcePart'])
 assert [g['sourcePart']for g in groups]==list(range(h[3]))
 cells=[g['carrierPos']for g in groups];assert len({tuple(x)for x in cells})==h[3]
 flat=[v&0xffffffff for c in cells for v in c];header=[0x43494750,1,h[3],foot[4],h[24],*h[20:24],15050+15*h[3]]
 assert len(header)==10;# checksum stored after header+cells as final word
 end=15050+len(flat)*5+5;header[-1]=end
 ws=header+flat+[fnv(header+flat)]
 b=old[:15000]+enc(ws)+old[end:];assert b[:15000]==old[:15000]and b[end:]==old[end:]
 (a.out/row['nativeMapFile']).write_bytes(b);row['nativeMapSHA256']=sha(b);row['nativeCarrierCells']=cells;row['sourceCarrierTableStart']=15000;row['sourceCarrierTableEnd']=end;by.setdefault(row['sourceUUID'],[]).append((row['sourceFrame'],b))
for actor,seq in by.items():
 seq.sort();assert len(seq)==6;assert all(b[15000:15600]==seq[0][1][15000:15600]for _,b in seq)
r['sourceNativeCarrierTableBinding']=True;r['nativeCarrierEntities']=sum(len(seq[0][1])//16384*len(next(x for x in r['rows']if x['sourceUUID']==k)['nativeCarrierCells'])for k,seq in by.items());r['targetMode5ExplicitUnadmitted']=True
(a.out/'receipt.json').write_text(json.dumps(r,indent=2));print('source pages',len(r['rows']),'native shared maps',len(by),'native carriers',r['nativeCarrierEntities'])
