#!/usr/bin/env python3
"""Partition all actual original animated source materials into stock-map-sized
resident resources using exact shared compressed material/schedule/native
math tables. No per-frame selected image or final interpolation uploaded.
Raw phase anchors are unbound until actual source/target lifetime qualified.
These are generic resource tiles, not deployed world render tiles.
"""
import argparse,pathlib,json,hashlib,struct,collections
from compile_native_material_compression import enc,dec
from compile_scene_optical_field import checksum
sha=lambda x:hashlib.sha256(x).hexdigest()
BASE=192;SIZE=16384;MAGIC=0x43494d41

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('schedules',type=pathlib.Path);p.add_argument('materials',type=pathlib.Path);p.add_argument('math',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 bindings=json.loads((a.schedules/'source-sprite-schedule-bindings.json').read_text());raw=(a.schedules/'native-animation-shared.u24').read_bytes();g=[int.from_bytes(raw[i:i+3],'big')for i in range(0,len(raw),3)];assert g[0:2]==[0x434149,1] and g[3]==len(g)
 mat=json.loads((a.materials/'receipt.json').read_text());bank=(a.materials/'material-symbol-bank.bin').read_bytes();assert sha(bank)==mat['bankSha256'];materials={r['sourceSheetSha']:r for r in mat['sheets']};weights=(a.math/'source-native-weight-table.le').read_bytes();mw=list(struct.unpack('<'+'I'*(len(weights)//4),weights));assert mw[:2]==[0x43494d42,1];weightMap={d:mw[4+2*mw[2]+2*off:4+2*mw[2]+2*(off+d)]for d,off in zip(mw[4:4+2*mw[2]:2],mw[5:4+2*mw[2]:2])};assert all(len(v)==2*k for k,v in weightMap.items())
 packet=json.loads(a.palette.read_text())['packetBytes'];assert len(packet)==len(set(packet))==BASE
 items=[(i,r)for i,r in enumerate(bindings)if r['scheduleId']];assert items
 def schedule(sid):
  off=4+3*(sid-1);z,count,begin=g[off:off+3];return z,g[begin:begin+count]
 def layout(items):
  sidlist=sorted({x[1]['scheduleId']for x in items});local={sid:i+1 for i,sid in enumerate(sidlist)};runs=[];sch=[0x434149,1,len(sidlist),0];off=4+3*len(sidlist);durations=set()
  for sid in sidlist:
   z,run=schedule(sid);sch.extend([z,len(run),off]);off+=len(run);runs.extend(run)
   if z&8192:
    prev=0
    for w in run:end=w&8191;durations.add(end-prev);prev=end
  sch.extend(runs);sch[3]=len(sch);assert len(sch)==off
  wm=[0x43494d42,1,len(durations),sum(durations)];off=0
  for d in sorted(durations):assert d in weightMap;wm.extend([d,off]);off+=d
  for d in sorted(durations):wm.extend(weightMap[d])
  sheets=sorted({r['sourceSheetSha256']for _,r in items});start=128+5*len(items)+30*len(items);scheduleBase=start;scheduleSymbols=4*len(sch);mathBase=start+scheduleSymbols;mathEnd=mathBase+5*len(wm);current=mathEnd;offsets={}
  for sha0 in sheets:offsets[sha0]=current;current+=materials[sha0]['compressedSymbols']
  return current,local,sch,wm,offsets,scheduleBase,mathBase,mathEnd
 pages=[];refused=[];todo=sorted(items,key=lambda x:(-materials[x[1]['sourceSheetSha256']]['compressedSymbols'],x[0]))
 for it in todo:
  # Stable deterministic generic first-fit by static raw page capacity.
  if layout([it])[0]>SIZE:refused.append({'sourceSprite':it[1]['sourceSprite'],'reason':'single exact source material+schedule exceeds native page'});continue
  for page in pages:
   if layout(page+[it])[0]<=SIZE:page.append(it);break
  else:pages.append([it])
 rows=[];verifiedTicks=0;totalSymbols=0
 for j,page in enumerate(pages):
  page.sort();end,local,sch,wm,offsets,schBase,mBase,mEnd=layout(page);assert end<=SIZE;data=bytearray(SIZE);directory=128+5*len(page);phaseOff=128
  # Phase placeholders are explicitly UNBOUND (target anchor validity0),
  # source material data unchanged after authentic original clock re-anchor.
  h=[MAGIC,1,0,len(page),0,0,0,0,phaseOff,directory,schBase,len(sch),mBase,mEnd,end];h.append(checksum(h));data[:80]=enc(h,5)
  for i,(originalSlot,r)in enumerate(page):
   source=r['sourceSheetSha256'];fw,fh=r['frameSize'];descriptor=[originalSlot,offsets[source],fw,fh,local[r['scheduleId']],int(source[:8],16)];data[directory+30*i:directory+30*(i+1)]=enc(descriptor,5)
  data[schBase:mBase]=enc(sch,4);data[mBase:mEnd]=enc(wm,5)
  for sha0,off in offsets.items():
   x=materials[sha0];payload=bank[x['offset']:x['offset']+x['compressedSymbols']];assert sha(payload)==x['payloadSha256'];data[off:off+len(payload)]=payload
  # Independent exact local schedule and weight resource compare every source
  # cycle tick and original duration weight. No selected frame in raw prefix.
  sch2=list(map(int,dec(bytes(data[schBase:mBase]),4)));wm2=list(map(int,dec(bytes(data[mBase:mEnd]),5)));assert sch2==sch and wm2==wm
  for i,(originalSlot,r)in enumerate(page):
   z,run=schedule(r['scheduleId']);sid=local[r['scheduleId']];off=4+3*(sid-1);z2,n2,b2=sch2[off:off+3];assert z2==z and sch2[b2:b2+n2]==run
   for t in range(z&8191):
    gRun=next(v for v in run if t<(v&8191));lRun=next(v for v in sch2[b2:b2+n2]if t<(v&8191));assert gRun==lRun;verifiedTicks+=1
  for k in range(wm2[2]):d,off=wm2[4+2*k:6+2*k];assert wm2[4+2*wm2[2]+2*off:4+2*wm2[2]+2*(off+d)]==weightMap[d]
  native=bytes(packet[v]for v in data);(a.out/f'animation-page-{j:03}.map').write_bytes(native);totalSymbols+=end;rows.append({'page':j,'sourceSprites':[r['sourceSprite']for _,r in page],'usedSymbols':end,'sourceScheduleCount':len(local),'sourceOriginalWeightDurations':wm[2],'rawPhaseAnchorsUnbound':True,'nativeMapSha256':sha(native),'immutableSymbolSuffixSHA256':sha(bytes(data[directory:end]))})
 result={'scope':'All actual original source atlas animated sprite resources partitioned into private native-map-sized static material pages, source math/schedule rebased exact. Raw animator phase unbound, no source current selected image or target native world draw. Source shader helper and target lifecycle still separate.','animatedOriginalSprites':len(items),'packedOriginalSprites':sum(len(v)for v in pages),'pageCount':len(pages),'usedSymbols':totalSymbols,'sourceCycleTicksVerified':verifiedTicks,'explicitRefused':refused,'pages':rows};(a.out/'receipt.json').write_text(json.dumps(result,indent=2));print({k:v for k,v in result.items()if k!='pages'})
if __name__=='__main__':main()
