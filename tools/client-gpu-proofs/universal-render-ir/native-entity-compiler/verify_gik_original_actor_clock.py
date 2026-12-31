#!/usr/bin/env python3
"""Original source real scalar partial-slot witness + independent synthetic bounded clock controls.
No live source→target clock authority, no actual target or owner claims.
"""
import argparse,pathlib,json,math,struct,random,collections,hashlib
p=argparse.ArgumentParser();p.add_argument('source',type=pathlib.Path);p.add_argument('scalarbank',type=pathlib.Path);p.add_argument('objectbank',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
def f32(x):return struct.unpack('<f',struct.pack('<f',x))[0]
def fbits(x):return struct.unpack('<I',struct.pack('<f',x))[0]
def source_f(b):return struct.unpack('<f',struct.pack('<I',b))[0]
r=json.loads((a.objectbank/'receipt.json').read_bytes());orig=json.loads((a.source/'actual-source-entity-frames.json').read_bytes());source={ (x['sourceUUID'],x['sourceFrame']):x for x in orig};scalar=json.loads((a.scalarbank/'entity-renderer-scalar-program-bank.json').read_bytes())['programs'];slots=[];seq=collections.defaultdict(list)
for i in r['frames']:
 o=source[(i['sourceUUID'],i['sourceFrame'])];native=scalar[o['actualNativeRendererClass']];idx=[n for n,x in enumerate(native['nativeRawInputSchema'])if x==['partial','F']];assert len(idx)==1;slot=idx[0];b=(a.objectbank/i['rawStateAndEnvironment']['file']).read_bytes();assert hashlib.sha256(b).hexdigest()==i['rawStateAndEnvironment']['sha256'];w=list(struct.unpack('<118I',b));assert slot<w[38] and w[3]==w[39+slot]==o['sourcePartialBits'] and w[:3]==[o['sourceClientAge'],o['sourceClientGameTime'],o['actualSourceLocalPlayerTickCount']];seq[i['sourceUUID']].append(w[:4]);slots.append({'sourceUUID':i['sourceUUID'],'sourceFrame':i['sourceFrame'],'actualNativeScalarOwner':native['sourceOwner'],'actualScalarSHA256':native['sha256'],'sourceRawPartialSlot':slot,'sourceHeldPartialBits':w[3],'sourceLocalTick':w[2],'sourceActorAge':w[0],'sourceGameTime':w[1],'targetClockAnchor':'UNBOUND'})
trans=0
for _,xs in seq.items():
 for x,y in zip(xs,xs[1:]):assert y[0]-x[0]==y[1]-x[1]==y[2]-x[2];trans+=1
# Synthetic controls separate from actual source records. Native target clock
# formula tested previously; this proves same-tick refusal on quantization.
rng=random.Random(90091);n=100000;admit=0;refused=0;maxerr=0
for i in range(n):
 anchor=rng.randrange(24000);dt=rng.uniform(-.02,1.02);real=(anchor+dt)%24000;game=f32(f32(real)/f32(24000));delta=f32(f32(game*24000)-anchor);eps=.0025
 if delta < -eps:delta=f32(delta+24000)
 if delta > 24000-eps:delta=f32(delta-24000)
 if delta < -eps or delta>1+eps:refused+=1;continue
 p=max(0,delta);lo=math.floor(max(0,p-eps));hi=math.floor(p+eps)
 if lo!=0 or hi!=0 or p>=1 or p<eps:refused+=1;continue
 # The source partial interval must prove elapsed time is nonnegative.
 assert 0<=dt<1;err=abs(p-dt);assert err<=eps+1e-8;maxerr=max(maxerr,err);admit+=1
out={'scope':'Actual original source native partial argument + synthetic target clock arithmetic independent control; no actual source-target clock authority','actualSourceScalarPartialSlots':slots,'actualConsecutiveActorClockTransitions':trans,'syntheticClockControls':n,'syntheticAdmittedSameSourceTick':admit,'syntheticRefusedOrOuterAnchorRequired':refused,'admittedMaxFractionErrorTicks':maxerr,'sourceContinuousAuthorityAdmitted':False,'targetAnchorRequiresActualNativeProtocolWitness':True};a.out.write_text(json.dumps(out,indent=2));print(json.dumps({k:v for k,v in out.items()if k!='actualSourceScalarPartialSlots'},indent=2))
