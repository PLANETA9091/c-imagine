import unittest,random,struct
from scene_optical_context_wire import *
class Optical(unittest.TestCase):
 def setUp(self):self.packet=list(range(192));self.shape=(18,18,18)
 def sample(self,state=1,sky=15,block=0,shade=.2,lb=15,em=0,flags=7):
  return source_cell(state,sky,block,struct.unpack('<I',struct.pack('<f',shade))[0],lb,em,flags)
 def test_sparse_stable_dictionary(self):
  a,b=self.sample(),self.sample(2,5,4,.9,2,3,120)
  cells=[a if i%2 else b for i in range(18**3)]
  p,d=encode_cells(cells,self.shape,2,self.packet);self.assertEqual(len(p),1);self.assertEqual(decode_pages(p,self.shape,2,self.packet),cells)
  after=cells.copy();after[100]=self.sample(3,3,5,1.,2,1,255)
  p2,d2=encode_cells(after,self.shape,2,self.packet,d);self.assertTrue(all(d2[k]==v for k,v in d.items()))
  self.assertEqual(decode_pages(p2,self.shape,2,self.packet),after)
 def test_dense_full_18_cube(self):
  cells=[self.sample(i+1,i%16,(i//16)%16,((i%257)/256),i%16,(i//17)%16,i%256)for i in range(18**3)]
  cells[0]=(0,0,0);p,d=encode_cells(cells,self.shape,41,self.packet)
  self.assertEqual(len(p),5);self.assertIsNone(d);self.assertEqual(decode_pages(p,self.shape,41,self.packet),cells)
  t=cells.copy();t[44]=self.sample(4,4,4,.4,8,2,255)
  p2,_=encode_cells(t,self.shape,41,self.packet,force_direct=True)
  self.assertEqual(p2[1:],p[1:]);self.assertEqual(decode_pages(p2,self.shape,41,self.packet),t)
 def test_generation_and_unknown_refuse(self):
  c=[(0,0,0)]*(18**3);p,_=encode_cells(c,self.shape,3,self.packet)
  with self.assertRaises(AssertionError):decode_pages(p,self.shape,4,self.packet)
  with self.assertRaises(AssertionError):source_cell(0,1,0,0,0,0,0)
if __name__=='__main__':unittest.main()
