#!/usr/bin/env python3
"""Verify true original source GPU readback files/dimensions and actual recorded native particle draw associations. No synthesized target reference or pixel-parity claim."""
import argparse,hashlib,json
from pathlib import Path
p=argparse.ArgumentParser();p.add_argument('capture',type=Path);p.add_argument('receipt',type=Path);a=p.parse_args();root=a.capture;assert (root/'complete.json').exists();frames=links=refused=draw_links=atlas=0;blobs=set();frame_hashes=set();sprite_hashes=set();gpu_refusals=[]
def check_blob(h,w,hgt):
 assert len(h)==64 and w>0 and hgt>0;f=root/'gpu-rgba'/f'{h}.rgba';b=f.read_bytes();assert len(b)==4*w*hgt and hashlib.sha256(b).hexdigest()==h,(h,w,hgt);blobs.add(h)
for file in sorted(root.glob('frame-*.json')):
 v=json.loads(file.read_text());g=v.get('actualSourceGpuReadback');
 if not g:
  if 'actualSourceGpuReadbackRefusal' in v:gpu_refusals.append((file.name,v['actualSourceGpuReadbackRefusal']))
  continue
 frames+=1;h=g['sourceActualNativeFramebufferSha256'];check_blob(h,*g['sourceActualNativeFramebufferSize']);frame_hashes.add(h);actual_ids={x['actualNativeParticleLifetimeId'] for x in v['actualNativeSourceDraws'] if x['actualNativeSubmittedVertices']}
 for row in g['sourceSameFrameVisibleParticleAtlasLinks']:
  ident=row['actualNativeParticleLifetimeId'];assert ident in actual_ids;draw_links+=1
  if 'sourceAtlasReadbackRefusal' in row:refused+=1;continue
  q=row['sourceSpriteReadback'];h=q['actualSourceAtlasPixelsSha256'];check_blob(h,*q['sourcePixelSize']);sprite_hashes.add(h);links+=1
 atlas+=g['sourceSameFrameUniqueActualOriginalSprites']
result={'actualOriginalSourceFramebufferReadbacks':frames,'distinctActualOriginalSourceFramebufferHashes':len(frame_hashes),'actualSourceNativeVisibleParticleDrawAssociations':draw_links,'actualNativeAtlasReadbackLinks':links,'actualNativeAtlasReadbackRefusals':refused,'actualNativeUniqueAtlasSpriteFrameOccurrences':atlas,'distinctActualNativeAtlasSpritePixels':len(sprite_hashes),'sha256AndByteLengthVerifiedBlobs':len(blobs),'sourceGpuReadbackRefusals':gpu_refusals,'targetVisualParity':False};a.receipt.write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(result,indent=2))
