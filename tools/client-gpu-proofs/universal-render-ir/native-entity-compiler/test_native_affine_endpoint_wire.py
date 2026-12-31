#!/usr/bin/env python3
"""Synthetic numerical/negative controls only; never original Create evidence."""
import unittest,struct,math
from native_affine_endpoint_wire import *
def enc(x):return struct.pack('>d',x).hex()
def make(o,columns):
    return Endpoint.from_source({k:[enc(x) for x in v] for k,v in zip(NAMES,[o]+[tuple(x+y for x,y in zip(o,c)) for c in columns])})
class Tests(unittest.TestCase):
 def setUp(self):
    self.e=make((20481032.125,-0.0,12.875),((1.,0.,0.),(0.,2.,0.),(0.,0.,3.)))
 def test_lossless(self):
    self.assertEqual(self.e,Endpoint.decode(self.e.raw));self.assertEqual(self.e,Endpoint.from_source(self.e.source()))
    self.assertEqual(self.e.source()['originF64'][1],'8000000000000000')
    self.assertEqual(self.e.point((2,3,4)),(20481034.125,6.,24.875))
 def test_split(self):
    self.assertEqual(self.e.gpu_split((2,3,4)),((20481034,6,24),(.125,0.,.875),((1.,0.,0.),(0.,2.,0.),(0.,0.,3.))))
 def test_fail_closed(self):
    for p in (0.25,0.5,-1,1.01,float('nan')):
      with self.assertRaises(ValueError):select_held(self.e,self.e,p)
    with self.assertRaises(ValueError):make((0,0,0),((1,0,0),(0,1,0),(0,0,-1))).matrix()
    with self.assertRaises(ValueError):make((0,0,0),((1,0,0),(1,0,0),(0,0,1))).matrix()
    with self.assertRaises(ValueError):Endpoint.decode(b'\x00'*95)
    with self.assertRaises(ValueError):same_frame_render_admission((self.e,self.e),{},input_scope={})
 def test_float_fraction_wrap(self):
    e=make((1.9999999999,2,3),((1,0,0),(0,1,0),(0,0,1)))
    self.assertEqual(e.gpu_split()[0],(2,2,3));self.assertEqual(e.gpu_split()[1],(0.,0.,0.))
 def test_renderer_role_distinct(self):
    s=dict(sourceLifetime='test-lifetime',worldUUID='test-world',dimension='minecraft:overworld',sceneUUID='test-scene',sourceTick=5)
    e=make((1,2,3),((1,0,0),(0,1,0),(0,0,1)))
    vals=(1,0,0,0,0,1,0,0,0,0,1,0,1,2,3,1)
    r=dict(s,sourceRendererFrame=1,nativeRendererClass='SyntheticControl',nativeRendererClassSHA256='a'*64,nativeMeshResourceSHA256='b'*64,captureKind='native-renderer-model-world-matrix',partialF64=enc(0),nativeDrawCompleted=True,modelWorldF32=list(struct.unpack('<16I',struct.pack('<16f',*vals))))
    self.assertTrue(same_frame_render_admission((e,e),r,input_scope=s)['pointEndpointMatchesNativeFloatMatrix'])
    r['modelWorldF32'][12]=struct.unpack('<I',struct.pack('<f',2))[0]
    self.assertFalse(same_frame_render_admission((e,e),r,input_scope=s)['pointEndpointMatchesNativeFloatMatrix'])
    with self.assertRaises(ValueError):same_frame_render_admission((e,e),dict(r,nativeDrawCompleted=False),input_scope=s)
    with self.assertRaises(ValueError):same_frame_render_admission((e,e),dict(r,sourceTick=6),input_scope=s)
if __name__=='__main__':unittest.main()
