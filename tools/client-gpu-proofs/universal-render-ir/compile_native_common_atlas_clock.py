#!/usr/bin/env python3
"""Recover independent actual original native atlas local clock deltas from
all actual source texture ticker states jointly, not source worldGameTime.
Source native ticker phase offset per immutable original sprite generation;
common raw clock anchor, no per-sprite per-render final frames.
"""
import argparse,pathlib,json,hashlib,collections
sha=lambda x:hashlib.sha256(x).hexdigest()
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('capture',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 files=sorted(a.capture.glob('frame-*.json'));assert len(files)>1;original=[];sourceHashes=[]
 for f in files:
  x=json.loads(f.read_text());assert not x['sourceWorldModified'];sourceHashes.append(sha(f.read_bytes()));rows={}
  for r in x['actualSourceRows']:
   assert 'refusal'not in r;seq=r['sourceNativeSequence'];pos=r['sourceFramePosition'];phase=sum(q['time']for q in seq[:pos])+r['sourceSubFrame'];cycle=sum(q['time']for q in seq);assert 0<=phase<cycle;rows[r['sourceSprite']]=(phase,cycle,r['sourceOriginalSheetSha256'])
  original.append((x['sourceWorldGameTime'],rows))
 first=original[0][1];prior=first;age=0;epochs=[];controls=0;worldCorrections=0
 for j,(world,current)in enumerate(original):
  assert current.keys()==first.keys() and all(current[k][1:]==first[k][1:]for k in current)
  if j==0:delta=0;worldDelta=None
  else:
   possible=[d for d in range(401)if all((p-prior[k][0])%cycle==d%cycle for k,(p,cycle,_)in current.items())];assert len(possible)==1,'native source local clock interval is ambiguous';delta=possible[0];age+=delta;worldDelta=world-original[j-1][0];worldCorrections+=worldDelta!=delta
  for k,(phase,cycle,_)in current.items():assert (first[k][0]+age)%cycle==phase;controls+=1
  epochs.append({'capturedSourceTick':world,'sourceWorldTickDelta':worldDelta,'originalLocalTickerAdvance':delta,'commonSourceRelativeLocalTicks':age,'worldClockDiscontinuity':j>0 and worldDelta!=delta});prior=current
 (a.out/'source-phase-offsets.json').write_text(json.dumps({k:{'phaseAtAnchor':v[0],'cycleTicks':v[1],'originalSourceSheetSHA256':v[2]}for k,v in sorted(first.items())},indent=2));proof={'scope':'All actual original source native texture tickers share independently reconstructed raw relative local clock; world state sync jumps not ticker time. Original source phase offsets are source generation-bound, live target raw clock anchor/re-anchor separate.','sourceActualNativeSprites':len(first),'actualSourceTickerSnapshots':len(original),'actualSourceNativePhaseControlsExact':controls,'worldClockDiscontinuitiesObserved':worldCorrections,'uniqueSourceLocalAdvanceSearchBound':400,'sourceRawTickerSnapshotSHA256':sourceHashes,'actualSourceRelativeClockTrace':epochs};(a.out/'proof.json').write_text(json.dumps(proof,indent=2));print(json.dumps(proof,indent=2))
if __name__=='__main__':main()
