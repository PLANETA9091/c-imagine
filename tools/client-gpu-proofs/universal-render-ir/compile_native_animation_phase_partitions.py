#!/usr/bin/env python3
"""Lossless native-map partitions for oversized original animated sheets.
Static source frame resources and disjoint source-phase ownership windows.
Client raw clock selects ONE stable page; server does not select frames or
replace resources per animation tick. GPU/world transport separate.
"""
import argparse,pathlib,json,hashlib,struct
from compile_native_material_compression import enc,dec,compress
from compile_native_particle_material_binding import decode
from compile_scene_optical_field import checksum
sha=lambda x:hashlib.sha256(x).hexdigest()
SIZE=16384;MAGIC=0x43494150

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('oversized',type=pathlib.Path);p.add_argument('schedules',type=pathlib.Path);p.add_argument('materials',type=pathlib.Path);p.add_argument('math',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 refused={r['sourceSprite']for r in json.loads(a.oversized.read_text())['explicitRefused']};bindings=json.loads((a.schedules/'source-sprite-schedule-bindings.json').read_text());graw=(a.schedules/'native-animation-shared.u24').read_bytes();g=[int.from_bytes(graw[i:i+3],'big')for i in range(0,len(graw),3)];assert g[0:2]==[0x434149,1] and g[3]==len(g)
 mat=json.loads((a.materials/'receipt.json').read_text());bank=(a.materials/'material-symbol-bank.bin').read_bytes();assert sha(bank)==mat['bankSha256'];materials={r['sourceSheetSha']:r for r in mat['sheets']};weights=(a.math/'source-native-weight-table.le').read_bytes();mw=list(struct.unpack('<'+'I'*(len(weights)//4),weights));assert mw[:2]==[0x43494d42,1];weightMap={d:mw[4+2*mw[2]+2*off:4+2*mw[2]+2*(off+d)]for d,off in zip(mw[4:4+2*mw[2]:2],mw[5:4+2*mw[2]:2])};packet=json.loads(a.palette.read_text())['packetBytes'];assert len(packet)==len(set(packet))==192
 result=[];gaps=[];cycles=0;pixels=0;allPages=0
 for slot,b in enumerate(bindings):
  if b['sourceSprite']not in refused:continue
  fw,fh=b['frameSize'];w,h=b['sheetSize'];material=materials[b['sourceSheetSha256']];payload=bank[material['offset']:material['offset']+material['compressedSymbols']];assert sha(payload)==material['payloadSha256'];rgba=decode(payload);assert sha(rgba.tobytes())==material['sourceDecodedRGBAHash'];cols=w//fw;frameCount=cols*h//fh
  frame={}
  for i in range(frameCount):
   texture=rgba[(i//cols)*fh:(i//cols+1)*fh,(i%cols)*fw:(i%cols+1)*fw];p0,r=compress(texture);assert decode(p0).tobytes()==texture.tobytes();frame[i]=(p0,sha(texture.tobytes()));pixels+=fw*fh
  sid=b['scheduleId'];z,n,beg=g[4+3*(sid-1):7+3*(sid-1)];runs=g[beg:beg+n];cycle=z&8191;interp=bool(z&8192);sch=[0x434149,1,1,7+n,z,n,7]+runs
  def localLayout(first,last):
   selected=runs[first:last];ids=sorted({(v>>13)&31 for v in selected}|({(v>>18)&31 for v in selected}if interp else set()));durations=set()
   if interp:
    for i in range(first,last):durations.add((runs[i]&8191)-(runs[i-1]&8191 if i else 0))
   wm=[0x43494d42,1,len(durations),sum(durations)];off=0
   for d in sorted(durations):assert d in weightMap;wm.extend([d,off]);off+=d
   for d in sorted(durations):wm.extend(weightMap[d])
   schBase=128+10*len(ids);mBase=schBase+4*len(sch);mEnd=mBase+5*len(wm);off=mEnd;offset={}
   for i in ids:assert i<frameCount;offset[i]=off;off+=len(frame[i][0])
   return off,ids,offset,schBase,mBase,mEnd,wm
  groups=[];first=0
  while first<n:
   last=first+1
   if localLayout(first,last)[0]>SIZE:gaps.append({'sourceSprite':b['sourceSprite'],'run':first,'reason':'exact original single frame pair exceeds native map; spatial partition required'});break
   while last<n and localLayout(first,last+1)[0]<=SIZE:last+=1
   groups.append((first,last));first=last
  if first<n:continue
  coverage=[0]*cycle;pages=[]
  for j,(first,last)in enumerate(groups):
   end,ids,offs,schBase,mBase,mEnd,wm=localLayout(first,last);startTick=runs[first-1]&8191 if first else 0;endTick=runs[last-1]&8191
   for t in range(startTick,endTick):
    coverage[t]+=1;rr=next(v for v in runs if t<(v&8191));assert ((rr>>13)&31)in ids and (not interp or ((rr>>18)&31)in ids);cycles+=1
   # Same actual source raw clock anchor must be shared, explicit unbound.
   header=[MAGIC,1,0,slot,startTick,endTick,cycle,len(ids),fw,fh,128,schBase,len(sch),mBase,mEnd,end];header.append(checksum(header));data=bytearray(SIZE);data[:85]=enc(header,5)
   for i,k in enumerate(ids):data[128+10*i:138+10*i]=enc([k,offs[k]],5)
   data[schBase:mBase]=enc(sch,4);data[mBase:mEnd]=enc(wm,5)
   for k,off in offs.items():data[off:off+len(frame[k][0])]=frame[k][0]
   native=bytes(packet[v]for v in data);fname=f'animation-frame-partition-{slot:04}-{j:02}.map';(a.out/fname).write_bytes(native);pages.append({'page':fname,'sourcePhaseRange':[startTick,endTick],'originalFrameIds':ids,'usedSymbols':end,'nativeMapSHA256':sha(native),'immutableSuffixSHA256':sha(bytes(data[128:end]))});allPages+=1
  assert coverage==[1]*cycle;result.append({'sourceSprite':b['sourceSprite'],'sourceSlot':slot,'originalFrameCount':frameCount,'cycleTicks':cycle,'interpolate':interp,'pages':pages})
 receipt={'scope':'Static exact source animation phase partitions: original frame pixels split losslessly, exactly one stable resource page owns each source clock phase. Source raw clock unbound, vanilla carrier admission and actual world visual separate.','oversizedOriginalSprites':len(refused),'allOriginalOversizedSpritesPacked':len(result),'nativeResourcePages':allPages,'originalFramePixelsDecodedExact':pixels,'sourcePhaseCoverageControls':cycles,'explicitRefused':gaps,'sourceOriginalMaterialBankSHA256':mat['bankSha256'],'sprites':result};(a.out/'receipt.json').write_text(json.dumps(receipt,indent=2));print({k:v for k,v in receipt.items()if k!='sprites'})
if __name__=='__main__':main()
