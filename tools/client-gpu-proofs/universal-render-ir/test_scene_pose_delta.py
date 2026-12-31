import unittest,random,hashlib,dataclasses
from scene_pose_ir import *
from scene_pose_delta import *
class Delta(unittest.TestCase):
 def setUp(self):
  self.epoch=hashlib.sha256(b'synthetic-generation').digest();self.receipt=hashlib.sha256(b'synthetic-receipt').digest()
  pose=Pose((8,10,12),(0,0,0,1),(1,1,1),(0,0,0))
  self.base={i:Node(i,ROOT if i==0 else i-1,4,0,1,SLERP,(0,0,0),pose,pose) for i in range(3)}
 def motion(self,b,j):
  p=dataclasses.replace(b.current,position=(b.current.position[0]+j*.001,b.current.position[1],b.current.position[2]))
  return dataclasses.replace(b,revision=b.revision+1,source_tick0=b.source_tick1,source_tick1=b.source_tick1+1,previous=b.current,current=p)
 def test_1000_atomic_cycles(self):
  base=self.base; rng=random.Random(44); full=delta=0
  for i in range(1000):
   k=rng.randrange(3);target=dict(base);target[k]=self.motion(base[k],i+1)
   rec=hashlib.sha256(struct.pack('<I',i)).digest();wire=encode_bundle(base,target,self.epoch,rec)
   rebuilt=apply_bundle(base,wire,self.epoch,rec);self.assertEqual(digest(rebuilt),digest(target))
   full+=len(target[k].encode());delta+=len(wire);base=rebuilt
  self.assertLess(delta,full)
  print('synthetic per-change full node bytes',full,'delta envelope bytes',delta)
 def test_mutation_refusal(self):
  t=dict(self.base);t[1]=self.motion(t[1],8);p=encode_bundle(self.base,t,self.epoch,self.receipt)
  for bad in (p[:-1],p+b'\0',p[:-1]+bytes([p[-1]^1])):
   with self.assertRaises((AssertionError,ValueError,struct.error)):apply_bundle(self.base,bad,self.epoch,self.receipt)
  with self.assertRaises(AssertionError):apply_bundle(t,p,self.epoch,self.receipt)
  with self.assertRaises(AssertionError):apply_bundle(self.base,p,self.receipt,self.epoch)
  bad=dict(t);bad[1]=dataclasses.replace(bad[1],parent_id=ROOT)
  with self.assertRaises(AssertionError):encode_bundle(self.base,bad,self.epoch,self.receipt)
  self.assertEqual(self.base[1].revision,4)
if __name__=='__main__':unittest.main()
