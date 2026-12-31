#!/usr/bin/env python3
"""Check real stock client screenshot motion and actual native map packet output, no synthetic screenshots or target parity overclaim."""
import argparse,pathlib,re,json,hashlib,math,struct
from PIL import Image
import numpy as np
p=argparse.ArgumentParser();p.add_argument('run',type=pathlib.Path);p.add_argument('page_receipt',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();R=a.run;raw=json.loads(a.page_receipt.read_text());log=(R/'server.log').read_text();client=(R/'client.log').read_text();assert 'CIM_PARTICLE_PREPARED' in log and 'CIM_PARTICLE_INITIAL_BUNDLE' in log and 'CIM_PARTICLE_CLEARED' in log;assert 'CIM-NATIVE-PARTICLE-LIFETIME-QA.zip' in (R/'resource.log').read_text()
init=re.findall(r'CIM_PARTICLE_NATIVE_INITIAL map=(\d+) entity=(\d+) rawBytes=(\d+) sha=([0-9a-f]{64}) lifetimeRegionSha=([0-9a-f]{64})',log);wire=re.findall(r'CIM_PARTICLE_ACTUAL_NATIVE_MAP_OUT map=(\d+) bytes=(\d+) rect=(\d+,\d+,\d+,\d+) sha=([0-9a-f]{64})',log);anchor=int(re.search(r'CIM_PARTICLE_INITIAL_BUNDLE .*?nativeClockAnchor=(\d+)',log).group(1));bank=(a.page_receipt.parent/'source-raw-lifetime-pages.bin').read_bytes();palette=raw['packetPalette'];inverse={v:i for i,v in enumerate(palette)};sha=lambda b:hashlib.sha256(b).hexdigest();
def get_word(p,n):
 val=0
 for d in p[5*n:5*n+5]:val=val*192+inverse[d]
 return val
def set_word(p,n,w):
 for k in range(4,-1,-1):p[5*n+k]=palette[w%192];w//=192
expected={};all_records=[]
for j,(m,_,_,actual_hash,region) in enumerate(init):
 page=bytearray(bank[j*16384:(j+1)*16384]);assert sha(page[100:])==region;set_word(page,3,anchor);h=0x811c9dc5
 for k in range(19):h=((h^get_word(page,k))*0x01000193)&0xffffffff
 set_word(page,19,h);assert sha(page)==actual_hash;expected[m]=bytes(page);count=get_word(page,2)
 for i in range(count):
  offset=128+160*i;row=[]
  for k in range(32):
   val=0
   for sym in page[offset+5*k:offset+5*k+5]:val=val*192+inverse[sym]
   row.append(val)
  all_records.append(row)
seen=set();unexpected=[]
for m,n,rect,actual_hash in wire:
 if m not in expected:unexpected.append((m,n,rect,actual_hash));continue
 x,y,w,h=map(int,rect.split(","));page=expected[m];data=b''.join(page[(y+k)*128+x:(y+k)*128+x+w]for k in range(h));
 if int(n)!=len(data) or sha(data)!=actual_hash:unexpected.append((m,n,rect,actual_hash))
 if (x,y,w,h)==(0,0,128,128) and sha(data)==actual_hash:seen.add(m)
assert len(init)==len(raw['pages']) and len(seen)==len(init) and not unexpected,('native initial map proof mismatch',len(init),len(seen),unexpected)
load=lambda name:np.asarray(Image.open(R/name).convert('RGB')).astype(np.int16);base=load('baseline.png');base2=load('baseline-repeat.png');bmask=np.any(base!=base2,axis=-1);expired=load('expired-before-clear.png');cleared=load('expired-cleared.png');afterMask=np.any(expired!=cleared,axis=-1);changed=[];masks=[];sizes=[];forged=False;changed_outside=[];height,width=base.shape[:2];camera=np.array([7.0,103.82,-7.2]);origin=np.array(raw['worldOrigin']);airlo,airhi=map(np.array,raw['airBoundsLocal']);pitch=math.radians(13);focal=height/(2*math.tan(math.radians(70/2)));projected=[];flt=lambda x:struct.unpack('<f',struct.pack('<I',x))[0]
for row in all_records:
 pos=np.array(list(map(flt,row[4:7])),dtype=np.float64);prev=np.array(list(map(flt,row[7:10])),dtype=np.float64);vel=np.array(list(map(flt,row[10:13])),dtype=np.float64);lo=np.array(list(map(flt,row[13:16])),dtype=np.float64);hi=np.array(list(map(flt,row[16:19])),dtype=np.float64);size=flt(row[21]);gravity=flt(row[19]);friction=flt(row[20]);
 for tick in range(row[3]+1):
  for center in (prev,pos):
   x,y,z=center+origin-camera;vy=y*math.cos(pitch)-z*math.sin(pitch);vz=y*math.sin(pitch)+z*math.cos(pitch);dist=-vz
   if dist>.01:projected.append((width/2+(x-size)*focal/dist,height/2-(vy+size)*focal/dist,width/2+(x+size)*focal/dist,height/2-(vy-size)*focal/dist))
  prev=pos.copy();vel[1]-=.04*gravity;nl=lo+vel;nh=hi+vel
  if np.any(np.minimum(lo,nl)<airlo)or np.any(np.maximum(hi,nh)>airhi):break
  lo=nl;hi=nh;pos=np.array([(lo[0]+hi[0])*.5,lo[1],(lo[2]+hi[2])*.5]);vel*=friction
assert projected;bound=[max(0,math.floor(min(x[0]for x in projected))-12),max(0,math.floor(min(x[1]for x in projected))-12),min(width-1,math.ceil(max(x[2]for x in projected))+12),min(height-1,math.ceil(max(x[3]for x in projected))+12)];expected_roi=np.zeros(base.shape[:2],bool);expected_roi[bound[1]:bound[3]+1,bound[0]:bound[2]+1]=True
for file in sorted(R.glob('native-*.png')):
 v=load(file.name);mask=np.any(v!=base,axis=-1)&~bmask;count=int(mask.sum());changed.append(count);masks.append(mask);changed_outside.append(int((mask&~expected_roi).sum()));ys,xs=np.where(mask);sizes.append(None if not count else [int(xs.min()),int(ys.min()),int(xs.max()),int(ys.max())]);
 # A visible unrecognized raw carrier gives giant multicolour map surfaces, never count it as good particle proof.
 if count>base.shape[0]*base.shape[1]*.08:forged=True
motion=sum(int((a^b).sum()>0) for a,b in zip(masks[:-1],masks[1:]));result={'scope':'Actual stock screenshot visible change after one native lifetime initial packet; no source or target synthetic image and no pixel exact mod parity. Scene background and native expiry restoration separately checked. No measured hardware FPS claim.','observedNativeInitialMapPackets':len(wire),'allNineRawNativePagesActuallySent':len(seen),'unexpectedNativeMapDataUpdates':unexpected,'nativeSourcePerFramePosePackets':0,'actualStockObservedFrames':len(changed),'actualStableBackgroundMaskPixels':int(bmask.sum()),'actualChangedPixelsByFrame':changed,'actualChangedPixelBoundsByFrame':sizes,'conservativeRawLifetimeProjectedRegion':bound,'actualChangedPixelsOutsideProjectedRegionByFrame':changed_outside,'actualDistinctMaskTransitions':motion,'actualExpiredBeforeClearVsAfterClearDifferentPixels':int(afterMask.sum()),'actualExpiredBeforeClearVsBaselineDifferentPixels':int(np.any(expired!=base,axis=-1).sum()),'visibleRawCarrierLeakSuspect':forged,'nativeShaderErrorLines':[x for x in client.splitlines() if re.search(r'failed to compile shader|could not compile shader|Failed to load shader',x,re.I)],'nativeGpuRuntimeVerified':bool(sum(1 for c in changed if c>0)>=3 and motion>=3 and not forged and not unexpected and not afterMask.any() and max(changed_outside,default=0)<100),'targetPixelParity':False};a.out.write_text(json.dumps(result,indent=2));print(json.dumps({k:v for k,v in result.items()if k not in ('actualChangedPixelsByFrame','actualChangedPixelBoundsByFrame')},indent=2))
