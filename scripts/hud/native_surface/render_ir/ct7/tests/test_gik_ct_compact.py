import pathlib,sys,unittest
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]))
from PIL import Image
from compile_gik_ct_source_banks import encode_sheet,decode_texel,enc,pack,unpack_at,packing
from compile_gik_ct_root_selectors import compile_selector

class CompactCT(unittest.TestCase):
 def test_rgba_exact_and_tile_order(self):
  im=Image.new('RGBA',(8,8));im.putdata([(x*17,y*17,(x+y)*8,(x^y)*31)for y in range(8)for x in range(8)])
  raw,meta=encode_sheet(im,2)
  self.assertEqual(meta['sourcePixels'],64)
  for tile in range(4):
   for y in range(4):
    for x in range(4):self.assertEqual(decode_texel(raw,tile,x,y),bytes(im.getpixel((tile%2*4+x,tile//2*4+y))))
 def test_radix_pack_exact(self):
  for radix in range(2,257):
   vals=[i%radix for i in range(37)];g,w=packing(radix,len(vals));b=pack(vals,radix,g,w)
   self.assertEqual(vals,[unpack_at(b,0,radix,g,w,i)for i in range(len(vals))])
 def test_native_flat_direct(self):
  h=[0x575450,1,1,1,0,0,12,16,17,17,17,17];raw=1234
  b=b''.join(enc(x,4)for x in h+[raw,0x400001,17,0,57])+bytes([0,1])
  q,m=compile_selector(b,raw)
  self.assertEqual(len(q),19);self.assertEqual(m['operator'],1);self.assertEqual(m['sourceOriginalOrderedLeafRows'],[(1,1)])
  with self.assertRaises(ValueError):compile_selector(b,raw+1)

if __name__=='__main__':unittest.main()
