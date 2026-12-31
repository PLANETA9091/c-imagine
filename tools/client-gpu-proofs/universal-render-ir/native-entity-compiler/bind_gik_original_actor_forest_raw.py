#!/usr/bin/env python3
"""One raw original actor state per CIJ1 forest page. Mode4 reserved; no shader admission."""
import argparse,pathlib,json,hashlib,collections
p=argparse.ArgumentParser();p.add_argument('forests',type=pathlib.Path);p.add_argument('partpages',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
sha=lambda x:hashlib.sha256(x).hexdigest();pal=json.loads(a.palette.read_bytes())['packetBytes'];inv={b:i for i,b in enumerate(pal)}
def word(b,o):
 w=0
 for d in b[o:o+5]:w=w*192+inv[d]
 return w
def words(b,o,n):return [word(b,o+5*i)for i in range(n)]
def enc(w):
 o=[]
 for x in w:
  ds=[]
  for _ in range(5):x,d=divmod(x,192);ds.append(pal[d])
  assert not x;o.extend(ds[::-1])
 return bytes(o)
def fnv(w):
 h=0x811c9dc5
 for x in w:h=((h^x)*0x1000193)&0xffffffff
 return h
forest=json.loads((a.forests/'receipt.json').read_bytes())['actualSourceActorDataPages'];parts=json.loads((a.partpages/'receipt.json').read_bytes())['receipts'];by=collections.defaultdict(list)
for r in parts:by[(r['sourceUUID'],r['sourceFrame'])].append(r)
rows=[];cohorts={}
for (actor,frame),rs in sorted(by.items()):
 rs.sort(key=lambda r:r['sourcePart']);f=next(f for f in forest if f['sourceOriginalStaticAsset']==rs[0]['sourceStaticBankSHA256']);assert all(r['sourceStaticBankSHA256']==f['sourceOriginalStaticAsset']for r in rs) and f['sourceOriginalPartCount']==len(rs);b=(a.forests/f['nativeMapFile']).read_bytes();assert sha(b)==f['nativeMapSHA256'];mesh=words(b,0,34);foot=words(b,15600,40);assert foot[33]==0 and foot[1]==1;orig=(a.partpages/rs[0]['nativeMapFile']).read_bytes();assert sha(orig)==rs[0]['nativeMapSHA256'];h=words(orig,10000,32);rawfoot=words(orig,15600,40);assert h[2]==0 and h[3]==len(rs) and len(rs)==f['sourceOriginalPartCount'];assert h[31]==fnv(h[:31])
 for r in rs:
  part=(a.partpages/r['nativeMapFile']).read_bytes();hh=words(part,10000,32);assert hh[2]==r['sourcePart'] and part[h[4]:h[15]]==orig[h[4]:h[15]];assert hh[:2]==h[:2]and hh[3:27]==h[3:27]and hh[28:31]==h[28:31];assert sha(part)==r['nativeMapSHA256']
 # Preserve source original geometry and per-part directory exactly. Copy one
 # original source actor raw state/SSA/light row; no output pose/matrix.
 q=bytearray(b);q[h[4]:h[15]]=orig[h[4]:h[15]];h[2]=0xffffffff;h[27]=foot[4];h[31]=fnv(h[:31]);q[10000:10160]=enc(h)
 foot[1]=4;foot[6:11]=rawfoot[6:11];foot[29:35]=[0,rawfoot[30],1,2,4,1];foot[35:38]=rawfoot[35:38];foot[38]=10000;foot[39]=fnv(foot[:39]);q[15600:15800]=enc(foot)
 assert q[:f['staticEnd']]==b[:f['staticEnd']];assert words(q,10000,32)==h
 name=f'{actor}-{frame:02}-forest.map';(a.out/name).write_bytes(q);cohorts.setdefault(actor,[]).append((frame,bytes(q),h));rows.append({'sourceUUID':actor,'sourceFrame':frame,'sourceType':rs[0]['sourceType'],'sourcePartCount':len(rs),'nativeMapFile':name,'nativeMapSHA256':sha(q),'staticGeometryAndForestEnd':f['staticEnd'],'originalRawMutableRange':rs[0]['mutableRawSymbolRange'],'sourceGeomAlreadyAdmittedPartMode':False,'runtimeVisibleAdmission':False})
def patch(a,b):
 changed=[i for i in range(16384)if a[i]!=b[i]];rect=0;payload=0
 for y in range(128):
  d=[i for i in changed if y*128<=i<(y+1)*128]
  if d:rect+=1;payload+=max(d)-min(d)+1
 return len(changed),rect,payload
results=[]
for actor,seq in cohorts.items():
 seq.sort();assert len(seq)==6;af,a0,h0=seq[0];bf,b0,h1=seq[-1];assert h0[4:12]==h1[4:12] and a0[h0[4]:h0[12]]==b0[h1[4]:h1[12]];new=patch(a0,b0);old=[0,0,0]
 for r0 in by[(actor,0)]:
  r1=next(r for r in by[(actor,5)]if r['sourcePart']==r0['sourcePart']);z=patch((a.partpages/r0['nativeMapFile']).read_bytes(),(a.partpages/r1['nativeMapFile']).read_bytes());old=[x+y for x,y in zip(old,z)]
 results.append({'sourceUUID':actor,'oldPartMaps':len(by[(actor,0)]),'newActorMaps':1,'oldChangedSymbols':old[0],'newChangedSymbols':new[0],'oldNativePatchRectangles':old[1],'newNativePatchRectangles':new[1],'oldNativePatchPayloadBytes':old[2],'newNativePatchPayloadBytes':new[2]})
receipt={'schema':'cim.gik-original-actor-forest-raw.v1','actualSourceOriginalActorFrames':len(rows),'oldPartResidentMaps':14,'candidateActorResidentMaps':2,'rawOnlySameActorProgram':True,'targetMode4ExplicitUnadmitted':True,'actualNativeGraphics':False,'frame00To05RawPatchComparison':results,'rows':rows};(a.out/'receipt.json').write_text(json.dumps(receipt,indent=2));print(json.dumps({k:v for k,v in receipt.items()if k!='rows'},indent=2))
