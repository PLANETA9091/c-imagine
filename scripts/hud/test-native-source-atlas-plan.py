#!/usr/bin/env python3
"""CPU-only pack layout checks; actual client fidelity is a separate gate."""
import importlib.machinery
from pathlib import Path
from PIL import Image
from itertools import combinations
import random
mod=importlib.machinery.SourceFileLoader('stager',str(Path(__file__).with_name('stage-client-exact-direct-mesh.py'))).load_module()
def images(sizes):return {str(i):Image.new('RGBA',size,(i%256,20,45,255))for i,size in enumerate(sizes)}
def verify(sources,faces):
 w,h,p,meta=mod.plan_source_atlas(sources,faces)
 assert w&(w-1)==0 and h&(h-1)==0 and max(w,h)<=4096
 assert meta+512<=w and (faces+7)//8*8<=h
 rect=[]
 for key,img in sources.items():
  x,y=p[key];a=(x-16,y-16,x+img.width+16,y+img.height+16)
  assert 0<=a[0]<a[2]<=meta and 0<=a[1]<a[3]<=h
  rect.append(a)
 for a,b in combinations(rect,2):
  assert a[2]<=b[0]or b[2]<=a[0]or a[3]<=b[1]or b[3]<=a[1]
 return w,h,p,meta
assert verify(images([(16,16)]),43)==(1024,256,{'0':(16,16)},512)
verify(images([(64,64)]*16),43)
verify(images([(256,256),(100,300),(400,64),(32,64)]),200)
verify(images([(16,16)]*80),1600)
verify(images([(512,1024),(128,512),(31,17)]),900)
rng=random.Random(2906)
for i in range(100):
 s=images([(rng.randint(1,256),rng.randint(1,256))for _ in range(rng.randint(1,32))])
 a=verify(s,rng.randint(1,2000))
try:mod.plan_source_atlas(images([(4100,16)]),1)
except ValueError:pass
else:raise AssertionError('oversized sprite must fail closed')
print('106 atlas layout cases passed (safe capacity rejection included)')
