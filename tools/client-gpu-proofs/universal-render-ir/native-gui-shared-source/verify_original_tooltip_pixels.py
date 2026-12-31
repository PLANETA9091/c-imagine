#!/usr/bin/env python3
"""Independent original source tooltip text pixels, actual source screenshots only.
Original native same-frame raw text light texel is a resource input, not a fitted output."""
import pathlib,json,argparse,hashlib
import numpy as np
from PIL import Image
P=argparse.ArgumentParser();P.add_argument('--font-proof',type=pathlib.Path,required=True);P.add_argument('--font-bitmap',type=pathlib.Path,required=True);P.add_argument('--tooltip-proof',type=pathlib.Path,required=True);P.add_argument('--source-archive',type=pathlib.Path,required=True);P.add_argument('--out',type=pathlib.Path,required=True);a=P.parse_args();F=json.loads(a.font_proof.read_text());T=json.loads(a.tooltip_proof.read_text());g={v['codepoint']:v for v in F['originalGlyphMetrics']};A=np.array(Image.open(a.font_bitmap).convert('RGBA'));light=np.array(T['sameFrameActualSourceNativeTextLightTextureRGBA'][:3])/255.;rows=[]
for slot,n in [(0,'occupied-drive.png'),(19,'occupied-inventory.png')]:
 r=next(v for v in T['actualSourceOriginalCases'] if v['sourceRawHoveredSlot']==slot);x,y=r['nativeTooltipOrigin'];out=np.zeros((42,125,3),float);m=np.zeros((42,125),bool)
 for l,dy in zip(T['originalSourceProviderLineCodepointsAndRGB'],T['originalSourceTooltipLineOffsets']):
  for shadow in [True,False]:
   xx=int(shadow);yy=dy+int(shadow)
   for cp,c in l:
    p=g[cp]
    if p['render']:
     X,Y=p['sourceBitmapOrigin'];tex=A[Y:Y+8,X:X+8];mask=tex[:,:,3]>0;color=np.array([(c>>16)&255,(c>>8)&255,c&255]);color=np.floor(color*.25)if shadow else color;color=np.rint(color*light);out[yy:yy+8,xx:xx+8][mask]=color;m[yy:yy+8,xx:xx+8]|=mask
    xx+=p['advance']
 img=a.source_archive/n;im=np.array(Image.open(img).convert('RGB'));crop=im[np.floor((y+np.arange(42)+.5)*3).astype(int)[:,None],np.floor((x+np.arange(125)+.5)*3).astype(int)[None,:]];err=np.abs(out-crop)[m];row={'actualSourceScreenshot':n,'actualSourceScreenshotSHA256':hashlib.sha256(img.read_bytes()).hexdigest(),'actualOriginalSlot':slot,'sourceOriginalForegroundPixels':int(m.sum()),'exactRGB':int((err.max(-1)==0).sum()),'within1RGB':int((err.max(-1)<=1).sum()),'maxChannel':float(err.max()),'MAE':float(err.mean())};assert row['within1RGB']==row['sourceOriginalForegroundPixels'];rows.append(row)
a.out.write_text(json.dumps({'scope':'Actual original source screenshots only. Original source native text style, original source glyph alpha bitmap, shadow/placement and same-frame original raw text light resource texel; no target or synthetic screenshot.', 'actualSourceTooltipForeground':rows},indent=2));print('PASS exact source tooltip original foreground within1',sum(v['within1RGB']for v in rows),'exact',sum(v['exactRGB']for v in rows))
