#!/usr/bin/env python3
"""Synthetic schema/refusal tests only, never actual native source admission."""
import unittest,uuid,struct,copy
from compile_native_affine_scene_row import *
def enc(x):return struct.pack('>d',x).hex()
U=lambda strid:str(uuid.uuid5(uuid.NAMESPACE_DNS,strid))
class TestRawAffine(unittest.TestCase):
 def setUp(self):
  self.scope={'sourceServerLifetime':U('server'),'sourceObserverLifetime':U('observer'),'worldUUID':U('world'),'sceneUUID':U('scene'),'dimension':'minecraft:overworld',
              'resourceGenerationSHA256':'a'*64,'registrySHA256':'b'*64,'originalNativeMeshResourceSHA256':'c'*64,'originalRendererClassSHA256':'d'*64,'sourceActualRendererClass':'synthetic.OriginalRenderer'}
  self.setup=dict(self.scope,captureKind='actual-native-contraption-matrix-setup-not-draw',nativeDrawCompleted=False,sourceSequence=5,sourceNativeRuntimeId=-5,sourceLocalPlayerTick=42,sourceActualAnimationPartialF32=0x3f000000,sourceNativeEntityClass='synthetic.Entity',sourcePreviousPositionF64=[enc(1),enc(2),enc(3)],sourceCurrentPositionF64=[enc(4),enc(5),enc(6)])
  self.draw=dict(self.setup,captureKind='actual-native-renderer-completed-draw',nativeDrawCompleted=True,sourceNativeRenderFrame=49,independentNativeDrawReceiptSHA256='e'*64,sourceOriginalEntityClassSHA256='f'*64)
  self.packet=dict(self.setup,captureKind='actual-native-source-packet-applied',actualOriginalPacketDecoderCompleted=True,actualSourceEntityStateAdopted=True,originalPacketClass='synthetic.Packet',originalNativePacketSHA256='1'*64,sourcePacketSequence=8,sourceServerTick=21)
  self.clock=dict(self.setup,captureKind='actual-native-target-clock-anchor',actualStockClockObservation=True,targetTrackingTick=20,targetTrackingLeaseEndTick=60,targetNativeGameTimeAnchor=45,actualTargetClockReceiptSHA256='2'*64)
  self.cat={'rows':[{'nativeEntityClass':'synthetic.Entity','program':'NATIVE_ROOT_LERP_LOCAL_IDENTITY','originalClassSHA256':'f'*64}]}
 def make(self,lease=None):
  return (lease or AffineNativeLease(self.scope)).compile(self.cat,self.setup,self.draw,self.packet,self.clock,target_tracking_tick=20,lease_end_tick=60)
 def test_valid_shape(self):
  p=self.make();h=HEADER.unpack(p[:HEADER.size]);self.assertEqual(h[:5],(b'CIAF',1,1,0,0xfffffffb));g=GPU.unpack(gpu_payload(p));self.assertEqual(g[:6],(b'CIGF',1,1,0,0xfffffffb,0x3f000000));self.assertEqual(g[6:9],(1,2,3));self.assertEqual(g[12:15],(4,5,6));self.assertEqual(g[-4:],(42,20,60,45))
 def test_false_authorities(self):
  for target,key in ((self.draw,'nativeDrawCompleted'),(self.packet,'actualOriginalPacketDecoderCompleted'),(self.packet,'actualSourceEntityStateAdopted'),(self.clock,'actualStockClockObservation')):
   old=target[key];target[key]=False
   with self.assertRaises(ValueError):self.make()
   target[key]=old
 def test_stale(self):
  l=AffineNativeLease(self.scope);self.make(l)
  with self.assertRaises(ValueError):self.make(l)
  l.close()
  with self.assertRaises(ValueError):self.make(l)
 def test_scope_and_clock(self):
  self.packet['sourceObserverLifetime']=U('wrong')
  with self.assertRaises(ValueError):self.make()
 def test_axis_fields(self):
  self.cat['rows'][0]['program']='NATIVE_ROOT_LERP_TYPED_NUDGE_CENTER_AXIS_UNCENTER'
  n=self.setup['sourceNativeEntityClass']
  self.setup['sourceNativeRawPrimitiveEnumFields']=[dict(owner=n,field='prevAngle',type='float',rawF32=0x42b40000),dict(owner=n,field='angle',type='float',rawF32=0),dict(owner=n,field='rotationAxis',type='net.minecraft.core.Direction$Axis',nativeEnumName='Y')]
  h=HEADER.unpack(self.make()[:HEADER.size]);self.assertEqual(h[2:4],(2,2))
  self.setup['sourceNativeRawPrimitiveEnumFields'][1]['rawF32']=1
  with self.assertRaises(ValueError): self.make()
 def test_ordered_no_rider(self):
  self.cat['rows'][0]['program']='NATIVE_ROOT_LERP_TYPED_ORDERED_NO_RIDER'
  n=self.setup['sourceNativeEntityClass'];self.setup['sourceVehiclePresent']=False
  self.setup['sourceNativeRawPrimitiveEnumFields']=[dict(owner=n,field=k,type='float',rawF32=0x42b40000) for k in ('prevYaw','yaw','prevPitch','pitch')]
  self.setup['sourceNativeRawSynchedAccessors']=[dict(owner=n,field='INITIAL_ORIENTATION',nativeEnumType='net.minecraft.core.Direction',nativeEnumName='NORTH',nativeDataAccessorId=10)]
  payload=gpu_payload(self.make());self.assertEqual(len(payload),128);self.assertEqual(GPU.unpack(payload[:GPU.size])[:4],(b'CIGF',2,3,0));self.assertEqual(EXTRA.unpack(payload[GPU.size:]),(0x42b40000,0x42b40000,2,0,10,0))
  self.setup['sourceVehiclePresent']=True
  with self.assertRaises(ValueError):self.make()
if __name__=='__main__':unittest.main()
