#!/usr/bin/env python3
"""Sample the already-running private stock client only; no new game/window.
Original source Voxy camera frame45 baseline/show/removal screenshot triplet."""
import ctypes as C,ctypes.util,os,sys,time,json,pathlib,subprocess,re,hashlib,shutil
import numpy as np
from PIL import Image
class XImage(C.Structure):
 _fields_=[('width',C.c_int),('height',C.c_int),('xoffset',C.c_int),('format',C.c_int),('data',C.c_void_p),('byte_order',C.c_int),('bitmap_unit',C.c_int),('bitmap_bit_order',C.c_int),('bitmap_pad',C.c_int),('depth',C.c_int),('bytes_per_line',C.c_int),('bits_per_pixel',C.c_int),('red_mask',C.c_ulong),('green_mask',C.c_ulong),('blue_mask',C.c_ulong),('obdata',C.c_void_p)]
O=pathlib.Path(sys.argv[1]);D=pathlib.Path(__file__).parent
assert os.environ['DISPLAY']==(O/'private-display').read_text().strip() and os.environ['DISPLAY'] not in (':0',':98')
lib=C.CDLL(C.util.find_library('X11'))
def method(n,a,r):
 f=getattr(lib,n);f.argtypes=a;f.restype=r;return f
d=method('XOpenDisplay',[C.c_char_p],C.c_void_p)(os.environ['DISPLAY'].encode());assert d
wid=None
for _ in range(50):
 tree=subprocess.check_output(['xwininfo','-root','-tree'],text=True);m=re.findall(r'^\s*(0x[0-9a-f]+)\s+"Minecraft 26\.3[^"\n]*"[^\n]*\b720x405\+',tree,re.M)
 if len(m)==1:
  w=int(m[0],16);info=subprocess.check_output(['xwininfo','-id',str(w)],text=True)
  if 'Map State: IsViewable'in info:wid=w;break
 time.sleep(.2)
assert wid,'actual stock private Xwayland window absent'
get=method('XGetImage',[C.c_void_p,C.c_ulong,C.c_int,C.c_int,C.c_uint,C.c_uint,C.c_ulong,C.c_int],C.POINTER(XImage));destroy=method('XDestroyImage',[C.POINTER(XImage)],C.c_int);close=method('XCloseDisplay',[C.c_void_p],C.c_int)
def image():
 p=get(d,wid,0,0,720,405,C.c_ulong(-1).value,2);assert p
 try:
  x=p.contents;assert(x.width,x.height,x.red_mask,x.green_mask,x.blue_mask,x.bits_per_pixel)==(720,405,0xff0000,0xff00,0xff,32)
  return Image.frombytes('RGB',(720,405),C.string_at(x.data,x.bytes_per_line*405),'raw','BGRX',x.bytes_per_line,1)
 finally:destroy(p)
def command(cmd,marker,timeout=12,reference=None):
 log=O/'server.log';off=log.stat().st_size;t0=time.monotonic();first=ack=None
 with (O/'console.fifo').open('w')as f:f.write('cimvoxy '+cmd+'\n');f.flush()
 while time.monotonic()-t0<timeout:
  with log.open('rb') as f:f.seek(off);buf=f.read()
  if b'CIM_VOXY_FAILED'in buf:raise RuntimeError('private native plugin reported failure')
  if marker.encode()in buf and ack is None:ack=time.monotonic()
  if reference is not None and first is None:
   a=np.array(image(),dtype='int16');box=np.max(np.abs(a-reference),axis=2)>=3
   if box[230:405,:].sum()>20:first=time.monotonic()
  if ack is not None and (reference is None or (first is not None and time.monotonic()-first>.65) or time.monotonic()-ack>2.):return {'commandToNativeAckMs':(ack-t0)*1000,'commandToFirstObservedRegionChangeMs':None if first is None else (first-t0)*1000}
  time.sleep(.08)
 raise RuntimeError('private source command no native acknowledgement '+cmd)
def stable(name,baseline=None,timeout=8,need_change=False):
 start=time.monotonic();prior=None;count=0;best=None
 while time.monotonic()-start<timeout:
  im=image();arr=np.array(im,dtype='int16');box=arr[230:405,:];score=int(np.count_nonzero(np.max(np.abs(box-baseline[230:405,:]),axis=2)>=3))if baseline is not None else 0
  b=hashlib.sha256(box.tobytes()).hexdigest();count=count+1 if b==prior else 1;prior=b;best=im,arr,score
  if count>=5 and time.monotonic()-start>=.8 and(not need_change or score>20):break
  time.sleep(.1)
 im,arr,score=best;im.save(O/(name+'.png'));return arr,count,score
try:
 subprocess.run(['xdotool','windowfocus',str(wid)],check=False)
 # Existing combined terrain sampler already hid HUD. Do not toggle F1.
 camera=command('camera','CIM_VOXY_CAMERA_READY');time.sleep(2)
 noModel,stable0,_=stable('no-model')
 show=command('show','CIM_VOXY_SHOW_DONE',reference=noModel);before,st,score=stable('shown',noModel,timeout=8,need_change=True)
 hide=command('hide','CIM_VOXY_HIDE_DONE',reference=before);end,st2,_=stable('removed',noModel,timeout=8)
 timing={'camera':camera,'show':show,'hide':hide,'baselineStableFrames':stable0,'shownStableFrames':st,'hiddenStableFrames':st2,'changedLowerRegionPixels':score,'targetViewport':[720,405],'sourceFrame':45}
 (O/'actual-voxy-frame45-timing.json').write_text(json.dumps(timing,indent=2)+'\n')
 helpers=pathlib.Path((D/'source-root.txt').read_text().strip()) if (D/'source-root.txt').is_file() else D.parent.parent;source=helpers/'native-voxy-fabric-fixture/run-20261231-144821/source/gpu-01-frame45'
 result=O/'numeric-envelope';subprocess.run([sys.executable,str(D/'verify_voxy_frame45_visibility.py'),str(source),str(helpers),str(result),'--baseline',str(O/'no-model.png'),'--shown',str(O/'shown.png'),'--hidden',str(O/'removed.png')],check=True)
 shutil.copyfile(result/'receipt.json',O/'actual-voxy-frame45-visibility.json')
 print(json.dumps(timing))
finally:close(d)
