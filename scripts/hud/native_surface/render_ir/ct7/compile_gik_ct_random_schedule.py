#!/usr/bin/env python3
"""Compact native ordered original CT random draw schedules, immutable source q facts.
No selected source child, tile or draw transported. True native translucent target
submission is separate from this vertex program.
"""
import argparse,json,pathlib
from compile_gik_ct_source_banks import sha,need,enc
P=pathlib.Path
FACES=['down','up','north','south','west','east']
def load(p):return json.loads(p.read_bytes())
def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('native-random-programs','selectors','out'):p.add_argument('--'+x,type=P,required=True)
 a=p.parse_args();a.out.mkdir(exist_ok=False)
 roots=load(a.native_random_programs/'source-raw-random-root-bindings.json');programs={}
 for line in (a.native_random_programs/'source-neutral-random-leaf-programs.jsonl').open():
  r=json.loads(line);programs[(r['sourceLeafIdentity'],r['sourceOriginalBehaviorClass'])]=r
 selectors={r['sourceRawState']:r for r in load(a.selectors/'source-selector-directory.json')}
 blob=bytearray();directory=[]
 for root in roots:
  raw=root['sourceRawState'];sel=selectors[raw];need(sel['operator']in (2,3) and root['sourceNativeLayerOrdinal']==3,'source actual random root owner')
  keys=root['sourceOrderedLeafProgramKeys'];need([x[0]for x in keys]==sel['sourceLocalLeafIDs'],'source random layer/ordered candidate identity')
  rows=[]
  for j,key in enumerate(keys,1):
   q=programs[tuple(key)]['sourceQMaterialBinding']
   for ordinal,m in enumerate(q):
    need(m['sourceOrdinal']==ordinal,'actual original source q ordinal')
    bucket=6 if m['sourceNativeBucket']=='unculled'else FACES.index(m['sourceNativeBucket']);face=m['sourceNominalFace']
    need(0<=face<=5 and ordinal<64,'source native original q fact')
    # Source original CTModel random behavior consumes even unmatched source
    # sprites. Context-valid and nominal horizontal are evaluated at runtime.
    rows.extend([j,bucket*8+face,ordinal])
  n=len(rows)//3;need(n==root['sourceAllCandidateQCount'] and n<=64,'source native random schedule bounded')
  # magic4, ABI1, source state 3, count1, ordered raw q records.
  data=enc(0x435253,4)+bytes([1])+enc(raw,3)+bytes([n])+bytes(rows)
  directory.append({'sourceRawState':raw,'offset':len(blob),'length':len(data),'sourceAllCandidateQCount':n,'sourceNativeLayerOrdinal':3});blob.extend(data)
 (a.out/'source-random-schedule.optical-symbols.u8').write_bytes(blob)
 (a.out/'source-random-schedule-directory.json').write_text(json.dumps(directory,separators=(',',':')))
 report={'sourceActualNativeRandomRoots':len(directory),'sourceMaximumRawScheduleSymbols':max(x['length']for x in directory),'sourceAllCandidateQFacts':sum(x['sourceAllCandidateQCount']for x in directory),'sourceNativeSelectorAndMaterialChoicesTransported':False,'sourceNativeTransparentActivation':False,'sha256':sha(blob)}
 (a.out/'proof.json').write_text(json.dumps(report,indent=2));print(report)
if __name__=='__main__':main()
