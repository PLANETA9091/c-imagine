#!/usr/bin/env python3
"""Compact shared moving-scene pose delta ABI, no per-frame mesh.
One authoritative source receipt / client generation and exact prior cohort.
Topology/local basis immutable for a generation. Changed doubles only; a bad
or stale packet refuses atomically, never leaves half-updated child transforms.
Transport/clock admission and actual node source authorization remain separate.
"""
import dataclasses,hashlib,struct
from scene_pose_ir import Node,Pose,validate
MAGIC=b'CSP2'
HEADER=struct.Struct('<4s32s32s32s32sI')
ROW=struct.Struct('<IIIQQI')
def digest(nodes):
 # Stable source node identity order. The topology validator uses source order;
 # sorted digest is for canonical receipt, not reordering scene parents.
 h=hashlib.sha256()
 for key in sorted(nodes):h.update(nodes[key].encode())
 return h.digest()
def values(n):return n.previous.encoded()+n.current.encoded()
def static(n):return (n.scene_id,n.parent_id,n.rule,n.local_origin,n.previous.encoding,n.current.encoding)
def validate_cohort(nodes):
 assert all(key==n.scene_id for key,n in nodes.items())
 validate(list(nodes.values()))
def encode_bundle(base,target,epoch,source_receipt):
 validate_cohort(base);validate_cohort(target)
 assert len(epoch)==len(source_receipt)==32 and set(base)==set(target)
 assert epoch!=bytes(32) and source_receipt!=bytes(32)
 rows=[]
 for key,n in target.items():
  b=base[key]
  assert static(b)==static(n)
  if b.encode()==n.encode():continue
  assert n.revision>b.revision and n.source_tick0>=b.source_tick0 and n.source_tick1>=b.source_tick1
  old=values(b);new=values(n);mask=0;changed=[]
  for j in range(26):
   if old[j*8:j*8+8]!=new[j*8:j*8+8]:mask|=1<<j;changed.append(new[j*8:j*8+8])
  rows.append(ROW.pack(key,b.revision,n.revision,n.source_tick0,n.source_tick1,mask)+b''.join(changed))
 header=HEADER.pack(MAGIC,epoch,source_receipt,digest(base),digest(target),len(rows))
 return header+b''.join(rows)
def apply_bundle(base,payload,expected_epoch,expected_source_receipt):
 validate_cohort(base)
 assert len(payload)>=HEADER.size
 m,epoch,source,prior,after,n=HEADER.unpack_from(payload)
 assert m==MAGIC and epoch==expected_epoch and source==expected_source_receipt and epoch!=bytes(32) and source!=bytes(32)
 assert prior==digest(base) and n<=len(base)
 parsed={};off=HEADER.size
 for _ in range(n):
  assert off+ROW.size<=len(payload)
  scene,oldrev,newrev,tick0,tick1,mask=ROW.unpack_from(payload,off);off+=ROW.size
  assert scene in base and scene not in parsed and mask>>26==0
  b=base[scene];assert oldrev==b.revision and newrev>oldrev and tick0>=b.source_tick0 and tick1>=b.source_tick1
  data=bytearray(values(b))
  for j in range(26):
   if mask&(1<<j):
    assert off+8<=len(payload);data[j*8:j*8+8]=payload[off:off+8];off+=8
  parsed[scene]=dataclasses.replace(b,revision=newrev,source_tick0=tick0,source_tick1=tick1,previous=Pose.decoded(data[:104],b.previous.encoding),current=Pose.decoded(data[104:],b.current.encoding))
 # No writes to base; preserve original topological insertion order.
 assert off==len(payload)
 candidate={key:parsed.get(key,node) for key,node in base.items()}
 validate_cohort(candidate);assert digest(candidate)==after
 return candidate
