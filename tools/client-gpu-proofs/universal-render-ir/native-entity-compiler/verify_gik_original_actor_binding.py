#!/usr/bin/env python3
"""Independent current CIGA page admission and raw-only update checks."""
import argparse,hashlib,json,pathlib,struct,collections
p=argparse.ArgumentParser();p.add_argument('bank',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);a=p.parse_args();pal=json.loads(a.palette.read_bytes())['packetBytes'];inv={b:i for i,b in enumerate(pal)};r=json.loads((a.bank/'receipt.json').read_bytes())
def sha(b):return hashlib.sha256(b).hexdigest()
def fnv(w):
 h=0x811c9dc5
 for x in w:h=((h^x)*0x1000193)&0xffffffff
 return h
def words(b,o,n):
 v=[]
 for i in range(n):
  x=0
  for d in b[o+i*5:o+i*5+5]:x=x*192+inv[d]
  if x>=2**32:raise ValueError('word range')
  v.append(x)
 return v
def replace(b,o,w):
 ds=[]
 for _ in range(5):w,d=divmod(w,192);ds.append(pal[d])
 out=bytearray(b);out[o:o+5]=bytes(ds[::-1]);return out
def valid(b):
 try:
  f=words(b,15600,40);h=words(b,10000,32)
  if f[0:2]!=[0x4349474b,3] or f[33:35]!=[3,1] or f[38]!=10000 or f[39]!=fnv(f[:39]) or any(f[11:29]):return False
  if h[0:2]!=[0x43494741,1] or h[31]!=fnv(h[:31]) or not 0<=h[2]<h[3]<=8 or h[4]!=10160 or h[5]!=h[4]+h[3]*45 or not 1<=h[6]<=128 or h[8]>=h[6] or h[9]!=h[5]+20*h[6] or not 1<=h[10]<=128 or h[12]!=h[9]+20*h[10] or h[13]!=h[12]+405 or h[14]!=h[13]+75 or h[15]!=h[14]+110 or h[15]>15000:return False
  if h[16:20]!=f[7:11] or not any(h[20:24]) or h[24]!=f[36] or h[26]!=f[6] or h[27]!=f[4] or not h[28] or not h[29] or h[30]!=f[37]:return False
  # Same original raw state and source light predicates before pose VM.
  rest=words(b,h[4],h[3]*9);scalar=words(b,h[5],h[6]*4);pose=words(b,h[9],h[10]*4);s=words(b,h[12],81);d=words(b,h[13],15);e=words(b,h[14],22)
  if fnv(rest)!=h[25] or fnv(scalar)!=h[7] or fnv(pose)!=h[11] or s[80]!=fnv(s[:80]) or s[13:17]!=h[16:20] or s[9:13]!=h[20:24]:return False
  if s[0]>0x7fffffff or s[1]==0 or s[2]==0 or s[4]>7 or not(s[4]&4) or s[5]==1 or s[5]>2 or s[6]>0x00f000f0 or s[6]&0xff0fff0f or s[7]!=655360 or s[8]!=0xffffffff or not 1<=s[38]<=32:return False
  if bool(s[4]&1)!=(s[5]==0) or any(s[39+s[38]:75]) or (s[5]!=2 and any(s[75:78])) or s[79]>1:return False
  return d[0:2]==[0x43494c44,1] and d[2:6]==h[16:20] and d[14]==fnv(d[:14]) and d[12]!=0 and d[13]!=0 and e[0:3]==[0x43494c4d,1,1] and e[19]==d[13] and e[21]==fnv(e[:21])
 except (ValueError,KeyError,IndexError):return False
cohorts=collections.defaultdict(list);neg=0
for row in r['receipts']:
 b=(a.bank/row['nativeMapFile']).read_bytes();assert sha(b)==row['nativeMapSHA256'] and valid(b);h=words(b,10000,32);f=words(b,15600,40);cohorts[(row['sourceUUID'],row['sourcePart'])].append((row,b,h))
 # Mutations with stale checksums and deliberate valid outer checksums.
 for off,idx in [(10000,2),(10000,25),(10000,27),(10000,30),(15600,6),(15600,17),(15600,38),(h[4],0),(h[5],0),(h[9],0),(h[12],9),(h[13],13),(h[14],19)]:
  w=words(b,off+idx*5,1)[0];bad=replace(b,off+idx*5,w^1);assert not valid(bad);neg+=1
 for idx in (2,25,27,30):
  bad=replace(b,10000+idx*5,h[idx]^ (0x10 if idx==2 else 1));hh=words(bad,10000,31);bad=replace(bad,10000+31*5,fnv(hh));assert not valid(bad);neg+=1
for key,seq in cohorts.items():
 seq.sort(key=lambda x:x[0]['sourceFrame']);assert len(seq)==6;prev=None
 for row,b,h in seq:
  if prev:
   pr,pb,ph=prev;assert row['sourceEpoch']>pr['sourceEpoch'] and b[:row['immutableGeometryBytes']]==pb[:pr['immutableGeometryBytes']] and h[4:12]==ph[4:12] and b[h[4]:h[12]]==pb[ph[4]:ph[12]]
   changes=[i for i in range(16384) if b[i]!=pb[i]];allowed=set(range(10000,10160))|set(range(h[12],h[15]))|set(range(15600,15800));assert set(changes)<=allowed;row['changedSymbolsFromPrior']=len(changes)
  prev=row,b,h
out={'actualSourcePages':len(r['receipts']),'rawOnlyConsecutivePartTransitions':sum(len(v)-1 for v in cohorts.values()),'individualCorruptionAndRehashedBindingRefusals':neg,'actualSourcePartGeometryImmutable':True,'exactOriginalRawStateLightingAndProgramByteChecks':True,'totalChangedSymbolsAcrossAllPartTransitions':sum(x.get('changedSymbolsFromPrior',0) for x in r['receipts']),'maxChangedSymbolsPerPartTransition':max(x.get('changedSymbolsFromPrior',0) for x in r['receipts']),'actualTargetGpu':False,'originalPoseVMPreviousIndependentNativeSourceProofSeparate':True};(a.bank/'binding-proof.json').write_text(json.dumps(out,indent=2));print(json.dumps(out,indent=2))
