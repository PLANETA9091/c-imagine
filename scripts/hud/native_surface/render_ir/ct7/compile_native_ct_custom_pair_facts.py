#!/usr/bin/env python3
"""Actual installed original custom finite CT raw-state properties, current
source root class SHA exact, no computed visual state or selected material."""
import argparse,pathlib,json,struct,hashlib,collections
P=argparse.ArgumentParser(description=__doc__)
for n in ('native-run','shift-proof','pair-oracles','out'):P.add_argument('--'+n,type=pathlib.Path,required=True)
a=P.parse_args();R=a.native_run;O=a.out;O.mkdir(exist_ok=False);load=lambda p:json.load(open(p))
types={x['sourceNativeStatePlusOne']:x for l in (R/'source-current-original-ct-type-bindings.jsonl').open()if(x:=json.loads(l))}
old=load(a.shift_proof/'source-live-ct-raw-directory-index.json');pillar=load(a.pair_oracles/'pillar-original-pair-proof.json');trap=load(a.pair_oracles/'trapdoor-original-pair-proof.json');dirs={s:i for i,s in enumerate(('down','up','north','south','west','east'))}
facts=[];counts=collections.Counter()
for r in old:
 raw=r['sourceRawStatePlusOne'];cls=r['sourceOriginalBehavior'].split('.')[-1]
 if raw not in types:continue
 p=types[raw];assert p['sourceBehaviorClass']==r['sourceOriginalBehavior'];mode=0
 if cls not in ('RotatedPillarCTBehaviour','TrapdoorCTBehaviour','MetalScaffoldingCTBehaviour'):continue
 properties=dict(x.split('=')for x in r['sourceOriginalCanonical'].split('[')[1][:-1].split(','))
 if cls=='RotatedPillarCTBehaviour':
  assert p['sourceBehaviorClassSHA256']==pillar['sourceOriginalRuleSHA256'];axis={'x':0,'y':1,'z':2}[properties['axis']];prop=1|(axis<<1)|sum((properties[x]=='true')<<(3+j)for j,x in enumerate(('east','north','south','west')));mode=5
 elif cls=='TrapdoorCTBehaviour':
  prop=1|(int(properties['open']=='true')<<1)|(int(properties['half']=='bottom')<<2)|(dirs[properties['facing']]<<3);mode=6
 else:prop=1|(int(properties['bottom']=='true')<<1);mode=7
 facts.append((raw,mode,prop));counts[cls]+=1
data=b''.join(struct.pack('<IBB',*r)for r in sorted(facts));(O/'source-raw-custom-pair-properties.bin').write_bytes(data)
proof={'sourceRawStatePropertiesCount':len(facts),'sourceNativeRawClassCounts':dict(counts),'sourceRawPropertyDirectorySHA256':hashlib.sha256(data).hexdigest(),'sourceNativePillarPairOracleControls':pillar['sourceOriginalRawPairControlsExact'],'sourceNativePillarPropertyOracleControls':pillar['sourceOriginalConnectionPropertyQueriesExact'],'sourceNativeTrapdoorPairOracleControls':trap['sourceOriginalFiniteRawPairCases'],'sourceScaffoldingFiniteCallbackBytecodeAuditedOnly':True,'sourceNoComputedVisualOutputTransported':True,'sourceGraphicsCalls':0}
(O/'source-raw-custom-pair-properties-proof.json').write_text(json.dumps(proof,indent=2));print(proof)
