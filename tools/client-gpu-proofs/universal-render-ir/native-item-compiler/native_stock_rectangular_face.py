"""Pure stock rectangular face coordinates and source exact UV orientation.
Reusable for ordinary block and item leaf models; no model-specific policy, no
world-state inference. Result is pre-native rebake candidate, not pixel parity.
"""
import struct
import numpy as np
F=lambda u:struct.unpack('<f',struct.pack('<I',u & 0xffffffff))[0]
# Actual face order in stock rectangular model coordinates, before native pose.
faces={'down':[(0,0,1),(0,0,0),(1,0,0),(1,0,1)],'up':[(0,1,0),(0,1,1),(1,1,1),(1,1,0)],'north':[(1,1,0),(1,0,0),(0,0,0),(0,1,0)],'south':[(0,1,1),(0,0,1),(1,0,1),(1,1,1)],'west':[(0,1,0),(0,0,0),(0,0,1),(0,1,1)],'east':[(1,1,1),(1,0,1),(1,0,0),(1,1,0)]}
def need(ok,msg):
 if not ok:raise ValueError(msg)
def rectangular_stock_face(raw,direction,atlasBoundsF32Bits):
 need(len(raw)==32,'unknown quad ABI');p=np.array([[F(x)for x in raw[i:i+3]] for i in range(0,32,8)]);low=p.min(axis=0);high=p.max(axis=0);need(sorted(len(set(p[:,k]))for k in range(3))==[1,2,2],'non-axis rectangular quad');need(low.min()>=-1 and high.max()<=2,'outside native model coordinate range');d=direction.lower();need(d in faces,'unknown face direction')
 order=low+(high-low)*np.array(faces[d]);ind=[]
 for x in order:
  hit=np.flatnonzero(np.max(abs(p-x),axis=1)<1e-8);need(len(hit)==1,'face corner mismatch');ind.append(int(hit[0]))
 need(all(ind[i]==(ind[0]+i)%4 for i in range(4)),'stock winding differs')
 u0,v0,u1,v1=map(F,atlasBoundsF32Bits);uv=np.array([[(F(raw[i*8+4])-u0)/(u1-u0)*16,(F(raw[i*8+5])-v0)/(v1-v0)*16]for i in ind]);lo=uv.min(axis=0);hi=uv.max(axis=0)
 need(np.isfinite(uv).all(),'invalid UV');found=None
 for flipx in (False,True):
  for flipy in (False,True):
   x0,x1=(hi[0],lo[0])if flipx else(lo[0],hi[0]);y0,y1=(hi[1],lo[1])if flipy else(lo[1],hi[1]);corners=np.array([[x0,y0],[x0,y1],[x1,y1],[x1,y0]])
   for rot in range(4):
    if np.max(abs(uv-corners[[(i+rot)%4 for i in range(4)]]))<1e-7:found=([float(x0),float(y0),float(x1),float(y1)],rot*90);break
   if found:break
  if found:break
 need(found is not None,'nonrectangular UV')
 return d,low,high,found

def native_uniform_item_vertex_fields(raw,d):
 # Stock native item models can express uniform source RGB and equal block/sky
 # emission minima. Arbitrary per-vertex values still need the terminal draw lane.
 colors={raw[i+3]&0xffffffff for i in range(0,32,8)};need(len(colors)==1,'nonuniform baked vertex color')
 c=next(iter(colors));rgba=tuple((c>>(8*j))&255 for j in range(4));need(rgba[3]==255,'nonopaque baked vertex color')
 lights={raw[i+6]&0xffffffff for i in range(0,32,8)};need(len(lights)==1,'nonuniform baked vertex light');l=next(iter(lights));lo=l&0xffff;hi=l>>16;need(lo==hi and lo%16==0 and lo<=240,'native light emission cannot represent distinct sky/block minima')
 norm={'down':(0,-127,0),'up':(0,127,0),'north':(0,0,-127),'south':(0,0,127),'west':(-127,0,0),'east':(127,0,0)}[d]
 unpack=lambda x:tuple(((x>>(8*j))+128)%256-128 for j in range(3));need(all(unpack(raw[i+7])==norm for i in range(0,32,8)),'non-native face normal')
 return rgba,lo//16

def qualify_native_item_vertex_fields(raw,d):
 rgba,emission=native_uniform_item_vertex_fields(raw,d);need(rgba==(255,255,255,255),'per-vertex custom baked color');need(emission==0,'nonzero baked vertex light');return True
