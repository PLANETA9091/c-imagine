import unittest
from compile_native_material_bank import build_slots,dim,W,H
class Material(unittest.TestCase):
 def test_deterministic_nonoverlap(self):
  keys={('c',32,64):[],('a',16,512):[],('b',256,256):[],('d',16,16):[]}
  a=build_slots(keys);self.assertEqual(a,build_slots(dict(reversed(list(keys.items())))))
  seen=set()
  for x,y,w,h in a.values():
   self.assertLessEqual(x+w,W);self.assertLessEqual(y+h,H)
   for yy in range(y,y+h,16):
    for xx in range(x,x+w,16):
     self.assertNotIn((xx,yy),seen);seen.add((xx,yy))
 def test_refuse_impossible_rectangle(self):
  for key in (('x',W+16,16),('x',16,H+16),('x',15,16)):
   with self.assertRaises(AssertionError):build_slots({key:[]})
 def test_dim_sizes(self):
  for w,h in ((16,16),(256,512),(4095,4095)):
   p=dim(w,h);self.assertEqual((p&4095,p>>12),(w,h))
if __name__=='__main__':unittest.main()
