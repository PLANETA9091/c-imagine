#!/usr/bin/env python3
"""Reject fixture commands without native mining transactions. This verifies
real input/receipt behavior, not screenshot parity or every source block."""
import argparse,json,re
from pathlib import Path

def verify(src1,src2,target):
    left=src1.read_text(errors='replace');right=src2.read_text(errors='replace')
    for word in ('SOURCE_ABORT_INTACT','SOURCE_CORRECT_BROKEN','SOURCE_WRONG_SHORT_INTACT'):
        if '[Rcon] '+word not in left: raise ValueError('missing source receipt '+word)
    if '[Rcon] SOURCE_WRONG_LONG_BROKEN' not in right: raise ValueError('missing source wrong-tool completion')
    t=target.read_text(errors='replace')
    # Only genuine gameplay receipts count; RCON air-test alone cannot be proof.
    events=[]
    for line in t.splitlines():
        if '[cim-mining] START create:brass_block' in line:
            m=re.search(r'progressPerTick=([0-9.Ee-]+) harvest=(true|false)',line)
            if not m:raise ValueError('invalid native progress')
            events.append({'delta':float(m.group(1)), 'harvest':m.group(2)=='true'})
        elif '[cim-mining] ABORT create:brass_block' in line or '[cim-mining] COMPLETE create:brass_block' in line:
            if not events or 'end' in events[-1]:raise ValueError('unpaired native mining')
            m=re.search(r'ticks=(\d+) progress=([0-9.Ee-]+)',line)
            events[-1].update(end='ABORT' if 'ABORT' in line else 'COMPLETE',ticks=int(m.group(1)),progress=float(m.group(2)))
    if len(events)!=4 or [(x['harvest'],x['end']) for x in events]!=[(True,'ABORT'),(True,'COMPLETE'),(False,'ABORT'),(False,'COMPLETE')]:
        raise ValueError('expected two tool paths with release and completion')
    for x in events:
        if x['end']=='ABORT' and x['progress']>=1:raise ValueError('invalid abort')
        if x['end']=='COMPLETE':
            if x['progress']<1 or (x['ticks']-1)*x['delta']>1.00001:raise ValueError('invalid completion threshold')
    if not ('table=found yield=1 spilled=1 fallback=false' in t and 'break skipped key=create:brass_block removed=true canHarvest=false' in t):
        raise ValueError('missing actual native loot/harvest outcome')
    for n in (0,1):
        if not re.search(r'break create:brass_block.*removed=true spilled='+str(n)+r' mode=SURVIVAL',t):raise ValueError('native transaction missing')
    if '[Rcon] TARGET_VANILLA_STONE_BROKEN' not in t:raise ValueError('stock control missing')
    return {'native_source_release_correct_wrong_verified':True,'target_events':events,'target_native_loot_one_correct_zero_wrong':True,'stock_stone_control':True,'all_states_tested':False,'visual_crack_parity':False}

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('source1',type=Path);p.add_argument('source2',type=Path);p.add_argument('target',type=Path);a=p.parse_args()
    print(json.dumps(verify(a.source1,a.source2,a.target),indent=2))
