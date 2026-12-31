#!/usr/bin/env python3
"""Independent actual mode6 native page decode -> source original pose/visibility oracle.
Original actual source model inputs and exact native sine bytes, no target graphics claim.
"""
import argparse,pathlib,json,hashlib,struct,collections
p=argparse.ArgumentParser();p.add_argument('bank',type=pathlib.Path);p.add_argument('source',type=pathlib.Path);p.add_argument('attachmentProof',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('nativeSine',type=pathlib.Path);a=p.parse_args();pal=json.loads(a.palette.read_bytes())['packetBytes'];inv={b:i for i,b in enumerate(pal)};r=json.loads((a.bank/'receipt.json').read_bytes());source={ (x['sourceUUID'],x['sourceFrame']):x for x in json.loads((a.source/'actual-source-entity-frames.json').read_bytes())};ap={(x['sourceUUID'],x['sourceFrame'],x['sourceItemId']):x for x in json.loads(a.attachmentProof.read_bytes())['receipts']};sine=struct.unpack('<65536f',a.nativeSine.read_bytes());U=lambda x:x&0xffffffff;F=lambda x:struct.unpack('<f',struct.pack('<I',U(x)))[0];B=lambda x:struct.unpack('<I',struct.pack('<f',x))[0];f=lambda x:F(B(x));sha=lambda b:hashlib.sha256(b).hexdigest()
def fnv(w):
 h=0x811c9dc5
 for x in w:h=((h^U(x))*0x1000193)&0xffffffff
 return h
def read(b,o,n):
 v=[]
 for i in range(n):
  x=0
  for d in b[o+i*5:o+i*5+5]:x=x*192+inv[d]
  if x>=2**32:raise ValueError('raw word overflow')
  v.append(x)
 return v
def rotlerp(t,a,b):
 d=f(b-a);d=f(d-int(d/360.)*360.);d=f(d-360.)if d>=180 else f(d+360.)if d< -180 else d;return f(a+f(t*d))
def lerp(t,a,b):return a if t<0 else b if t>1 else f(a+f(t*f(b-a)))
def sin(x):return sine[int(f(x*f(10430.378)))&65535]
cohorts=collections.defaultdict(list);poseWords=visChecks=attachments=0
for row in r['rows']:
 b=(a.bank/row['nativeMapFile']).read_bytes();assert sha(b)==row['nativeMapSHA256'];h=read(b,10000,32);foot=read(b,15600,40);assert h[0:2]==[0x43494758,1] and foot[0:2]==[0x4349474b,6] and foot[33:35]==[6,1] and fnv(h[:31])==h[31] and fnv(foot[:39])==foot[39];assert h[4]==10160 and h[5]==h[4]+h[3]*45 and h[14]==h[5]+h[6]*60 and h[8]==h[14]+120 and h[10]==h[8]+480 and h[11]==h[10]+75 and h[12]==h[11]+110<=15000;assert foot[7:11]==h[16:20] and foot[4]==h[27] and foot[37]==h[30] and foot[6]==h[26] and foot[36]==h[24]
 rest=read(b,h[4],h[3]*9);ops=read(b,h[5],h[6]*12);att=read(b,h[14],24);st=read(b,h[8],96);dirs=read(b,h[10],15);env=read(b,h[11],22);assert fnv(rest)==h[25] and fnv(ops)==h[7] and fnv(att[:23])==att[23] and fnv(st[:95])==st[95] and fnv(dirs[:14])==dirs[14] and fnv(env[:21])==env[21];assert st[66:70]==h[20:24] and st[70:74]==h[16:20] and st[74]==h[30] and dirs[2:6]==h[16:20] and dirs[13]==env[19]
 p=rest.copy();v=(1<<h[3])-1;t=F(st[3]);args=st[33:33+st[32]]
 for i in range(h[6]):
  o=ops[i*12:(i+1)*12];k=o[0]
  if k==1:p[o[1]]=B(f(F(args[o[2]])*F(o[3])))
  elif k==2:p[o[1]+3:o[1]+6]=[B(0),B(f(-rotlerp(t,F(args[o[2]]),F(args[o[3]]))*F(o[4]))),B(0)]
  elif k==3:p[o[1]*9:o[1]*9+9]=p[o[2]*9:o[2]*9+9]
  elif k==4:v=(v|(1<<o[1]))if bool(args[o[2]]&o[3])^bool(o[4])else(v&~(1<<o[1]))
  elif k==5:
   assert args[o[2]]==0;xx=lerp(f(f(sin(-0.)+1.)*.5),F(o[5]),F(o[6]));yy=lerp(f(f(sin(1.)+1.)*.5),F(o[7]),F(o[8]));p[o[1]*9+3]=B(xx);p[o[1]*9+4]=B(f(F(o[9])-yy)if o[4] else yy)
  elif k==6:v&=~(1<<o[1])
  else:raise AssertionError(k)
 s=source[(row['sourceOriginalActorUUID'],row['sourceOriginalFrame'])];post=next(x for x in s['actualOriginalSourceModelAnimationCalls']if x['originalNativeMethod']=='setupAnim')['actualSourcePostMethodNativeModelState']['sourceActualPartPoseState'];expected=[U(x)for pp in post for x in pp['poseBits']];assert p==expected and v==sum((int(pp['visible'])<<i)for i,pp in enumerate(post));poseWords+=len(p);visChecks+=len(post);kind=row['sourceAttachmentKind']
 if kind:
  x=ap[(row['sourceOriginalActorUUID'],row['sourceOriginalFrame'],row['sourceOriginalVisibleItem'])];e=next(x for x in s['actualOriginalSourceEquipmentCalls']if x['sourceItemId']==row['sourceOriginalVisibleItem']);t=e['sourceActualRawItemTransformFields'];assert att[2]==kind and att[3]==int(e['sourceLeftHand'])and att[4]==int(x['sourceOriginalNoTransformIdentityBranchWitness']) and att[5:17]==[U(z)for k in ('rotation','translation','scale','rightRotation')for z in t[k]] and post[h[2]]['path']==x['sourceOriginalParentPart'];attachments+=1
 cohorts[(row['sourceOriginalActorUUID'],kind,row['sourceGeometryPartIndex'],row['sourceOriginalVisibleItem'])].append((row,b,h))
update=0;dynamicSymbols=0
for key,seq in cohorts.items():
 seq.sort(key=lambda x:x[0]['sourceOriginalFrame']);assert len(seq)==6;prior=None
 for row,b,h in seq:
  if prior:
   pr,pb,ph=prior;assert b[:row['sourceStaticGeometryEnd']]==pb[:pr['sourceStaticGeometryEnd']] and h[4:8]==ph[4:8] and b[h[4]:h[8]]==pb[ph[4]:ph[8]]
   changes=[i for i in range(16384)if b[i]!=pb[i]];allowed=set(range(10130,10135))|set(range(10150,10160))|set(range(h[8],h[12]))|set(range(15630,15635))|set(range(15785,15790))|set(range(15795,15800));assert set(changes)<=allowed;update+=1;dynamicSymbols+=len(changes)
  prior=row,b,h
out={'actualSourceMode6Pages':len(r['rows']),'exactOriginalNativeSourcePoseWords':poseWords,'exactOriginalNativeSourceVisibilityBits':visChecks,'exactOriginalSourceItemAttachmentRawFieldPages':attachments,'rawOnlyConsecutivePartUpdates':update,'rawChangedSymbolsAllTransitions':dynamicSymbols,'actualTargetNativeGraphics':False,'originalActorSourceNoSolvedPoseTransport':True};(a.bank/'mode6-packed-operand-proof.json').write_text(json.dumps(out,indent=2));print(json.dumps(out,indent=2))
