#!/usr/bin/env python3
"""Independent source raw program comparator. No source pixels feed native render."""
import pathlib,json,hashlib,sys,math
from PIL import Image
import numpy as np
D=pathlib.Path(__file__).resolve().parent;M=json.loads((D/'source-program-manifest.json').read_text());A=np.array(Image.open(D/'original-gui-assets.png').convert('RGBA'));sha=lambda p:hashlib.sha256(pathlib.Path(p).read_bytes()).hexdigest()
def expected(k):
 phase=M['phaseRows'][k];p=M['programs'][phase['program']];w,h=p['panelWH'];canvas=np.zeros((h,w,3),float);known=np.zeros((h,w),bool)
 def region(x,y,W,H):return max(0,x),max(0,y),min(w,x+W),min(h,y+H)
 for x,y,W,H,asset,emptySlot in p['draws']:
  if emptySlot and phase['sourceRawSlotCounts'][emptySlot-1]>0:continue
  x0,y0,x1,y1=region(x,y,W,H);ax,ay,aw,ah=M['atlasPositions'][str(asset)];xx=np.floor((np.arange(x0,x1)-x+.5)*aw/W).astype(int);yy=np.floor((np.arange(y0,y1)-y+.5)*ah/H).astype(int);src=A[ay+yy[:,None],ax+xx[None,:]].astype(float);a=src[:,:,3:]/255
  canvas[y0:y1,x0:x1]=np.rint(canvas[y0:y1,x0:x1]*(1-a)+src[:,:,:3]*a);known[y0:y1,x0:x1]|=src[:,:,3]==255
 # Independently solve original 1-pixel expanded slot boundary, not trust transmitted expected ID.
 local=np.array(phase['sourcePointerRaw'])-(np.array(phase['sourceViewportRaw'])-np.array(p['panelWH']))//2
 hit=next((v for v in p['sourceSlotState'] if v[3] and v[1]-1<=local[0]<v[1]+17 and v[2]-1<=local[1]<v[2]+17),None)
 assert (hit[0] if hit else -1)==phase['sourceActualHoverOracle']
 for x,y,W,H,r,g,b,a in p['hoverRects']:
  x0,y0,x1,y1=region(x+hit[1],y+hit[2],W,H);canvas[y0:y1,x0:x1]=np.rint(canvas[y0:y1,x0:x1]*(1-a/255)+np.array([r,g,b])*a/255)
 return canvas.astype(np.uint8),known,hit
def native(path,k):
 p=M['programs'][M['phaseRows'][k]['program']];exp,mask,hit=expected(k);im=np.array(Image.open(path).convert('RGB'));H,W=im.shape[:2];w,h=p['panelWH'];x,y=(W-w)//2,(H-h)//2;roi=im[y:y+h,x:x+w];assert roi.shape==exp.shape
 err=np.abs(roi.astype(int)-exp.astype(int));v=err[mask];return {'image':str(path),'sha256':sha(path),'knownOpaqueProgramPixels':int(mask.sum()),'exactRGBPixels':int(np.count_nonzero(np.max(v,axis=-1)==0)),'withinOneRGBPixels':int(np.count_nonzero(np.max(v,axis=-1)<=1)),'MAE':float(v.mean()),'maxChannel':int(v.max()),'computedHoverSlot':hit[0],'targetPanelOrigin':[x,y],'sourceExpectedPixelMask':mask}
def source_native(k):
 p=M['programs'][M['phaseRows'][k]['program']];exp,mask,hit=expected(k);w,h=p['panelWH'];mask=mask.copy();ox,oy=p['panelOrigin']
 def exclude(x,y,X,Y,pad=1):
  x,y,X,Y=map(float,(x,y,X,Y));x=max(0,math.floor(x)-ox-pad);y=max(0,math.floor(y)-oy-pad);X=min(w,math.ceil(X)-ox+pad);Y=min(h,math.ceil(Y)-oy+pad)
  if x<X and y<Y:mask[y:Y,x:X]=False
 if k==0:
  # Source native upper player/crafting/title/recipe area omitted; lower inventory label ends before native slots y84.
  mask[:84,:]=False
 else:
  ar=next(v for l in open('/home/btw/Projects/c-imagine/.local-evidence/local-orbit-smoke/native-gui-surface-v8/native-runtime.jsonl')if(v:=json.loads(l)).get('type')=='frame')
  # Remove every native text quad, every unadmitted texture command and actual item renderer's native submitted quads.
  def exclude_vertices(v,pad=1):
   if v:exclude(min(t[0]for t in v),min(t[1]for t in v),max(t[0]for t in v),max(t[1]for t in v),pad)
  admitted={tuple(r[:4])for r in p['draws']}
  for z in ar['nativeGuiDraws']['textureMeshReceipt']['batches']:
   v=z['vertices'];x,y,X,Y=min(t[0]for t in v),min(t[1]for t in v),max(t[0]for t in v),max(t[1]for t in v)
   if (x-ox,y-oy,X-x,Y-y)not in admitted:exclude_vertices(v)
  for z in ar['nativeGuiDraws']['textMeshReceipt']['batches']:
   for j in range(0,len(z['vertices']),4):exclude_vertices(z['vertices'][j:j+4])
  for z in ar['nativeGuiDraws']['itemBufferReceipt']['batches']:
   for q in z['quads']:exclude_vertices(q['vertices'],2)
  # Archive independent screenshot phase may not share exact hovered slot; exclude source hover/opaque prior selection.
  for v in p['sourceSlotState']: 
   # Exclude interiors of every occupied source slot only; exclude all hover border if source screenshot pointer unknown.
   if v[4]:exclude(ox+v[1],oy+v[2],ox+v[1]+16,oy+v[2]+16,2)
  # Tooltip covers lower region in the actual archive independent screenshot; native source glyphs / tooltip / items not admitted. Drive empty-slot icons ARE admitted, except the source screenshot pointer is not bound to phase0.
  exclude(ox+hit[1],oy+hit[2],ox+hit[1]+16,oy+hit[2]+16,2)
  for v in p['sourceSlotState']:
   if v[0]>=10:exclude(ox+v[1],oy+v[2],ox+v[1]+16,oy+v[2]+16,1)
  exclude(ox,oy,ox+145,oy+13,1)
  exclude(ox,oy+102,ox+176,oy+159,1)
 for v in p['sourceSlotState']:
  if v[4]:exclude(ox+v[1],oy+v[2],ox+v[1]+16,oy+v[2]+16,2)
 im=np.array(Image.open(p['sourceScreenshot']).convert('RGB'));scale=2 if k==0 else 3;yy=np.floor((oy+np.arange(h)+.5)*scale).astype(int);xx=np.floor((ox+np.arange(w)+.5)*scale).astype(int);actual=im[yy[:,None],xx[None,:]]
 return actual,mask,exp,p['sourceScreenshot']
if __name__=='__main__':
 O=pathlib.Path(sys.argv[1])if len(sys.argv)>1 else None
 if O:
  rows=[];direct=[]
  for k in range(4):
   f=O/f'phase-{k}.png';r=native(f,k);m=r.pop('sourceExpectedPixelMask');rows.append(r)
   if k%2==0:
    actual,mask,exp,src=source_native(k);im=np.array(Image.open(f).convert('RGB'));x,y=r['targetPanelOrigin'];w,h=M['programs'][k//2]['panelWH'];roi=im[y:y+h,x:x+w];v=np.abs(roi[mask].astype(int)-actual[mask].astype(int));ref=np.abs(exp[mask].astype(int)-actual[mask].astype(int));direct.append({'phase':k,'actualSourceScreenshot':src,'sourceScreenshotSHA256':sha(src),'originalKnownMaskPixels':int(mask.sum()),'targetVsSourceExactRGB':int((v.max(axis=-1)==0).sum()),'targetVsSourceWithinOneRGB':int((v.max(axis=-1)<=1).sum()),'targetVsSourceMAE':float(v.mean()),'CPUProgramVsSourceExactRGB':int((ref.max(axis=-1)==0).sum()),'CPUProgramVsSourceMAE':float(ref.mean())})
  out={'scope':'Actual source original source raw panel static asset/slot hit + original hover, independent target image. Native original entity/font/items/tooltip and source background/world excluded. AE2 source archive direct comparator excludes actual uncertain hovered primitive. All four native panel masks tested against independent program CPU. No complete source GUI parity claim.','rows':rows,'sourceDirect':direct,'pass':all(r['withinOneRGBPixels']>=.99*r['knownOpaqueProgramPixels']for r in rows)};(O/'actual-native-gui-comparison.json').write_text(json.dumps(out,indent=2));print(json.dumps(out,indent=2));assert out['pass']
 else:
  for k in [0,2]:
   actual,mask,exp,p=source_native(k);v=np.abs(actual[mask].astype(int)-exp[mask].astype(int));print('independent source known mask',k,int(mask.sum()),int((v.max(axis=-1)==0).sum()),float(v.mean()))
