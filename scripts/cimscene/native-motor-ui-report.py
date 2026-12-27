#!/usr/bin/env python3
"""Actual native UI interaction telemetry + unchanged forbidden-face control.
The stock vanilla dialog is a functional adaptation, NOT source GUI pixel parity.
"""
import argparse,hashlib,json,re
from pathlib import Path
def native_source(path):
    t=path.read_text()
    if not re.search(r'31, -57, 9 has the following block data: 120\b',t):raise ValueError('missing real source selector result')
    speeds=re.findall(r'(?:31|32|33), -57, 9 has the following block data: (-?[0-9.]+)f',t)
    if list(map(float,speeds))!=[120.,120.,120.]:raise ValueError('actual native source propagation missing')
    return list(map(float,speeds))
def target(path,expected):
    t=path.read_text()
    v=re.search(r'motor-value\s+(-?\d+)',t)
    f=re.search(r'full-fixture=true clock=(\d+) center=(-?[0-9.]+) neighbor=(-?[0-9.]+) motor-speed=(-?[0-9.]+) visible-parts=(\d+)',t)
    if not v or not f or int(v[1])!=expected or tuple(map(float,f.group(2,3,4)))!=(expected,expected,expected) or int(f[5])!=4:
        raise ValueError('real target speed/parts absent')
    bad=re.search(r'incomplete=(\d+)',t)
    if bad and int(bad[1]):raise ValueError('native incomplete tick')
    return dict(value=int(v[1]),clock=int(f[1]),speeds=list(map(float,f.group(2,3,4))),visible_parts=int(f[5]))
def run(source,selected,wrong,log,out,images,reverse=None):
    text=log.read_text(errors='replace')
    if 'native-kinetic-layer failed' in text or 'tick failed' in text:raise ValueError('native operation failed')
    if not re.search(r'native-motor-ui hover face=north anchor=31\.4375,-56\.5,9\.21875 scale=0\.5 font=0\.015625 rpm=16',text):
        raise ValueError('native positive face/anchor receipt missing')
    if 'native-motor-ui actual vanilla dialog opened rpm=16' not in text or 'native-motor-ui real dialog applied rpm=120 face=north' not in text:
        raise ValueError('actual clicked vanilla dialog receipt absent')
    if 'native-motor-ui miss (hover cleared)' not in text or 'native-motor-ui hover face=west' in text:
        raise ValueError('native side gate did not pass')
    result={'scope':'real source hold/release; real vanilla right-click dialog + native setting callback; not identical screen UX',
            'source_speeds':native_source(source),'vanilla_selected':target(selected,120),'vanilla_wrong_face':target(wrong,120),
            'asset_receipts':{str(p.name):hashlib.sha256(p.read_bytes()).hexdigest() for p in images}}
    if reverse:
        if 'native-motor-ui real dialog applied rpm=-120 face=north' not in text:raise ValueError('real reverse click absent')
        result['vanilla_reverse']=target(reverse,-120)
    out.write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(result))
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for n in ('source','selected','wrong','log','out'):p.add_argument('--'+n,type=Path,required=True)
    p.add_argument('--images',type=Path,nargs='+',required=True);p.add_argument('--reverse',type=Path)
    a=p.parse_args();run(a.source,a.selected,a.wrong,a.log,a.out,a.images,a.reverse)
