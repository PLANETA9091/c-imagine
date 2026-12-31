#!/usr/bin/env python3
"""Compare direct native source and stock target captures at identical camera; no warp or source image transport."""
import argparse,pathlib,json,numpy as np
from PIL import Image
p=argparse.ArgumentParser();p.add_argument('source',type=pathlib.Path);p.add_argument('masks',type=pathlib.Path);p.add_argument('target',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
def pixels(path):return np.asarray(Image.open(path).convert('RGB')).astype(np.int16)
empty=pixels(a.target/'native-source-camera-empty.png')
assert empty.shape==(405,720,3)
names={1:'pig',2:'chicken',3:'armor_stand',4:'boat',5:'chest_boat'};equip={2:'torch',3:'bread',4:'carved_pumpkin'};out=[]
for n in (0,5):
 key=f'frame-{n:02}';source=pixels(a.source/f'render-frames/source-frame-{n:02}.png');target=pixels(a.target/(key+'-settled.png'))
 assert source.shape==target.shape==empty.shape
 mask=np.load(a.masks/(key+'-known-mask.npy'));interior=np.load(a.masks/(key+'-known-interior.npy'));owner=np.load(a.masks/(key+'-original-source-model-owner.npy'));material=np.load(a.masks/(key+'-equipment-owner.npy'))
 changed=np.max(np.abs(target-empty),axis=2)>=3;delta=np.abs(target-source)
 def stats(q):
  c=int(q.sum());return {'actualOriginalProjectedPixels':c,'actualTargetPixelsDifferentFromEmpty':int((q&changed).sum()),'directSourceRGBExact':int((q&(delta.max(axis=2)==0)).sum()),'directSourceRGBMAE':float(delta[q].mean())if c else None,'maxChannelError':int(delta[q].max())if c else None}
 out.append({'nativeSourceFrame':n,'fullOriginalModelMask':stats(mask),'conservativeInterior':stats(interior),'nativeActorBodyAndEquipment':{v:{'projection':stats(mask&(owner==k)),'interior':stats(interior&(owner==k))}for k,v in names.items()},'nativeEquipment':{v:{'projection':stats(mask&(material==k)),'interior':stats(interior&(material==k))}for k,v in equip.items()},'targetChangesOutsideSourceModelMask':int((changed&~mask).sum()),'scope':'direct same-camera actual framebuffer, no registration; depth-only masks/source shadow/scene unrelated remain separate'})
a.out.write_text(json.dumps({'frames':out},indent=2)+'\n')
