#!/usr/bin/env python3
"""Native render-only affine raw ingress, source-authoritative association gate.

No live capture is manufactured. The existing original server physics pose
and original client renderer setup/draw must be authenticated and linked by
actual native packet/application evidence, not merely same UUID timestamps.
Unknown dynamic renderer branches, source partial clocks and stale leases refuse.
"""
import dataclasses, hashlib, json, math, re, struct, uuid
from native_affine_endpoint_wire import f64,require,F32
SHA=re.compile('[0-9a-f]{64}')
DIM=re.compile('[a-z0-9_.-]+:[a-z0-9_/.-]+')
PROGRAMS={'NATIVE_ROOT_LERP_LOCAL_IDENTITY':1,'NATIVE_ROOT_LERP_TYPED_NUDGE_CENTER_AXIS_UNCENTER':2,'NATIVE_ROOT_LERP_TYPED_ORDERED_NO_RIDER':3}
MAX_LEASE=6000; HEADER=struct.Struct('<4sBBHIIQQQQI')
def digest(x):
 require(type(x)==str and bool(SHA.fullmatch(x)),'invalid source digest');return bytes.fromhex(x)
def uid(x):
 require(type(x)==str,'missing native lifetime UUID')
 try:return uuid.UUID(x).bytes
 except ValueError:raise ValueError('invalid native lifetime UUID') from None
def u64(x):
 require(type(x)==int and 0<=x<2**64,'invalid source clock/revision');return x
def word(x):
 require(type(x)==int and -2**31<=x<2**32,'invalid native f32 raw bits');return x&0xffffffff
def fword(x):
 y=struct.unpack('<f',struct.pack('<I',word(x)))[0];require(math.isfinite(y),'nonfinite native f32');return y
def v64(row,key):
 a=row.get(key);require(isinstance(a,list) and len(a)==3,'missing original native position');return tuple(f64(x) for x in a)
def scope_match(a,b,keys):
 require(all(k in a and k in b and a[k]==b[k] for k in keys),'native source cohort association mismatch')

# GPU decoder payload: separate immutable source catalogue/generation and evidence
# receipt; no geometry, source final matrices, or computed angle in this row.
GPU=struct.Struct('<4sBBHII3i3f3i3fIIQQQQ'); EXTRA=struct.Struct('<6I'); RAW_BASE=struct.Struct('<6dIIQQQ')
def splitpos(v):
 i=[math.floor(x) for x in v];f=[F32(x-y) for x,y in zip(v,i)]
 for j in range(3):
  if f[j]==1.:i[j]+=1;f[j]=0.
 require(all(-2**30<=x<2**30 for x in i) and all(0<=x<1 for x in f),'invalid source coordinate split')
 return (*i,*f)
def gpu_payload(receipt):
 """Only use successfully admitted authenticated source raw receipt in runtime.
 Serialization splits raw source coordinate; it computes no animation/geometry."""
 h=HEADER.unpack(receipt[:HEADER.size]);require(h[0]==b'CIAF' and h[1] in (1,2) and h[2] in PROGRAMS.values() and ((h[1]==2)==(h[2]==3)),'invalid source row header')
 v=RAW_BASE.unpack_from(receipt,HEADER.size)
 require(all(math.isfinite(x) for x in v[:6]),'invalid native position')
 out=GPU.pack(b'CIGF',h[1],h[2],h[3],h[4],h[5],*splitpos(v[:3]),*splitpos(v[3:6]),v[6],v[7],h[8],v[8],v[9],v[10])
 if h[1]==2:out+=receipt[HEADER.size+RAW_BASE.size:HEADER.size+RAW_BASE.size+EXTRA.size];require(len(out)==128,'truncated native ordered payload')
 return out

@dataclasses.dataclass
class AffineNativeLease:
 """Persistent caller must use one lease per authenticated source scene generation."""
 scope:dict
 last_sequence:int=-1
 last_server_tick:int=-1
 last_client_tick:int=-1
 last_setup_sequence:int=-1
 closed:bool=False
 def close(self):self.closed=True
 def compile(self,program_catalog,setup,draw,packet,target_clock,*,target_tracking_tick:int,lease_end_tick:int):
  require(not self.closed,'closed source renderer lease')
  scope=self.scope
  for k in ('sourceServerLifetime','sourceObserverLifetime','worldUUID','sceneUUID'):uid(scope.get(k))
  for k in ('resourceGenerationSHA256','registrySHA256','originalNativeMeshResourceSHA256','originalRendererClassSHA256'):digest(scope.get(k))
  require(type(scope.get('dimension'))==str and DIM.fullmatch(scope['dimension']),'invalid source dimension')
  scope_match(scope,setup,('sourceObserverLifetime','sceneUUID','dimension'))
  scope_match(scope,draw,('sourceObserverLifetime','sceneUUID','dimension','resourceGenerationSHA256','originalNativeMeshResourceSHA256','originalRendererClassSHA256'))
  scope_match(scope,packet,('sourceServerLifetime','sourceObserverLifetime','worldUUID','sceneUUID','dimension','resourceGenerationSHA256','registrySHA256'))
  require(setup.get('captureKind')=='actual-native-contraption-matrix-setup-not-draw' and setup.get('nativeDrawCompleted') is False,'separate source renderer setup required')
  require(draw.get('captureKind')=='actual-native-renderer-completed-draw' and draw.get('nativeDrawCompleted') is True,'original completed draw required')
  require(packet.get('captureKind')=='actual-native-source-packet-applied' and packet.get('actualOriginalPacketDecoderCompleted') is True and packet.get('actualSourceEntityStateAdopted') is True,'actual original source native packet adoption required')
  # Packet identity binds actual source input, source client state after the
  # ordinary original native decoder, the actual observed renderer setup and draw.
  scope_match(setup,draw,('sourceSequence','sourceNativeRuntimeId','sourceActualRendererClass','sourceLocalPlayerTick','sourceActualAnimationPartialF32'))
  scope_match(setup,packet,('sourceSequence','sourceNativeRuntimeId','sourceLocalPlayerTick'))
  reg=draw.get('sourceNativeRenderFrame');require(type(reg)==int and reg>=0,'missing native draw frame')
  require(packet.get('originalPacketClass') and isinstance(packet['originalPacketClass'],str),'missing original native source packet type')
  digest(packet.get('originalNativePacketSHA256'));digest(draw.get('independentNativeDrawReceiptSHA256'))
  seq=u64(packet.get('sourcePacketSequence'));st=u64(packet.get('sourceServerTick'));ct=u64(setup.get('sourceLocalPlayerTick'));ss=u64(setup.get('sourceSequence'))
  require(seq>self.last_sequence and st>=self.last_server_tick and ct>=self.last_client_tick and ss>self.last_setup_sequence,'stale/replayed source renderer association')
  require(0<=target_tracking_tick<=lease_end_tick<2**64 and lease_end_tick-target_tracking_tick<=MAX_LEASE,'unqualified target tracking lease')
  # Target clock is independent actual stock target observation, not an
  # invented field inside an original source packet.
  require(target_clock.get('captureKind')=='actual-native-target-clock-anchor' and target_clock.get('actualStockClockObservation') is True,'missing actual native target stock clock anchor')
  scope_match(scope,target_clock,('sourceServerLifetime','sourceObserverLifetime','worldUUID','sceneUUID','dimension','resourceGenerationSHA256'))
  scope_match(setup,target_clock,('sourceSequence','sourceLocalPlayerTick','sourceActualAnimationPartialF32'))
  require(target_clock.get('targetTrackingTick')==target_tracking_tick and target_clock.get('targetTrackingLeaseEndTick')==lease_end_tick,'target clock anchor not authoritative')
  u64(target_clock.get('targetNativeGameTimeAnchor'));digest(target_clock.get('actualTargetClockReceiptSHA256'))
  # This is a held frame raw source event. Continuous local target phase
  # advancement additionally requires the bounded local clock interval program.

  partial=fword(setup.get('sourceActualAnimationPartialF32'));require(0<=partial<=1,'invalid source partial')
  native_type=setup.get('sourceNativeEntityClass');rows=[r for r in program_catalog.get('rows',[]) if r.get('nativeEntityClass')==native_type and r.get('program') in PROGRAMS];require(len(rows)==1,'unsupported actual native affine renderer program')
  prog=rows[0];prog_id=PROGRAMS[prog['program']];digest(prog.get('originalClassSHA256'))
  require(draw.get('sourceOriginalEntityClassSHA256')==prog['originalClassSHA256'],'native source program class resource mismatch')
  require(scope.get('sourceActualRendererClass')==setup.get('sourceActualRendererClass'),'renderer source class mismatch')
  prev=v64(setup,'sourcePreviousPositionF64');cur=v64(setup,'sourceCurrentPositionF64')
  require(all(-2**30<=x<2**30 for x in (*prev,*cur)) and all(abs(x-y)<=64 for x,y in zip(prev,cur)),'unadmitted raw source delta')
  axis=0;prev_angle=cur_angle=0;extra=None
  if prog_id in (2,3):
   fields=setup.get('sourceNativeRawPrimitiveEnumFields');require(isinstance(fields,list) and len(fields)<=256,'invalid raw source native field bank')
   keyed={}
   for f in fields:
    k=(f.get('owner'),f.get('field'));require(k not in keyed,'duplicate native field');keyed[k]=f
   # Original source compiler derives exact field names/types from verified
   # native source opcode operands, not from display asset names.
   def angles(x,y):
    pf=keyed.get((native_type,x),{});cf=keyed.get((native_type,y),{})
    require(pf.get('type')==cf.get('type')=='float','missing typed raw source angle')
    return word(pf.get('rawF32')),word(cf.get('rawF32'))
   def validate_angles(aa,bb):
    a=fword(aa);b=fword(bb)
    require(abs(a)<=65536 and abs(b)<=65536,'native source angle magnitude refused')
    if partial!=1:
     require(a*128==math.trunc(a*128) and b*128==math.trunc(b*128) and aa!=0x80000000 and bb!=0x80000000 and (partial==0 or partial>=2**-24),'native source angle raw domain refused')
   if prog_id==2:
    prev_angle,cur_angle=angles('prevAngle','angle');af=keyed.get((native_type,'rotationAxis'),{})
    require(af.get('type')=='net.minecraft.core.Direction$Axis','missing typed raw source axis')
    if af.get('nativeNull') is not True:
     axis={'X':1,'Y':2,'Z':3}.get(af.get('nativeEnumName'),0);require(axis>0,'unadmitted source rotation axis');validate_angles(prev_angle,cur_angle)
   else:
    require(setup.get('sourceVehiclePresent') is False,'native rider/vehicle transform branch not qualified')
    prev_angle,cur_angle=angles('prevYaw','yaw');pp,pc=angles('prevPitch','pitch')
    validate_angles(prev_angle,cur_angle);validate_angles(pp,pc)
    syn=setup.get('sourceNativeRawSynchedAccessors');require(isinstance(syn,list) and len(syn)<=256,'missing native source synched data')
    initial=[v for v in syn if v.get('owner')==native_type and v.get('field')=='INITIAL_ORIENTATION'];require(len(initial)==1,'native initial orientation accessor absent or duplicate')
    iv=initial[0];require(iv.get('nativeEnumType')=='net.minecraft.core.Direction' and type(iv.get('nativeDataAccessorId'))==int and 0<=iv['nativeDataAccessorId']<255,'native source direction accessor type')
    direc={'SOUTH':0,'WEST':1,'NORTH':2,'EAST':3,'UP':4,'DOWN':5}.get(iv.get('nativeEnumName'));require(direc is not None,'unknown native source direction')
    extra=EXTRA.pack(pp,pc,direc,0,iv['nativeDataAccessorId'],0)
  runtime=word(setup.get('sourceNativeRuntimeId'))
  # Immutable source renderer identity and source mesh are in separate static
  # catalogue, this row contains ONLY source raw state + original source clock.
  p=HEADER.pack(b'CIAF',2 if prog_id==3 else 1,prog_id,axis,runtime,word(setup['sourceActualAnimationPartialF32']),seq,st,ct,ss,0)
  p+=RAW_BASE.pack(*prev,*cur,prev_angle,cur_angle,target_tracking_tick,lease_end_tick,target_clock['targetNativeGameTimeAnchor'])
  if extra is not None:p+=extra
  p+=b''.join(uid(scope[k]) for k in ('sourceServerLifetime','sourceObserverLifetime','worldUUID','sceneUUID'))
  p+=b''.join(digest(x) for x in (scope['resourceGenerationSHA256'],scope['registrySHA256'],scope['originalNativeMeshResourceSHA256'],scope['originalRendererClassSHA256'],prog['originalClassSHA256'],packet['originalNativePacketSHA256'],draw['independentNativeDrawReceiptSHA256'],target_clock['actualTargetClockReceiptSHA256']))
  dim=scope['dimension'].encode();require(len(dim)<=192,'long native dimension');p+=bytes([len(dim)])+dim
  self.last_sequence=seq;self.last_server_tick=st;self.last_client_tick=ct;self.last_setup_sequence=ss
  return p
