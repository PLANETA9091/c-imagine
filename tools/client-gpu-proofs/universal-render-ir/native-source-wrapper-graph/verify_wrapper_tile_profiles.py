#!/usr/bin/env python3
"""Validate tile source profile compaction for every actual admitted raw state.
Groups of candidate states exercise capacity; not actual native spatial tiles.
"""
import argparse,pathlib,json,struct,hashlib,collections
from compile_wrapper_tile_profile import load,profile,FLAG
p=argparse.ArgumentParser(description=__doc__);p.add_argument('bank',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--group-size',type=int,default=32);a=p.parse_args();w,tb,proof=load(a.bank);table=struct.unpack('<%dH'%(len(tb)//2),tb);ids=[i+1 for i,v in enumerate(table)if v];assert len(ids)==proof['actualSourceRootStates'];leafOff,wDir,mDir,dDir=w[6:10]
def global_weight(x):at=w[wDir+x-1];n,total=w[at:at+2];return tuple((w[leafOff+w[at+2+2*j]-1],w[at+3+2*j])for j in range(n))
def global_root(id):
 d=table[id-1];at=w[dDir+d-1];root,n=w[at:at+2];mask=tuple(w[at+2:at+2+n]);
 # normalized child semantic ordered source identity/weight, not selected leaf
 if root&FLAG:return(('weight',global_weight(root&~FLAG)),mask)
 m=w[mDir+root-1];children=tuple(('weight',global_weight(v&~FLAG))if v&FLAG else ('leaf',w[leafOff+v-1])for v in w[m+1:m+1+w[m]]);return(('multipart',children),mask)
def local_root(t,i):
 stateOff,leafOff,wDir,mDir=t[6:10];at=stateOff+4*i;id,root,maskOff,n=t[at:at+4];mask=tuple(t[maskOff:maskOff+n]);
 def weighted(x):at=t[wDir+x-1];n,total=t[at:at+2];return tuple((t[leafOff+t[at+2+2*j]-1],t[at+3+2*j])for j in range(n))
 if root&FLAG:return id,(('weight',weighted(root&~FLAG)),mask)
 m=t[mDir+root-1];children=tuple(('weight',weighted(v&~FLAG))if v&FLAG else ('leaf',t[leafOff+v-1])for v in t[m+1:m+1+t[m]]);return id,(('multipart',children),mask)
checks=0;sizes=[];maxleaf=0
for start in range(0,len(ids),a.group_size):
 group=ids[start:start+a.group_size];t=profile(w,tb,group);assert len(t)*4<=16384,('profile capacity',start,len(t));sizes.append(len(t)*4);maxleaf=max(maxleaf,t[3]);
 for i,id in enumerate(group):assert local_root(t,i)==(id,global_root(id));checks+=1
result={'scope':'All actual source admitted raw-state static wrapper resource forms partitioned into bounded 32-candidate sets; independently decoded tile profile exactly matches original captured global source identity graph. Candidate groups are capacity controls, not actual spatial scene tile runtime. No target renderer claim.','actualSourceGeneration':proof['originalSourceGeneration'],'actualSourceRawStateProfileControls':checks,'candidateGroups':len(sizes),'groupSize':a.group_size,'minProfileMapSymbols':min(sizes),'maxProfileMapSymbols':max(sizes),'meanProfileMapSymbols':sum(sizes)/len(sizes),'maximumLeafIdentitySlotsPerGroup':maxleaf,'allProfilesFitNativeMapSymbolCapacity':True};a.out.write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
