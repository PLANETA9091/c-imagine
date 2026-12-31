#!/usr/bin/env python3
"""Actual original-source optical carrier candidates with no extra collision.
Shulker proxies remain responsible for source collision not supplied by an
underlying native state. Candidate collision must be an exact subset of
source collision; dynamic context and target native-version qualification
remain mandatory. This does not reserve any state or modify a world.
"""
import argparse,json,pathlib,collections,struct,functools,hashlib
from compile_optical_carrier_classes import KEYS
OPT=tuple(k for k in KEYS if k not in ('collision','fullCollision'))
def f64(u):return struct.unpack('<d',struct.pack('<Q',u&0xffffffffffffffff))[0]
def contains_box(cover,box):
 if not cover:return False
 # Exact coordinate partition of the candidate interval by original source
 # bounding-box edges. Every nonzero cell must be covered by at least one.
 relevant=[b for b in cover if all(b[i+3]>box[i] and b[i]<box[i+3]for i in range(3))]
 axes=[sorted({box[i],box[i+3],*[max(box[i],min(box[i+3],b[j]))for b in relevant for j in (i,i+3)]})for i in range(3)]
 for x,X in zip(axes[0],axes[0][1:]):
  for y,Y in zip(axes[1],axes[1][1:]):
   for z,Z in zip(axes[2],axes[2][1:]):
    if not any(b[0]<=x and b[3]>=X and b[1]<=y and b[4]>=Y and b[2]<=z and b[5]>=Z for b in relevant):return False
 return True
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('source',type=pathlib.Path);ap.add_argument('out',type=pathlib.Path);a=ap.parse_args()
 shapes={r['sha256']:tuple(tuple(f64(x)for x in b)for b in r['boxesRawDoubleBits'])for line in (a.source/'shape-bank.jsonl').open()if 'sha256' in (r:=json.loads(line))}
 @functools.lru_cache(maxsize=None)
 def subset(c,s):
  assert c in shapes and s in shapes
  return c==s or all(contains_box(shapes[s],b)for b in shapes[c])
 groups=collections.defaultdict(list);missing=0
 for line in (a.source/'state-shapes.jsonl').open():
  r=json.loads(line)
  if r['type']!='state':continue
  if any(k not in r for k in KEYS):missing+=1;continue
  groups[tuple(r[k]for k in OPT)].append(r)
 rows=[];cnt=collections.Counter()
 for key,states in groups.items():
  van=[r for r in states if r['canonical'].startswith('minecraft:') and not r['blockEntity'] and not r['hasFluid'] and not r['hasOffsetFunction']]
  mod=[r for r in states if not r['canonical'].startswith('minecraft:')]
  if not mod:continue
  vanilla_byshape={}
  for v in van:
   # retain one original vanilla identity representative per collision shape
   vanilla_byshape.setdefault(v['collision'],v['canonical'])
  for coll,rs in __import__('itertools').groupby(sorted(mod,key=lambda r:r['collision']),key=lambda r:r['collision']):
   rs=list(rs);n=len(rs);reason=None
   if key[-1] or key[-2]:reason='source fluid/offset requires context qualification';candidates=[]
   else:
    candidates=[(v,c)for c,v in vanilla_byshape.items()if subset(c,coll)]
    candidates.sort(key=lambda t:(len(shapes[t[1]])!=0,t[1]!=coll,len(shapes[t[1]]),t[0]))
    if not candidates:reason='no source-vanilla optical-equivalent collision subset'
   if not candidates:cnt['unmatched']+=n;kind='unsupported'
   elif candidates[0][1]==coll:cnt['exact_collision']+=n;kind='exact'
   elif not shapes[candidates[0][1]]:cnt['no_proxy_collision']+=n;kind='empty'
   else:cnt['subset_collision']+=n;kind='subset'
   rows.append({'source_mod_state_count':n,'source_ids':[r['nativeId']for r in rs],'sourceOpticalSignature':dict(zip(OPT,key)),'sourceCollision':coll,'sourceVanillaCandidate':candidates[0][0]if candidates else None,'candidateCollision':candidates[0][1]if candidates else None,'classification':kind,'reason':reason,'target_status':'UNVERIFIED'})
 result={'scope':'Static exact source-version native optical signatures and collision-subset proof; target-version actual native check pending. Shulkers stay.','source_mod_states':sum(cnt.values()),'classification':dict(cnt),'missing_source_facts':missing,'shape_subset_cache':subset.cache_info()._asdict(),'profiles':rows}
 a.out.write_text(json.dumps(result,indent=2)+'\n');print({k:v for k,v in result.items()if k!='profiles'})
if __name__=='__main__':main()
