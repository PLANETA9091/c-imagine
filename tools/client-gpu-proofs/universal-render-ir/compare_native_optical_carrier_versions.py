#!/usr/bin/env python3
"""Compare original native source static shape/optics against actual native
target stock census, by properties/shape not names. Collision subset only
since Shulkers preserve source physical behavior. No production reservation
or actual context-dependent source lighting claim.
"""
import argparse,json,pathlib,collections,functools
from compile_optical_carrier_coverage import OPT,f64,contains_box
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('source',type=pathlib.Path);ap.add_argument('target',type=pathlib.Path);ap.add_argument('out',type=pathlib.Path);a=ap.parse_args()
 shapes={}
 for path in (a.source,a.target):
  for line in (path/'shape-bank.jsonl').open():
   r=json.loads(line)
   if 'sha256' not in r:continue
   b=tuple(tuple(f64(x)for x in box)for box in r['boxesRawDoubleBits'])
   assert shapes.setdefault(r['sha256'],b)==b
 @functools.lru_cache(maxsize=None)
 def subset(c,s):return c==s or all(contains_box(shapes[s],b)for b in shapes[c])
 def rows(path):
  return (r for line in (path/'state-shapes.jsonl').open()if (r:=json.loads(line)).get('type')=='state')
 tg=collections.defaultdict(dict);target_gaps=0;target_count=0
 for r in rows(a.target):
  target_count+=1
  if any(k not in r for k in (*OPT,'collision')) or r.get('gaps'):target_gaps+=1;continue
  if r['blockEntity'] or r['hasFluid'] or r['hasOffsetFunction']:continue
  sig=tuple(r[k]for k in OPT)
  tg[sig].setdefault(r['collision'],r)
 sg=collections.defaultdict(list);missing=0
 for r in rows(a.source):
  if r['canonical'].startswith('minecraft:'):continue
  if any(k not in r for k in (*OPT,'collision')):missing+=1;continue
  sg[(tuple(r[k]for k in OPT),r['collision'])].append(r)
 counts=collections.Counter();profiles=[]
 for (sig,coll),rs in sg.items():
  if sig[-1]or sig[-2]:cands=[]
  else:cands=[(c,t)for c,t in tg.get(sig,{}).items()if subset(c,coll)]
  cands.sort(key=lambda t:(len(shapes[t[0]])!=0,t[0]!=coll,len(shapes[t[0]]),t[1]['canonical']))
  if not cands:kind='unknown';selected=None
  else:
   c,t=cands[0];kind='exact'if c==coll else 'empty'if not shapes[c]else 'subset'
   selected={'nativeTargetStateId':t['nativeId'],'canonical':t['canonical'],'targetCollision':c,'staticOpticalMatches':True}
  counts[kind]+=len(rs)
  profiles.append({'sourceIds':[r['nativeId']for r in rs],'sourceOpticalSignature':dict(zip(OPT,sig)),'sourceCollision':coll,'classification':kind,'candidate':selected,'targetStatus':'STATIC_NATIVE_CANDIDATE_ONLY'if selected else 'UNRESOLVED'})
 rec={'scope':'Actual source 1.21.1 and stock target 26.3 static native shape/optical facts; no per-mod rules, no collision proxy removal, actual dynamic light/visual/runtime admission separate.','targetNativeStates':target_count,'targetGaps':target_gaps,'sourceModStates':sum(counts.values()),'sourceMissing':missing,'classification':dict(counts),'profiles':profiles,'shapeSubsetCache':subset.cache_info()._asdict()}
 a.out.write_text(json.dumps(rec,indent=2)+'\n');print({k:v for k,v in rec.items()if k!='profiles'})
if __name__=='__main__':main()
