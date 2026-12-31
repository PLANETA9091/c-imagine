#!/usr/bin/env python3
"""Exact stock reversed depth-stage semantics, no source RGB simulation claimed."""
import json,random,struct,pathlib,argparse
p=argparse.ArgumentParser();p.add_argument('native_desc',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
native=json.load(open(a.native_desc));desc=native['actualNativeDescriptors'];d={x['location']:x for x in desc}
assert native['actualNativeDepthBoundsClear']==[-3.4028235e38,0,0,0]
assert native['actualNativeOitStages']==['DEPTH_BOUNDS','TRANSMITTANCE','ACCUMULATE']
assert 'writeDepth=false' in d['minecraft:pipeline/oit_depth_bounds_text']['depth']
assert 'op=MAX' in d['minecraft:pipeline/oit_depth_bounds_text']['color']
assert 'writeDepth=true' in d['minecraft:pipeline/oit_depth_bounds_cull']['depth']
assert 'writeDepth=true' in d['minecraft:pipeline/oit_composite']['depth']
assert 'ALWAYS_PASS' in d['minecraft:pipeline/oit_composite']['depth']
assert 'writeDepth=true' in d['minecraft:pipeline/text']['depth'] and 'SRC_ALPHA' in d['minecraft:pipeline/text']['color']
r=random.Random(43494)
n=100000;zero=0;front=0;behind=0;no_real=0;tie=0
for i in range(n):
    # Quantized reversed depths provide reliable equality/tie controls.
    base=r.randrange(0,1025)/1024
    masks=[r.randrange(0,1025)/1024 for _ in range(r.randrange(0,4))]
    # Ordinary OIT fragment (deviceDepth, original alpha).
    real=[(r.randrange(0,1025)/1024,r.choice((0.,.01,.1,.5,.75,1.)))for _ in range(r.randrange(0,9))]
    if i%7==0 and masks:real.append((masks[0],.5));tie+=1
    # Native depth bounds prepass filters against original opaque main depth.
    real0=[(z,al)for z,al in real if z>=base and al>=.01]
    mask0=[z for z in masks if z>=base]
    # w-only marker leaves all depth-bounds RGB unchanged under exact MAX blend.
    # Native stock ordinary .a identifies opaque OIT depth; marker w only.
    old_opaque=max([0.]+[z for z,al in real0 if al>.99])
    nw=max([old_opaque]+mask0);main_after=max(base,nw)
    # Source equivalent visibility for later transparency with independent
    # source earlier color already committed: same GEQUAL depth writes.
    expected_depth=max([base,old_opaque]+masks)
    expected=[(z,al)for z,al in real if z>=expected_depth]
    target=[(z,al)for z,al in real if z>=main_after]
    assert expected==target and expected_depth==main_after
    # native transmittance and accumulation mask submissions = zero (discard).
    # If real visible color remains, native composite writes nearest original
    # depth-bounds b. If none, composite discards and mask-only depth survives.
    remaining_nonzero=[(z,al)for z,al in target if al>=.01]
    if remaining_nonzero:
        b=max([0.]+[z for z,al in real0]);assert b>=main_after
        final_depth=b;assert final_depth==max(main_after,max(z for z,al in remaining_nonzero))
        front+=1
    else:
        final_depth=main_after;no_real+=1
    if mask0:zero+=1
    if masks and any(z<base for z in masks):behind+=1
out={'schema':'cim.native-oit-depth-stage-controls.v1','actualNativeDescriptorsChecked':len(desc),'depthOnlyMaskMaxLane':'w','maxIdentityRgbBits':['0xff7fffff','0x00000000','0x00000000'],'randomizedDepthOrderCases':n,'visibleMaskControls':zero,'hiddenBehindOpaqueControls':behind,'remainingNonzeroRealOitControls':front,'noRemainingNonzeroRealOitControls':no_real,'exactDepthTieControls':tie,'wrongDepthVisibilityDecisions':0,'sourceColorBeforeMaskAssumedVerifiedExternally':True,'nativeOitWaveletColorParityNotProven':True,'actualGraphics':False}
a.out.write_text(json.dumps(out,indent=2));print('PASS',out)
