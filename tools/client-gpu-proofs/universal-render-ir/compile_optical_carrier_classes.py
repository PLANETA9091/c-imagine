#!/usr/bin/env python3
"""Generic original native optical/physical shape equivalence classes.
Source 1.21.1 static census only, actual target 26.3 certification required.
No collision proxy or owner server modification; exact shapes not block names.
"""
import argparse,json,pathlib,collections,hashlib
KEYS=('collision','occlusion','occlusion_down','occlusion_up','occlusion_north','occlusion_south','occlusion_west','occlusion_east','canOcclude','useShapeForLightOcclusion','lightEmission','fullCollision','shadeBrightnessBits','lightBlock','propagatesSkylight','hasFluid','hasOffsetFunction')
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('source',type=pathlib.Path);ap.add_argument('out',type=pathlib.Path);a=ap.parse_args()
 profiles=collections.defaultdict(list);refused=[]
 for line in (a.source/'state-shapes.jsonl').open():
  r=json.loads(line)
  if r['type']!='state':continue
  if any(k not in r for k in KEYS):refused.append({'nativeId':r['nativeId'],'canonical':r['canonical'],'reason':'missing native static fact'});continue
  profiles[tuple(r[k]for k in KEYS)].append((r['nativeId'],r['canonical'],r['blockEntity']))
 total=sum(len(v)for v in profiles.values());rows=[];matched=unmatched=vanilla=0
 for key,states in profiles.items():
  van=[r for r in states if r[1].startswith('minecraft:') and not r[2]]
  mod=[r for r in states if not r[1].startswith('minecraft:')]
  vanilla+=sum(r[1].startswith('minecraft:')for r in states)
  if not mod:continue
  eligible=not key[-1] and not key[-2] # source fluid/offset require separate world handling
  if van and eligible:matched+=len(mod)
  else:unmatched+=len(mod)
  h=hashlib.sha256(json.dumps(key,separators=(',',':')).encode()).hexdigest()
  rows.append({'profile':h,'native_static_signature':dict(zip(KEYS,key)),'source_mod_states':len(mod),'native_mod_ids':[r[0]for r in mod],
   'source_vanilla_candidate_count':len(van),'source_vanilla_candidates':[r[1]for r in van[:8]],'candidate_target_status':'UNVERIFIED target version and runtime at actual scene position' if van and eligible else 'REFUSED no suitable source vanilla static equivalent or fluid/offset dependency'})
 rec={'scope':'Actual source static source-version shape/optical class grouping; target physical state equivalence NOT yet certified, dynamic source world context still needed, no collision changes.','source_states_with_facts':total,'source_static_profile_classes':len(profiles),'source_mod_profile_classes':len(rows),'source_vanilla_states':vanilla,'source_mod_states_with_vanilla_static_candidate':matched,'source_mod_states_without_static_candidate':unmatched,'source_missing_fact_states':len(refused),'profiles':rows,'refusals':refused}
 a.out.write_text(json.dumps(rec,indent=2)+'\n');print({k:v for k,v in rec.items()if k not in ('profiles','refusals')})
if __name__=='__main__':main()
