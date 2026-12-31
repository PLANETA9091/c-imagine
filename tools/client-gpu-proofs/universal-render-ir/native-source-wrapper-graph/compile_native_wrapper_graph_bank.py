#!/usr/bin/env python3
"""Compact actual source generation original wrapper resource identity graph.
No per-event source selected geometry or raw source asset bytes in this tool.
Runtime leaf source geometry and source render-layer/ModelData callbacks still
need independent binding. This is static source graph and native seed recipe.
"""
import argparse,pathlib,json,hashlib,collections,struct
sha=lambda x:hashlib.sha256(x).hexdigest();MAGIC=0x575250;FLAG=1<<23;MASK48=(1<<48)-1

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('capture',type=pathlib.Path);p.add_argument('native_plan',type=pathlib.Path);p.add_argument('source_base_states',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 raw=(a.capture/'actual-native-wrapper-resources.json').read_bytes();receipt=json.loads((a.capture/'complete.json').read_text());s=json.loads(raw);p0=json.loads(a.native_plan.read_text());assert sha(raw)==receipt['sourceResourceSHA256'] and s['actualSourceSnapshotComplete'] and not s['refusals']and receipt['sourceRegistryVerified'] and s['sourceGeneration']==receipt['sourceRegistryGeneration']==p0['originalRegistryGeneration'];nodes={int(k):v for k,v in s['sourceObjectNodes'].items()};states={int(k):v for k,v in s['sourceNativeStateRoots'].items()};assert len(nodes)==receipt['actualSourceModelObjectIdentities'] and len(states)==receipt['actualSourceRootStates'];leaves=sorted(k for k,v in nodes.items()if v['operator']=='childUnbound');assert len(leaves)<FLAG;leafIds={v:i+1 for i,v in enumerate(leaves)}
 # Original source node identities are exact; equal immutable operator tuples
 # can share one static resource form while leaf IDs retain original identity.
 weighted={};weightIds={};mp={};mpIds={};stateForms={};stRows=[]
 for id,n in sorted(nodes.items()):
  if n['operator']!='ordered_weighted_child':continue
  k=tuple((leafIds[c['sourceChildId']],c['weight'])for c in n['orderedChildren']);assert all(0<=w<1<<24 for _,w in k)and sum(w for _,w in k)==n['totalWeight']<1<<24;weightIds[id]=weighted.setdefault(k,len(weighted)+1)
 for id,n in sorted(nodes.items()):
  if n['operator']!='ordered_selector_children_reseed':continue
  k=tuple(leafIds[c['sourceChildId']]if c['sourceChildId']in leafIds else FLAG|weightIds[c['sourceChildId']]for c in n['orderedChildren']);assert len(k)<=256;mpIds[id]=mp.setdefault(k,len(mp)+1)
 assert len(weighted)<FLAG and len(mp)<FLAG
 # Per native state descriptor stores only original fixed selector-cache bits,
 # not per-event child selection or per-state selected geometry. Native RNG
 # choice remains on client; source static generation must stay valid.
 for id,row in sorted(states.items()):
  n=row['sourceRootResourceId'];m=row['sourceStaticNativeSelectorCacheMasks'];assert id==row['nativeStatePlusOne'];
  if n in weightIds:assert not m;k=(FLAG|weightIds[n],0)
  else:
   assert set(m)=={str(n)};mask=sum((v&((1<<64)-1))<<(64*j)for j,v in enumerate(m[str(n)]));assert mask>>len(nodes[n]['orderedChildren'])==0;k=(mpIds[n],mask)
  sid=stateForms.setdefault(k,len(stateForms)+1);stRows.append((id,sid))
 assert len(stateForms)<65536;nativeCount=receipt['actualSourceNativeRegistryStates'];table=[0]*nativeCount
 for id,d in stRows:assert 1<=id<=nativeCount;table[id-1]=d
 tb=struct.pack('<%dH'%len(table),*table);(a.out/'native-raw-state-wrapper-descriptor.u16').write_bytes(tb)
 # Static compact forms: original leaf source-object identity table, ordered
 # weighted/multipart resource form directories, shared state descriptor dir.
 header=12;leafOff=header;wDir=leafOff+len(leaves);mDir=wDir+len(weighted);dDir=mDir+len(mp);dataOff=dDir+len(stateForms);words=[0]*dataOff;words[leafOff:wDir]=leaves
 def append(values):at=len(words);words.extend(values);return at
 for k,i in weighted.items():words[wDir+i-1]=append([len(k),sum(x[1]for x in k)]+[v for pair in k for v in pair])
 for k,i in mp.items():words[mDir+i-1]=append([len(k),*k])
 # Preserve bounded all-zero mask; root weighted mask empty.
 for (root,mask),i in stateForms.items():
  chunks=[(mask>>(24*j))&0xffffff for j in range((mask.bit_length()+23)//24)];words[dDir+i-1]=append([root,len(chunks),*chunks])
 words[:header]=[MAGIC,1,len(leaves),len(weighted),len(mp),len(stateForms),leafOff,wDir,mDir,dDir,dataOff,len(words)];assert all(0<=x<1<<24 for x in words);data=b''.join(x.to_bytes(3,'big')for x in words);(a.out/'native-wrapper-static.u24').write_bytes(data)
 # Decode only emitted compact wire, independently verify all original state
 # root refs, ordered children and state predicate masks; then recursively
 # compare original source graph and compressed runtime on actual native seed0/1.
 wire=[int.from_bytes(data[i:i+3],'big')for i in range(0,len(data),3)];assert wire[:header]==words[:header];decodedLeaf={i+1:wire[leafOff+i]for i in range(len(leaves))}
 def decode_weight(i):at=wire[wDir+i-1];n,total=wire[at:at+2];pairs=[(wire[at+2+j*2],wire[at+3+j*2])for j in range(n)];assert sum(w for _,w in pairs)==total;return pairs
 def decode_mp(i):at=wire[mDir+i-1];return wire[at+1:at+1+wire[at]]
 def descriptor(state):i=struct.unpack_from('<H',tb,(state-1)*2)[0];assert i>0;at=wire[dDir+i-1];root,n=wire[at:at+2];mask=sum(wire[at+2+j]<<(24*j)for j in range(n));return root,mask
 sourceSeeds={}
 for l in a.source_base_states.open():
  row=json.loads(l)
  if row.get('type')=='state'and row.get('baseModel')and row['nativeId']+1 in states:sourceSeeds[row['nativeId']+1]=[int(row['seed0']),int(row['seed1'])]
 assert set(sourceSeeds)==set(states)
 lcg=p0['legacyRandomSource'];m=lcg['multiplier'];inc=lcg['increment'];assert lcg['mask']==MASK48
 def initial(seed):return (seed^m)&MASK48
 def nextlong(st):
  x=(st*m+inc)&MASK48;hi=x>>16;y=(x*m+inc)&MASK48;lo=y>>16;return (((hi<<32)+(lo-(1<<32)if lo>>31 else lo))&((1<<64)-1)),y
 def choose(value,weights):
  total=sum(weights);v=value&0xffffffff;t=(-(v%total)if v==0x80000000 else (v if v<0x80000000 else (1<<32)-v)%total)&0xffffffff
  for i,w in enumerate(weights):
   t=(t-w)&0xffffffff
   if t>>31:return i
  return -1
 def source_eval(id,st,mask):
  n=nodes[id];kind=n['operator']
  if kind=='childUnbound':return [id],st # exact native SimpleBakedModel static bucket ignores RNG
  v,st=nextlong(st)
  if kind=='ordered_weighted_child':
   c=n['orderedChildren'];k=choose(v,[x['weight']for x in c]);return source_eval(c[k]['sourceChildId'],st,0)if k>=0 else([],st)
  result=[]
  for i,x in enumerate(n['orderedChildren']):
   if mask>>i&1:result.extend(source_eval(x['sourceChildId'],initial(v),0)[0])
  return result,st
 def compact_weight(id,st):
  v,st=nextlong(st);w=decode_weight(id);k=choose(v,[x[1]for x in w]);return ([decodedLeaf[w[k][0]]],st)if k>=0 else([],st)
 def compact_eval(root,st,mask):
  if root&FLAG:return compact_weight(root&~FLAG,st)
  v,st=nextlong(st);result=[]
  for i,child in enumerate(decode_mp(root)):
   if mask>>i&1:
    if child&FLAG:result.extend(compact_weight(child&~FLAG,initial(v))[0])
    else:result.append(decodedLeaf[child])
  return result,st
 checks=leafReceipt=maskChecks=0
 for state,row in states.items():
  root,mask=descriptor(state);sourceId=row['sourceRootResourceId'];n=nodes[sourceId];sourceMask=0
  if n['operator']=='ordered_weighted_child':assert root&FLAG and [(decodedLeaf[v],w)for v,w in decode_weight(root&~FLAG)]==[(x['sourceChildId'],x['weight'])for x in n['orderedChildren']]
  else:
   assert not root&FLAG;children=decode_mp(root);orig=n['orderedChildren'];assert len(children)==len(orig);sourceMask=sum((v&((1<<64)-1))<<(64*j)for j,v in enumerate(row['sourceStaticNativeSelectorCacheMasks'][str(sourceId)]));assert sourceMask==mask;maskChecks+=1
   for c,o in zip(children,orig):
    if c&FLAG:assert [(decodedLeaf[v],w)for v,w in decode_weight(c&~FLAG)]==[(t['sourceChildId'],t['weight'])for t in nodes[o['sourceChildId']]['orderedChildren']]
    else:assert decodedLeaf[c]==o['sourceChildId']
  for sd in sourceSeeds[state]:
   x=source_eval(sourceId,initial(sd),sourceMask);y=compact_eval(root,initial(sd),mask);assert x==y,(state,sd);checks+=1;leafReceipt+=len(x[0])
 proof={'scope':'Compact actual captured source generation wrapper graph and immutable source state-only selector masks; actual historical original native source seed0/seed1 controls against independently original captured graph evaluator. Exact original child resource geometry/static layer and dynamic ModelData bindings still separate; no stock GPU/runtime claim.','originalSourceGeneration':s['sourceGeneration'],'actualSourceRootStates':len(states),'actualSourceObjectIdentities':len(nodes),'actualSourceSimpleLeafIdentitySlots':len(leaves),'actualOriginalWeightedObjectNodes':len(weightIds),'distinctWeightedResourceForms':len(weighted),'actualOriginalMultipartObjectNodes':len(mpIds),'distinctMultipartResourceForms':len(mp),'distinctSourceStateDescriptors':len(stateForms),'sourceNativeSelectorMaskChecks':maskChecks,'actualOriginalNativeSeedGraphControls':checks,'exactSelectedLeafIdentityReceipts':leafReceipt,'originalSourceResourceSHA256':sha(raw),'originalResourceJSONBytes':len(raw),'staticBankU24Words':len(words),'staticBankBytes':len(data),'nativeStateDirectoryBytes':len(tb),'compactResourceBankBytes':len(data)+len(tb),'compactBankSHA256':sha(data),'nativeStateDirectorySHA256':sha(tb)};(a.out/'proof.json').write_text(json.dumps(proof,indent=2));print(json.dumps(proof,indent=2))
if __name__=='__main__':main()
