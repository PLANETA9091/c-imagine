#!/usr/bin/env python3
"""Bind remaining native raw CT predicate operation properties from actual
source registry rows. Source dynamic BE facts are a separate raw sideband."""
import argparse,pathlib,json,struct,hashlib,collections
P=argparse.ArgumentParser(description=__doc__)
for n in ('native-run','shift-proof','pair-oracles','cog-registry','previous-custom-pair-facts','out'):P.add_argument('--'+n,type=pathlib.Path,required=True)
a=P.parse_args();a.out.mkdir(exist_ok=False);load=lambda p:json.load(open(p))
types={x['sourceNativeStatePlusOne']:x for l in (a.native_run/'source-current-original-ct-type-bindings.jsonl').open()if(x:=json.loads(l))}
old=load(a.shift_proof/'source-live-ct-raw-directory-index.json');oracles={r['sourceOriginalClass'].replace('/','.'):r for r in load(a.pair_oracles/'cog-chassis-original-pair-proof.json')['sourceOriginalPairOracles']};cogs=load(a.cog_registry/'proof.json')['sourceOriginalRegisteredConstructorSizeByBlock'];base=list(struct.iter_unpack('<IBB',(a.previous_custom_pair_facts/'source-raw-custom-pair-properties.bin').read_bytes()));facts=list(base);counts=collections.Counter();dirs={s:i for i,s in enumerate(('down','up','north','south','west','east'))}
for r in old:
 raw=r['sourceRawStatePlusOne'];cls=r['sourceOriginalBehavior'].split('.')[-1]
 if raw not in types:continue
 if cls not in ('EncasedCogCTBehaviour','LinearChassisBlock$ChassisCTBehaviour','CrafterCTBehaviour','ItemVaultCTBehaviour','BrassTunnelCTBehaviour'):continue
 assert r['sourceOriginalBehavior']==types[raw]['sourceBehaviorClass']
 if cls in ('EncasedCogCTBehaviour','LinearChassisBlock$ChassisCTBehaviour'):assert types[raw]['sourceBehaviorClassSHA256']==oracles[r['sourceOriginalBehavior']]['sourceOriginalClassSHA256']
 name,p=r['sourceOriginalCanonical'].split('[');props=dict(x.split('=')for x in p[:-1].split(','))
 if cls=='EncasedCogCTBehaviour':mode=9;prop=1|({'x':0,'y':1,'z':2}[props['axis']]<<1)|(int(cogs[name])<<3)
 elif cls.endswith('ChassisCTBehaviour'):mode=10;prop=1|({'x':0,'y':1,'z':2}[props['axis']]<<1)
 elif cls=='CrafterCTBehaviour':mode=11;prop=1|(dirs[props['facing']]<<1)
 elif cls=='ItemVaultCTBehaviour':mode=12;prop=1
 else:mode=13;prop=1|({'x':0,'y':1,'z':2}[props['axis']]<<1)
 facts.append((raw,mode,prop));counts[cls]+=1
assert len(set(x[0]for x in facts))==len(facts)
data=b''.join(struct.pack('<IBB',*r)for r in sorted(facts));(a.out/'source-raw-custom-pair-properties.bin').write_bytes(data)
proof={'sourceRawStatePropertiesCount':len(facts),'sourceNativeNewRawClassCounts':dict(counts),'sourceRawPropertyDirectorySHA256':hashlib.sha256(data).hexdigest(),'sourceNativeRawPairCallbacksExact':sum(v['sourceOriginalRawPairControlsExact']for v in oracles.values()),'sourceNativeDynamicBEActualCapturePending':True,'sourceNoComputedVisualOutputTransported':True};(a.out/'proof.json').write_text(json.dumps(proof,indent=2));print(proof)
