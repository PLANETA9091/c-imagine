#!/usr/bin/env python3
"""Materialize exact common native pack-bound raw original item page manifests.
Each source lifetime/cohort stays isolated. No production install or publication.
"""
import argparse,pathlib,json,hashlib,zipfile,shutil
p=argparse.ArgumentParser();p.add_argument('served_pack',type=pathlib.Path);p.add_argument('pack_sha1');p.add_argument('source_session',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--logical-key',default='cimi/held/qa/source-cohort');p.add_argument('--carrier-key',default='cimi/held/qa/carrier');p.add_argument('--x',type=int,default=8);p.add_argument('--y',type=int,default=100);p.add_argument('--z',type=int,default=-12);p.add_argument('--face',choices=['NORTH','SOUTH','WEST','EAST','UP','DOWN'],default='SOUTH');a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
sha=lambda b:hashlib.sha256(b).hexdigest();J=lambda p:json.loads(p.read_text());assert hashlib.sha1(a.served_pack.read_bytes()).hexdigest()==a.pack_sha1
with zipfile.ZipFile(a.served_pack)as z:
 for ext in ('vsh','fsh'):
  x=z.read('assets/minecraft/shaders/core/text.'+ext)
  assert b'0xfffffffcu' in x and b'CimItemPage' in x
source=J(a.source_session/'native-item-raw-session-proof.json');pages=source['pages'];assert len(pages)>1 and 1<=pages[0]['sourceActorCount']<=4
n=pages[0]['sourceActorCount'];ranges=[q for pairs in pages[1]['rawMutableRanges']for q in pairs];assert ranges==[0,125,128,128+200*n,15872,15947,16000,16110]
base=None
for i,r in enumerate(pages):
 q=(a.source_session/r['file']).read_bytes();assert len(q)==16384 and sha(q)==r['normalizedNativePageSHA256'] and sha(q[2048:15872])==r['immutableStaticSHA256']
 if base is None:base=q;static=r['immutableStaticSHA256']
 assert static==r['immutableStaticSHA256'] and all(x==y or any(ranges[j]<=k<ranges[j+1]for j in range(0,len(ranges),2))for k,(x,y)in enumerate(zip(base,q)))
 (a.out/f'phase-{i}.map').write_bytes(q)
 if i:
  (a.out/f'update-{i}.json').write_text(json.dumps([{'logicalKey':a.logical_key,'expectedRevision':i-1,'rawFile':f'phase-{i}.map','rawSHA256':sha(q)}],indent=2))
manifest={'schema':'cim.native-render-pages.v1','packSha1':a.pack_sha1,'pages':[{'logicalKey':a.logical_key,'rawFile':'phase-0.map','rawSHA256':sha(base),'mutableRanges':ranges,'carriers':[{'carrierKey':a.carrier_key,'x':a.x,'y':a.y,'z':a.z,'face':a.face}]}]}
m=a.out/'native-render-pages.json';m.write_text(json.dumps(manifest,indent=2))
receipt={'scope':'Actual source four native held item identities over six source native renderer frames. No source output geometry uploads; immutable original native model/texture/copy, raw source age/position and source original environment only. Exact common native resource pack hash, stable one logical native map/carrier; no owner deployment.','exactPackSHA1':a.pack_sha1,'manifestSHA256':sha(m.read_bytes()),'sourceNativeSessionSHA256':sha((a.source_session/'native-item-raw-session-proof.json').read_bytes()),'sourceActorCount':n,'phases':len(pages),'mutableRanges':ranges,'originalSourceImmutableBankSHA256':static,'actualSourceChangedRawSymbols':source['sourceRawChanges']}
(a.out/'page-stage-receipt.json').write_text(json.dumps(receipt,indent=2));print(receipt)
