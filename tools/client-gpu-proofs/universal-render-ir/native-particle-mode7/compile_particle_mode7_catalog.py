#!/usr/bin/env python3
"""Rebind exact source immutable raw lifetime words to common GIK rank ABI; live activation requires independent authority."""
import argparse,pathlib,json,hashlib,collections
p=argparse.ArgumentParser()
for v in ('legacy-palette','legacy-active','legacy-receipt','legacy-update','rank','pack','out'):p.add_argument('--'+v,type=pathlib.Path,required=True)
p.add_argument('--logical-key',required=True);p.add_argument('--world',required=True);p.add_argument('--scope',choices=['viewer','world'],required=True);p.add_argument('--qa-activation-tick',type=int,required=True);a=p.parse_args();sha=lambda x:hashlib.sha256(x).hexdigest();r=json.loads(a.rank.read_text());oldr=json.loads(a.legacy_palette.read_text());proof=json.loads(a.legacy_receipt.read_text());legacy=a.legacy_active.read_bytes();assert len(legacy)==16384 and 0<proof['records']<=72 and 0<proof['materials']<=8; oldupdate=json.loads(a.legacy_update.read_text());assert len(oldupdate)==1 and oldupdate[0]['rawSHA256']==sha(legacy)
oldp=oldr['packetPalette'];oldrgb=oldr['paletteRgb'];newp=r['packetBytes'];newrgb=r['rgb'];assert len(oldp)==len(oldrgb)==len(newp)==len(newrgb)==192 and set(oldp)==set(newp) and set(oldrgb)==set(newrgb);packet_rgb=dict(zip(newp,newrgb));assert all(packet_rgb[k]==v for k,v in zip(oldp,oldrgb));idx={b:i for i,b in enumerate(oldp)};newidx={b:i for i,b in enumerate(newp)}
def word(src,off,index):
 assert 0<=off<=len(src)-5
 v=0
 for b in src[off:off+5]:v=v*192+index[b]
 assert v<=0xffffffff
 return v
def put(src,off,v):
 assert 0<=v<=0xffffffff
 for k in reversed(range(5)):src[off+k]=newp[v%192];v//=192
 assert v==0
def fnv(words):
 h=0x811c9dc5
 for w in words:h=((h^w)*0x01000193)&0xffffffff
 return h
h=[word(legacy,i*5,idx)for i in range(24)];assert h[0]==0x43494d50 and h[1]==4 and fnv(h[:-1])==h[-1] and h[2]==proof['records'] and h[16]==proof['materials'] and h[18]<15600
assert h[13]==128 and h[14]==32 and h[15]>=128+160*h[2] and h[17]>=h[15]+15*h[16]
base=bytearray([newp[0]]*16384);r0=r['displacementAt'];r1=r['keyTableAt'];r2=r['tableEnd'];assert (r0,r1,r2)==(15800,15864,16120);base[r0:r1]=bytes(r['displacementPacketBytes']);base[r1:r2]=bytes(r['keyTablePacketBytes']);assert len(base)==16384
# Verify original common rank lookup exactly for all symbols, independently of generated mapping.
for s,rgb in enumerate(newrgb):
 bucket=((rgb*3299126473)&0xffffffff)^(rgb>>12);dc=packet_rgb[base[r0+(bucket&63)]];disp=((dc*57)^(dc>>9))&63;slot=((((rgb*256696997)&0xffffffff)^(rgb>>18))&255)+disp;slot&=255;b,k=divmod(slot,32);occ=r['occupancyMasks'][b];assert occ&(1<<k) and packet_rgb[base[r1+slot]]==rgb and r['occupancyPrefixes'][b]+(occ&((1<<k)-1)).bit_count()==s
recordWords=[];materialWords=[];textureWords=[];materialAlpha=collections.Counter();nativeAlphaBits=collections.Counter()
for k in range(h[2]):
 off=h[13]+160*k;row=[word(legacy,off+5*i,idx)for i in range(32)];assert fnv(row[:-1])==row[-1] and row[0] in (1,2) and row[1] in (0,1) and row[2]==0 and 0<row[3]<=64 and row[29]<h[16] and row[30]==0 and row[27]==0x3f800000
 nativeAlphaBits[row[27]]+=1;recordWords+=row
 for i,v in enumerate(row):put(base,off+5*i,v)
for m in range(h[16]):
 off=h[15]+15*m;row=[word(legacy,off+5*k,idx)for k in range(3)];w,ht,pixels=row;assert 0<w<=128 and 0<ht<=128 and h[17]<=pixels and pixels+5*w*ht<=h[18];materialWords+=row
 for i,v in enumerate(row):put(base,off+5*i,v)
 for i in range(w*ht):
  color=word(legacy,pixels+5*i,idx);alpha=color>>24;assert alpha in (0,255);materialAlpha[alpha]+=1;textureWords.append(color);put(base,pixels+5*i,color)
for offset,words in [(h[13],recordWords),(h[15],materialWords)]:assert [word(base,offset+5*i,newidx)for i in range(len(words))]==words
for m in range(h[16]):
 w,ht,pixels=materialWords[3*m:3*m+3];assert all(word(base,pixels+5*i,newidx)==word(legacy,pixels+5*i,idx)for i in range(w*ht))
assert a.qa_activation_tick>=0
# Same immutable payload and dictionary; only 3 authenticated raw header words mutable.
def phase(mode,anchor):
 q=base.copy();v=h.copy();v[1]=mode;v[3]=anchor%24000;v[-1]=fnv(v[:-1]);
 for i,w in enumerate(v):put(q,5*i,w)
 return bytes(q)
raw=phase(0,0);active=phase(7,a.qa_activation_tick);retired=phase(0,a.qa_activation_tick);ranges=[5,10,15,20,115,120];allowed={i for u,v in zip(ranges[::2],ranges[1::2])for i in range(u,v)}
assert all({i for i,(l,r) in enumerate(zip(x,y))if l!=r}<=allowed for x,y in [(raw,active),(active,retired)])
assert raw[120:]==active[120:]==retired[120:];i32=lambda v:v-(1<<32)if v>=1<<31 else v;anchor=[i32(x)for x in h[19:22]];columns=h[22];assert 0<columns<=8;carriers=[{'carrierKey':a.logical_key+'/lane/'+str(i),'x':anchor[0]+i%columns,'y':anchor[1]+i//columns,'z':anchor[2],'face':'SOUTH'}for i in range((h[2]+7)//8)]
assert [(x['x'],x['y'],x['z'])for x in carriers]==[(anchor[0]+i%columns,anchor[1]+i//columns,anchor[2])for i in range(len(carriers))]
a.out.mkdir(parents=True,exist_ok=False)
for n,b in [('phase-dormant.map',raw),('phase-activate-QA.map',active),('phase-retire.map',retired)]:(a.out/n).write_bytes(b)
cat={'schema':'cim.native-render-pages.v1','packSha1':hashlib.sha1(a.pack.read_bytes()).hexdigest(),'pages':[{'logicalKey':a.logical_key,'scope':a.scope,'world':a.world,'rawFile':'phase-dormant.map','rawSHA256':sha(raw),'mutableRanges':ranges,'carriers':carriers}]};(a.out/'native-render-pages.json').write_text(json.dumps(cat,indent=2));
for rev,n,b in [(0,'phase-activate-QA.map',active),(1,'phase-retire.map',retired)]:
 (a.out/f'update-{rev+1}-QA.json').write_text(json.dumps([{'logicalKey':a.logical_key,'expectedRevision':rev,'rawFile':n,'rawSHA256':sha(b)}],indent=2))
report={'schema':'cim.particle-rank-mode7-cpu-admission.v1','verifiedOriginalRecordWords':len(recordWords),'verifiedOriginalMaterialWords':len(materialWords),'verifiedOriginalTextureWords':len(textureWords),'verifiedRankSymbols':192,'nativeMaterialAlphaHistogram':dict(materialAlpha),'nativeSourceOpacityExactlyOneLifetimes':sum(nativeAlphaBits.values()),'nativeRawInitialMapPages':1,'nativeRawBytes':16384,'nativeCarriers':len(carriers),'originalRawSourceRecordRegionIdentityPreserved':True,'mutableRanges':ranges,'changedRawBytesOnQAActivation':sum(x!=y for x,y in zip(raw,active)),'changedRawBytesOnRetirement':sum(x!=y for x,y in zip(active,retired)),'sourceRawPreviousPageSHA256':sha(legacy),'rankMapDormantSHA256':sha(raw),'packSHA1':cat['packSha1'],'liveWorldAirAuthorityProven':False,'targetClockAuthorityProven':False,'targetSourceOriginalLightmapParityProven':False,'sourceNativeTranslucencyProven':False,'priorStandaloneStockVisibility':False,'productionActivationApproved':False};(a.out/'receipt.json').write_text(json.dumps(report,indent=2));print(json.dumps(report))
