import unittest
from compile_native_affine_witness import pack,unpack,ONE,SIGN
class Affine(unittest.TestCase):
 def test_generic_exact_bits(self):
  base=[0x3f800000,0,0,SIGN,0,0x3f800000,0,0,0,0,0x3f800000,SIGN,0x44444444,0xcccccccc,0x40404040,ONE]
  a=pack(base);self.assertTrue(a[0]);self.assertEqual(len(a[1]),12);self.assertEqual(unpack(a),tuple(base))
 def test_arbitrary_projective_preserved(self):
  base=list(range(16));a=pack(base);self.assertFalse(a[0]);self.assertEqual(unpack(a),tuple(base))
if __name__=='__main__':unittest.main()
