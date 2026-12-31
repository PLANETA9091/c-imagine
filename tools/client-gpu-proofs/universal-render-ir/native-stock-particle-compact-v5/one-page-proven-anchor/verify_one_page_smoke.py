#!/usr/bin/env python3
import json,pathlib,sys,re,hashlib
from PIL import Image
import numpy as np
R=pathlib.Path(sys.argv[1]);raw=pathlib.Path(sys.argv[2]).read_bytes();receipt=json.load(open(pathlib.Path(sys.argv[2]).with_name('receipt.json')));log=(R/'server.log').read_text();assert 'CIM_PARTICLE_STOCK_NATIVE_PLANE_CONTROL' in log and 'CIM_PARTICLE_INITIAL_BUNDLE' in log and 'CIM_PARTICLE_CLEARED' in log;frame=re.search(r'CIM_PARTICLE_ACTUAL_NATIVE_FRAME_ADD id=(\d+) type=(\S+) packetXYZ=(\S+) packetDir=(\S+) yaw=(\S+) pitch=(\S+) map=(\d+)',log);assert frame;anchor=int(re.search(r'nativeClockAnchor=(\d+)',log).group(1));palette=receipt['packetPalette'];inv={b:i for i,b in enumerate(palette)};sha=lambda b:hashlib.sha256(b).hexdigest();
def w(p,k):return sum(inv[p[k*5+j]]*192**(4-j)for j in range(5))
def setW(p,k,v):
 for j in range(4,-1,-1):p[k*5+j]=palette[v%192];v//=192

def hdr(mode,clock):
 p=bytearray(raw);setW(p,1,mode);setW(p,3,clock);h=0x811c9dc5
 for k in range(19):h=((h^w(p,k))*0x1000193)&0xffffffff
 setW(p,19,h);return bytes(p)
control=hdr(3,0);active=hdr(1,anchor);wire=re.findall(r'CIM_PARTICLE_ACTUAL_NATIVE_MAP_OUT map=(\d+) bytes=(\d+) rect=(\d+,\d+,\d+,\d+) sha=([0-9a-f]{64})',log);counts={'control':0,'active':0,'unexpected':0};
for m,n,rect,h in wire:
 x,y,width,height=map(int,rect.split(','));parts=[b''.join(p[(y+k)*128+x:(y+k)*128+x+width]for k in range(height))for p in (control,active)];matches=[idx for idx,data in enumerate(parts)if len(data)==int(n) and sha(data)==h];counts['control' if matches==[0]else 'active' if matches==[1]else 'unexpected' if not matches else 'control']+=1
load=lambda p:np.asarray(Image.open(p).convert('RGB'));baseline=load(R/'baseline.png');plane=load(R/'actual-in-place-map-control.png');cyan=np.sum(np.all(plane==[0,255,255],axis=-1));diff=np.any(plane!=baseline,axis=-1);changes=[];cyan_active=[]
for p in sorted(R.glob('native-*.png')):
 v=load(p);changes.append(int(np.any(v!=baseline,axis=-1).sum()));cyan_active.append(int(np.all(v==[0,255,255],axis=-1).sum()))
result={'scope':'Actual stock native original-plane cyan diagnostic, separate actual raw lifetime activation on same carrier with 100-byte raw header-only patch. Never claim exact visual parity; marker diagnostic not particle image proof.','actualNativeFramePacket':frame.groups(),'nativeExactWireControlActiveCounts':counts,'actualOriginalPlaneCyanPixels':int(cyan),'originalNativeControlChangedPixels':int(diff.sum()),'actualStockParticleFrames':len(changes),'actualChangedPixelsByFrame':changes,'nativeControlCyanPixelsAfterActivation':cyan_active,'sourceFinalPoseOrFrameUpdates':0,'actualExpiredVsBaselineDifferentPixels':int(np.any(load(R/'expired-before-clear.png')!=baseline,axis=-1).sum()),'targetVisualParity':False};print(json.dumps(result,indent=2));(R/'actual-one-page-smoke-proof.json').write_text(json.dumps(result,indent=2))
