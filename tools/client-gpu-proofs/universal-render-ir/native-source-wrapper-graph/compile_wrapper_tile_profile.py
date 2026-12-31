#!/usr/bin/env python3
"""Compile a bounded raw-state native wrapper resource profile for a resident tile.
Source state table selects immutable resource graph, not current chosen leaf.
Client raw state ID and source RNG seed resolve ordered root queue.
"""
import argparse,pathlib,json,hashlib,struct,collections
sha=lambda x:hashlib.sha256(x).hexdigest();FLAG=1<<23;MAGIC=0x575450

def load(bank):
 proof=json.loads((bank/'proof.json').read_text());raw=(bank/'native-wrapper-static.u24').read_bytes();tb=(bank/'native-raw-state-wrapper-descriptor.u16').read_bytes();assert sha(raw)==proof['compactBankSHA256']and sha(tb)==proof['nativeStateDirectorySHA256'];w=[int.from_bytes(raw[i:i+3],'big')for i in range(0,len(raw),3)];assert w[0]==0x575250 and w[1]==1 and w[11]==len(w);return w,tb,proof

def profile(w,tb,ids):
 leafOff,wDir,mDir,dDir=w[6:10];leafs={};weights={};mp={};states=[]
 def leaf(x):assert 1<=x<=w[2];return leafs.setdefault(w[leafOff+x-1],len(leafs)+1)
 def weighted(x):assert 1<=x<=w[3];at=w[wDir+x-1];n,total=w[at:at+2];pairs=tuple((leaf(w[at+2+2*j]),w[at+3+2*j])for j in range(n));assert sum(v for _,v in pairs)==total;return weights.setdefault(pairs,len(weights)+1)
 def multipart(x):assert 1<=x<=w[4];at=w[mDir+x-1];children=tuple((FLAG|weighted(v&~FLAG))if v&FLAG else leaf(v)for v in w[at+1:at+1+w[at]]);return mp.setdefault(children,len(mp)+1)
 for id in sorted(set(ids)):
  assert 1<=id<=len(tb)//2;desc=struct.unpack_from('<H',tb,(id-1)*2)[0];assert 0<desc<=w[5],('source raw state not supported by admitted wrapper resource graph',id);at=w[dDir+desc-1];root,n=w[at:at+2];mask=tuple(w[at+2:at+2+n]);assert n<=11;local=(FLAG|weighted(root&~FLAG))if root&FLAG else multipart(root);states.append((id,local,mask))
 # Native shader consumes u24 records as actual symbolic map addresses. The
 # physical base/alphabet is supplied by outer native resident page.
 H=12;stateOff=H;leafOff=stateOff+4*len(states);wDir=leafOff+len(leafs);mDir=wDir+len(weights);dataOff=mDir+len(mp);out=[0]*dataOff
 for id,i in leafs.items():out[leafOff+i-1]=id
 for items,i in weights.items():out[wDir+i-1]=len(out);out.extend([len(items),sum(v for _,v in items)]+[v for pair in items for v in pair])
 for items,i in mp.items():out[mDir+i-1]=len(out);out.extend([len(items),*items])
 for i,(id,root,mask)in enumerate(states):at=len(out);out.extend(mask);out[stateOff+4*i:stateOff+4*i+4]=[id,root,at,len(mask)]
 out[:H]=[MAGIC,1,len(states),len(leafs),len(weights),len(mp),stateOff,leafOff,wDir,mDir,dataOff,len(out)];assert all(0<=x<1<<24 for x in out);return out

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('bank',type=pathlib.Path);p.add_argument('raw_states',type=pathlib.Path,help='JSON list of admitted current source raw state+1 IDs');p.add_argument('out',type=pathlib.Path);p.add_argument('--max-map-symbols',type=int,default=16384);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False);w,tb,proof=load(a.bank);ids=json.loads(a.raw_states.read_text());assert len(ids)>0 and all(isinstance(x,int)for x in ids);out=profile(w,tb,ids);assert len(out)*4<=a.max_map_symbols,'partition original source resource profile across resident tiles';data=b''.join(x.to_bytes(3,'big')for x in out);(a.out/'wrapper-tile-profile.u24').write_bytes(data);result={'scope':'Static original source native wrapper resource profile; exact raw state identity mapping; client source RNG selects child. No source-selected geometry, stock GPU or world rendering claim. Outer actual source generation and source neutral geometry binding required.','sourceGeneration':proof['originalSourceGeneration'],'actualSourceRawStateCandidates':out[2],'distinctOriginalLeafIdentities':out[3],'distinctWeightedForms':out[4],'distinctMultipartForms':out[5],'u24Words':len(out),'actualBase192MapSymbols':4*len(out),'nativeProfileSHA256':sha(data)};(a.out/'proof.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
if __name__=='__main__':main()
