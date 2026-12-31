#!/usr/bin/env python3
"""Prove compact tile layer resolver and packed queues against actual native source receipts.
No selected queue is emitted: layer policies and checks only.
"""
import argparse,pathlib,json,struct,hashlib,collections
from compile_wrapper_tile_profile import load,profile,FLAG
P=argparse.ArgumentParser();P.add_argument('bank',type=pathlib.Path);P.add_argument('runtime_capture',type=pathlib.Path);P.add_argument('source_states',type=pathlib.Path);P.add_argument('out',type=pathlib.Path);a=P.parse_args();a.out.mkdir(parents=True,exist_ok=False)
w,tb,p=load(a.bank);table=struct.unpack('<%dH'%(len(tb)//2),tb);ids=[i+1 for i,v in enumerate(table)if v];state_seeds={}
for line in a.source_states.open():
 r=json.loads(line)
 if r.get('type')=='state' and r.get('baseModel') and table[r['nativeId']]:state_seeds[r['nativeId']+1]=(int(r['seed0']),int(r['seed1']))
assert len(state_seeds)==len(ids)
r=a.runtime_capture;sha=lambda x:hashlib.sha256(x).hexdigest();complete=json.loads((r/'complete.json').read_text());o=(r/'actual-source-wrapper-native-order-proof.json').read_bytes();s=(r/'actual-native-state-default-layers.json').read_bytes();l=(r/'actual-native-neutral-leaves.jsonl').read_bytes();assert sha(o)==complete['sourceRootNativeOrderProofSHA256']and sha(s)==complete['sourceNativeStateDefaultLayersSHA256']and sha(l)==complete['sourceNeutralLeavesSHA256']and complete['sourceRootNativeOrderProofComplete']and complete['sourceGeneration']==p['originalSourceGeneration']
oracle=json.loads(o);states=json.loads(s);leafPolicy={};leafQuadCount={};layers=lambda x:sum(1<<int(y['nativeChunkLayerOrdinal'])for y in x)
for line in l.splitlines():
 row=json.loads(line);assert row['sourceNeutralLeafComplete'];pid=int(row['sourceChildId']);leafPolicy[pid]=layers(row['sourceRepresentativeNativeLayers'])if row['sourceRenderLayerPolicy']=='fixedOriginalSourceResource'else 0;leafQuadCount[pid]=int(row['sourceNeutralQuadCount']);assert leafQuadCount[pid]==sum(len(b['quads'])for b in row['sourceNeutralBuckets'])
layerSet={x['sourceLayerSetId']:layers(x['actualNativeDefaultLayers']) for x in states['originalSourceStateLayerResources']};default={int(k):layerSet[v]for k,v in states['nativeStatePlusOneToLayerSet'].items()};assert set(default)==set(ids)
M=0x5deece66d;MASK=(1<<48)-1
def rnd(seed):return (seed^M)&MASK
def nextlong(st):
 x=(st*M+11)&MASK;y=(x*M+11)&MASK;lo=y>>16
 return (((x>>16)<<32)+(lo-(1<<32)if lo>>31 else lo))&((1<<64)-1),y
def ticket(value,total):
 v=value&0xffffffff
 return (-(v%total)if v==0x80000000 else (v if v<0x80000000 else (1<<32)-v)%total)&0xffffffff
def dispatch(t,i,seed,policy,defaultMask):
 at=t[6]+4*i;rid,root,maskat,n=t[at:at+4];mask=sum(x<<(24*j)for j,x in enumerate(t[maskat:maskat+n]))
 def child(x,s):
  if not x&FLAG:return x,s
  at=t[t[8]+(x&~FLAG)-1];n,total=t[at:at+2];v,s=nextlong(s);k=ticket(v,total)
  for j in range(n):
   leaf,weight=t[at+2+2*j:at+4+2*j];k=(k-weight)&0xffffffff
   if k>>31:return leaf,s
  return 0,s
 def layer(x):return policy[x]or defaultMask
 if root&FLAG:
  leaf,_=child(root,rnd(seed));assert leaf
  return layer(leaf),{layer(leaf):[leaf]}
 shared,queueRng=nextlong(rnd(seed));rootRng=rnd(seed);at=t[t[9]+root-1];q=collections.defaultdict(list);rootLayers=0
 for j,c in enumerate(t[at+1:at+1+t[at]]):
  if not mask>>j&1:continue
  rootLeaf,rootRng=child(c,rootRng);gateLeaf,queueRng=child(c,queueRng);qLeaf,_=child(c,rnd(shared));assert rootLeaf and gateLeaf and qLeaf
  rootLayers|=layer(rootLeaf);q[layer(gateLeaf)].append(qLeaf)
 return rootLayers,{x:q[x]for x in (1,2,4,8)if rootLayers&x}
# Direct actual source object graph decoder separate from compact tile records.
orig=(r/'wrapper-resources/actual-native-wrapper-resources.json').read_bytes();assert sha(orig)==complete['sameRuntimeSourceGraphSHA256'];g=json.loads(orig);assert g['sourceGeneration']==p['originalSourceGeneration'];nodes={int(k):v for k,v in g['sourceObjectNodes'].items()};roots={int(k):v for k,v in g['sourceNativeStateRoots'].items()}
def source_direct(raw,sd):
 row=roots[raw];root=row['sourceRootResourceId'];node=nodes[root]
 def draw(n,s):
  if nodes[n]['operator']=='childUnbound':return n,s
  v,s=nextlong(s);op=nodes[n];k=ticket(v,op['totalWeight'])
  for ch in op['orderedChildren']:
   k=(k-ch['weight'])&0xffffffff
   if k>>31:return draw(ch['sourceChildId'],s)
  return 0,s
 def layer(n):return leafPolicy[n]or default[raw]
 if node['operator']=='ordered_weighted_child':
  i,_=draw(root,rnd(sd));assert i;return layer(i),{layer(i):[i]}
 words=row['sourceStaticNativeSelectorCacheMasks'][str(root)];selected=sum((x&((1<<64)-1))<<(64*j)for j,x in enumerate(words))
 shared,qrng=nextlong(rnd(sd));rrng=rnd(sd);mask=0;q=collections.defaultdict(list)
 for j,ch in enumerate(node['orderedChildren']):
  if not selected>>j&1:continue
  i,rrng=draw(ch['sourceChildId'],rrng);gate,qrng=draw(ch['sourceChildId'],qrng);chosen,_=draw(ch['sourceChildId'],rnd(shared));assert i and gate and chosen
  mask|=layer(i);q[layer(gate)].append(chosen)
 return mask,{x:q[x]for x in (1,2,4,8)if mask&x}
def pack(q):
 assert len(q)<=9 and all(0<x<=255 for x in q)
 words=[0,0,len(q)<<8]
 for j,v in enumerate(q):words[j>>2]|=v<<((j&3)*8)
 return words
def unpack(w):return [(w[j>>2]>>((j&3)*8))&255 for j in range(w[2]>>8)]
checks=queues=quadChecks=leafs=maxq=groups=maxSymbols=0;hist=collections.Counter()
for start in range(0,len(ids),32):
 group=ids[start:start+32];t=profile(w,tb,group);assert t[3]<=255;groups+=1;slotIds=[0]+t[t[7]:t[7]+t[3]];policy=[0]+[leafPolicy[x]for x in slotIds[1:]]
 maxSymbols=max(maxSymbols,4*(len(t)+len(policy)-1))
 for i,rid in enumerate(group):
  for sd in state_seeds[rid]:
   mask,ordered=dispatch(t,i,sd,policy,default[rid]);checks+=1;hist[mask.bit_count()]+=1
   assert mask==sum(ordered)
   directMask,directOrder=source_direct(rid,sd);assert directMask==mask and directOrder=={k:[slotIds[x]for x in q] for k,q in ordered.items()},(rid,sd)
   for layer,q in ordered.items():
    assert unpack(pack(q))==q;queues+=1;leafs+=len(q);maxq=max(maxq,len(q));quadChecks+=sum(leafQuadCount[slotIds[x]]for x in q)
assert checks==oracle['nativeSeedControls'];assert queues==oracle['sourceOrderedChildQueueControls'],(queues,oracle);assert maxq==oracle['maximumNativeSelectedLeafQueue'];assert quadChecks==oracle['nativeOriginalQuadIdentityOrderComparisons'],(quadChecks,oracle)
# Raw source state fallback mask and static original leaf layer policy, no event outputs.
leafIdOrder=w[w[6]:w[6]+w[2]];assert set(leafIdOrder)==set(leafPolicy)
data=bytes(leafPolicy[x]for x in leafIdOrder);stateData=bytes(default.get(x+1,0)for x in range(len(table)))
(a.out/'source-static-leaf-layer-policy.u8').write_bytes(data);(a.out/'source-native-raw-state-layer-mask.u8').write_bytes(stateData)
result={'sourceGeneration':p['originalSourceGeneration'],'actualSourceStateSeedControls':checks,'exactDirectCurrentOriginalGraphOrderedQueueControls':checks,'exactNativeLayerQueueCount':queues,'exactNativeQuadOccurrenceCount':quadChecks,'exactNativeQuadBucketControls':queues*7,'maximumNativeQueue':maxq,'orderedLeafIdentityReceipts':leafs,'sourceRootLayerCountHistogram':dict(hist),'actualSourceRootLayerCountHistogramMatchesNativeTotal':True,'maxSymbolsWithStaticLayerPolicySideband':maxSymbols,'flatUIntsPerInstanceLayer':3,'flatUIntsTwoInstancesSameLayer':6,'leafPolicySHA256':sha(data),'rawStateLayerMaskSHA256':sha(stateData),'sourceWorldVisualClaim':False,'scope':'Same actual original source generation source compact tiles, source native position seed controls. Aggregate exact independent original native order/layer oracle receipt matched; target stock world and native shader runtime still unverified.'}
(a.out/'proof.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
