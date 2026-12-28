#!/usr/bin/env python3
"""Independent source-receipt check of actual native destroy() particle instances.
No screenshot matching, and no assertion of identical random target trajectories."""
import argparse
import collections
import json
import math
from pathlib import Path

def verify(path):
    events=[]
    current=None
    for raw in path.read_text().splitlines():
        row=json.loads(raw)
        kind=row['type']
        if kind=='begin':
            if current is not None: raise ValueError('nested native break')
            current=dict(state=row['state'],pos=row['pos'],boxes=row['boxes'],particles=[])
        elif kind=='particle':
            if current is None: raise ValueError('orphan instance')
            current['particles'].append(row)
        elif kind=='end':
            if current is None or row['count']!=len(current['particles']): raise ValueError('native receipt count')
            x,y,z=current['pos']
            expected=[]
            for a,b,c,A,B,C in current['boxes']:
                w,h,d=map(lambda delta:min(delta,1),(A-a,B-b,C-c))
                n,m,k=map(lambda extent:max(2,math.ceil(extent/.25)),(w,h,d))
                expected.extend((x+a+(i+.5)/n*w,y+b+(j+.5)/m*h,z+c+(l+.5)/k*d) for i in range(n) for j in range(m) for l in range(k))
            actual=current.pop('particles')
            canonical=lambda xyz:tuple(round(v,9) for v in xyz)
            if collections.Counter(map(canonical,expected))!=collections.Counter(canonical([p['x'],p['y'],p['z']]) for p in actual):
                raise ValueError('actual native geometry mismatch')
            for p in actual:
                speed=math.sqrt(p['xd']**2+(p['yd']-.1)**2+p['zd']**2)
                if not .0599999<=speed<=.1800001 or p['gravity']!=1 or not math.isclose(p['friction'],.98,abs_tol=1e-6) or not 4<=p['lifetime']<=40 or not .05-1e-6<=p['quadSize']<=.1+1e-6 or not 0<=p['uo']<3 or not 0<=p['vo']<3:
                    raise ValueError('actual source physical or texture envelope differs')
            current.update(count=len(actual),source_color_values=sorted({tuple(p[k] for k in ('rCol','gCol','bCol')) for p in actual}),source_lifetime_range=[min(p['lifetime'] for p in actual),max(p['lifetime'] for p in actual)])
            events.append(current);current=None
        else: raise ValueError(f'native receipt gap: {row}')
    if current is not None or not events: raise ValueError('incomplete/empty receipt')
    return {'native_geometry_verified':True,'native_count':sum(e['count'] for e in events),'events':events,'target_visual_parity':False}

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('receipt',type=Path)
    print(json.dumps(verify(p.parse_args().receipt),indent=2))
