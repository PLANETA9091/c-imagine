#!/usr/bin/env python3
"""Source-authenticated wrapper static profile for a resident native page.
Output optical symbols only (not image or selected geometry), no per-event values.
"""
import argparse,pathlib,json,hashlib,struct
from compile_wrapper_tile_profile import load,profile
sha=lambda b:hashlib.sha256(b).hexdigest()
def digits4(x):
 out=bytearray(4)
 for j in range(3,-1,-1):out[j]=x%192;x//=192
 assert not x
 return out
def undigits(xs):
 n=0
 for x in xs:assert x<192;n=n*192+x
 return n
def compile_payload(w,tb,ids,leafPolicy,statePolicy):
 t=profile(w,tb,ids);assert t[3]<=255,'resident tile local source leaf cap255';stateIds=[t[t[6]+4*i]for i in range(t[2])]
 assert all(0<statePolicy[x-1]<=8 and statePolicy[x-1]&(statePolicy[x-1]-1)==0 for x in stateIds)
 leafIds=t[t[7]:t[7]+t[3]];lp=bytes(leafPolicy[x]for x in leafIds);assert all(v<=8 and (v==0 or v&(v-1)==0)for v in lp)
 graph=b''.join(digits4(x)for x in t);sp=bytes(statePolicy[x-1]for x in stateIds);data=graph+lp+sp
 assert [undigits(data[i:i+4])for i in range(0,len(graph),4)]==t and data[len(graph):len(graph)+len(lp)]==lp and data[-len(sp):]==sp
 return data,{'profileWords':len(t),'profileGraphSymbols':len(graph),'leafPolicyRelativeSymbolOffset':len(graph),'leafPolicySymbols':len(lp),'rawStatePolicyRelativeSymbolOffset':len(graph)+len(lp),'rawStatePolicySymbols':len(sp),'actualRawStateIds':stateIds,'actualLocalLeafIdentityOrder':leafIds}
def main():
 P=argparse.ArgumentParser(description=__doc__);P.add_argument('bank',type=pathlib.Path);P.add_argument('layer_bank',type=pathlib.Path);P.add_argument('out',type=pathlib.Path);P.add_argument('--raw-state-ids',type=pathlib.Path);P.add_argument('--max-symbols',type=int,default=16384);a=P.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 w,tb,p=load(a.bank);proof=json.loads((a.layer_bank/'proof.json').read_text());leaf=(a.layer_bank/'source-static-leaf-layer-policy.u8').read_bytes();state=(a.layer_bank/'source-native-raw-state-layer-mask.u8').read_bytes();assert proof['sourceGeneration']==p['originalSourceGeneration']and sha(leaf)==proof['leafPolicySHA256']and sha(state)==proof['rawStateLayerMaskSHA256']and len(leaf)==w[2]and len(state)==len(tb)//2
 leafPolicy=dict(zip(w[w[6]:w[6]+w[2]],leaf));ids=[i+1 for i,v in enumerate(struct.unpack('<%dH'%(len(tb)//2),tb))if v]
 if a.raw_state_ids:
  data,desc=compile_payload(w,tb,json.loads(a.raw_state_ids.read_text()),leafPolicy,state);assert len(data)<=a.max_symbols
  desc.update({'sourceGeneration':p['originalSourceGeneration'],'staticResourcePayloadSymbols':len(data),'payloadSHA256':sha(data),'profileGeometrySelection':'raw source root and local leaf directory only; neutral source geometry bank is separately bound'})
  (a.out/'resident-wrapper.optical-symbols.u8').write_bytes(data);(a.out/'proof.json').write_text(json.dumps(desc,indent=2));print(json.dumps(desc,indent=2));return
 sizes=[];maxleaf=0
 for start in range(0,len(ids),32):
  data,desc=compile_payload(w,tb,ids[start:start+32],leafPolicy,state);assert len(data)<=a.max_symbols;sizes.append(len(data));maxleaf=max(maxleaf,desc['leafPolicySymbols'])
 desc={'sourceGeneration':p['originalSourceGeneration'],'actualSourceRawStateCandidates':len(ids),'boundedCandidateGroups':len(sizes),'maxSymbols':max(sizes),'minSymbols':min(sizes),'meanSymbols':sum(sizes)/len(sizes),'maxLocalLeafIds':maxleaf,'sourceStaticLayersOneSymbolEach':True,'sourceWorldVisualClaim':False,'scope':'Every actual source ID covered by 32-state groups; static immutable optical source graph and per-leaf/state layer resources only, no source output geometry/selection transport.'};(a.out/'proof.json').write_text(json.dumps(desc,indent=2));print(json.dumps(desc,indent=2))
if __name__=='__main__':main()
