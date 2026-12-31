#!/usr/bin/env python3
"""Shared exact source-native texture animation schedules for the full source
atlas. No per-tick material result, no generated per-mod shader, no pack churn.
Source native pixel interpolation/clock binding and actual world test separate.
"""
import argparse,pathlib,json,hashlib,collections
sha=lambda x:hashlib.sha256(x).hexdigest()
MAGIC=0x434149

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('atlas',type=pathlib.Path);p.add_argument('materials',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 raw=a.atlas.read_bytes();rows=[r for l in raw.splitlines()if(r:=json.loads(l)).get('type')=='sprite' and r['atlas']=='minecraft:textures/atlas/blocks.png'];mat=json.loads(a.materials.read_text());sheets={m['sourceSheetSha']:m for m in mat['sheets']};sched={};desc=[];entries=[];checks=wraps=0;animated=0;interp=0
 for r in rows:
  w,h=r['sheetWidth'],r['sheetHeight'];fw,fh=r['frameWidth'],r['frameHeight'];assert w%fw==h%fh==0 and r['sheetSha256']in sheets;count=w//fw*h//fh;anim=r.get('animation');sid=0
  if anim and count>1:
   animated+=1;interp+=int(anim['interpolate']);seq=tuple((int(x['index']),int(x['time']))for x in(anim['explicitFrames']or [{'index':i,'time':anim['defaultFrameTime']}for i in range(count)]));assert 1<=len(seq)<=256 and count<=32 and {i for i,t in seq}==set(r['uniqueNativeFrames']) and all(0<=i<count and 0<t<512 for i,t in seq)
   key=(bool(anim['interpolate']),seq)
   if key not in sched:
    sid=len(sched)+1;sched[key]=sid;end=0;run=[]
    for i,(frame,dur)in enumerate(seq):
     end+=dur;nextframe=seq[(i+1)%len(seq)][0];assert end<=8191;run.append(end|(frame<<13)|(nextframe<<18))
    desc.append((int(key[0]),end,run))
   sid=sched[key]
  elif count==1:
   assert r['uniqueNativeFrames']==[1] and (anim is None or all(q['index']==0 for q in anim['explicitFrames']))
  else:raise AssertionError(('sheet native frame schedule missing',r['id']))
  entries.append({'sourceSprite':r['id'],'sourceSheetSha256':r['sheetSha256'],'frameSize':[fw,fh],'sheetSize':[w,h],'scheduleId':sid})
 # Static generic schedule records: cycle/flags, count, offset; runs are
 # cumulative exclusive end + current/next original native frame (u24).
 words=[MAGIC,1,len(desc),0];body=4+3*len(desc)
 for i,(flag,cycle,run)in enumerate(desc):words.extend([cycle|(flag<<13),len(run),body]);body+=len(run)
 for flag,cycle,run in desc:words.extend(run)
 words[3]=len(words);assert body==len(words) and all(0<=x<1<<24 for x in words)
 def evaluate(sid,tick):
  if sid==0:return(0,0,0,1,False)
  sch=words[4+3*(sid-1):7+3*(sid-1)];cycle=sch[0]&8191;at=tick%cycle;lo=0;hi=sch[1]
  while lo<hi:
   mid=(lo+hi)//2
   if at<(words[sch[2]+mid]&8191):hi=mid
   else:lo=mid+1
  assert lo<sch[1];r=words[sch[2]+lo];start=0 if lo==0 else words[sch[2]+lo-1]&8191;return((r>>13)&31,(r>>18)&31,at-start,(r&8191)-start,bool(sch[0]&8192))
 for r,e in zip(rows,entries):
  sid=e['scheduleId']
  if sid==0:assert evaluate(0,0)==(0,0,0,1,False);continue
  anim=r['animation'];n=r['sheetWidth']//r['frameWidth']*(r['sheetHeight']//r['frameHeight']);seq=anim['explicitFrames']or [{'index':i,'time':anim['defaultFrameTime']}for i in range(n)];expected=[]
  for i,q in enumerate(seq):
   for tick in range(q['time']):expected.append((q['index'],seq[(i+1)%len(seq)]['index'],tick,q['time'],anim['interpolate']))
  for tick,v in enumerate(expected):assert evaluate(sid,tick)==v;checks+=1;assert evaluate(sid,tick+len(expected)*73)==v;wraps+=1
 payload=b''.join(x.to_bytes(3,'big')for x in words);(a.out/'native-animation-shared.u24').write_bytes(payload);(a.out/'source-sprite-schedule-bindings.json').write_text(json.dumps(entries,separators=(',',':')))
 proof={'scope':'All original native source atlas sprite frame schedules with exact typed source metadata, compact shared source clock lookup. No actual source runtime phase, exact interpolated pixel mixing or target native world animation claim.','originalAtlasSha256':sha(raw),'originalSpriteCount':len(rows),'animatedOriginalSprites':animated,'interpolatedOriginalSprites':interp,'distinctSourceSchedules':len(desc),'sourceScheduleRunCount':sum(len(v[2])for v in desc),'actualOriginalScheduleCycleTickChecks':checks,'sourceScheduleWrappedTickChecks':wraps,'u24Words':len(words),'wireBytes':len(payload),'payloadSHA256':sha(payload),'sourceMaterialBankSHA256':mat['bankSha256']};(a.out/'proof.json').write_text(json.dumps(proof,indent=2));print(json.dumps(proof,indent=2))
if __name__=='__main__':main()
