#!/usr/bin/env python3
"""Actual X11 screenshots native client; one row change, fresh independent stable sample."""
import pathlib,sys,time,subprocess,os,json,re,hashlib
import numpy as np
from PIL import Image
from verify_native_gui import native
O=pathlib.Path(sys.argv[1]);k=int(sys.argv[2]);cmd=sys.argv[3];limit=float(sys.argv[4]);start=time.monotonic();before=O/f'phase-{k}-before.png'
subprocess.run(['import','-window','root',str(before)],check=True,timeout=10)
with open(O/'console.fifo','w') as f:f.write(cmd+'\n')
last=None;n=0;ok=0;stable=0
while time.monotonic()-start<limit:
 dest=O/f'phase-{k}-trial.png';subprocess.run(['import','-window','root',str(dest)],check=True,timeout=10);r=native(dest,k);n+=1
 if r['withinOneRGBPixels']>=.99*r['knownOpaqueProgramPixels']:
  if not ok:ok=time.monotonic()-start
  mask=r['sourceExpectedPixelMask'];h,w=mask.shape;x,y=r['targetPanelOrigin'];roi=np.array(Image.open(dest).convert('RGB'))[y:y+h,x:x+w];digest=hashlib.sha256(roi[mask].tobytes()).hexdigest()
  if last==digest:stable+=1
  else:stable=0
  last=digest
  if stable>=1:
   dest.replace(O/f'phase-{k}.png');print('NATIVE_SETTLED',k,'firstReadyMS',round(ok*1000,1),'stableMS',round((time.monotonic()-start)*1000,1),'tries',n,'exact',r['exactRGBPixels'],'known',r['knownOpaqueProgramPixels'],flush=True);break
 else: stable=0;last=None
 time.sleep(.25)
else:raise SystemExit(f'native GUI phase{k} not ready after {limit}s: last {r["withinOneRGBPixels"]}/{r["knownOpaqueProgramPixels"]} exact {r["exactRGBPixels"]}; no fabricated proof')
