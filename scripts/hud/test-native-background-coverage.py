#!/usr/bin/env python3
"""Verify no holes or overlaps in the actual native tiled fullscreen draw."""
import argparse,json,math
from pathlib import Path
from importlib.machinery import SourceFileLoader
import numpy as np
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('source',type=Path)
a=p.parse_args()
m=SourceFileLoader('native_surface_projection',str(Path(__file__).with_name('build-native-surface-postfx.py'))).load_module()
rows=[json.loads(line) for line in a.source.read_text().splitlines()]
r=next(row for row in rows if row['type']=='frame')
kind,b=m.batches(r)[0]
assert kind==2 and b['mode']=='QUADS'
gw,gh=r['guiWidth'],r['guiHeight']
w,h=b['drawTransform']['framebuffer']
v=np.asarray(m.project(b['vertices'],b['drawTransform'],gw,gh))[:,:2]
v=np.rint(v*np.array([w/gw,h/gh])*256).astype(np.int64)
coverage=np.zeros((h,w),np.uint8)
def edge(a,b,x,y):
    return (b[0]-a[0])*(y-a[1])-(b[1]-a[1])*(x-a[0])
def inside(a,b,x,y):
    e=edge(a,b,x,y);d=b-a
    return (e>0)|((e==0)&((d[1]<0)|((d[1]==0)&(d[0]>0))))
for q in v.reshape(-1,4,2):
    for order in [(0,1,2),(2,3,0)]:
        aa,bb,cc=q[list(order)]
        if edge(aa,bb,*cc)<0:bb,cc=cc,bb
        lo=np.maximum(0,np.floor(q.min(axis=0)/256).astype(int))
        hi=np.minimum([w,h],np.ceil(q.max(axis=0)/256).astype(int))
        x,y=np.meshgrid(np.arange(lo[0],hi[0])*256+128,np.arange(lo[1],hi[1])*256+128)
        hit=inside(bb,cc,x,y)&inside(cc,aa,x,y)&inside(aa,bb,x,y)
        coverage[lo[1]:hi[1],lo[0]:hi[0]]+=hit
report={'nativeQuads':len(v)//4,'physicalPixels':w*h,'holes':int(np.sum(coverage==0)),'overlaps':int(np.sum(coverage>1))}
print(json.dumps(report,indent=2))
assert not report['holes'] and not report['overlaps']
