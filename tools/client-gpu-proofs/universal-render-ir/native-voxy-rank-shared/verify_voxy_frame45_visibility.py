#!/usr/bin/env python3
"""Numeric original Voxy raw geometry envelope and actual captured target
show/hide controls. No generated screenshot, no inferred source alpha,
lighting/fog/SSAO parity. The envelope is conservative geometry only."""
import argparse,pathlib,json,sys,struct,hashlib
import numpy as np
from PIL import Image
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
def need(x,m):
 if not x:raise ValueError(m)
def clip_polygon(poly):
 # Source original GL homogeneous clip. Entire face outside any plane is
 # absent; polygon edges interpolated only for numeric coverage envelope.
 planes=[np.array(v,dtype='float64') for v in [(1,0,0,1),(-1,0,0,1),(0,1,0,1),(0,-1,0,1),(0,0,1,1),(0,0,-1,1)]]
 for plane in planes:
  nxt=[]
  if not poly:break
  a=poly[-1];u=plane@a
  for b in poly:
   v=plane@b
   if (u>=0)!=(v>=0):nxt.append(a+(b-a)*u/(u-v))
   if v>=0:nxt.append(b)
   a,u=b,v
  poly=nxt
 return poly
def envelope(frame,source_helpers):
 sys.path.insert(0,str(source_helpers))
 from native_voxy_mesh_abi import quad,model_metadata,geometry_section_metadata,source_draw_command,section_key
 from native_voxy_face_geometry import descriptor,corner
 r=json.loads((frame/'receipt.json').read_text());need(r['sourceNativeViewportFrameId']==45 and r['sourceGPUOriginalNativeDrawSubmissionObserved'] and r['sourceNativeDrawCount']==9,'exact original source frame45')
 camera=np.asarray(r['sourceNativeCamera']);mvp=np.asarray(r['sourceNativeMVP']).reshape(4,4,order='F');width,height=r['sourceNativeViewportSize']
 command=(frame/'original-native-draw-commands.bin').read_bytes();positions=(frame/'original-native-position-scratch.bin').read_bytes();lookup=(frame/'original-native-indirect-lookup.bin').read_bytes()
 for b,k in [(command,'sourceNativeDrawCommandSHA256'),(positions,'sourceNativePositionScratchSHA256'),(lookup,'sourceNativeIndirectLookupSHA256')]:need(sha(b)==r[k],'original source command identity')
 models={};sections={}
 for v in r['sourceNativeModelResources']:
  i=v['sourceNativeModelId'];b=(frame/f'model-{i}-metadata.bin').read_bytes();need(sha(b)==v['sourceNativeGPUModelRecordSHA256'],'original model metadata');models[i]=model_metadata(b)
 for i,v in enumerate(r['sourceNativeActualDrawnSectionSamples']):
  b=(frame/f'section-{i}-metadata.bin').read_bytes();q=(frame/f'section-{i}-native-quads.u64le').read_bytes()
  need(sha(b)==v['sourceNativeGPUSectionMetadataSHA256']and sha(q)==v['sourceNativeGPUGeometrySHA256'],'actual source raw native section')
  sections[v['sourceNativeSectionSlot']]=(geometry_section_metadata(b),struct.unpack('<%dQ'%(len(q)//8),q))
 mask=np.zeros((height,width),dtype=bool);count=0;visible=0;levels=set();outsideNear=0
 for i in range(len(command)//20):
  c=source_draw_command(command[i*20:(i+1)*20]);bi=c['baseInstance'];hi,lo=struct.unpack_from('<II',positions,bi*8);slot=struct.unpack_from('<I',lookup,(bi+1)*4)[0]
  m,words=sections[slot];need((hi<<32|lo)==m['key'],'actual Voxy native section key and command')
  level=m['level'];levels.add(level);scale=1<<level;origin=np.array(m['sectionXYZ'])*32*scale;start=c['quadStart']-m['quadStart'];stop=start+c['quadCount']
  groupStart=0
  for group,n in enumerate(m['groupCounts']):
   a=max(start,groupStart);b=min(stop,groupStart+n);groupStart+=n
   if group==0 or a>=b:continue
   for word in words[a:b]:
    q=quad(word,16 if r['sourceActualGL_ARB_gpu_shader_int64']else 20);d=descriptor(q,models[q['sourceVoxyModelId']]);need(group==1 or q['sourceFace']==group-2,'native original group')
    # Source quad corners in perimeter order; no triangulation/LOD generation.
    corners=[np.r_[origin+np.array(corner(d,k)[0])*scale-camera,1.] for k in (0,1,3,2)];poly=clip_polygon([mvp@v for v in corners]);count+=1
    if len(poly)<3:continue
    visible+=1;p=np.asarray(poly);xy=np.column_stack(((p[:,0]/p[:,3]*.5+.5)*width,(.5-p[:,1]/p[:,3]*.5)*height))
    lo=np.floor(xy.min(axis=0)).astype(int);hi=np.ceil(xy.max(axis=0)).astype(int);lo=np.maximum(lo,0);hi=np.minimum(hi,[width,height])
    if np.any(hi<=lo):continue
    xs,ys=np.meshgrid(np.arange(lo[0],hi[0])+.5,np.arange(lo[1],hi[1])+.5);signs=[]
    for u,v in zip(xy,np.vstack([xy[1:],xy[:1]])):
     signs.append((v[0]-u[0])*(ys-u[1])-(v[1]-u[1])*(xs-u[0]))
    hit=np.logical_or(np.all(np.asarray(signs)>=-1e-8,axis=0),np.all(np.asarray(signs)<=1e-8,axis=0))
    mask[lo[1]:hi[1],lo[0]:hi[0]]|=hit
 need(count==333,'frame45 original source packed quads complete')
 return r,mask,visible,sorted(levels)
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('sourceFrame',type=P);p.add_argument('sourceHelpers',type=P);p.add_argument('out',type=P);p.add_argument('--baseline',type=P);p.add_argument('--shown',type=P);p.add_argument('--hidden',type=P);a=p.parse_args()
 r,mask,n,levels=envelope(a.sourceFrame,a.sourceHelpers);a.out.mkdir(parents=True,exist_ok=True)
 ys,xs=np.where(mask);need(len(xs)>0,'nonempty original projected envelope')
 np.save(a.out/'original-geometry-envelope.npy',mask)
 rep={'scope':__doc__,'sourceNativeFrame':45,'sourceFixtureLifetime':r['sourceFixtureLifetime'],'sourceActualOriginalVisibleLODLevels':levels,'sourceOriginalPackedQuads':333,'sourceProjectedClippedPolygons':n,'sourceConservativeGeometryEnvelopePixels':int(mask.sum()),'sourceEnvelopeBounds':[int(xs.min()),int(ys.min()),int(xs.max())+1,int(ys.max())+1],'sourceCamera':r['sourceNativeCamera'],'sourceViewport':r['sourceNativeViewportSize'],'sourceOriginalActualScreenshotSHA256':r['sourceActualSameRenderFrameScreenshotSHA256'],'actualTargetScreenshotComparison':False,'originalPixelParityClaim':False}
 if any((a.baseline,a.shown,a.hidden)):
  need(all((a.baseline,a.shown,a.hidden)),'all actual target screenshots required')
  frames=[np.asarray(Image.open(x).convert('RGB')) for x in (a.baseline,a.shown,a.hidden)]
  need(all(x.shape[:2]==mask.shape for x in frames),'actual target viewport mismatch')
  changed=np.any(frames[0]!=frames[1],axis=2);removed=np.any(frames[0]!=frames[2],axis=2)
  # Allow 2-pixel margin for distinct native raster/projection precision.
  pad=np.pad(mask,2);dil=np.logical_or.reduce([pad[i:i+mask.shape[0],j:j+mask.shape[1]]for i in range(5)for j in range(5)])
  rep.update({'actualTargetScreenshotComparison':True,'actualTargetChangedPixels':int(changed.sum()),'actualChangedInsideOriginalGeometryEnvelope':int((changed&mask).sum()),'actualChangedOutsideTwoPixelEnvelope':int((changed&~dil).sum()),'actualRemovedResidualPixels':int(removed.sum()),'actualTargetSourceFilesSHA256':[sha(x.read_bytes())for x in (a.baseline,a.shown,a.hidden)]})
 (a.out/'receipt.json').write_text(json.dumps(rep,indent=2)+'\n');print(json.dumps(rep,indent=2))
if __name__=='__main__':main()
