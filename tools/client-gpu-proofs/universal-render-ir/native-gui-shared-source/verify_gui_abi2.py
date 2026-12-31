#!/usr/bin/env python3
"""Independent source raw GUI compositor oracle; reads actual native target images only when supplied."""
import argparse,pathlib,json,zipfile,io,hashlib
import numpy as np
from PIL import Image
P=argparse.ArgumentParser();P.add_argument('--manifest',type=pathlib.Path,required=True);P.add_argument('--pack',type=pathlib.Path,required=True);P.add_argument('--font-proof',type=pathlib.Path,required=True);P.add_argument('--item-proof',type=pathlib.Path,required=True);P.add_argument('--source-archive',type=pathlib.Path,required=True);P.add_argument('--native-images',type=pathlib.Path);P.add_argument('--out',type=pathlib.Path,required=True);a=P.parse_args();M=json.loads(a.manifest.read_text());F=json.loads(a.font_proof.read_text());I=json.loads(a.item_proof.read_text());Z=zipfile.ZipFile(a.pack);sha=lambda b:hashlib.sha256(b).hexdigest();g={v['codepoint']:v for v in F['originalGlyphMetrics']};A=np.array(Image.open(io.BytesIO(Z.read('assets/cim/textures/effect/ui/assets.png'))).convert('RGBA'));B=np.array(Image.open(io.BytesIO(Z.read('assets/cim/textures/effect/ui/font_bitmap.png'))).convert('RGBA'));D=np.array(Image.open(io.BytesIO(Z.read('assets/cim/textures/effect/ui/item_assets.png'))).convert('RGBA'));assert D.shape==(16,32,4)
for i,l in enumerate(I['sourceLayerResourceHashes']):assert sha(D[:,i*16:i*16+16].tobytes())==l['sourceRGBAHash']
def expected(k,hoverOverride=None):
 r=M['phaseRows'][k];p=M['programs'][r['program']];w,h=p['panelWH'];canvas=np.zeros((h,w,3),float);known=np.zeros((h,w),bool);fontMask=np.zeros((h,w),bool);itemMask=np.zeros((h,w),bool)
 def region(x,y,W,H):return max(0,x),max(0,y),min(w,x+W),min(h,y+H)
 for x,y,W,H,asset,emptySlot in p['draws']:
  if emptySlot and r['sourceRawSlotCounts'][emptySlot-1]>0:continue
  x0,y0,x1,y1=region(x,y,W,H);ax,ay,aw,ah=M['atlasPositions'][str(asset)];xx=np.floor((np.arange(x0,x1)-x+.5)*aw/W).astype(int);yy=np.floor((np.arange(y0,y1)-y+.5)*ah/H).astype(int);src=A[ay+yy[:,None],ax+xx[None,:]].astype(float);al=src[:,:,3:]/255;canvas[y0:y1,x0:x1]=np.rint(canvas[y0:y1,x0:x1]*(1-al)+src[:,:,:3]*al);known[y0:y1,x0:x1]|=src[:,:,3]==255
 # Original native generated source item renderer specialization, never from an original screenshot.
 for v in p['sourceSlotState']:
  i,x,y,act,count=v;s=r['rawSourceStackFacts'][i]
  if not act or s['count']==0 or s['identity']!='ae2:item_storage_cell_1k' or s['rawComponents']!={}:continue
  for l,t in [(0,[1,1,1]),(1,[0,1,0])]:
   tex=D[:,l*16:(l+1)*16];al=tex[:,:,3:]/255;src=tex[:,:,:3]*np.array(t)*np.array(I['nativeOriginalSourceFullbrightSampleRawRGBA'][:3])/255.;canvas[y:y+16,x:x+16]=np.rint(canvas[y:y+16,x:x+16]*(1-al)+src*al);itemMask[y:y+16,x:x+16]|=tex[:,:,3]>0
 # Independent source native pointer hit rule, actual hover after original item.
 local=np.array(r['sourcePointerRaw'])-(np.array(r['sourceViewportRaw'])-np.array(p['panelWH']))//2
 hit=next((v for v in p['sourceSlotState'] if v[3] and v[1]-1<=local[0]<v[1]+17 and v[2]-1<=local[1]<v[2]+17),None);assert (hit[0]if hit else -1)==r['sourceActualHoverOracle']
 if hoverOverride is not None:hit=p['sourceSlotState'][hoverOverride]
 if hit:
  for x,y,W,H,red,gr,bl,al in p['hoverRects']:
   x0,y0,x1,y1=region(x+hit[1],y+hit[2],W,H);canvas[y0:y1,x0:x1]=np.rint(canvas[y0:y1,x0:x1]*(1-al/255)+np.array([red,gr,bl])*al/255)
 for run in F['sourceRuns']:
  if (r['program']==0)!=(run['sourceScreen']=='InventoryScreen'):continue
  x,y=map(int,run['sourceLocalAnchor']);c=run['sourceColorARGB'];co=np.array([(c>>16)&255,(c>>8)&255,c&255])
  for cp in run['rawSourceCodepoints']:
   m=g[cp]
   if m['render']:
    X,Y=m['sourceBitmapOrigin'];tex=B[Y:Y+8,X:X+8];al=tex[:,:,3:]/255;canvas[y:y+8,x:x+8]=np.rint(canvas[y:y+8,x:x+8]*(1-al)+tex[:,:,:3]/255*co*al);fontMask[y:y+8,x:x+8]|=tex[:,:,3]>0
   x+=m['advance']
 return canvas.astype(np.uint8),known,fontMask,itemMask
def cmp(a,b,mask):
 v=np.abs(a[mask].astype(int)-b[mask].astype(int));return {'pixels':len(v),'exactRGB':int((v.max(-1)==0).sum()),'within1RGB':int((v.max(-1)<=1).sum()),'maxChannel':int(v.max()),'MAE':float(v.mean())}
def sourceCrop(p,path,scale):
 ox,oy=p['panelOrigin'];w,h=p['panelWH'];im=np.array(Image.open(path).convert('RGB'));yy=np.floor((oy+np.arange(h)+.5)*scale).astype(int);xx=np.floor((ox+np.arange(w)+.5)*scale).astype(int);return im[yy[:,None],xx[None,:]]
# Exact genuine original source archive item foreground (screenshots hover occupied item, direct source phase3 pointer agrees).
direct=[]
for k,n,hover in [(2,'occupied-inventory.png',19),(3,'occupied-drive.png',0)]:
 p=M['programs'][1];e,b,f,m=expected(k,hover);im=sourceCrop(p,a.source_archive/n,3);v=cmp(e,im,m);v.update({'sourceRawPhase':k,'actualSourceScreenshot':n,'actualSourceHoverSlot':hover});direct.append(v)
# Original source text screenshots clear original labels: AE2 occupied-drive avoids lower tooltip.
for k,n,scale in [(0,M['programs'][0]['sourceScreenshot'],2),(2,str(a.source_archive/'occupied-drive.png'),3)]:
 p=M['programs'][k//2];e,b,f,m=expected(k);im=sourceCrop(p,n,scale);v=cmp(e,im,f);v.update({'sourceRawPhase':k,'actualSourceScreenshot':n});direct.append(v)
assert all(x['within1RGB']==x['pixels']for x in direct),direct
rows=[]
if a.native_images:
 for k in range(4):
  e,m,f,i=expected(k);im=np.array(Image.open(a.native_images/f'phase-{k}.png').convert('RGB'));H,W=im.shape[:2];h,w=e.shape[:2];x,y=(W-w)//2,(H-h)//2;roi=im[y:y+h,x:x+w];assert roi.shape==e.shape
  rows.append({'phase':k,'knownOpaquePanel':cmp(e,roi,m),'glyphForeground':cmp(e,roi,f),'itemForeground':cmp(e,roi,i)if i.any()else None,'actualNativeImageSHA256':sha((a.native_images/f'phase-{k}.png').read_bytes())})
out={'scope':'Independent source actual original glyph and generated-item program CPU comparison. Actual native target only if actual screenshots provided; no fake target image. Actual original source archive known hover item composition. Unknown source text styles/3D item/entity/tooltip remain absent.','actualOriginalSourceForegroundControls':direct,'actualNativeTargetRows':rows,'actualNativeTargetPass':bool(rows)and all(x['knownOpaquePanel']['within1RGB']>=.99*x['knownOpaquePanel']['pixels'] and x['glyphForeground']['within1RGB']==x['glyphForeground']['pixels'] and (not x['itemForeground']or x['itemForeground']['within1RGB']==x['itemForeground']['pixels'])for x in rows)}
a.out.write_text(json.dumps(out,indent=2));print(json.dumps(out,indent=2));assert not rows or out['actualNativeTargetPass']
