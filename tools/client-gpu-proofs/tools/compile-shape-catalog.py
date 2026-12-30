#!/usr/bin/env python3
"""Lossless native source base shape/default feedback catalog with explicit context limits."""
import collections,hashlib,json,struct
from pathlib import Path
import argparse
arg=argparse.ArgumentParser();arg.add_argument('run',type=Path);arg.add_argument('--registry-sha256',required=True);args=arg.parse_args();w=args.run.resolve()
BASE=192
out=w/'compact-catalog';out.mkdir(exist_ok=True)
def ds(x,n):
    if not 0<=x<BASE**n:raise ValueError((x,n))
    a=bytearray(n)
    for i in range(n-1,-1,-1):a[i]=x%BASE;x//=BASE
    return bytes(a)
def ud(a):
    x=0
    for b in a:
        if b>=BASE:raise ValueError('bad symbol')
        x=x*BASE+b
    return x
def wid(x):return x&0xffffffffffffffff
shape_rows=sorted([json.loads(l) for l in (w/'shape-bank.jsonl').open()],key=lambda x:x['sha256'])
shape_ids={x['sha256']:i+1 for i,x in enumerate(shape_rows)}
coords=sorted({wid(v) for x in shape_rows for b in x['boxesRawDoubleBits'] for v in b})
ci={v:i for i,v in enumerate(coords)}
cd=1 if len(coords)<=BASE else 2 if len(coords)<=BASE**2 else 3
shape_index=[];bank=bytearray();checks=0
for x in shape_rows:
    start=len(bank)
    for b in x['boxesRawDoubleBits']:
        for v in b:bank.extend(ds(ci[wid(v)],cd))
    shape_index.append(dict(id=shape_ids[x['sha256']],sha256=x['sha256'],offset=start,boxCount=len(x['boxesRawDoubleBits'])))
    for i,b in enumerate(x['boxesRawDoubleBits']):
        for j,v in enumerate(b):
            off=start+cd*(i*6+j);assert coords[ud(bank[off:off+cd])]==wid(v);checks+=1
# Exact numeric palette transported as 9 symbols/unsigned64, no coordinate quantization.
assert BASE**9>2**64
coord_symbols=b''.join(ds(v,9) for v in coords)
for i,v in enumerate(coords):assert ud(coord_symbols[i*9:i*9+9])==v;checks+=1
sound_ids={};sound_rows=[];profiles={};profile_rows=[];state_mapping=[]
shape_keys=['outline','collision','interaction','visual','occlusion']+['occlusion_'+d for d in ['down','up','north','south','west','east']]
value_keys=['air','blockEntity','hasFluid','hasOffsetFunction','canOcclude','useShapeForLightOcclusion','lightEmission','requiresCorrectTool','fullCollision','destroySpeedBits','shadeBrightnessBits','lightBlock','propagatesSkylight']
with (w/'state-shapes.jsonl').open() as fp:
    for l in fp:
        r=json.loads(l)
        if r['type']!='state':continue
        s=r['sound'];key=json.dumps(s,sort_keys=True,separators=(',',':'))
        if key not in sound_ids:sound_ids[key]=len(sound_rows)+1;sound_rows.append(s)
        a={k:shape_ids[r[k]] if k in r else None for k in shape_keys}
        v={k:r.get(k) for k in value_keys}
        # Preserve actual config-dependent missing fields. Null is not zero/default.
        profile=dict(shapes=a,values=v,soundProfile=sound_ids[key],gapFields=sorted(r.get('gaps',{})))
        canonical=json.dumps(profile,sort_keys=True,separators=(',',':'))
        if canonical not in profiles:profiles[canonical]=len(profile_rows)+1;profile_rows.append(profile)
        state_mapping.append((r['nativeId'],profiles[canonical]))
assert len(state_mapping)==json.loads((w/'complete.json').read_text())['observed'] and [r[0] for r in state_mapping]==list(range(len(state_mapping)))
pd=1 if len(profile_rows)<BASE else 2 if len(profile_rows)<BASE**2 else 3
mapping=b''.join(ds(i,pd) for _,i in state_mapping)
for i,(_,p) in enumerate(state_mapping):assert ud(mapping[i*pd:i*pd+pd])==p;checks+=1
(out/'coordinates.symbols').write_bytes(coord_symbols)
(out/'shape-boxes.symbols').write_bytes(bank)
(out/'shape-index.json').write_text(json.dumps(shape_index,separators=(',',':')))
(out/'state-profile-map.symbols').write_bytes(mapping)
(out/'profiles.json').write_text(json.dumps(profile_rows,separators=(',',':'),sort_keys=True))
(out/'sound-profiles.json').write_text(json.dumps(sound_rows,separators=(',',':'),sort_keys=True))
proof=dict(sourceRegistrySHA256=args.registry_sha256,
    nativeStates=len(state_mapping),uniqueShapes=len(shape_rows),uniqueCoordinateValues=len(coords),coordinateDigits=cd,shapeBoxesTotal=sum(x['boxCount'] for x in shape_index),maxBoxesPerShape=max(x['boxCount'] for x in shape_index),uniqueStateProfiles=len(profile_rows),stateProfileDigits=pd,uniqueDefaultSoundProfiles=len(sound_rows),soundBreakNamespaces=dict(collections.Counter(x['break'].split(':')[0] for x in sound_rows)),exactChecks=checks,
    context='Actual native source state EmptyBlockGetter at ZERO + empty CollisionContext; default source sound type, not dynamic world override. Unknown config hardness explicit, no runtime collision or mining equivalence claim.')
(out/'proof.json').write_text(json.dumps(proof,indent=2,sort_keys=True)+'\n')
print(json.dumps(proof,indent=2))
