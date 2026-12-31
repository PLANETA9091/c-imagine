import pathlib,sys,unittest
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]))
from compile_gik_ct_relation_lut import *
def fact(raw=1,block=1,flags=3,outline=63,casing=0,sides=0,copy=0,custom=0,height=0x100000,roof=8,cog=1):
 return [raw,block,flags,outline,casing,sides,copy,custom,height,roof,cog]
class CompactRelation(unittest.TestCase):
 def test_generic_blocker_actions(self):
  a=fact();b=fact(2)
  self.assertEqual(action(1,a,b,1,2,6,False),8) # no blocker=true, blocker=false
  self.assertEqual(action(1,a,fact(2,2),1,2,6,False),N)
  self.assertFalse(blocker_enabled(2,a,1))
 def test_actual_raw_roof_high(self):
  a=fact(height=0x80000,roof=9);b=fact(2,height=0x100000,roof=8)
  self.assertEqual(action(8,a,b,1,2,6,False),ROOF)
  self.assertTrue(roof_high_static(a,b))
  self.assertEqual(action(8,a,fact(height=0x80000,roof=8),1,2,6,False),Y)
 def test_actor_source_data_gates(self):
  a=fact(custom=(11<<8)|3)
  self.assertEqual(action(11,a,fact(2,custom=(11<<8)|3),1,2,6,False),BE)
  self.assertEqual(action(11,a,fact(2,custom=(11<<8)|5),1,2,6,False),N)
  self.assertEqual(action(13,a,fact(2),1,2,6,False),BRASS)
 def test_original_pair_action_packing(self):
  v=[i%16 for i in range(96)];b=pack_actions(v);self.assertEqual(len(b),64)
  got=[(dec(b[2*(i//3):2*(i//3)+2])>>((2-i%3)*4))&15 for i in range(96)]
  self.assertEqual(v,got)
 def test_copycat_pillar_native_state_pair(self):
  a=fact(custom=(5<<8)|1);b=fact(2,custom=(5<<8)|1)
  self.assertEqual(action(5,a,b,1,2,6,False),7) # blocker required, both outcomes false
  self.assertEqual(action(5,a,b,1,2,6,True),8)
if __name__=='__main__':unittest.main()
