#!/usr/bin/env python3
"""Compare actual source and actual stock RGB on independently projected source
geometry, not raw texture RGB. Source screenshot is never an input to shader.
Target lightmap fallback is explicitly not original source-era lightmap parity.
"""
import argparse,json,pathlib,numpy as np
from PIL import Image
P=pathlib.Path
def rgb(p):return np.asarray(Image.open(p).convert('RGB')).astype('int16')
p=argparse.ArgumentParser(description=__doc__);p.add_argument('actual',type=P);p.add_argument('source',type=P);p.add_argument('--previous-raw',type=P);p.add_argument('--source-era-recipe',action='store_true');a=p.parse_args();rows=[]
for name in ('baseline','first-material','second-material','neighbor-remove','diagonal-remove','restore'):
 target=rgb(a.actual/(name+'.png'));source=rgb(a.source/(name+'.png'));mask=np.load(a.actual/(name+'-source-projected-mask.npy')).astype(bool);assert target.shape==source.shape and mask.shape==target.shape[:2];er=mask.copy()
 for dy,dx in ((1,0),(-1,0),(0,1),(0,-1)):er&=np.roll(mask,(dy,dx),axis=(0,1))
 diff=np.abs(target[er]-source[er]);r={'phase':name,'actualSourceProjectedInteriorPixels':int(er.sum()),'actualSourceLitRGBExact':int((diff.max(axis=1)==0).sum()),'actualSourceLitRGBMeanAbsoluteError':float(diff.mean())}
 if a.previous_raw:
  old=rgb(a.previous_raw/(name+'.png'));r['priorRawOnlySourceRGBMeanAbsoluteError']=float(np.abs(old[er]-source[er]).mean())
 rows.append(r)
result={'scope':'Actual source versus stock source-projected RGB with original source-era recipe candidate' if a.source_era_recipe else 'Actual source versus stock source-projected RGB, source native AO with target stock lightmap fallback; not original era lighting certification','phases':rows};(a.actual/'actual-native-terrain-lit-comparison.json').write_text(json.dumps(result,indent=2));print(json.dumps(result))
