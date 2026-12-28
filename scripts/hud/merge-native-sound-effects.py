#!/usr/bin/env python3
"""Carry genuine local mod sound-effect resources, not heuristic substitute sounds."""
import argparse,json,zipfile,re
from pathlib import Path
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('base',type=Path);p.add_argument('out',type=Path);p.add_argument('report',type=Path);p.add_argument('sources',nargs='+',type=Path);p.add_argument('--namespace',action='append',default=[]);a=p.parse_args()
zips=[zipfile.ZipFile(s)for s in a.sources];owners={}
for z in zips:
 for k in z.namelist():
  if k.startswith('assets/'):owners.setdefault(k,z)
skip=re.compile(r'(^|[./_:-])(music|record|records|song|songs|soundtrack)([./_:-]|$)',re.I)
events={};rejected={};files={}
for k,z in owners.items():
 m=re.fullmatch(r'assets/([a-z0-9_.-]+)/sounds\.json',k)
 if not m:continue
 ns=m.group(1)
 if ns=='minecraft' or a.namespace and ns not in a.namespace:continue
 data=json.loads(z.read(k));accepted={}
 for event,defn in data.items():
  eid=ns+':'+event
  if skip.search(eid):rejected[eid]='music/record category excluded';continue
  paths=[];reason=None
  for s in defn.get('sounds',[]):
   name=s if isinstance(s,str)else s.get('name','')
   if (isinstance(s,dict)and s.get('type','file')!='file')or not name or skip.search(name):
    reason='nested event or excluded resource';break
   sn,sp=name.split(':',1) if ':'in name else (ns,name)
   key=f'assets/{sn}/sounds/{sp}.ogg'
   if key not in owners:reason='missing source sound '+key;break
   raw=owners[key].read(key)
   if raw[:4]!=b'OggS':reason='not source ogg';break
   paths.append((key,raw))
  if reason or not paths:rejected[eid]=reason or 'no actual effect';continue
  accepted[event]=defn;files.update(paths);events[eid]=[k for k,_ in paths]
 if accepted:files[k]=json.dumps(accepted,separators=(',',':')).encode()
with zipfile.ZipFile(a.base)as base,zipfile.ZipFile(a.out,'w',zipfile.ZIP_DEFLATED)as out:
 existing=set(base.namelist())
 for i in base.infolist():
  if i.filename not in files:out.writestr(i,base.read(i.filename))
  else:
   if not i.filename.endswith('/sounds.json') and base.read(i.filename)!=files[i.filename]:raise ValueError('conflicting sound '+i.filename)
   if i.filename.endswith('/sounds.json'):
    old=json.loads(base.read(i.filename));new=json.loads(files[i.filename]);overlap=set(old)&set(new)
    if any(old[k]!=new[k]for k in overlap):raise ValueError('conflicting sound event')
    files[i.filename]=json.dumps({**old,**new},separators=(',',':')).encode()
 for k,v in sorted(files.items()):out.writestr(k,v)
 out.writestr('assets/cimhud/native-sound-effects.json',json.dumps(sorted(events)).encode())
a.report.write_text(json.dumps({'actualSoundEvents':len(events),'resources':len(files),'accepted':events,'rejected':rejected},indent=2))
print('source sound effect events',len(events),'resources',len(files),'unsupported or excluded',len(rejected))
