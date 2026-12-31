import unittest,math,random
from scene_pose_ir import *
class Scenes(unittest.TestCase):
 def pose(self,pos=(1000,20,2000),q=(0,0,0,1),s=(1,1,1),pivot=(5,6,7)):return Pose(pos,q,s,pivot)
 def test_exact_binary_wire(self):
  a=self.pose();b=self.pose((1.123456789012345,20,20),(0,math.sqrt(.5),0,math.sqrt(.5)))
  n=Node(12,ROOT,1,33,34,SLERP,(1,-2,3),a,b)
  self.assertEqual(Node.decode(n.encode()).encode(),n.encode())
  self.assertEqual(validate([n]),{12:1})
 def test_hierarchy_refusals(self):
  a=self.pose()
  def node(i,p):return Node(i,p,0,1,2,SLERP,(0,0,0),a,a)
  self.assertEqual(validate([node(0,ROOT),node(1,0),node(3,1)])[3],3)
  with self.assertRaises((AssertionError,KeyError)):validate([node(1,2),node(2,1)])
  with self.assertRaises(AssertionError):validate([node(0,ROOT),node(0,ROOT)])
  with self.assertRaises(AssertionError):validate([node(0,ROOT)]+[node(i,i-1) for i in range(1,MAX_DEPTH+1)])
 def test_scene_local_pivot_and_camera_relative(self):
  # Controls at the vanilla world-border scale, not a captured Sable frame.
  pos=(29999991.125,120.25,-29999988.5);camI=(29999989,119,-29999990);camF=(.25,.25,.5)
  local=(30000000,100,30000000);p=self.pose(pos,(0,0,0,1),(1,2,.5),tuple(x+.25 for x in local))
  out=root_camera_relative(p,local,camI,camF,(1.25,2.25,3.25))
  exact=tuple(a-b-c for a,b,c in zip(transform(p,tuple(x+y for x,y in zip(local,(1.25,2.25,3.25)))),camI,camF))
  self.assertEqual(out,exact)
  with self.assertRaises(AssertionError):root_camera_relative(p,local,(0,0,0),camF,(1,1,1))
 def test_interpolation_shortest_rotation_and_endpoints(self):
  a=self.pose(q=(0,0,0,1));b=self.pose(q=(0,1,0,0))
  v=rotate(interp_pose(a,b,.5,SLERP).rotation,(1,0,0))
  self.assertLess(abs(v[0]),1e-12);self.assertLess(abs(v[2]+1),1e-12)
  self.assertEqual(qinterpolate(a.rotation,tuple(-x for x in a.rotation),.5,SLERP),a.rotation)
  self.assertEqual(interp_pose(a,b,.5,HELD),a)
 def test_explicit_future_horizon(self):
  a=self.pose((1,2,3));b=self.pose((5,6,7))
  out,t=sample_bounded_network_pose(a,b,10,20,90,1,False)
  self.assertAlmostEqual(t,1.1);self.assertAlmostEqual(out.position[0],5.4)
  self.assertEqual(sample_bounded_network_pose(a,b,10,20,90,1,True),(b,1.0))
  with self.assertRaises(AssertionError):sample_bounded_network_pose(a,b,10,20,19,1,True)
  with self.assertRaises(AssertionError):interp_pose(a,b,1.1,NLERP)
 def test_random_affine_scene_controls(self):
  rng=random.Random(44)
  for _ in range(1000):
   a=rng.uniform(-math.pi,math.pi);q=(0,math.sin(a/2),0,math.cos(a/2));s=tuple(rng.uniform(.25,4) for _ in range(3))
   p=self.pose((3,4,5),q,s,(1,2,3));v=(rng.random(),rng.random(),rng.random())
   x,y,z=((a-b)*c for a,b,c in zip(v,p.pivot,p.scale));ref=(3+math.cos(a)*x+math.sin(a)*z,4+y,5-math.sin(a)*x+math.cos(a)*z)
   self.assertLess(max(abs(a-b) for a,b in zip(ref,transform(p,v))),1e-12)
if __name__=='__main__':unittest.main()
