#!/usr/bin/env python3
"""Independent diagnostic raster of real source cached indexed triangles.
The comparison PNG is evidence only and never used as geometry or texture.
This fixture supports opaque/cutout, nearest sampled native block materials.
"""
import argparse,json,math
from pathlib import Path
import numpy as np
from PIL import Image

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=Path);p.add_argument('reference',type=Path);p.add_argument('--sample',type=int,default=2);p.add_argument('--report',type=Path);a=p.parse_args()
 r=next(r for line in a.source.open()if(r:=json.loads(line)).get('type')=='frame'and r['sample']==a.sample)
 receipt=r['nativeGuiDraws']['cachedMeshReceipt'];assert not receipt['gaps'] and receipt['draws']==len(receipt['batches'])
 W,H=receipt['batches'][0]['drawTransform']['framebuffer'];depth=np.ones((H,W),np.float64);out=np.zeros((H,W,3),np.float64);mask=np.zeros((H,W),bool);pages={};culled=0
 operations=[(0,b)for b in receipt['batches']]+[(1,c)for c in receipt['clears']];operations.sort(key=lambda t:t[1]['order'])
 for clear,b in operations:
  if clear:
   x,y,w,h=b['box'];depth[max(0,H-y-h):min(H,H-y),max(0,x):min(W,x+w)]=2*b['depth']-1;continue
  assert b['shader']in('rendertype_solid','rendertype_cutout','rendertype_cutout_mipped')and not b['blend']and b['samplerMin']==b['samplerMag']==9728 and b['fogColor'][3]==0
  vx,vy,vw,vh=b['drawTransform']['viewport'];M=np.array(b['drawTransform']['projection']).reshape(4,4,order='F')@np.array(b['drawTransform']['modelView']).reshape(4,4,order='F')
  sx,sy,sw,sh=b['drawState']['scissorBox']if b['drawState']['scissor']else (0,0,W,H)
  for tr in b['triangles']:
   vertices=np.array(tr['vertices'],dtype=np.float64);xyz=(M@np.c_[vertices[:,:3],np.ones(3)].T).T;assert np.max(abs(xyz[:,3]-1))<1e-6;xyz[:,:3]/=xyz[:,3:];q=np.c_[vx+(xyz[:,0]+1)*vw/2,H-(vy+(xyz[:,1]+1)*vh/2),xyz[:,2]]
   x,y,z=q;u=y[:2]-x[:2];v=z[:2]-x[:2];area=u[0]*v[1]-u[1]*v[0]
   if b['cull']and area>=0:culled+=1;continue
   if abs(area)<1e-8:continue
   if area<0:q=q[[0,2,1]];vertices=vertices[[0,2,1]];x,y,z=q;area=-area
   x0=max(0,sx,math.floor(q[:,0].min()));x1=min(W,sx+sw,math.ceil(q[:,0].max()));y0=max(0,H-sy-sh,math.floor(q[:,1].min()));y1=min(H,H-sy,math.ceil(q[:,1].max()))
   if x1<=x0 or y1<=y0:continue
   X,Y=np.meshgrid(np.arange(x0,x1)+.5,np.arange(y0,y1)+.5)
   def edge(u,v):return (v[0]-u[0])*(Y-u[1])-(v[1]-u[1])*(X-u[0])
   es=[edge(y,z),edge(z,x),edge(x,y)];inside=np.logical_and.reduce([k>=0 for k in es]);weights=np.stack(es,axis=-1)/area;d=weights@q[:,2];inside &= d<=depth[y0:y1,x0:x1]+1e-7
   uv=weights@vertices[:,7:9];page=tr['page'];h=page['sha256']
   if h not in pages:pages[h]=np.frombuffer(a.source.with_name('native-item-sprites').joinpath(h+'.rgba').read_bytes(),dtype=np.uint8).reshape((page['height'],page['width'],4))/255
   tex=pages[h];ty=np.clip(np.floor(uv[:,:,1]*tex.shape[0]).astype(int),0,tex.shape[0]-1);tx=np.clip(np.floor(uv[:,:,0]*tex.shape[1]).astype(int),0,tex.shape[1]-1);rgba=tex[ty,tx]*(weights@(vertices[:,3:7]/255*vertices[:,11:15]))*np.array(b['shaderColor'])
   if b['shader']!='rendertype_solid':inside &= rgba[:,:,3]>=(.5 if b['shader']=='rendertype_cutout_mipped'else .1)
   depth[y0:y1,x0:x1][inside]=d[inside];out[y0:y1,x0:x1][inside]=rgba[:,:,:3][inside];mask[y0:y1,x0:x1][inside]=True
 ref=np.asarray(Image.open(a.reference).convert('RGB')).astype(np.int16);assert ref.shape[:2]==mask.shape;assert np.any(mask)
 render=np.rint(out*255).astype(np.int16);diff=np.abs(render[mask]-ref[mask]);ys,xs=np.where(mask)
 report={'projectedOriginalCachedPixels':int(mask.sum()),'bbox':[int(xs.min()),int(ys.min()),int(xs.max()),int(ys.max())],'culledNativeTriangles':culled,'exactRGBPercent':float(100*np.mean(np.all(diff==0,axis=1))),'MAE':float(diff.mean()),'p95':float(np.percentile(diff,95)),'scope':'independent source geometry diagnostic, not vanilla target render'}
 if a.report:a.report.write_text(json.dumps(report,indent=2)+'\n')
 print(json.dumps(report,indent=2))
if __name__=='__main__':main()
