#!/usr/bin/env python3
"""Independent actual current original world wrapper quad-order/source cull
oracle compared to static original neutral candidates + original raw position
seed and state/layer dispatch. Oracle only; no selected geometry uploaded.
"""
import argparse,pathlib,json,hashlib,collections,struct
from compile_wrapper_tile_profile import load,profile,FLAG
P=argparse.ArgumentParser(description=__doc__);P.add_argument('bank',type=pathlib.Path);P.add_argument('neutral_capture',type=pathlib.Path);P.add_argument('payload',type=pathlib.Path);P.add_argument('seed_dispatch',type=pathlib.Path);P.add_argument('native_world',type=pathlib.Path);P.add_argument('out',type=pathlib.Path);a=P.parse_args();sha=lambda b:hashlib.sha256(b).hexdigest()
w,tb,p=load(a.bank);q=json.loads((a.payload/'proof.json').read_text());seed=json.loads(a.seed_dispatch.read_text());assert p['originalSourceGeneration']==q['sourceGeneration']==seed['sourceRegistryGeneration'];ids=q['actualRawStateIds'];t=profile(w,tb,ids);slot=[None]+t[t[7]:t[7]+t[3]];assert slot[1:]==q['actualLocalLeafIdentityOrder']
neutral={};forbidden=[]
for line in (a.neutral_capture/'actual-native-neutral-leaves.jsonl').open():
 r=json.loads(line)
 if r['sourceChildId']in slot:
  assert r['sourceNeutralLeafComplete']and r['sourceRenderLayerPolicy']=='nativeStateRenderLayerFallback';neutral[r['sourceChildId']]={b['sourceBucket']:b['quads']for b in r['sourceNeutralBuckets']}
assert len(neutral)==len(slot)-1
M=0x5deece66d;MASK=(1<<48)-1
def rnd(seed):return (seed^M)&MASK
def nextlong(st):
 x=(st*M+11)&MASK;y=(x*M+11)&MASK;lo=y>>16
 return (((x>>16)<<32)+(lo-(1<<32)if lo>>31 else lo))&((1<<64)-1),y
def weighted(i,s):
 at=t[t[8]+i-1];n,total=t[at:at+2];v,s=nextlong(s);lo=v&0xffffffff;k=(-(lo%total)if lo==0x80000000 else (lo if lo<0x80000000 else (1<<32)-lo)%total)&0xffffffff
 for j in range(n):
  leaf,weight=t[at+2+2*j:at+4+2*j];k=(k-weight)&0xffffffff
  if k>>31:return leaf,s
 return 0,s
def queue(raw,seed):
 i=ids.index(raw);at=t[6]+4*i;rid,root,maskat,n=t[at:at+4];assert rid==raw
 mask=sum(x<<(24*j)for j,x in enumerate(t[maskat:maskat+n]))
 if root&FLAG:return [weighted(root&~FLAG,rnd(seed))[0]]
 shared,_=nextlong(rnd(seed));at=t[t[9]+root-1];q=[]
 for j,c in enumerate(t[at+1:at+1+t[at]]):
  if mask>>j&1:q.append(weighted(c&~FLAG,rnd(shared))[0]if c&FLAG else c)
 return q
def pack(q,hidden,layer,ao):
 assert len(q)<=9 and all(0<x<256 for x in q);ws=[0,0,(len(q)<<8)|(hidden<<16)|(1<<22)|(layer<<23)|(int(ao)<<25)]
 for j,v in enumerate(q):ws[j>>2]|=v<<((j&3)*8)
 return ws
def unpack(ws):
 n=(ws[2]>>8)&255;assert n<=9 and ws[2]>>26==0 and ws[2]&(1<<22)
 return ([(ws[j>>2]>>((j&3)*8))&255 for j in range(n)],(ws[2]>>16)&63,(ws[2]>>23)&3,bool(ws[2]&(1<<25)))
packChecks=0
for n in range(10):
 for hidden in range(64):
  for layer in range(4):
   for ao in (False,True):
    q0=list(range(255,255-n,-1));assert unpack(pack(q0,hidden,layer,ao))==(q0,hidden,layer,ao);packChecks+=1
faces=['down','up','north','south','west','east'];keys=('bucket','face','shade','quadHasAO','tintIndex','rawPackedVertices','sprite','atlasBoundsBits');worldChecks=qChecks=wordChecks=0;rows=[]
for phase in ('baseline','neighbor-edit','restore'):
 f=a.native_world/(phase+'-native-context.json');b=f.read_bytes();ctx=json.loads(b);assert ctx['sourceRegistrySha256']==p['originalSourceGeneration']
 for x in ctx['samples']:
  raw=x['sourceNativeId']+1;assert raw in ids
  faceMask=sum(1<<int(f['sourceDirection'])for f in x['sourceActualFaceVisibility']if not f['visible'])
  layers=x['sourceLayers'];assert len(layers)==1
  for source in layers:
   layer=int(source['layerIndex']);assert layer==0 and source['modelAmbientTriState']=='DEFAULT' and source['modelAmbientOcclusion'];seq=queue(raw,int(source['sourceSeed']));assert all(seq)
   assert unpack(pack(seq,faceMask,layer,True))==(seq,faceMask,layer,True);expect=[]
   for i,bucket in enumerate(faces+['unculled']):
    if i<6 and faceMask&(1<<i):continue
    for l in seq:expect.extend(neutral[slot[l]][bucket])
   got=source['sourceBakedQuads'];assert len(expect)==len(got),(phase,raw,len(expect),len(got))
   for j,(aa,bb)in enumerate(zip(expect,got)):
    for key in keys:
     v1=aa[key];v2=bb[key]
     if key=='bucket' and v2 in ('general','null'):v2='unculled'
     assert v1==v2,(phase,raw,j,key)
    qChecks+=1;wordChecks+=len(aa['rawPackedVertices'])
   worldChecks+=1;rows.append({'sourcePhase':phase,'sourceRawStatePlusOne':raw,'sourcePosition':x['sourcePosition'],'sourceActualVisibleOrderedQCount':len(got),'sourceExactOriginalQuadAttributes':True,'sourceExactRootClientRawSeedQueueAndCull':True,'sourceActualNativeContextSHA256':sha(b)})
result={'scope':'Static original same-registry neutral source geometry and compact wrapper graph client position-seed queue + original actual native visible-direction oracle compared to later actual original source world root visible q raw packed vertices/sprite/atlas/AO/tint/face/bucket ordered sequence. Culling uses actual original source visibility oracle here; target CFM3 independent CPU and GPU still separate. No selected geometry/queue output transported.','sourceGeneration':p['originalSourceGeneration'],'actualSourceWorldRootLayerChecks':worldChecks,'exactNativeVisibleOrderedQuadChecks':qChecks,'exactNativeRawPackedVertexWordChecks':wordChecks,'exactFlatQueueCullPackRoundtripControls':packChecks,'sourcePhaseReceipts':rows,'stockTargetShaderUnverified':True};a.out.write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
