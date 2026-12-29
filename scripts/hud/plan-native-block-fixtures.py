#!/usr/bin/env python3
"""Plan and audit real source block registry coverage, not screenshot fixtures.

The source census enumerates registered block states from authentic native
registry. A planned state is never counted until the exact state is observed
in the real source world and native geometry capture records supported
layers. This does not claim complete model, dynamic layer or target parity.
"""
import argparse,json,re,pathlib,collections
STATE=re.compile(r'[a-z0-9_.-]+:[a-z0-9_./-]+(?:\[[a-z0-9_=,.-]+\])?\Z')
def rows(path):
 with path.open()as f:
  for line in f:
   if line.strip():yield json.loads(line)
def plan(census,per_page=16,all_states=False):
 registered={};states=set()
 for r in census:
  block=r['block'];declared=r['states']
  if r['actualSourceRendered']is not False or len(declared)!=r['declaredStates'] or len(set(declared))!=len(declared):raise ValueError('invalid native registry row '+block)
  if block in registered or r['defaultState']not in declared:raise ValueError('duplicate or invalid default '+block)
  if any(not STATE.fullmatch(s)or s.split('[',1)[0]!=block for s in declared):raise ValueError('invalid source state '+block)
  registered[block]=len(declared);states.update(declared if all_states else [r['defaultState']])
 pages=[];ordered=sorted(states)
 for pg,start in enumerate(range(0,len(ordered),per_page)):
  rows=[];commands=['fill 316 179 316 348 179 348 minecraft:stone','fill 316 180 316 348 185 348 minecraft:air']
  for i,state in enumerate(ordered[start:start+per_page]):
   x,y,z=320+(i%4)*8,180,320+(i//4)*8
   rows.append({'position':[x,y,z],'requestedState':state});commands.append(f'setblock {x} {y} {z} {state}')
  pages.append({'page':pg,'rows':rows,'commands':commands,'positions':';'.join(','.join(map(str,r['position']))for r in rows)})
 return {'registeredBlocks':len(registered),'registeredStates':sum(registered.values()),'requestedStates':len(ordered),'mode':'all-declared-states' if all_states else 'default-state-per-registered-block','pages':pages,'nativeGeometryVerifiedStates':0}
def audit(planned,observations):
 expected={r['requestedState'] for p in planned['pages']for r in p['rows']}
 captured=collections.defaultdict(list);unexpected=collections.Counter()
 for r in observations:
  state=r.get('sourceBlockState')
  if state not in expected:unexpected[state]+=1;continue
  layers=r.get('layers',[])+r.get('baseLayers',[])
  gaps=[r[k]for k in ('directGap','baseGap')if k in r]
  gaps += [l.get('materialOrAtlasGap',l.get('atlasGap','unresolved native atlas'))for l in layers if 'materialOrAtlasGap'in l or 'atlasGap'in l or l.get('atlasBinding',{}).get('unresolved',1)]
  complete=bool(layers)and not gaps and all(l.get('vertexCount',0)>0 and l.get('vertices')for l in layers)
  captured[state].append({'gameTime':r.get('gameTime'),'pos':r.get('pos'),'completeRawObservedLayers':complete,'gaps':gaps,'faces':sum(l.get('vertexCount',0)//4 for l in layers),'contextRecorded':bool(r.get('sourceContext'))})
 verified={s for s,obs in captured.items()if any(o['completeRawObservedLayers']for o in obs)}
 return {'requestedStates':len(expected),'observedExactStates':len(captured),'nativeRawGeometryStates':len(verified),'observedButIncomplete':sorted(captured.keys()-verified),'notObserved':sorted(expected-captured.keys()),'unexpectedStates':dict(unexpected),'nativeGeometryVerifiedStates':sorted(verified),'targetVisualVerifiedStates':0,'note':'Complete raw observed layers are not all native dynamic/instanced layers, collision parity, or target render parity.'}
def main():
 p=argparse.ArgumentParser(description=__doc__);sub=p.add_subparsers(dest='mode',required=True)
 q=sub.add_parser('plan');q.add_argument('census',type=pathlib.Path);q.add_argument('out',type=pathlib.Path);q.add_argument('--per-page',type=int,default=16);q.add_argument('--all-states',action='store_true')
 q=sub.add_parser('audit');q.add_argument('plan',type=pathlib.Path);q.add_argument('observations',type=pathlib.Path,nargs='+');q.add_argument('--out',type=pathlib.Path,required=True)
 a=p.parse_args()
 if a.mode=='plan':
  if not 1<=a.per_page<=16:raise ValueError('bounded fixture 1..16 positions')
  r=plan(rows(a.census),a.per_page,a.all_states)
 else:r=audit(json.loads(a.plan.read_text()),(r for f in a.observations for r in rows(f)))
 a.out.write_text(json.dumps(r,indent=2));print({k:v for k,v in r.items()if not isinstance(v,(list,dict))})
if __name__=='__main__':main()
