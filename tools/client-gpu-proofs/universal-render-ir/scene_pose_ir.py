#!/usr/bin/env python3
"""Generic moving-scene transform IR, independent of mod/class identities.

CPU wire retains exact binary64 source poses. GPU candidate splits translations
into integer/fraction, rebases native plot coordinates and applies the explicit
source interpolation rule. No world admission until source receipts/clock/lighting
and native renderer comparison qualify a scene. Synthetic controls are not
evidence of an installed sublevel running.
"""
import math,struct,dataclasses
F32=lambda x:struct.unpack('<f',struct.pack('<f',x))[0]
ROOT=0xffffffff
MAX_DEPTH=16
# Source-native interpolation contract chosen by observed renderer, not mod name.
SLERP=1; NLERP=2; HELD=3
UNIT_QUATERNION=0; SOURCE_F32_WIDENED=1
NORMALIZED_POINT=1; RAW_MATRIX_BASIS=2
@dataclasses.dataclass(frozen=True)
class Pose:
 position:tuple
 rotation:tuple # x,y,z,w
 scale:tuple
 pivot:tuple
 encoding:int=UNIT_QUATERNION
 def values(self):return (*self.position,*self.rotation,*self.scale,*self.pivot)
 def encoded(self):
  assert len(self.values())==13 and all(math.isfinite(x) for x in self.values())
  normerr=abs(sum(x*x for x in self.rotation)-1)
  if self.encoding==UNIT_QUATERNION:assert normerr<1e-8
  elif self.encoding==SOURCE_F32_WIDENED:
   assert all(F32(x)==x for x in self.rotation) and normerr<2e-7, 'source f32 provenance/domain'
  else:raise AssertionError('unknown quaternion encoding')
  assert all(x>0 for x in self.scale),"singular/reflected transform needs separate admission"
  return struct.pack('<13d',*self.values())
 @staticmethod
 def decoded(data,encoding=UNIT_QUATERNION):
  a=struct.unpack('<13d',data);p=Pose(a[:3],a[3:7],a[7:10],a[10:13],encoding);p.encoded();return p
@dataclasses.dataclass(frozen=True)
class Node:
 scene_id:int
 parent_id:int
 revision:int
 source_tick0:int
 source_tick1:int
 rule:int
 local_origin:tuple
 previous:Pose
 current:Pose
 def encode(self):
  assert 0<=self.scene_id<ROOT and 0<=self.parent_id<=ROOT
  assert 0<=self.revision<2**32 and 0<=self.source_tick0<=self.source_tick1<2**64
  assert self.rule in (SLERP,NLERP,HELD) and len(self.local_origin)==3
  return struct.pack('<IIIQQBBB3q',self.scene_id,self.parent_id,self.revision,self.source_tick0,self.source_tick1,self.rule,self.previous.encoding,self.current.encoding,*self.local_origin)+self.previous.encoded()+self.current.encoded()
 @staticmethod
 def decode(raw):
  n=struct.calcsize('<IIIQQBBB3q');a=struct.unpack('<IIIQQBBB3q',raw[:n]);out=Node(*a[:6],a[8:],Pose.decoded(raw[n:n+104],a[6]),Pose.decoded(raw[n+104:],a[7]));assert out.encode()==raw;return out
def validate(nodes):
 seen={}
 for n in nodes:
  n.encode();assert n.scene_id not in seen
  depth=1 if n.parent_id==ROOT else seen[n.parent_id]+1
  assert depth<=MAX_DEPTH
  seen[n.scene_id]=depth
 return seen
def lerp(a,b,t):return tuple(x+(y-x)*t for x,y in zip(a,b))
def normalize(q):
 d=math.sqrt(sum(x*x for x in q));assert d>0;return tuple(x/d for x in q)
def qinterpolate(a,b,t,rule):
 if rule==HELD:return a
 d=sum(x*y for x,y in zip(a,b))
 if d<0:b=tuple(-x for x in b);d=-d
 if rule==NLERP or d>0.9995:return normalize(lerp(a,b,t))
 d=min(1.,max(-1.,d));theta=math.acos(d);v=math.sin(theta)
 return normalize(tuple((math.sin((1-t)*theta)*x+math.sin(t*theta)*y)/v for x,y in zip(a,b)))
def interp_pose(a,b,t,rule):
 assert 0<=t<=1
 if rule==HELD:return a
 return Pose(lerp(a.position,b.position,t),qinterpolate(a.rotation,b.rotation,t,rule),lerp(a.scale,b.scale,t),lerp(a.pivot,b.pivot,t))
def cross(a,b):return (a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0])
def rotate(q,v):
 axis=q[:3];t=tuple(2*x for x in cross(axis,v));c=cross(axis,t)
 return tuple(v[i]+q[3]*t[i]+c[i] for i in range(3))
def transform(p,v,source_operation=None):
 local=tuple((x-o)*s for x,o,s in zip(v,p.pivot,p.scale))
 if p.encoding==SOURCE_F32_WIDENED:
  # Source wire preserves widened f32 values, not normalized f64.
  # Require explicit operation observed from original source, not a default.
  assert source_operation in (NORMALIZED_POINT,RAW_MATRIX_BASIS)
  q=normalize(p.rotation);out=rotate(q,local)
  if source_operation==RAW_MATRIX_BASIS:out=tuple(x*sum(y*y for y in p.rotation) for x in out)
 else:out=rotate(p.rotation,local)
 return tuple(a+b for a,b in zip(p.position,out))
def root_camera_relative(p,local_origin,camera_integer,camera_fraction,v_rebased):
 assert p.encoding==UNIT_QUATERNION, 'raw native wire pose needs certified operation-specific shader lowering'
 # The source pivot and geometry refer to the SAME local frame. subtract their
 # shared exact local plot origin before conversion to GPU float.
 pivot=tuple(p.pivot[i]-local_origin[i] for i in range(3))
 p_int=tuple(math.floor(x) for x in p.position);frac=tuple(F32(x-u) for x,u in zip(p.position,p_int))
 delta=tuple(p_int[i]-camera_integer[i] for i in range(3))
 # Explicit candidate domain: integer camera-local delta is exactly representable;
 # other models or precision requirements need different lowering, not clipping.
 assert all(abs(x)<=32768 for x in delta) and all(abs(x)<=32768 for x in pivot)
 translation=tuple(F32(delta[i]+frac[i]-camera_fraction[i]) for i in range(3))
 return transform(Pose(translation,normalize(tuple(F32(x) for x in p.rotation)),tuple(F32(x) for x in p.scale),tuple(F32(x) for x in pivot)),v_rebased)

def sample_bounded_network_pose(previous,current,tick0,tick1,query_tick,max_future_ticks,stopped):
 """Source-declared NLERP extrapolation horizon, distinct from render partial SLERP.

 Caller must certify that the original renderer implements this rule.
 Do not default unknown source programs to one tick.
 """
 assert tick0<tick1 and math.isfinite(query_tick) and math.isfinite(max_future_ticks) and max_future_ticks>=0
 if stopped:
  assert query_tick>=tick1,"stopped history branch not admitted before current source sample"
  return current,1.0
 t=max(0.,min((query_tick-tick0)/(tick1-tick0),1.+max_future_ticks/(tick1-tick0)))
 pose=Pose(lerp(previous.position,current.position,t),qinterpolate(previous.rotation,current.rotation,t,NLERP),lerp(previous.scale,current.scale,t),lerp(previous.pivot,current.pivot,t))
 pose.encoded() # reject singular/reflected extrapolated scale, NaN and invalid quaternion
 return pose,t
