#!/usr/bin/env python3
"""Private source-qualified CIME actual source cohort manifest for native stock QA.
No owner install; source body (not separate original entity shadows) only.
"""
import argparse,pathlib,json,hashlib,zipfile,collections
p=argparse.ArgumentParser();p.add_argument('pack',type=pathlib.Path);p.add_argument('sha1');p.add_argument('bank',type=pathlib.Path);p.add_argument('palette_receipt',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
J=lambda p:json.loads(p.read_text());sha=lambda b:hashlib.sha256(b).hexdigest();assert hashlib.sha1(a.pack.read_bytes()).hexdigest()==a.sha1
with zipfile.ZipFile(a.pack)as z:
 for ext in ('vsh','fsh'):assert b'0xfffffff6u' in z.read('assets/minecraft/shaders/core/text.'+ext)
palette=J(a.palette_receipt)['packetBytes'];inv={x:i for i,x in enumerate(palette)};assert len(inv)==192
def words(raw,o,n):return [sum(inv[k]*192**(4-j)for j,k in enumerate(raw[o+5*i:o+5*i+5]))for i in range(n)]
def fnv(w):
 h=0x811c9dc5
 for x in w:h=((h^x)*0x1000193)&0xffffffff
 return h
def read(row):
 raw=(a.bank/row['sourceFile']).read_bytes();assert len(raw)==16384 and sha(raw)==row['sourcePageSHA256'] and sha(raw[2048:15872])==row['sourceStaticBankSHA256']
 h=words(raw,0,32);w=words(raw,160,81);assert h[0:2]==[0x43494d45,2]and h[29]==1 and h[31]==fnv(h[:-1])and w[80]==fnv(w[:-1])and w[5]!=1 and w[13:17]==h[23:27]and h[4]<=8
 return raw,h,w
receipt=J(a.bank/'entity-cube-page-receipt.json');actors=collections.defaultdict(list);refused=[]
for r in receipt['items']:
 if r['sourceGeometryProgramAdmitted'] and r.get('sourceLightEnvironmentAdmitted') and r.get('sourceRawPoseFieldsComplete') and r.get('sourcePartDirectoryExactBounds'):actors[r['sourceUUID']].append(r)
 else:refused.append({'sourceTypeId':r['sourceTypeId'],'sourceUUID':r['sourceUUID'],'sourceFrame':r['sourceFrame'],'refusal':r.get('refusal',r.get('sourceVisibleRefusal'))})
ranges=[0,160,160,565,15872,15947,16000,16110];pages=[];updates=collections.defaultdict(list);stats=[]
for i,(entity,rs) in enumerate(sorted(actors.items())):
 rs.sort(key=lambda r:r['sourceFrame']);assert [r['sourceFrame']for r in rs]==list(range(len(rs)));key=f'cime/source-v4/{entity}'
 prior=None;static=rs[0]['sourceStaticBankSHA256'];s0=None;changes=0
 for j,row in enumerate(rs):
  raw,h,w=read(row);assert row['sourceStaticBankSHA256']==static
  name=f'actor-{i:02}-phase-{j:02}.map';(a.out/name).write_bytes(raw)
  if prior is None:
   s0=(h,w);anchor={'carrierKey':key+'/carrier','x':4+i*3,'y':100,'z':-12,'face':'SOUTH'};pages.append({'logicalKey':key,'rawFile':name,'rawSHA256':sha(raw),'mutableRanges':[0,565,15872,15947,16000,16110],'carriers':[anchor]})
  else:
   p0,h0,w0=prior;assert h[2]>h0[2] and h[:2]==h0[:2] and h[3:31]==h0[3:31] and w[0]>=w0[0] and w[1]>=w0[1] and w[2]>w0[2] and w[9:17]==w0[9:17]
   assert all(x==y or any(ranges[k]<=i0<ranges[k+1]for k in range(0,len(ranges),2))for i0,(x,y)in enumerate(zip(p0,raw)))
   changes+=sum(x!=y for x,y in zip(p0,raw));updates[j].append({'logicalKey':key,'expectedRevision':j-1,'rawFile':name,'rawSHA256':sha(raw)})
  prior=(raw,h,w)
 stats.append({'sourceUUID':entity,'sourceTypeId':rs[0]['sourceTypeId'],'immutableStaticBankSHA256':static,'sourceFrames':len(rs),'rawChangedSymbols':changes})
assert len(pages)>0 and all(len(updates[j])==len(pages)for j in updates)
manifest={'schema':'cim.native-render-pages.v1','packSha1':a.sha1,'pages':pages};f=a.out/'native-render-pages.json';f.write_text(json.dumps(manifest,indent=2))
for j,u in updates.items():(a.out/f'update-{j}.json').write_text(json.dumps(u,indent=2))
q={'scope':'Private source-qualified actual native CIME v4 original entity body program only. Same original source entity UUIDs, full raw source state+source LightTexture. Exact immutable body banks through actual native original source frames. Actual stock native target and original dispatcher shadow not qualified.','packSHA1':a.sha1,'manifestSHA256':sha(f.read_bytes()),'sourceReceiptSHA256':sha((a.bank/'entity-cube-page-receipt.json').read_bytes()),'sourceActors':stats,'refusedSourceRows':refused}
(a.out/'entity-candidate-catalog.json').write_text(json.dumps(q,indent=2));print({k:v for k,v in q.items()if k!='refusedSourceRows'});print('refused source rows',len(refused))
