#!/usr/bin/env python3
"""Actual source particle age/partial clock qualification and stock target
GameTime interval controls. Source and target historical fixtures stay separate."""
import argparse,collections,hashlib,json,math,pathlib,struct
sha=lambda b:hashlib.sha256(b).hexdigest()
stable=lambda x:sha(json.dumps(x,sort_keys=True,separators=(',',':')).encode())
F=lambda v:struct.unpack('<f',struct.pack('<f',v))[0]
B=lambda v:struct.unpack('<I',struct.pack('<f',v))[0]
U=lambda v:struct.unpack('<f',struct.pack('<I',v))[0]
def need(ok,msg):
    if not ok:raise ValueError(msg)
def native_uniform(full_tick,partial):return F(F(F(full_tick%24000)+F(partial))/F(24000))
def interval(game,anchor,limit=65):
    # f32 round-trip error is bounded by the native source formula with
    # conservative margin; exact source partial bits do not follow from it.
    if not 0<=game<=1 or not 1<=limit<=65:return None
    d=F(F(game*24000)-F(anchor%24000));eps=.0025
    if d < -eps:d=F(d+24000)
    if d > 24000-eps:d=F(d-24000)
    if d<eps or d>limit+eps:return None
    lo=math.floor(d-eps);hi=math.floor(d+eps)
    if lo!=hi or lo>=limit:return None
    return lo,F(d-lo)
def field(raw,n):
    a=[v for k,v in raw.items()if '.'+n+':' in k];need(len(a)==1,'native field '+n);return a[0]
def main():
    p=argparse.ArgumentParser(description=__doc__)
    for n in ('frames','rankReceipt','bridge','targetSamples','targetProof','out'):p.add_argument(n,type=pathlib.Path)
    a=p.parse_args()
    rank=json.loads(a.rankReceipt.read_bytes());bridge=json.loads(a.bridge.read_bytes())
    need(rank['sourceFrameInputSHA256']==sha(a.bridge.read_bytes()),'actual source rank/bridge identity')
    files=sorted(a.frames.glob('frame-*.json'));need([sha(p.read_bytes())for p in files]==[r['sourceFrameSHA256']for r in bridge['frames']],'exact ordered source frame receipts')
    ids={r['sourceLifetimeLocal']for r in rank['rawRecordWitnesses']};ticks=collections.defaultdict(list);draws=collections.defaultdict(list);offsets=collections.Counter();corrections=collections.Counter()
    for fp in files:
        j=json.loads(fp.read_bytes());rows={r['sourceParticleLifetimeLocal']:r for r in j['nativeParticleRows']}
        need(not any(j[x]for x in ('capped','tickDrops','eventDrops','drawDrops','sourceWorldModified')),'source dropped/modified')
        for t in j['actualNativeSourceTicks']:
            i=t['actualNativeParticleLifetimeId']
            if i not in ids:continue
            age=field(t['actualSourcePreTickRawFields'],'age');post=field(t['actualSourcePostTickRawFields'],'age')
            need(post==age+1,'native particle tick does not advance exactly once')
            a0=bridge['sourceNativeAgeZeroTickAnchors'][str(i)]
            w,c,l=t['worldGameTime'],t['actualSourceCatnipClockTicks'],t['actualSourceCatnipLevelClock']
            need(c-a0['sourceCatnipClock']==l-a0['sourceCatnipLevelClock']==age,'local clock disagrees with native age')
            need(t['actualSourcePostTickClock']=={'worldGameTime':w,'actualSourceCatnipClockTicks':c,'actualSourceCatnipLevelClock':l},'source tick crosses clocks')
            offsets[w-a0['sourceTickWorldClock']-age]+=1
            prev=ticks[i][-1]if ticks[i]else None
            if prev:
                need(age==prev[0]+1,'source native tick gap or duplicate');corrections[w-prev[1]]+=1
            else:need(age==0,'source initial age not observed')
            ticks[i].append([age,w,c,l])
        for d in j['actualNativeSourceDraws']:
            i=d['actualNativeParticleLifetimeId']
            if i not in ids or not d['actualSourceRawVertexInputs']:continue
            need(i in rows,'source draw absent from live native rows')
            age=field(rows[i]['rawTypedSourceFields'],'age');a0=bridge['sourceNativeAgeZeroTickAnchors'][str(i)]
            need(age==d['actualSourceCatnipLevelClock']-a0['sourceCatnipLevelClock']+1,'native draw age not post-tick')
            need(d['partialF32']==j['sourceClientPartialTickF32'] and 0<=U(d['partialF32'])<=1,'exact native frame partial mismatch')
            draws[i].append([j['frameOrdinal'],age,d['partialF32'],d['worldGameTime']])
    need(set(ticks)==set(draws)==ids,'native lifetime coverage')
    target=json.loads(a.targetSamples.read_bytes());proof=json.loads(a.targetProof.read_bytes());reads=target['samples']
    target_rows={};target_count=0;refused=0
    for row in reads:
        w=row['words'];need(w[0]==1128877396 and w[3]==w[11]%24000 and w[7]!=0,'target native sample ABI')
        game=U(w[1]);phase=interval(game,w[11],65)
        if phase is None:refused+=1;continue
        # Existing item fixture uses its own explicitly held source fraction,
        # not a particle epoch. Verify the exact independent arithmetic only.
        elapsed=F(F(game*24000)-F(w[11]%24000))
        if elapsed<-.0025:elapsed=F(elapsed+24000)
        if elapsed>24000-.0025:elapsed=F(elapsed-24000)
        itemphase=F(max(0,elapsed)+U(w[15]))
        need(w[4]-w[2]==math.floor(itemphase) and B(F(itemphase-math.floor(itemphase)))==w[5],'actual target shader item age/partial interval arithmetic')
        target_count+=1;target_rows[str(w[1])]=phase
    # Integer GameTime can repeat the same uniform for distinct native partials.
    # Prove this is a genuine float32 collision, not just estimated loss.
    p0=F(.5);p1=U(B(p0)+1);tick=23999
    need(B(p0)!=B(p1) and B(native_uniform(tick,p0))==B(native_uniform(tick,p1)),'float32 noninjective partial witness')
    admitted=refused_synth=0;maxerror=0.
    for anchor in (0,1,100,11999,16514,23998,23999,24000,40514,99999):
        for age in range(65):
            for part in (0.,.0001,.001,.002,.003,.01,.125,.5,.75,.99,.997,.998,.999,.9999):
                game=native_uniform(anchor+age,part);v=interval(game,anchor)
                if v is None:refused_synth+=1;continue
                need(v[0]==age and abs(v[1]-part)<=.0025,'target conservative interval false acceptance')
                maxerror=max(maxerror,abs(v[1]-part));admitted+=1
    out={'schema':'cim.native-particle-age-clock-qualification.v1','rankReceiptSHA256':sha(a.rankReceipt.read_bytes()),'sourceFrameInputSHA256':sha(a.bridge.read_bytes()),'nativeSourceLifetimes':len(ids),'nativeExactAgeTickRows':sum(map(len,ticks.values())),'nativeExactPostTickDrawPartials':sum(map(len,draws.values())),'nativeWorldMinusOriginalAgeOffsets':dict(offsets),'nativeWorldClockDeltaHistogram':dict(corrections),'sourceDrawAgeIsLocalClockElapsedPlusOne':True,'sourceWorldClockCanRewind':any(x<0 for x in corrections),'targetNativeSampleSHA256':sha(a.targetSamples.read_bytes()),'targetNativeProofSHA256':sha(a.targetProof.read_bytes()),'targetPrivateActualReadbackRowsWithinParticleHorizon':target_count,'targetPrivateReadbackRowsOutsideOrAmbiguous':refused,'targetShaderGameTimePartialIsQuantized':True,'exactPartialBitsNotRecoverableFromUniform':{'targetTick':tick,'partialBits':[B(p0),B(p1)],'sameUniformBits':B(native_uniform(tick,p0))},'syntheticExactDiscreteTickControls':admitted,'syntheticAmbiguousOrOuterRefusals':refused_synth,'maxAdmittedRoundtripPartialErrorTicks':maxerror,'sourceTargetPairedNativeEpochProven':False,'targetExactPartialAuthorityProven':False,'targetCollisionLightAuthorityProven':False,'productionActivationApproved':False,'noPerFrameSourceVisualResultsTransported':True}
    a.out.write_text(json.dumps(out,indent=2)+'\n');print(json.dumps(out))
if __name__=='__main__':main()
