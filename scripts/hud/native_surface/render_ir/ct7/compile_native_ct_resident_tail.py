#!/usr/bin/env python3
"""CIM CIW7 original source raw resident tail assembly. Input authenticated
current CT root profile, original neutral material program bank, raw source
state halo and actual CFM3 shape relation. No selected geometry/texture data."""
import pathlib,json,hashlib,struct,sys
sha=lambda b:hashlib.sha256(b).hexdigest()
def load(p):return json.load(open(p))
def digits(x,n):
 assert 0<=x<192**n;d=bytearray(n)
 for i in range(n-1,-1,-1):d[i]=x%192;x//=192
 return d
def words(ws,n=5):return b''.join(digits(x,n)for x in ws)
def fnv(ws):
 h=0x811c9dc5
 for w in ws:h=((h^w)*0x1000193)&0xffffffff
 return h
def raw_be_record(r,page_origin,raw_states):
 assert r['sourceRawCellKnown']and r['sourceRawSimulationFieldsKnown'];pos=r['sourcePosition'];rel=[v-o for v,o in zip(pos,page_origin)];assert len(pos)==len(page_origin)==3 and all(-32<=v<32 for v in rel)
 key=((rel[0]+32)<<12)|((rel[1]+32)<<6)|(rel[2]+32);rawid=r['sourceRawNativeStatePlusOne'];assert rawid in raw_states;kind=0;flags=0;coord=[0,0,0]
 if r['sourceRawBlockEntityPresent']:
  cls=r['sourceRawBlockEntityClass'].split('.')[-1]
  if cls=='MechanicalCrafterBlockEntity':
   kind=1;flags=int(r['sourceCrafterInputPresent']and not r.get('sourceCrafterInputEmpty',True))
   if flags:coord=r['sourceCrafterFirstInputRelative']
  elif cls=='ItemVaultBlockEntity':
   kind=2;flags=int(r['sourceVaultRawControllerPresent'])
   if flags:coord=[x-y for x,y in zip(r['sourceVaultRawController'],pos)]
  elif cls=='BrassTunnelBlockEntity':kind=3;flags=int(r['sourceTunnelConnectedLeft'])|(int(r['sourceTunnelConnectedRight'])<<1)|(r['sourceTunnelRawFlapDirectionMask']<<2);assert 0<=flags<=255
  else:raise ValueError('unknown original raw source BE fact')
 assert len(coord)==3 and all(-0x800000<=v<0x800000 for v in coord)
 return [key,rawid,kind,flags,*[v+0x800000 for v in coord]]
def make(raw,rawHalo,rawMaterials,cfm3Symbols,leafProgramBase,tailBase,materialBankSHA,*,root_profiles,material_links,appearance_facts,native_run,custom_pair_facts,roof_physical_facts=None,cog_registry_facts=None,raw_be=(),page_origin=(0,0,0),sourceDefaultSeedProved,sourceParentAOProved):
 G=root_profiles;L=material_links;F=appearance_facts;R=native_run
 assert sourceDefaultSeedProved and sourceParentAOProved
 roots=load(G/'source-root-program-directory.json');p=next(x for x in roots if x['raw']==raw);abi=load(G/'proof.json').get('sourceRootProfileABI',2);assert abi in (2,3,4) and (abi>=3)==(roof_physical_facts is not None) and (abi==4)==(cog_registry_facts is not None);profile=(G/'source-root-programs.optical-symbols.u8').read_bytes();assert sha(profile)==load(G/'proof.json')['sourceRootProfileSHA256']
 binding=next(x for x in load(L/'source-root-material-bindings.json')if x['sourceRawState']==raw);assert [x[0]for x in binding['sourceLeafProgramKeys']]==p['leafIDs']
 assert p['mode']and p['recipe'] and len(cfm3Symbols)%4==0 and len(cfm3Symbols)>0 and 0<=leafProgramBase<255
 rawbits=(F/'source-raw-appearance-outline-facts.bin').read_bytes();copycat={r:(m,f,h) for r,m,f,h in struct.iter_unpack('<IBBBx',(F/'source-raw-copycat-appearance-state-map.bin').read_bytes())};casing={x['sourceRawNativeStatePlusOne']:x for l in (R/'source-current-original-casing-connectivity-registry.jsonl').open()if(x:=json.loads(l))}
 custom={r:(m,p) for r,m,p in struct.iter_unpack("<IBB",(custom_pair_facts/"source-raw-custom-pair-properties.bin").read_bytes())}
 roofPhysical=list(struct.iter_unpack("<IBB",(roof_physical_facts/"source-raw-roof-physical-facts.bin").read_bytes()))if abi>=3 else None
 cogFacts=(cog_registry_facts/"source-raw-original-cog-size-axis.u8").read_bytes()if abi==4 else None
 def facts(raw):
  assert 1<=raw<=len(rawbits)//4;b,flags,outline=struct.unpack_from('<HBB',rawbits,(raw-1)*4);m,f,h=copycat.get(raw,(0,0,0));c=casing.get(raw,{})
  base=[raw,b,flags,outline,c.get('sourceOriginalRegistryGroupId',0),c.get('sourceOriginalSideValidMask',0),m|(f<<2)|(h<<5), (custom.get(raw,(0,0))[0]<<8)|custom.get(raw,(0,0))[1]]
  if roofPhysical is not None:base.extend([roofPhysical[raw-1][0],roofPhysical[raw-1][1]|(roofPhysical[raw-1][2]<<2)])
  if cogFacts is not None:base.append(cogFacts[raw-1])
  return base
 rawStates=set(rawHalo)|{raw};mrows=[];seen=set()
 for x,y,z,r in rawMaterials:
  assert all(-32<=v<32 for v in (x,y,z));key=((x+32)<<12)|((y+32)<<6)|(z+32);assert key not in seen;seen.add(key);mrows.extend([key,r]);rawStates.add(r)
 erows=[];eseen=set()
 for r in raw_be:
  record=raw_be_record(r,page_origin,rawStates);key=record[0];assert key not in eseen;eseen.add(key);erows.extend(record)
 frows=[x for r in sorted(rawStates)for x in facts(r)];assert not erows or abi==4
 if abi==4:header=[0x434354,4,len(rawStates),len(mrows)//2,len(erows)//7,10,10+len(frows),10+len(frows)+len(mrows),10+len(frows)+len(mrows)+len(erows),0]
 else:header=[0x434354,abi,len(rawStates),len(mrows)//2,8,8+len(frows),8+len(frows)+len(mrows),0]
 fs=words(header+frows+mrows+erows,4)
 segment=profile[p['offset']:p['offset']+p['symbols']];w=segment[:p['wrapperSymbols']];ct=segment[p['wrapperSymbols']:];assert len(ct)==48
 off=tailBase;sections={}
 def add(n,b):
  nonlocal off;ret=off;sections[n]=(off,b);off+=len(b);return ret
 wb=add('source_native_neutral_WTP',w);ctb=add('source_native_CT7_root',ct);fb=add('source_native_raw_facts',fs);cfmb=add('source_native_CFM3',cfm3Symbols)
 e=[0x43495737,1,p['root'],raw,1,len(p['leafIDs']),wb,len(w),ctb,fb,len(fs)//4,cfmb,len(cfm3Symbols)//4,0xa1b1eddc,0x12a0987e,int(materialBankSHA[:8],16),int(sha(fs)[:8],16),3,0];e.append(fnv(e));eb=add('source_native_CIW7',words(e));assert off<=16000
 variant=words([leafProgramBase,raw,7,eb,100]);return sections,variant,off

if __name__=="__main__":
 import argparse
 q=argparse.ArgumentParser(description=__doc__)
 for n in ("root-profiles","material-links","appearance-facts","native-run","custom-pair-facts","raw-input","cfm3-symbols","out"):q.add_argument("--"+n,type=pathlib.Path,required=True)
 q.add_argument("--roof-physical-facts",type=pathlib.Path);q.add_argument("--cog-registry-facts",type=pathlib.Path);a=q.parse_args();x=load(a.raw_input);a.out.mkdir(exist_ok=False)
 sections,v,end=make(x["sourceRawState"],x["sourceRawHalo"],x.get("sourceRawMaterials",[]),a.cfm3_symbols.read_bytes(),x["leafProgramBase"],x["tailBase"],x["materialBankSHA"],root_profiles=a.root_profiles,material_links=a.material_links,appearance_facts=a.appearance_facts,native_run=a.native_run,custom_pair_facts=a.custom_pair_facts,roof_physical_facts=None,cog_registry_facts=None,raw_be=(),page_origin=(0,0,0),sourceDefaultSeedProved=x["sourceDefaultSeedProved"],sourceParentAOProved=x["sourceParentAOProved"])
 data=b"".join(v for _,v in sections.values());(a.out/"source-tail.optical-symbols.u8").write_bytes(data);(a.out/"source-variant.optical-symbols.u8").write_bytes(v);(a.out/"receipt.json").write_text(json.dumps({"sourceRawState":x["sourceRawState"],"sourceTailSHA256":sha(data),"sourceVariantSHA256":sha(v),"sourceTailEnd":end,"sourceSections":{k:[off,len(b)]for k,(off,b)in sections.items()}},indent=2))
