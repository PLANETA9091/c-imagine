#!/usr/bin/env python3
import pathlib,sys,json
from PIL import Image
import numpy as np
R=pathlib.Path(sys.argv[1]);out=[]
for p in sorted(R.glob('native-*.png')):
 v=np.asarray(Image.open(p).convert('RGB'));H,W=v.shape[:2];rows=[];valid=True
 for lane in range(8):
  # NDC marker x[-.9,.9], y[.55,.85]; actual GL framebuffer row inverted into PNG.
  y=int(round((1-(.55+(lane+.5)*.30/8))*H/2));bits=[]
  for bit in range(16):
   x=int(round((-.9+(bit+.5)*1.8/16+1)*W/2));pix=v[y,x];
   if np.array_equal(pix,[0,255,0]):bits.append(1)
   elif np.array_equal(pix,[255,0,255]):bits.append(0)
   else:valid=False;break
  if not valid:break
  rows.append(sum(b<<i for i,b in enumerate(bits)))
 if valid and rows[-1]==0x4349:out.append({'frame':p.name,'headerFlags':rows[0],'nativeGameTimeMod':rows[1],'anchorMod':rows[2],'rawElapsed':rows[3],'admittedCenters':rows[4],'projectedCenters':rows[5],'centerMaterialAdmitted':rows[6]})
print(json.dumps({'scope':'Actual stock native shader bit diagnostic only, never source/target visual proof','nativeDiagnosticFrames':len(out),'rows':out},indent=2));(R/'actual-native-diagnostic.json').write_text(json.dumps(out,indent=2))
