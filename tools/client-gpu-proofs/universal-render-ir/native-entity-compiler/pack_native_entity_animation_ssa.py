#!/usr/bin/env python3
"""Immutable generic source class pose operation rows, not final per-frame pose."""
import argparse,pathlib,json,hashlib,struct
p=argparse.ArgumentParser();p.add_argument('proof',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
j=json.loads(a.proof.read_text());ops={'arg':1,'const':2,'get':3,'set':4,'add':5,'sub':6,'mul':7,'div':8,'neg':9,'sin':10,'cos':11};result={}
for key,program in j['programs'].items():
 model,method,_=__import__('ast').literal_eval(key);bindings=program['nativePartBindings']
 if not bindings:continue # no-op admitted source prepare method: no wire payload needed
 paths=sorted({x[0]for x in bindings.values()});assert len(paths)<=16
 offs={x:i*9 for i,x in enumerate(paths)};words=[];h=0x811c9dc5
 for op,*v in program['operations']:
  if op in ('get','set'):v=[offs[v[0]]+v[1],*v[2:]]
  q=[ops[op],*v];q += [0]*(4-len(q));assert len(q)==4 and all(0<=x<=0xffffffff for x in q)
  for x in q:h=((h^x)*0x01000193)&0xffffffff
  words.extend(q)
 assert len(words)<=128*4;raw=struct.pack('<%dI'%len(words),*words);name=hashlib.sha256(raw).hexdigest()+'.u32le';(a.out/name).write_bytes(raw)
 result[key]={'sourceProgramOwner':program['owner'],'originalClassSHA256':program['classSHA256'],'nativePartPoseSchema':paths,'ops':len(words)//4,'wordChecksumFNV1a':h,'file':name,'sha256':hashlib.sha256(raw).hexdigest()}
(a.out/'entity-program-bank.json').write_text(json.dumps({'scope':'Original native model class immutable checked operations; target raw native input args and pose schema separate.','programs':result},indent=2));print({k:v['ops'] for k,v in result.items()})
