#!/usr/bin/env python3
"""One short actual native stock 720x405 body visibility/packet smoke; no source pixel equivalence claim for source native light pack."""
import ctypes as C,ctypes.util,os,sys,time,json,pathlib,subprocess,hashlib,re
from importlib.machinery import SourceFileLoader
import numpy as np
from PIL import Image,ImageDraw
D=pathlib.Path(__file__).parent;XImage=SourceFileLoader('native_cap',str(D/'sample-native-visible.py')).load_module().XImage
out=pathlib.Path(sys.argv[1]);assert os.environ['DISPLAY']==(out/'private-display').read_text().strip() and os.environ['DISPLAY'] not in (':0',':98');manifest=json.loads((D/'raw-transport-manifest.json').read_text());Q=D.parent.parent.parent;source=Q/'client-animation-state-proof/native-original-entity-equipment-fixture-v5/run-20261231-172023';masks=Q/'client-animation-state-proof/native-gik-extended-original-actor-source-v5/complete-source-masks';lib=C.CDLL(C.util.find_library('X11'))
def method(n,a,r):f=getattr(lib,n);f.argtypes=a;f.restype=r;return f
d=method('XOpenDisplay',[C.c_char_p],C.c_void_p)(os.environ['DISPLAY'].encode());assert d
root=None
for _ in range(50):
 tree=subprocess.check_output(['xwininfo','-root','-tree'],text=True);m=re.findall(r'^\s*(0x[0-9a-f]+)\s+"Minecraft 26\.3[^"\n]*"[^\n]*\b720x405\+',tree,re.M)
 if len(m)==1:
  w=int(m[0],16);info=subprocess.check_output(['xwininfo','-id',str(w)],text=True)
  if 'Map State: IsViewable'in info:root=w;break
 time.sleep(.2)
assert root,'actual isolated native Minecraft window absent'
get=method('XGetImage',[C.c_void_p,C.c_ulong,C.c_int,C.c_int,C.c_uint,C.c_uint,C.c_ulong,C.c_int],C.POINTER(XImage));destroy=method('XDestroyImage',[C.POINTER(XImage)],C.c_int);close=method('XCloseDisplay',[C.c_void_p],C.c_int)
def image():
 p=get(d,root,0,0,720,405,C.c_ulong(-1).value,2);assert p
 try:
  x=p.contents;assert(x.width,x.height,x.red_mask,x.green_mask,x.blue_mask,x.bits_per_pixel)==(720,405,0xff0000,0xff00,0xff,32)
  return Image.frombytes('RGB',(720,405),C.string_at(x.data,x.bytes_per_line*405),'raw','BGRX',x.bytes_per_line,1)
 finally:destroy(p)
def cmd(s):
 with (out/'console.fifo').open('w')as f:f.write(s+'\n');f.flush()
def log():return(out/'server.log').read_text()
def waitlog(marker,timeout=10):
 end=time.monotonic()+timeout
 while time.monotonic()<end:
  s=log();assert 'CIM_OPAQUE_FAILED'not in s
  if marker in s:return
  time.sleep(.1)
 raise RuntimeError('missing native marker '+marker)
def capture(name,p):p.save(out/name,compress_level=1)
def erode(a,n):
 for _ in range(n):a=a&np.roll(a,1,0)&np.roll(a,-1,0)&np.roll(a,1,1)&np.roll(a,-1,1)
 return a
def dilate(a,n):
 for _ in range(n):a=a|np.roll(a,1,0)|np.roll(a,-1,0)|np.roll(a,1,1)|np.roll(a,-1,1)
 return a
known=np.load(masks/'frame-00-known-mask.npy').astype(bool);owner=np.load(masks/'frame-00-original-source-model-owner.npy');known&=np.isin(owner,[4,5]);inter=known&np.load(masks/'frame-00-known-interior.npy').astype(bool);assert inter.sum()>1000
ref=np.asarray(Image.open(source/'render-frames/source-frame-00.png').convert('RGB')).astype('int16');depthmask=np.zeros((405,720),bool)
for j in json.loads((source/'actual-source-entity-frames.json').read_text()):
 if j['sourceFrame']!=0 or j['sourceUUID']not in [x['sourceUUID']for x in manifest['sourceCohorts']]:continue
 a=next(x for x in j['actualNativeSourceRendererOracles']if x['sourceRawVertexStride']==12);raw=(source/a['sourceActualRendererOracleMeshFile']).read_bytes();assert hashlib.sha256(raw).hexdigest()==a['sourceActualRendererOracleMeshSha256'];p=np.frombuffer(raw,dtype='<f4').reshape(-1,3);v=np.array(j['actualNativeSourceModelViewBits'],dtype='<i4').view('<f4').reshape(4,4).T;pr=np.array(j['actualNativeSourceProjectionBits'],dtype='<i4').view('<f4').reshape(4,4).T;clip=np.column_stack([p,np.ones(len(p))])@(pr@v).T;xy=clip[:,:2]/clip[:,3,None];xy=xy*np.array([360,-202.5])+np.array([360,202.5]);im=Image.new('1',(720,405));dr=ImageDraw.Draw(im)
 for i in range(0,len(xy),4):dr.polygon([tuple(t)for t in xy[i:i+4]],fill=1)
 depthmask|=np.array(im)
depthinner=erode(depthmask.copy(),3);depthouter=dilate(depthmask.copy(),4);assert depthinner.sum()>1000
roi=np.zeros((405,720),bool);roi[200:390,365:590]=True
def stable_cap(name,test=None,timeout=12):
 deadline=time.monotonic()+timeout;prior=None;stable=0;best=None
 while time.monotonic()<deadline:
  pp=image();aa=np.asarray(pp).astype('int16');hh=hashlib.sha256(aa[roi].tobytes()).hexdigest();stable=stable+1 if hh==prior else 1;prior=hh
  best=(pp,aa)
  if stable>=3 and (test is None or test(aa)):capture(name,pp);return aa,True
  assert 'CIM_OPAQUE_FAILED'not in log();time.sleep(.12)
 capture(name,best[0]);return best[1],False
result={'scope':'actual original source body known interior target physical item native SOLID + later native generic depth mask; separate mask-only private native translucent witness diagnostic, not source parity','actualSourceKnownBodyPixels':int(known.sum()),'actualSourceKnownBodyInteriorPixels':int(inter.sum()),'actualSourceProjectedDepthPixels':int(depthmask.sum()),'actualSourceProjectedDepthInteriorPixels':int(depthinner.sum()),'body':{},'laterMask':{},'diagnostic':{},'actualImprovedTransparency':True}
try:
 subprocess.run(['xdotool','windowfocus',str(root)],check=False);subprocess.run(['xdotool','key','F1'],check=True)
 cmd('cimopaque camera');waitlog('CIM_OPAQUE_CAMERA');time.sleep(.8);base,ok=stable_cap('native-source-camera-empty.png');result['emptySettled']=ok
 cmd('cimopaque body');waitlog('CIM_OPAQUE_BODY_BODY_ONLY');body,ok=stable_cap('native-opaque-body-mask-inactive.png',lambda a:all((np.max(np.abs(a-base),axis=2)[known&(owner==i)]>=3).mean()>=.85 for i in [4,5]),25)
 for i in [4,5]:
  q=known&(owner==i);z=inter&(owner==i);delta=np.abs(body[z]-ref[z]);result['body'][str(i)]={'known':int(q.sum()),'changedVsEmpty':int((np.max(abs(body-base),axis=2)[q]>=3).sum()),'strictInterior':int(z.sum()),'directSourceRGBExact':int((delta.max(axis=1)==0).sum()),'directSourceRGBMAE':float(delta.mean()),'maxSourceResidual':int(delta.max())}
 result['bodyVisibilityStable']=bool(ok);print(result,flush=True)
 if ok:
  cmd('cimopaque mask');waitlog('CIM_OPAQUE_MASK_PHASE 1');time.sleep(.6);active,s=stable_cap('native-opaque-body-mask-active.png');result['laterMask']={'bodyRoiPixels':int(known.sum()),'changedBodyKnownPixels':int(np.sum(np.max(abs(active-body),2)[known]>0)),'sourceProjectedInteriorChanged':int(np.sum(np.max(abs(active-body),2)[depthinner]>0)),'settled':s}
  cmd('cimopaque off');waitlog('CIM_OPAQUE_MASK_PHASE 0');time.sleep(.4);again,s=stable_cap('native-opaque-body-mask-restored.png');result['laterMask']['exactKnownBodyRestored']=bool(np.array_equal(again[known],body[known]));result['laterMask']['offSettled']=s
  # Separate diagnostic deliberately excludes opaque body to make actual mask-only
  # device-depth effect on independent stock translucent glass visible, not original scene parity.
  cmd('cimopaque witness');waitlog('CIM_OPAQUE_DIAGNOSTIC_WITNESS');time.sleep(.6);w0,s0=stable_cap('native-depth-witness-inactive.png');cmd('cimopaque mask');time.sleep(.7);w1,s1=stable_cap('native-depth-witness-active.png');delta=np.max(abs(w1-w0),2);cmd('cimopaque off');time.sleep(.7);w2,s2=stable_cap('native-depth-witness-restored.png');result['diagnostic']={'sourceMaskInteriorPixelsChanged':int(np.sum(delta[depthinner]>=3)),'sourceMaskProjectedPixelsChanged':int(np.sum(delta[depthouter]>=3)),'outsideExpandedSourceMaskPixelsChanged':int(np.sum((delta>=3)&roi&~depthouter)),'nativeTranslucentWitnessRestoredExact':bool(np.array_equal(w2[roi],w0[roi])),'allSettled':bool(s0 and s1 and s2),'originalSourceParityClaimed':False}
 cmd('cimopaque remove');waitlog('CIM_OPAQUE_REMOVED');time.sleep(.5);end,settled=stable_cap('native-source-opaque-removed.png');result['exactBodyRemovalOnKnownSourcePixels']=bool(np.array_equal(end[known],base[known]));result['bodyPhaseProofPass']=bool(result['bodyVisibilityStable']and result['laterMask'].get('changedBodyKnownPixels')==0 and result['laterMask'].get('exactKnownBodyRestored'));result['depthWitnessProofPass']=bool(result['diagnostic'].get('sourceMaskInteriorPixelsChanged',0)>100 and result['diagnostic'].get('outsideExpandedSourceMaskPixelsChanged',100000)<10 and result['diagnostic'].get('nativeTranslucentWitnessRestoredExact'));print(result,flush=True)
finally:
 (out/'actual-opaque-depth-proof.json').write_text(json.dumps(result,indent=2));close(d)
