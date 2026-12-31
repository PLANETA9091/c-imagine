#!/usr/bin/env python3
"""Verify same-source native item raw cohorts for stable map publication.
Immutable source geometry/texture/copy program bank; no frame mesh or final lighting.
Native runtime still must authenticate actual source event and target map lease.
"""
import argparse,json,pathlib,hashlib,struct,math
P=argparse.ArgumentParser();P.add_argument('palette_receipt',type=pathlib.Path);P.add_argument('out',type=pathlib.Path);P.add_argument('pages',type=pathlib.Path,nargs='+');a=P.parse_args();a.out.mkdir(parents=True,exist_ok=True)
J=lambda p:json.loads(p.read_text());sha=lambda b:hashlib.sha256(b).hexdigest();palette=J(a.palette_receipt)['packetBytes'];assert len(palette)==len(set(palette))==192;inverse={x:i for i,x in enumerate(palette)};F=lambda x:struct.unpack('<f',struct.pack('<I',x))[0]
def check(ok,msg):
 if not ok:raise ValueError(msg)
def fnv(w):
 h=0x811c9dc5
 for x in w:h=((h^x)*0x1000193)&0xffffffff
 return h
def words(raw,offset,n):
 check(len(raw)==16384 and offset+n*5<=len(raw),'raw page length/range');out=[]
 for i in range(n):
  v=0
  for x in raw[offset+5*i:offset+5*(i+1)]:v=v*192+inverse[x]
  check(v<=0xffffffff,'invalid raw u32');out.append(v)
 return out
def encode(w):
 out=[]
 for v in w:
  z=[0]*5
  for i in range(4,-1,-1):v,z[i]=divmod(v,192)
  check(v==0,'native symbol capacity');out.extend(palette[x]for x in z)
 return bytes(out)
def checked(raw,off,n):
 w=words(raw,off,n);check(fnv(w[:-1])==w[-1],'raw source row FNV mismatch');return w
def parse(raw):
 h=checked(raw,0,25);check(h[0]==0x43494d49 and h[1]==1 and 0<h[2] and 1<=h[3]<=8 and h[4:8]==[128,40,2048,2048],'native item header ABI')
 check(h[8]>0 and h[9]==18 and h[10]==2048+h[8]*90 and h[11]>0 and h[12]==8 and h[13]==h[10]+h[11]*40 and h[14]>0 and h[15]==6 and h[13]+h[14]*30<=h[16]<=15872 and any(h[18:22]),'native source immutable layout')
 rows=[checked(raw,128+200*i,40)for i in range(h[3])]
 for w in rows:
  check(w[0]>0 and w[1]<h[8] and w[2]<h[14] and 1<=w[3]<=99 and 1<=w[4]<=5 and w[5]<=3 and w[6]<=0x7fffffff and math.isfinite(F(w[7])) and 0<=F(w[7])<=1 and math.isfinite(F(w[8])) and 0<w[10] and 0<w[11] and w[12]>0 and any(w[13:17])and w[17:21]==h[18:22] and w[33:39]==[0]*6,'invalid raw held source entity row')
 check([r[0]for r in rows]==sorted({r[0]for r in rows}),'duplicate/unordered source alias')
 d=checked(raw,15872,15);check(d[:2]==[0x43494c44,1] and d[2:6]==h[18:22],'source shader direction lifetime mismatch')
 e=checked(raw,16000,22);check(e[:3]==[0x43494c4d,1,1],'source actual environment recipe')
 return h,rows,d,e
def normalize(raw):
 h,_,_,_=parse(raw);static=sha(raw[2048:15872]);h[17]=int(static[:8],16);h[-1]=fnv(h[:-1]);return encode(h)+raw[125:],static
def mutableRanges(n):
 # Source input header epoch/checksum and provenance, source native actor rows,
 # original source shader light directions/recipe; everything else immutable.
 return [(0,125),(128,128+200*n),(15872,15947),(16000,16110)]
def allowed(offset,ranges):return any(lo<=offset<hi for lo,hi in ranges)
def validate_transition(old,new):
 h0,r0,_,_=parse(old);h,r,_,_=parse(new);check(h[2]>h0[2] and h[:2]==h0[:2] and h[3:22]==h0[3:22] and h[23]==h0[23],'item source generation/lifetime/layout changed or stale')
 check(len(r)==len(r0),'source membership changed: new cohort required')
 for x,y in zip(r0,r):
  check(x[:3]==y[:3] and x[8]==y[8] and x[12:21]==y[12:21],'source item identity/program/lifetime/seed changed')
  check(y[6]>=x[6] and y[10]>=x[10] and y[11]>x[11],'stale source age/simulation/render clock')
 ranges=mutableRanges(h[3]);check(all(allowed(i,ranges)for i,(x,y)in enumerate(zip(old,new))if x!=y),'immutable source bank or padding changed')
 return ranges
def patches(old,new):
 out=[]
 for y in range(128):
  x=0
  while x<128:
   i=y*128+x
   if old[i]==new[i]:x+=1;continue
   start=x
   while x<128 and old[y*128+x]!=new[y*128+x]:x+=1
   out.append({'x':start,'y':y,'width':x-start,'height':1,'dataHex':new[y*128+start:y*128+x].hex()})
 return out
reports=[];prior=None;static0=None
for file in a.pages:
 raw=file.read_bytes();normalized,static=normalize(raw);h,r,_,_=parse(normalized)
 check(static0 is None or static0==static,'immutable source item resources changed')
 static0=static;out=a.out/file.name;out.write_bytes(normalized);record={'file':file.name,'sourceReceiptSHA256':sha(raw),'normalizedNativePageSHA256':sha(normalized),'immutableStaticSHA256':static,'sourceEpoch':h[2],'sourceActorCount':len(r),'sourceAges':[x[6]for x in r],'sourceSimulationTicks':[x[10]for x in r],'sourceRenderTicks':[x[11]for x in r]}
 if prior:
  ranges=validate_transition(prior,normalized);delta=patches(prior,normalized);restored=bytearray(prior)
  for p in delta:
   s=p['y']*128+p['x'];restored[s:s+p['width']]=bytes.fromhex(p['dataHex'])
  check(bytes(restored)==normalized,'sparse native packet row replay mismatch');record.update({'rawMutableRanges':ranges,'rawPatchBytes':sum(x['width']for x in delta),'rawNativeMapRectangles':delta})
 reports.append(record);prior=normalized
proof={'scope':'Actual source original item raw-page cohort transport. Compact source inputs only, immutable original model and materials exact, native sparse rectangle replay. Native target runtime must independently authorize source event and map lease.','pages':reports,'sourceRawChanges':sum(x.get('rawPatchBytes',0)for x in reports),'equivalentFullBytes':16384*(len(reports)-1)}
(a.out/'native-item-raw-session-proof.json').write_text(json.dumps(proof,indent=2));print({k:v for k,v in proof.items()if k!='pages'})
