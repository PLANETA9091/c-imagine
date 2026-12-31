#!/usr/bin/env python3
"""Bind a fixed original source item audit bank to the exact aggregate native pack.
Retain all source identities/refusals and raw page bytes. Each original source
group is its own private scene cohort: never mix multiple source lifetimes/epochs
or publish a refused placeholder as an apparently supported model.
"""
import argparse,pathlib,json,hashlib,zipfile
p=argparse.ArgumentParser();p.add_argument('served_pack',type=pathlib.Path);p.add_argument('pack_sha1');p.add_argument('bank',type=pathlib.Path);p.add_argument('palette_receipt',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
J=lambda p:json.loads(p.read_text());sha=lambda b:hashlib.sha256(b).hexdigest();assert hashlib.sha1(a.served_pack.read_bytes()).hexdigest()==a.pack_sha1
with zipfile.ZipFile(a.served_pack)as z:
 for ext in ('vsh','fsh'):assert b'0xfffffffcu' in z.read('assets/minecraft/shaders/core/text.'+ext)
palette=J(a.palette_receipt)['packetBytes'];assert len(palette)==192;inv={x:i for i,x in enumerate(palette)}
def word(raw,o):return sum(inv[k]*192**(4-j)for j,k in enumerate(raw[o:o+5]))
def enc(v):
 out=[0]*5
 for i in range(4,-1,-1):v,out[i]=divmod(v,192)
 assert v==0;return bytes(palette[x]for x in out)
def fnv(ws):
 h=0x811c9dc5
 for w in ws:h=((h^w)*0x1000193)&0xffffffff
 return h
r=J(a.bank/'random-item-page-receipt.json');items=r['items'];assert len(items)==r['sourceRandomItems'] and [x['index']for x in items]==list(range(len(items)))
catalog=[];groups={}
for x in items:
 i=x['index'];g=x['sourceGroup'];assert g==i//4;slot=i%4;key=f'cimi/random-source/group-{g:02}/item-{i:02}';b=(a.bank/x['file']).read_bytes();assert len(b)==16384 and sha(b)==x['sha256']
 d=a.out/f'group-{g:02}';d.mkdir(exist_ok=True);name=f'item-{i:02}.map';static=sha(b[2048:15872]);normalized=b
 row={**x,'sourceOriginalPageSHA256':sha(b),'sourceStaticBankSHA256':static,'logicalKey':key,'rawFile':f'group-{g:02}/{name}'}
 if x['admitted']:
  hdr=[word(b,j*5)for j in range(25)];assert hdr[0]==0x43494d49 and hdr[1]==1 and hdr[3]==1 and hdr[4:8]==[128,40,2048,2048] and hdr[16]<=15872 and hdr[-1]==fnv(hdr[:-1]);hdr[17]=int(static[:8],16);hdr[-1]=fnv(hdr[:-1]);normalized=b''.join(map(enc,hdr))+b[125:]
  page={'logicalKey':key,'rawFile':name,'rawSHA256':sha(normalized),'mutableRanges':[0,125,128,328,15872,15947,16000,16110],'carriers':[{'carrierKey':key+'/carrier','x':4+2*slot,'y':100,'z':-12,'face':'SOUTH'}]}
  groups.setdefault(g,[]).append(page)
  row['admissionStatus']='source-qualified shader program; common native target visual not yet verified'
 else:
  assert word(b,0)==0x43494d49 and word(b,5)!=1 and x.get('refusal')
  row['admissionStatus']='explicit refused source capability; excluded from publish manifest'
 row['rawSHA256']=sha(normalized);(d/name).write_bytes(normalized);catalog.append(row)
for g in sorted({x['sourceGroup']for x in items}):
 d=a.out/f'group-{g:02}';(d/'native-render-pages.json').write_text(json.dumps({'schema':'cim.native-render-pages.v1','packSha1':a.pack_sha1,'pages':groups.get(g,[])},indent=2))
receipt={'scope':'Fixed original native source item audit. All original source identities retained; distinct source groups, never mixed. Source-qualified held ground model program/copy/texture/light admission, not installed or stock target visual proof.','exactPackSHA1':a.pack_sha1,'originalRandomSourceManifestSHA256':r['sourceManifestSHA256'],'originalSourcePageReceiptSHA256':sha((a.bank/'random-item-page-receipt.json').read_bytes()),'sourceItems':len(items),'admitted':sum(x['admitted']for x in items),'refusals':sum(not x['admitted']for x in items),'groups':[{'sourceGroup':g,'manifest':f'group-{g:02}/native-render-pages.json','manifestSHA256':sha((a.out/f'group-{g:02}/native-render-pages.json').read_bytes()),'qualifiedPages':len(groups.get(g,[]))}for g in sorted({x['sourceGroup']for x in items})],'items':catalog}
f=a.out/'native-random-item-catalog.json';f.write_text(json.dumps(receipt,indent=2));print({k:v for k,v in receipt.items()if k!='items'});print('catalogSHA256',sha(f.read_bytes()))
