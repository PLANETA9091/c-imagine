#!/usr/bin/env python3
"""Immutable original source renderer scalar program bank and raw input schema."""
import argparse,pathlib,json,hashlib,struct
p=argparse.ArgumentParser();p.add_argument('proof',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
j=json.loads(a.proof.read_text());num={'partial':1,'rawFieldF':1,'rawFieldI':12,'i2f':13,'const':2,'add':5,'sub':6,'mul':7,'div':8,'neg':9,'sin':10,'cos':11};result={}
for key,pr in j['programs'].items():
 schema=[('partial','F')]+sorted({(x[1],x[0][-1])for x in pr['operations']if x[0].startswith('rawField')})
 assert len(schema)<=32;words=[];h=0x811c9dc5
 for op,*v in pr['operations']:
  if op=='partial':v=[0]
  elif op.startswith('rawField'):v=[schema.index((v[0],op[-1]))]
  q=[num[op],*v];q += [0]*(4-len(q));assert len(q)==4 and all(0<=x<=0xffffffff for x in q)
  for x in q:h=((h^x)*0x1000193)&0xffffffff
  words.extend(q)
 assert len(words)<=128*4;raw=struct.pack('<%dI'%len(words),*words);d=hashlib.sha256(raw).hexdigest();name=d+'.u32le';(a.out/name).write_bytes(raw)
 result[key]={'sourceOwner':pr['owner'],'originalClassSHA256':pr['originalClassSHA256'],'nativeRawInputSchema':schema,'ops':len(words)//4,'resultIndex':pr['result'],'wordChecksumFNV1a':h,'file':name,'sha256':d}
(a.out/'entity-renderer-scalar-program-bank.json').write_text(json.dumps({'scope':'Original source native renderer scalar operation rows and schema; raw source input only.','programs':result},indent=2));print({k:v['ops']for k,v in result.items()})
