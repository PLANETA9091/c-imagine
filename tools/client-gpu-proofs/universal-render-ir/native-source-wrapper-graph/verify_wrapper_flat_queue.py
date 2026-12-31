#!/usr/bin/env python3
"""Bounded source raw wrapper lane queue proof. Actual source seeds and static graph."""
import argparse,pathlib,json,struct
from compile_wrapper_tile_profile import load,profile,FLAG
P=argparse.ArgumentParser();P.add_argument('bank',type=pathlib.Path);P.add_argument('source_states',type=pathlib.Path);P.add_argument('out',type=pathlib.Path);a=P.parse_args()
w,tb,proof=load(a.bank);table=struct.unpack('<%dH'%(len(tb)//2),tb);ids=[i+1 for i,v in enumerate(table)if v];state_seeds={}
for line in a.source_states.open():
 r=json.loads(line)
 if r.get('type')=='state' and r.get('baseModel') and table[r['nativeId']]: state_seeds[r['nativeId']+1]=(int(r['seed0']),int(r['seed1']))
assert len(state_seeds)==len(ids)
M=0x5deece66d;MASK=(1<<48)-1
def rnd(seed):return (seed^M)&MASK
def nextlong(st):
 x=(st*M+11)&MASK;y=(x*M+11)&MASK;lo=y>>16
 return (((x>>16)<<32)+(lo-(1<<32)if lo>>31 else lo))&((1<<64)-1),y
def ticket(value,total):
 v=value&0xffffffff
 return (-(v%total)if v==0x80000000 else (v if v<0x80000000 else (1<<32)-v)%total)&0xffffffff
def queue(t,i,seed):
 at=t[6]+4*i;rid,root,maskat,n=t[at:at+4];mask=sum(x<<(24*j)for j,x in enumerate(t[maskat:maskat+n]))
 def weighted(x,s):
  at=t[t[8]+x-1];n,total=t[at:at+2];v,s=nextlong(s);k=ticket(v,total)
  for j in range(n):
   leaf,weight=t[at+2+2*j:at+4+2*j];k=(k-weight)&0xffffffff
   if k>>31:return [leaf]
  return []
 if root&FLAG:return weighted(root&~FLAG,rnd(seed))
 shared,_=nextlong(rnd(seed));at=t[t[9]+root-1];q=[]
 for j,c in enumerate(t[at+1:at+1+t[at]]):
  if mask>>j&1:q.extend(weighted(c&~FLAG,rnd(shared))if c&FLAG else [c])
 return q
def pack(q):
 assert len(q)<=9 and all(0<x<=255 for x in q)
 words=[0,0,len(q)<<8]
 for j,v in enumerate(q):words[j>>2]|=v<<((j&3)*8)
 return words
def unpack(w):
 assert w[2]>>16==0 and (w[2]>>8)<=9
 return [(w[j>>2]>>((j&3)*8))&255 for j in range(w[2]>>8)]
checks=leafs=maxq=groups=0
for start in range(0,len(ids),32):
 group=ids[start:start+32];t=profile(w,tb,group);assert t[3]<=255;groups+=1
 for i,rid in enumerate(group):
  for sd in state_seeds[rid]:
   q=queue(t,i,sd);assert unpack(pack(q))==q;assert all(0<x<=t[3] for x in q)
   checks+=1;leafs+=len(q);maxq=max(maxq,len(q))
result={'sourceGeneration':proof['originalSourceGeneration'],'actualSourceStateSeedControls':checks,'exactOrderedLocalLeafReceipts':leafs,'maximumOrderedLeafQueue':maxq,'candidateGroups':groups,'flatUintWordsPerInstance':3,'flatUintWordsTwoInstances':6,'scope':'Actual source static graph and source state native seed0/seed1; one neutral/null layer lane; source native layer routing, quads and GPU target separate. No per-fragment RNG or final selected geometry transport.'}
a.out.write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
