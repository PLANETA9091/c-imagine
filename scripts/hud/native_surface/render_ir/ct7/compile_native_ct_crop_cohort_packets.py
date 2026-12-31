#!/usr/bin/env python3
"""One stable source map slot per actual original root; delta only affected raw
halo/material pages in a revision-matched cohort bundle. A removed raw root
may hide its carrier; other root carriers/map IDs stay resident. No source
selected face/texture data is transported, and target atomic presentation is
not claimed until an actual native client witness."""
import argparse,json
from pathlib import Path
from compile_gik_native_palette_texture import transcode,load,sha
from compile_raw_cohort_map_patches import build_bundle
P=Path

def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('source-proof','casing-pages','crop-pages','old-palette','rank-palette','out'):p.add_argument('--'+x,type=P,required=True)
 a=p.parse_args();a.out.mkdir(exist_ok=False);source=load(a.source_proof);old=load(a.old_palette);rank=load(a.rank_palette);roots={}
 for bank in (a.casing_pages,a.crop_pages):
  for r in load(bank/'receipt.json')['rootResults']:
   k=tuple(r['root']);assert k not in roots;roots[k]=(bank,r)
 expected={tuple(p)for p in source['rawCohortPlan'][0]['stableRootPositions']};assert set(roots)==expected;slots={root:i+1 for i,root in enumerate(sorted(roots))};mutable={k:r['mutableRanges']for k,(_,r)in roots.items()};prev=None;presence={};phases=[]
 for phase in source['rawCohortPlan']:
  name=phase['phase'];affected=set(map(tuple,phase['affectedRoots']));current={};lifecycle=[];rows=[]
  for root,(bank,r)in sorted(roots.items()):
   row=next(x for x in r['phases']if x['phase']==name);native=(bank/row['nativeMapFile']).read_bytes();assert sha(native)==row['sha256'];b=transcode(native,old,rank);present=row.get('rootPresent',True)
   if prev is not None and root not in affected:
    # Unchanged root dependency facts: preserve the already resident map,
    # including its own older local source revision metadata. No visual or
    # neighboring carrier update is emitted merely due to global revision.
    b=prev[root][1];assert presence[root]==present
   if presence.get(root)!=present:lifecycle.append({'root':root,'stableMapSlot':slots[root],'present':present,'sourceRawRootPresenceOnly':True})
   presence[root]=present;current[root]=(slots[root],b);fn=f'{name}-root-{slots[root]:02}.map';(a.out/fn).write_bytes(b);rows.append({'root':root,'stableMapSlot':slots[root],'nativeMapFile':fn,'sha256':sha(b),'sourceRawRootPresent':present})
  bundle=None
  if prev is not None:
   bundle=build_bundle(prev,current,phase,mutable);pk=[]
   for i,x in enumerate(bundle['packets']):
    raw=x.pop('payload');f=f'{name}-patch-{i:03}.bin';(a.out/f).write_bytes(raw);x['payloadFile']=f;x['payloadBytes']=len(raw);pk.append(x)
   bundle['packets']=pk;bundle['totalPayloadBytes']=sum(x['payloadBytes']for x in pk)
  phases.append({'phase':name,'revision':phase['revision'],'sourceRawFactDigest':phase['rawFactDigest'],'rootPages':rows,'carrierLifecycle':lifecycle,'nativeMapPacketBundle':bundle});prev=current
 receipt={'schema':'cim.native-ct-crop-source-cohort-rank-packets.v1','sourceRegistrySha256':source['sourceRegistrySha256'],'sourceRootCount':len(roots),'sourceStableMapSlots':len(slots),'sourceImmutableResourcePackReloadRequired':False,'sourceSelectedWorldOutputsTransported':False,'targetAtomicPresentationProven':False,'phases':phases};(a.out/'receipt.json').write_text(json.dumps(receipt,indent=2));print(json.dumps({'roots':len(roots),'phases':[(r['phase'],len(r['nativeMapPacketBundle']['packets'])if r['nativeMapPacketBundle']else 0,r['nativeMapPacketBundle']['totalPayloadBytes']if r['nativeMapPacketBundle']else 0,len(r['carrierLifecycle']))for r in phases]}))
if __name__=='__main__':main()
